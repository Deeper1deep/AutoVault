package com.deeper.autovault.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.deeper.autovault.capture.AccessLevel
import com.deeper.autovault.capture.CaptureEngine
import com.deeper.autovault.capture.MediaAccess
import com.deeper.autovault.capture.Scheduler
import com.deeper.autovault.data.Settings
import com.deeper.autovault.data.SettingsState
import com.deeper.autovault.data.VaultItem
import com.deeper.autovault.data.VaultRepository
import com.deeper.autovault.media.Previews
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Permissions(val media: AccessLevel, val notifications: Boolean)

sealed interface UiMessage {
    data class Restored(val folder: String) : UiMessage
    data object RestoreFailed : UiMessage
    data object Deleted : UiMessage
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = Settings(application)
    private val repository = VaultRepository(application)
    val previews = Previews(application, repository)

    val items = repository.observeItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settingsState = settings.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsState())
    val isRunning = CaptureEngine.isRunning

    private val permissionState = MutableStateFlow(readPermissions())
    val permissions = permissionState.asStateFlow()

    private val restoringState = MutableStateFlow(emptySet<Long>())
    val restoring = restoringState.asStateFlow()

    private val messageState = MutableStateFlow<UiMessage?>(null)
    val message = messageState.asStateFlow()

    private var observed: Job? = null

    fun refreshPermissions() {
        permissionState.value = readPermissions()
        runAutomaticPass()
    }

    /** Called for MediaStore changes while the UI is visible; bursts are merged. */
    fun onMediaChanged() {
        if (observed?.isActive == true) return
        observed = viewModelScope.launch {
            delay(1_000)
            CaptureEngine.runPass(getApplication())
        }
    }

    fun runNow() {
        viewModelScope.launch { CaptureEngine.runPass(getApplication(), manual = true) }
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settings.setEnabled(enabled)
            if (enabled) {
                Scheduler.arm(getApplication())
                CaptureEngine.runPass(getApplication())
            } else {
                Scheduler.disarm(getApplication())
            }
        }
    }

    fun dismissNotificationCard() {
        viewModelScope.launch { settings.dismissNotificationCard() }
    }

    fun restore(item: VaultItem) {
        if (item.id in restoringState.value) return
        restoringState.update { it + item.id }
        viewModelScope.launch {
            messageState.value = try {
                UiMessage.Restored(repository.restore(item))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UiMessage.RestoreFailed
            } finally {
                restoringState.update { it - item.id }
            }
        }
    }

    fun delete(item: VaultItem) {
        viewModelScope.launch {
            repository.delete(item)
            previews.remove(item)
            messageState.value = UiMessage.Deleted
        }
    }

    fun messageShown() {
        messageState.value = null
    }

    private fun runAutomaticPass() {
        viewModelScope.launch { CaptureEngine.runPass(getApplication()) }
    }

    private fun readPermissions() = Permissions(
        media = MediaAccess.level(getApplication()),
        notifications = MediaAccess.canNotify(getApplication()),
    )
}
