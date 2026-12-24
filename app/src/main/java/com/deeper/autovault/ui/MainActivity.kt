package com.deeper.autovault.ui

import com.deeper.autovault.data.VaultItem
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deeper.autovault.R
import com.deeper.autovault.capture.MediaStoreSource
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.security.AppLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : FragmentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = viewModel.onMediaChanged()
    }

    // Registered on the activity, not in a screen: the lock screen may replace the screen
    // while the system file picker is open, and the result must still arrive.
    private val createBackup = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> if (uri != null) viewModel.pendingExport.value = uri }

    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.pendingImport.value = uri
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots and no preview in the recent apps list.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent {
            AutoVaultTheme {
                Surface(Modifier.fillMaxSize()) {
                    Root(
                        viewModel,
                        onExport = {
                            val date = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                            createBackup.launch("AutoVault-$date.avbackup")
                        },
                        onImport = { openBackup.launch(arrayOf("*/*")) },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppLock.onForeground()
        MediaKind.entries.forEach {
            contentResolver.registerContentObserver(MediaStoreSource.collection(it), true, observer)
        }
        viewModel.checkForUpdateIfDue()
    }

    override fun onResume() {
        super.onResume()
        // Permissions may have changed in system settings.
        viewModel.refreshPermissions()
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(observer)
        if (!isChangingConfigurations) AppLock.onBackground()
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) AppLock.lock()
        super.onDestroy()
    }
}

@Composable
private fun Root(viewModel: MainViewModel, onExport: () -> Unit, onImport: () -> Unit) {
    val pinSet by viewModel.pinSet.collectAsState()
    val locked by AppLock.locked.collectAsState()
    when {
        pinSet == null -> Box(Modifier.fillMaxSize())
        pinSet == false -> SetupPinScreen(viewModel.pins, onDone = AppLock::unlock)
        locked -> LockScreen(viewModel.pins, onUnlock = AppLock::unlock)
        else -> Vault(viewModel, onExport, onImport)
    }
}

@Composable
private fun Vault(viewModel: MainViewModel, onExport: () -> Unit, onImport: () -> Unit) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val selectedId by viewModel.selectedId.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val context = LocalContext.current

    LaunchedEffect(message) {
        val text = when (val current = message) {
            is UiMessage.Restored -> context.getString(R.string.restored, current.folder)
            UiMessage.RestoreFailed -> context.getString(R.string.restore_failed)
            UiMessage.Deleted -> context.getString(R.string.delete_done)
            UiMessage.PinChanged -> context.getString(R.string.pin_changed)
            null -> return@LaunchedEffect
        }
        snackbar.showSnackbar(text)
        viewModel.messageShown()
    }

    val galleryState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val galleryGrid by viewModel.galleryGrid.collectAsStateWithLifecycle()
    val selected = items?.firstOrNull { it.id == selectedId }
    val host: @Composable () -> Unit = { SnackbarHost(snackbar) }
    val home = { viewModel.screen.value = Screen.HOME }
    val settings = { viewModel.screen.value = Screen.SETTINGS }

    // Screens fade and slide a little, forwards or backwards along the reading direction.
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    AnimatedContent(
        targetState = Route(screen, selected?.id),
        transitionSpec = {
            val direction = if (targetState.depth >= initialState.depth) forward else -forward
            (fadeIn(tween(240)) + slideInHorizontally(tween(240)) { direction * it / 12 }) togetherWith
                fadeOut(tween(120))
        },
        label = "screen",
    ) { route ->
        if (route.itemId != null) {
            // Remembered so that a deleted item stays on screen while it fades out.
            var shown by remember { mutableStateOf<VaultItem?>(null) }
            val item = items?.firstOrNull { it.id == route.itemId } ?: shown
            SideEffect { shown = item }
            val close = { viewModel.selectedId.value = null }
            BackHandler(onBack = close)
            if (item != null) PreviewScreen(viewModel, item, host, onBack = close)
        } else {
            when (route.screen) {
                Screen.HOME -> HomeScreen(
                    viewModel, items, listState, host,
                    onSettings = settings,
                    onGallery = { viewModel.screen.value = Screen.GALLERY },
                    onOpen = { viewModel.selectedId.value = it.id },
                )
                Screen.GALLERY -> {
                    BackHandler(onBack = home)
                    GalleryScreen(
                        items, galleryGrid, gridState, galleryState, host,
                        thumbnail = { item, modifier -> Thumbnail(item, viewModel.previews, modifier) },
                        onToggle = { viewModel.galleryGrid.value = !galleryGrid },
                        onBack = home,
                        onOpen = { viewModel.selectedId.value = it.id },
                    )
                }
                Screen.SETTINGS -> {
                    BackHandler(onBack = home)
                    SettingsScreen(viewModel, host, onBack = home, onExport = onExport, onImport = onImport)
                }
                Screen.FOLDERS -> {
                    BackHandler(onBack = settings)
                    FoldersScreen(viewModel, onBack = settings)
                }
                Screen.CHANGE_PIN -> {
                    BackHandler(onBack = settings)
                    ChangePinScreen(viewModel.pins, onBack = settings, onDone = viewModel::pinChanged)
                }
            }
        }
    }

    TransferDialogs(viewModel)
}

private data class Route(val screen: Screen, val itemId: Long?) {
    val depth = when {
        itemId != null -> 3
        screen == Screen.HOME -> 0
        screen == Screen.GALLERY || screen == Screen.SETTINGS -> 1
        else -> 2
    }
}
