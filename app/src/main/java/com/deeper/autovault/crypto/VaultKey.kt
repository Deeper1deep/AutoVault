package com.deeper.autovault.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** The non-exportable master key. No user authentication, so background copies can use it. */
object VaultKey {
    private const val ALIAS = "autovault_master"
    private const val PROVIDER = "AndroidKeyStore"

    private var cached: SecretKey? = null

    /** Never creates a key: a new one could not open anything already in the vault. */
    @Synchronized
    fun get(): SecretKey {
        cached?.let { return it }
        val key = store().getKey(ALIAS, null) as SecretKey? ?: throw VaultKeyMissingException()
        cached = key
        return key
    }

    @Synchronized
    fun exists(): Boolean = store().containsAlias(ALIAS)

    /** Only [KeyGate] decides when this is safe. */
    @Synchronized
    fun create() {
        if (!exists()) cached = generate()
    }

    private fun store() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun generate(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }
}
