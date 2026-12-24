package com.deeper.autovault.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal val Context.dataStore by preferencesDataStore(name = "autovault")

enum class PassError { NONE, SPACE, COPY }

data class SettingsState(
    val enabled: Boolean = true,
    val lastRunAt: Long = 0,
    val lastCopyAt: Long = 0,
    val lastError: PassError = PassError.NONE,
    val failedCount: Int = 0,
    val notificationCardDismissed: Boolean = false,
    val autoUpdate: Boolean = true,
    val keepWatching: Boolean = true,
    val selection: BackupSelection = BackupSelection(),
)

data class FailedItem(val kind: MediaKind, val mediaStoreId: Long) {
    val encoded get() = "${kind.name}:$mediaStoreId"
}

/** Where one MediaStore collection stands: nothing older than [baselineSeconds] is ever copied. */
data class CollectionState(val baselineSeconds: Long, val cursor: SyncCursor)

class Settings(context: Context) {
    private val store = context.applicationContext.dataStore

    val state: Flow<SettingsState> = store.data.map { prefs ->
        SettingsState(
            enabled = prefs[ENABLED] ?: true,
            lastRunAt = prefs[LAST_RUN] ?: 0,
            lastCopyAt = prefs[LAST_COPY] ?: 0,
            lastError = PassError.entries.firstOrNull { it.name == prefs[LAST_ERROR] } ?: PassError.NONE,
            failedCount = prefs[FAILED]?.size ?: 0,
            notificationCardDismissed = prefs[NOTIFY_DISMISSED] ?: false,
            autoUpdate = prefs[AUTO_UPDATE] ?: true,
            selection = selectionOf(prefs),
            keepWatching = prefs[KEEP_WATCHING] ?: true,
        )
    }

    suspend fun isEnabled(): Boolean = state.first().enabled

    suspend fun setEnabled(enabled: Boolean) {
        store.edit { it[ENABLED] = enabled }
    }

    suspend fun dismissNotificationCard() {
        store.edit { it[NOTIFY_DISMISSED] = true }
    }

    /** Durable note that this install has had a vault key. */
    suspend fun recordKeyCreated() {
        if (store.data.first()[KEY_CREATED] != true) store.edit { it[KEY_CREATED] = true }
    }

    suspend fun isKeepWatching(): Boolean = state.first().keepWatching

    suspend fun setKeepWatching(enabled: Boolean) {
        store.edit { it[KEEP_WATCHING] = enabled }
    }

    suspend fun isAutoUpdate(): Boolean = state.first().autoUpdate

    suspend fun setAutoUpdate(enabled: Boolean) {
        store.edit { it[AUTO_UPDATE] = enabled }
    }

    suspend fun recordPass(at: Long, error: PassError) {
        store.edit {
            it[LAST_RUN] = at
            it[LAST_ERROR] = error.name
        }
    }

    suspend fun recordCopy(at: Long) {
        store.edit { it[LAST_COPY] = at }
    }

    suspend fun failedItems(): List<FailedItem> = store.data.first()[FAILED].orEmpty().mapNotNull { text ->
        val kind = MediaKind.entries.firstOrNull { it.name == text.substringBefore(':') }
        val id = text.substringAfter(':').toLongOrNull()
        if (kind != null && id != null) FailedItem(kind, id) else null
    }

    suspend fun setFailed(item: FailedItem, failed: Boolean) {
        store.edit {
            val current = it[FAILED].orEmpty()
            if (failed != (item.encoded in current)) {
                it[FAILED] = if (failed) current + item.encoded else current - item.encoded
            }
        }
    }

    suspend fun selection(): BackupSelection = selectionOf(store.data.first())

    /** Also asks the next pass to look again from the start, for folders just switched on. */
    suspend fun setSelection(selection: BackupSelection) {
        store.edit {
            it[MODE] = selection.mode.name
            it[INCLUDE_NEW] = selection.includeNew
            it[EXCEPTIONS] = selection.exceptions
            it[RESCAN] = true
        }
    }

    suspend fun applyRescanRequest() {
        store.edit {
            if (it[RESCAN] == true) {
                MediaKind.entries.forEach { kind -> rewind(it, kind) }
                it[RESCAN] = false
            }
        }
    }

    private fun rewind(prefs: MutablePreferences, kind: MediaKind) {
        val start = prefs[baseline(kind)] ?: return
        prefs[cursorId(kind)] = 0
        prefs[cursorDate(kind)] = start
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

    private fun selectionOf(prefs: Preferences) = BackupSelection(
        mode = BackupMode.entries.firstOrNull { it.name == prefs[MODE] } ?: BackupMode.EVERYTHING,
        includeNew = prefs[INCLUDE_NEW] ?: true,
        exceptions = prefs[EXCEPTIONS].orEmpty(),
    )

    private fun baseline(kind: MediaKind) = longPreferencesKey("baseline_${kind.name}")
    private fun cursorId(kind: MediaKind) = longPreferencesKey("cursor_id_${kind.name}")
    private fun cursorDate(kind: MediaKind) = longPreferencesKey("cursor_date_${kind.name}")

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val LAST_RUN = longPreferencesKey("last_run")
        val LAST_COPY = longPreferencesKey("last_copy")
        val LAST_ERROR = stringPreferencesKey("last_error")
        val FAILED = stringSetPreferencesKey("failed_items")
        val NOTIFY_DISMISSED = booleanPreferencesKey("notify_dismissed")
        val AUTO_UPDATE = booleanPreferencesKey("auto_update")
        val MODE = stringPreferencesKey("backup_mode")
        val INCLUDE_NEW = booleanPreferencesKey("backup_include_new")
        val EXCEPTIONS = stringSetPreferencesKey("backup_exceptions")
        val RESCAN = booleanPreferencesKey("rescan")
        val KEEP_WATCHING = booleanPreferencesKey("keep_watching")
        val KEY_CREATED = booleanPreferencesKey("vault_key_created")
    }
}
