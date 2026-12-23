package com.deeper.autovault.security

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.deeper.autovault.data.dataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

sealed interface PinCheck {
    data object Correct : PinCheck
    data class Wrong(val attemptsLeft: Int) : PinCheck
    data class CoolingDown(val millisLeft: Long) : PinCheck
}

/** Keeps only a salted PBKDF2 hash. Attempt counting survives app restarts. */
class PinStore(context: Context) {
    private val store = context.applicationContext.dataStore

    val isSet = store.data.map { it[HASH] != null }

    suspend fun set(pin: String) = withContext(Dispatchers.Default) {
        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash(pin, salt, PinHasher.ITERATIONS)
        store.edit {
            it[SALT] = encode(salt)
            it[HASH] = encode(hash)
            it[ITERATIONS] = PinHasher.ITERATIONS
            it.remove(FAILURES)
            it.remove(COOLDOWN_START)
        }
        Unit
    }

    suspend fun cooldownLeft(): Long =
        LockRules.cooldownLeft(store.data.first()[COOLDOWN_START], SystemClock.elapsedRealtime())

    suspend fun verify(pin: String): PinCheck = withContext(Dispatchers.Default) {
        val prefs = store.data.first()
        val now = SystemClock.elapsedRealtime()
        val left = LockRules.cooldownLeft(prefs[COOLDOWN_START], now)
        if (left > 0) {
            // After a reboot, restart the measurement on the new clock.
            if ((prefs[COOLDOWN_START] ?: 0) > now) store.edit { it[COOLDOWN_START] = now }
            return@withContext PinCheck.CoolingDown(left)
        }
        val salt = prefs[SALT] ?: return@withContext PinCheck.Wrong(0)
        val hash = prefs[HASH] ?: return@withContext PinCheck.Wrong(0)
        val iterations = prefs[ITERATIONS] ?: PinHasher.ITERATIONS
        if (PinHasher.matches(pin, decode(salt), iterations, decode(hash))) {
            store.edit {
                it.remove(FAILURES)
                it.remove(COOLDOWN_START)
            }
            PinCheck.Correct
        } else {
            val failures = (prefs[FAILURES] ?: 0) + 1
            if (failures >= LockRules.MAX_ATTEMPTS) {
                store.edit {
                    it.remove(FAILURES)
                    it[COOLDOWN_START] = SystemClock.elapsedRealtime()
                }
                PinCheck.CoolingDown(LockRules.COOLDOWN_MS)
            } else {
                store.edit { it[FAILURES] = failures }
                PinCheck.Wrong(LockRules.MAX_ATTEMPTS - failures)
            }
        }
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(text: String) = Base64.decode(text, Base64.NO_WRAP)

    private companion object {
        val SALT = stringPreferencesKey("pin_salt")
        val HASH = stringPreferencesKey("pin_hash")
        val ITERATIONS = intPreferencesKey("pin_iterations")
        val FAILURES = intPreferencesKey("pin_failures")
        val COOLDOWN_START = longPreferencesKey("pin_cooldown_start")
    }
}
