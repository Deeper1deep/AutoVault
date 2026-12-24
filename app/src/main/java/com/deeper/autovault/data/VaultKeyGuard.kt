package com.deeper.autovault.data

import android.content.Context
import com.deeper.autovault.crypto.KeyGate
import com.deeper.autovault.crypto.KeyState
import com.deeper.autovault.crypto.VaultKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object VaultKeyGuard {
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(KeyState.READY)

    /** The result of the latest check, for the UI. */
    val state = mutable.asStateFlow()

    /** Call before anything that encrypts. Creates the key only if nothing depends on one. */
    suspend fun check(context: Context): KeyState = withContext(Dispatchers.IO) {
        mutex.withLock {
            val app = context.applicationContext
            val settings = Settings(app)
            KeyGate(
                keyExists = VaultKey::exists,
                hasVaultData = {
                    VaultDatabase.get(app).dao().count() > 0 ||
                        VaultRepository(app).directory.listFiles().orEmpty().any { !it.name.endsWith(".tmp") }
                },
                createKey = VaultKey::create,
                recordCreated = settings::recordKeyCreated,
            ).check().also { mutable.value = it }
        }
    }
}
