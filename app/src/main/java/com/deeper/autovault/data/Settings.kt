package com.deeper.autovault.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "autovault")

enum class PassError { NONE, SPACE, COPY }

data class SettingsState(
    val enabled: Boolean = true,
    val lastRunAt: Long = 0,
    val lastError: PassError = PassError.NONE,
    val notificationCardDismissed: Boolean = false,
)

/** Where one MediaStore collection stands: nothing older than [baselineSeconds] is ever copied. */
data class CollectionState(val baselineSeconds: Long, val cursor: SyncCursor)

class Settings(context: Context) {
    private val store = context.applicationContext.dataStore

    val state: Flow<SettingsState> = store.data.map { prefs ->
        SettingsState(
            enabled = prefs[ENABLED] ?: true,
            lastRunAt = prefs[LAST_RUN] ?: 0,
            lastError = PassError.entries.firstOrNull { it.name == prefs[LAST_ERROR] } ?: PassError.NONE,
            notificationCardDismissed = prefs[NOTIFY_DISMISSED] ?: false,
        )
    }

    suspend fun isEnabled(): Boolean = state.first().enabled

    suspend fun setEnabled(enabled: Boolean) {
        store.edit { it[ENABLED] = enabled }
    }

    suspend fun dismissNotificationCard() {
        store.edit { it[NOTIFY_DISMISSED] = true }
    }

    suspend fun recordPass(at: Long, error: PassError) {
        store.edit {
            it[LAST_RUN] = at
            it[LAST_ERROR] = error.name
        }
    }

    /** Returns the stored state, creating a baseline of "now" the first time. */
    suspend fun collectionState(kind: MediaKind, nowSeconds: Long): CollectionState {
        val prefs = store.edit {
            if (it[baseline(kind)] == null) {
                it[baseline(kind)] = nowSeconds
                it[cursorId(kind)] = 0
                it[cursorDate(kind)] = nowSeconds
            }
        }
        return CollectionState(
            baselineSeconds = prefs[baseline(kind)] ?: nowSeconds,
            cursor = SyncCursor(prefs[cursorId(kind)] ?: 0, prefs[cursorDate(kind)] ?: nowSeconds),
        )
    }

    suspend fun saveCursor(kind: MediaKind, cursor: SyncCursor) {
        store.edit {
            it[cursorId(kind)] = cursor.lastId
            it[cursorDate(kind)] = cursor.lastDateAdded
        }
    }

    private fun baseline(kind: MediaKind) = longPreferencesKey("baseline_${kind.name}")
    private fun cursorId(kind: MediaKind) = longPreferencesKey("cursor_id_${kind.name}")
    private fun cursorDate(kind: MediaKind) = longPreferencesKey("cursor_date_${kind.name}")

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val LAST_RUN = longPreferencesKey("last_run")
        val LAST_ERROR = stringPreferencesKey("last_error")
        val NOTIFY_DISMISSED = booleanPreferencesKey("notify_dismissed")
    }
}
