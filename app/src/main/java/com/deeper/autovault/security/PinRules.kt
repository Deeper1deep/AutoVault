package com.deeper.autovault.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object PinHasher {
    const val PIN_LENGTH = 6
    const val ITERATIONS = 310_000

    fun newSalt(): ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }

    fun hash(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun matches(pin: String, salt: ByteArray, iterations: Int, expected: ByteArray): Boolean =
        MessageDigest.isEqual(hash(pin, salt, iterations), expected)
}

object LockRules {
    const val BACKGROUND_GRACE_MS = 30_000L
    const val MAX_ATTEMPTS = 5
    const val COOLDOWN_MS = 30_000L

    fun shouldLock(backgroundedAt: Long?, now: Long): Boolean =
        backgroundedAt != null && now - backgroundedAt > BACKGROUND_GRACE_MS

    /**
     * Time left in a cooldown, measured on the since-boot clock so changing the date does
     * not skip it. A clock that went backwards means a reboot: the cooldown starts over.
     */
    fun cooldownLeft(startedAt: Long?, now: Long): Long = when {
        startedAt == null -> 0
        now < startedAt -> COOLDOWN_MS
        else -> (startedAt + COOLDOWN_MS - now).coerceAtLeast(0)
    }
}
