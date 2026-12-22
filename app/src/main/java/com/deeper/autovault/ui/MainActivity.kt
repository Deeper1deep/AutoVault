package com.deeper.autovault.ui

import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deeper.autovault.R
import com.deeper.autovault.capture.MediaStoreSource
import com.deeper.autovault.data.MediaKind

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = viewModel.onMediaChanged()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AutoVaultTheme { App(viewModel) } }
    }

    override fun onStart() {
        super.onStart()
        MediaKind.entries.forEach {
            contentResolver.registerContentObserver(MediaStoreSource.collection(it), true, observer)
        }
    }

    override fun onResume() {
        super.onResume()
        // Permissions may have changed in system settings.
        viewModel.refreshPermissions()
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(observer)
        super.onStop()
    }
}

@Composable
private fun App(viewModel: MainViewModel) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val context = LocalContext.current

    LaunchedEffect(message) {
        val text = when (val current = message) {
            is UiMessage.Restored -> context.getString(R.string.restored, current.folder)
            UiMessage.RestoreFailed -> context.getString(R.string.restore_failed)
            UiMessage.Deleted -> context.getString(R.string.delete_done)
            null -> return@LaunchedEffect
        }
        snackbar.showSnackbar(text)
        viewModel.messageShown()
    }

    val selected = items.firstOrNull { it.id == selectedId }
    val host: @Composable () -> Unit = { SnackbarHost(snackbar) }
    if (selected == null) {
        HomeScreen(viewModel, items, listState, host, onOpen = { selectedId = it.id })
    } else {
        BackHandler { selectedId = null }
        PreviewScreen(viewModel, selected, host, onBack = { selectedId = null })
    }
}
