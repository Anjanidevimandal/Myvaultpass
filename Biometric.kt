package com.myvault.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Stores the vault key, encrypted by a Keystore key that needs a fingerprint. */
object Bio {
    private const val ALIAS = "myvault_bio"
    private fun prefs(c: Context) = c.getSharedPreferences("bio", Context.MODE_PRIVATE)

    fun available(c: Context) = BiometricManager.from(c).canAuthenticate(
        BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    fun enabled(c: Context) = prefs(c).contains("key")

    fun disable(c: Context) = prefs(c).edit().clear().apply()

    private fun newKey(): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .build())
            generateKey()
        }

    private fun prompt(a: FragmentActivity, cipher: Cipher, done: (Cipher) -> Unit) {
        val p = BiometricPrompt(a, ContextCompat.getMainExecutor(a),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    result.cryptoObject?.cipher?.let(done)
                }
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("MyVault")
            .setNegativeButtonText("Use password")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        p.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    fun enable(a: FragmentActivity, vaultKey: ByteArray, done: () -> Unit) {
        runCatching {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, newKey())
            prompt(a, c) {
                prefs(a).edit().putString("key", b64(it.doFinal(vaultKey)))
                    .putString("iv", b64(it.iv)).apply()
                done()
            }
        }
    }

    fun unlock(a: FragmentActivity, done: (ByteArray) -> Unit) {
        runCatching {
            val p = prefs(a)
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, ks.getKey(ALIAS, null) as SecretKey,
                GCMParameterSpec(128, unb64(p.getString("iv", "")!!)))
            prompt(a, c) { done(it.doFinal(unb64(p.getString("key", "")!!))) }
        }.onFailure { disable(a) } // fingerprints changed: fall back to password
    }
}
