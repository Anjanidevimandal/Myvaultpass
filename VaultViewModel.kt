package com.myvault.app

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VaultViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app.filesDir)
    var key: ByteArray? = null
        private set
    private var salt = ByteArray(0)
    var data by mutableStateOf<VaultData?>(null)
        private set
    var hasVault by mutableStateOf(store.exists())
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
    var email by mutableStateOf(Cloud.email)
        private set

    private fun task(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        viewModelScope.launch {
            try {
                block()
            } catch (e: javax.crypto.AEADBadTagException) {
                message = "Wrong master password"
            } catch (e: Exception) {
                message = e.message ?: "Something went wrong"
            } finally {
                busy = false
            }
        }
    }

    fun create(password: String) = task {
        val s = Crypto.newSalt()
        val k = withContext(Dispatchers.Default) { Crypto.derive(password, s) }
        store.write(Crypto.seal(VaultData(), k, s))
        salt = s; key = k; data = VaultData(); hasVault = true
    }

    fun unlock(password: String) = task {
        val blob = store.read()
        val s = Crypto.saltOf(blob)
        val k = withContext(Dispatchers.Default) { Crypto.derive(password, s) }
        val d = Crypto.open(blob, k)
        salt = s; key = k; data = d
    }

    fun unlockWithKey(k: ByteArray) = task {
        val blob = store.read()
        data = Crypto.open(blob, k)
        salt = Crypto.saltOf(blob); key = k
    }

    fun restore(context: Context, password: String) = task {
        Cloud.signIn(context)
        email = Cloud.email
        val blob = Cloud.download() ?: error("No cloud backup for this account")
        val s = Crypto.saltOf(blob)
        val k = withContext(Dispatchers.Default) { Crypto.derive(password, s) }
        val d = Crypto.open(blob, k)
        store.write(blob)
        salt = s; key = k; data = d; hasVault = true
    }

    fun lock() {
        key?.fill(0)
        key = null
        data = null
        message = ""
    }

    private fun save(d: VaultData) {
        val k = key ?: return
        try {
            store.write(Crypto.seal(d, k, salt))
            data = d
        } catch (e: Exception) {
            message = "Could not save"
        }
    }

    fun put(l: Login) = data?.let { d -> save(d.copy(logins = d.logins.filter { it.id != l.id } + l)) }
    fun put(t: Txn) = data?.let { d -> save(d.copy(txns = d.txns.filter { it.id != t.id } + t)) }
    fun delete(id: String) = data?.let { d ->
        save(d.merge(VaultData(deleted = mapOf(id to System.currentTimeMillis()))))
    }

    fun signIn(context: Context) = task {
        Cloud.signIn(context)
        email = Cloud.email
        message = "Signed in. Tap Sync now."
    }

    fun signOut() {
        Cloud.signOut()
        email = null
    }

    fun sync() = task {
        val d = data ?: return@task
        // Copy so that locking mid-sync cannot zero the key in use.
        val k = key?.copyOf() ?: return@task
        val merged = Cloud.sync(d, k, salt)
        val now = data ?: return@task // locked meanwhile
        save(now.merge(merged))
        message = "Synced"
    }
}
