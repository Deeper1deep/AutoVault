package com.deeper.autovault.crypto

import java.io.IOException

enum class KeyState {
    READY,

    /** The key is gone while there are copies it protected. They cannot be decrypted. */
    LOST,
}

class VaultKeyMissingException : IOException("The vault key is missing")

/** The only place that may decide to create the master key. */
class KeyGate(
    private val keyExists: () -> Boolean,
    private val hasVaultData: suspend () -> Boolean,
    private val createKey: () -> Unit,
    private val recordCreated: suspend () -> Unit,
) {
    suspend fun check(): KeyState {
        if (keyExists()) {
            recordCreated()
            return KeyState.READY
        }
        // Data alone blocks a new key, so installs from before the flag existed are covered too.
        if (hasVaultData()) return KeyState.LOST
        createKey()
        recordCreated()
        return KeyState.READY
    }
}
