package com.myvault.app

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/** Only the encrypted blob ever leaves the phone. */
object Cloud {
    private val auth get() = FirebaseAuth.getInstance()
    val email: String? get() = auth.currentUser?.email

    private fun doc() = FirebaseFirestore.getInstance()
        .collection("users").document(auth.currentUser?.uid ?: error("Sign in first"))
        .collection("vault").document("main")

    suspend fun signIn(context: Context) {
        // Generated from google-services.json once Google sign-in is configured.
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        check(id != 0) { "Google sign-in is not set up in Firebase yet (see README)" }
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(context.getString(id)).build())
            .build()
        val cred = CredentialManager.create(context).getCredential(context, request).credential
        check(cred is CustomCredential &&
            cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) { "Unexpected credential" }
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
    }

    fun signOut() = auth.signOut()

    suspend fun download(): String? = doc().get().await().getString("blob")

    /** Merges with the cloud copy in one transaction, then returns the merged data. */
    suspend fun sync(local: VaultData, key: ByteArray, salt: ByteArray): VaultData {
        val ref = doc()
        return FirebaseFirestore.getInstance().runTransaction { tx ->
            val remote = tx.get(ref).getString("blob")
            val merged = if (remote == null) local else {
                check(Crypto.saltOf(remote).contentEquals(salt)) {
                    "Cloud holds a different vault. Nothing was changed."
                }
                local.merge(Crypto.open(remote, key))
            }
            tx.set(ref, mapOf("blob" to Crypto.seal(merged, key, salt)))
            merged
        }.await()
    }
}
