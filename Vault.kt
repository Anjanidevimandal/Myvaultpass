package com.myvault.app

import android.util.AtomicFile
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class Login(
    val id: String, val title: String, val username: String,
    val password: String, val notes: String, val updated: Long
)

/** Amount is stored in paise to avoid rounding errors. */
data class Txn(
    val id: String, val paise: Long, val income: Boolean, val category: String,
    val note: String, val date: Long, val updated: Long
)

data class VaultData(
    val logins: List<Login> = emptyList(),
    val txns: List<Txn> = emptyList(),
    val deleted: Map<String, Long> = emptyMap()
) {
    /** Newest edit wins; a delete beats any edit made before it. */
    fun merge(o: VaultData): VaultData {
        val gone = (deleted.keys + o.deleted.keys).associateWith {
            maxOf(deleted[it] ?: 0L, o.deleted[it] ?: 0L)
        }
        val l = (logins + o.logins).groupBy { it.id }.values
            .map { v -> v.maxBy { it.updated } }
            .filter { it.updated > (gone[it.id] ?: 0L) }
        val t = (txns + o.txns).groupBy { it.id }.values
            .map { v -> v.maxBy { it.updated } }
            .filter { it.updated > (gone[it.id] ?: 0L) }
        return VaultData(l, t, gone)
    }

    fun toJson(): String = JSONObject()
        .put("logins", JSONArray(logins.map {
            JSONObject().put("id", it.id).put("title", it.title).put("username", it.username)
                .put("password", it.password).put("notes", it.notes).put("updated", it.updated)
        }))
        .put("txns", JSONArray(txns.map {
            JSONObject().put("id", it.id).put("paise", it.paise).put("income", it.income)
                .put("category", it.category).put("note", it.note).put("date", it.date)
                .put("updated", it.updated)
        }))
        .put("deleted", JSONObject().also { j -> deleted.forEach { (k, v) -> j.put(k, v) } })
        .toString()

    companion object {
        fun fromJson(s: String): VaultData {
            val j = JSONObject(s)
            val l = j.getJSONArray("logins")
            val t = j.getJSONArray("txns")
            val d = j.getJSONObject("deleted")
            return VaultData(
                (0 until l.length()).map { i ->
                    val o = l.getJSONObject(i)
                    Login(o.getString("id"), o.getString("title"), o.getString("username"),
                        o.getString("password"), o.getString("notes"), o.getLong("updated"))
                },
                (0 until t.length()).map { i ->
                    val o = t.getJSONObject(i)
                    Txn(o.getString("id"), o.getLong("paise"), o.getBoolean("income"),
                        o.getString("category"), o.getString("note"), o.getLong("date"),
                        o.getLong("updated"))
                },
                d.keys().asSequence().associateWith { d.getLong(it) }
            )
        }
    }
}

fun b64(b: ByteArray): String = Base64.encodeToString(b, Base64.NO_WRAP)
fun unb64(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP)

/** AES-256-GCM with a key derived from the master password (PBKDF2-HMAC-SHA256). */
object Crypto {
    private const val ITERATIONS = 600_000

    fun newSalt() = ByteArray(16).also { SecureRandom().nextBytes(it) }

    fun derive(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun saltOf(blob: String): ByteArray = unb64(JSONObject(blob).getString("salt"))

    fun seal(data: VaultData, key: ByteArray, salt: ByteArray): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        val out = c.doFinal(data.toJson().toByteArray())
        return JSONObject().put("v", 1).put("salt", b64(salt))
            .put("iv", b64(c.iv)).put("data", b64(out)).toString()
    }

    /** Throws if the key is wrong or the data was altered. */
    fun open(blob: String, key: ByteArray): VaultData {
        val j = JSONObject(blob)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"),
            GCMParameterSpec(128, unb64(j.getString("iv"))))
        return VaultData.fromJson(String(c.doFinal(unb64(j.getString("data")))))
    }
}

class Store(dir: File) {
    private val file = AtomicFile(File(dir, "vault.json"))
    fun exists() = file.baseFile.exists()
    fun read(): String = String(file.readFully())
    fun write(blob: String) {
        val out = file.startWrite()
        try {
            out.write(blob.toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}
