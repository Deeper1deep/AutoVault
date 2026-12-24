package com.deeper.autovault.ui

import android.app.Application
import android.net.Uri
import android.os.PowerManager
import android.os.StatFs
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.deeper.autovault.capture.AccessLevel
import com.deeper.autovault.capture.CaptureEngine
import com.deeper.autovault.capture.FolderScanner
import com.deeper.autovault.capture.GalleryFolder
import com.deeper.autovault.capture.MediaAccess
import com.deeper.autovault.capture.Scheduler
import com.deeper.autovault.capture.WatchController
import com.deeper.autovault.data.BackupSelection
import com.deeper.autovault.data.Settings
import com.deeper.autovault.data.SettingsState
import com.deeper.autovault.data.VaultItem
import com.deeper.autovault.data.VaultKeyGuard
import com.deeper.autovault.data.VaultRepository
import com.deeper.autovault.media.Previews
import com.deeper.autovault.security.PinStore
import com.deeper.autovault.transfer.TransferManager
import com.deeper.autovault.update.Updater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Permissions(
    val media: AccessLevel,
    val notifications: Boolean,
    val batteryExempt: Boolean,
    val freeBytes: Long,
)

sealed interface UiMessage {
    data class Restored(val folder: String) : UiMessage
    data object RestoreFailed : UiMessage
    data object Deleted : UiMessage
    data object PinChanged : UiMessage
}

enum class Screen { HOME, GALLERY, SETTINGS, FOLDERS, CHANGE_PIN }

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = Settings(application)
    private val repository = VaultRepository(application)
    val previews = Previews(application, repository)
    val pins = PinStore(application)

    val keyState = VaultKeyGuard.state

    val items = repository.observeItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val settingsState = settings.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsState())
    /** Null until read, so neither setup nor the vault flashes up first. */
    val pinSet = pins.isSet.stateIn(viewModelScope, SharingStarted.Eagerly, null as Boolean?)
    val isRunning = CaptureEngine.isRunning

    // Navigation lives here so it survives the lock screen.
    var screen = MutableStateFlow(Screen.HOME)
    val selectedId = MutableStateFlow<Long?>(null)
    /** Whether the gallery shows a grid rather than a list. */
    val galleryGrid = MutableStateFlow(true)

    /** Documents picked for a transfer, waiting for the password. */
    val pendingExport = MutableStateFlow<Uri?>(null)
    val pendingImport = MutableStateFlow<Uri?>(null)

    private val permissionState = MutableStateFlow(readPermissions())
    val permissions = permissionState.asStateFlow()

    private val folderState = MutableStateFlow<List<GalleryFolder>?>(null)
    val folders = folderState.asStateFlow()

    private val restoringState = MutableStateFlow(emptySet<Long>())
    val restoring = restoringState.asStateFlow()

    private val messageState = MutableStateFlow<UiMessage?>(null)
    val message = messageState.asStateFlow()

    private var observed: Job? = null

    fun refreshPermissions() {
        permissionState.value = readPermissions()
        syncWatcher()
        viewModelScope.launch { VaultKeyGuard.check(getApplication()) }
        runAutomaticPass()
    }

    fun refreshStorage() {
        permissionState.value = readPermissions()
    }

    fun loadFolders() {
        viewModelScope.launch { folderState.value = FolderScanner.scan(getApplication()) }
    }

    fun setSelection(selection: BackupSelection) {
        viewModelScope.launch {
            settings.setSelection(selection)
            CaptureEngine.runPass(getApplication())
        }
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
                WatchController.sync(getApplication())
                CaptureEngine.runPass(getApplication())
            } else {
                Scheduler.disarm(getApplication())
                WatchController.sync(getApplication())
            }
        }
    }

    fun setKeepWatching(enabled: Boolean) {
        viewModelScope.launch {
            settings.setKeepWatching(enabled)
            WatchController.sync(getApplication())
        }
    }

    /** The notification permission is asked for (or waved off) before the service starts. */
    private fun syncWatcher() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            if (MediaAccess.canNotify(app) || settings.state.first().notificationCardDismissed) {
                WatchController.sync(app)
            }
        }
    }

    fun setAutoUpdate(enabled: Boolean) {
        viewModelScope.launch {
            settings.setAutoUpdate(enabled)
            if (enabled) Updater.checkIfDue(getApplication(), automatic = true)
        }
    }

    fun checkForUpdateIfDue() {
        viewModelScope.launch {
            Updater.checkIfDue(getApplication(), automatic = settings.isAutoUpdate())
        }
    }

    fun startExport(password: CharArray) {
        val target = pendingExport.value ?: return
        pendingExport.value = null
        TransferManager.export(getApplication(), target, password)
    }

    /** The picker already created the file, so giving up has to remove it. */
    fun abandonExport() {
        pendingExport.value?.let { TransferManager.delete(getApplication(), it) }
        pendingExport.value = null
    }

    fun startImport(password: CharArray, toGallery: Boolean) {
        val source = pendingImport.value ?: return
        pendingImport.value = null
        TransferManager.import(getApplication(), source, password, toGallery)
    }

    fun pinChanged() {
        screen.value = Screen.SETTINGS
        messageState.value = UiMessage.PinChanged
    }

    fun dismissNotificationCard() {
        viewModelScope.launch {
            settings.dismissNotificationCard()
            WatchController.sync(getApplication())
        }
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
            refreshStorage()
            messageState.value = UiMessage.Deleted
        }
    }

    fun messageShown() {
        messageState.value = null
    }

    private fun runAutomaticPass() {
        viewModelScope.launch {
            CaptureEngine.runPass(getApplication())
            refreshStorage()
        }
    }

    private fun readPermissions(): Permissions {
        val app = getApplication<Application>()
        return Permissions(
            media = MediaAccess.level(app),
            notifications = MediaAccess.canNotify(app),
            batteryExempt = app.getSystemService(PowerManager::class.java)
                .isIgnoringBatteryOptimizations(app.packageName),
            freeBytes = StatFs(app.filesDir.path).availableBytes,
        )
    }
}
