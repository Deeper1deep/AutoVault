package com.deeper.autovault.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deeper.autovault.R
import com.deeper.autovault.capture.AccessLevel
import com.deeper.autovault.capture.GalleryFolder
import com.deeper.autovault.capture.MediaAccess
import com.deeper.autovault.data.BackupMode
import com.deeper.autovault.data.BackupSelection

/** Below this many folders a search field is only clutter. */
private const val SEARCH_THRESHOLD = 8

@Composable
fun FoldersScreen(viewModel: MainViewModel, onBack: () -> Unit) {
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.refreshPermissions()
    }
    // Looks again once access changes.
    LaunchedEffect(permissions.media) { viewModel.loadFolders() }

    FoldersContent(
        folders = folders,
        selection = settings.selection,
        hasAccess = permissions.media == AccessLevel.FULL || permissions.media == AccessLevel.ONE_TYPE,
        onSelection = viewModel::setSelection,
        onAllow = { launcher.launch(MediaAccess.requestPermissions()) },
        onBack = onBack,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FoldersContent(
    folders: List<GalleryFolder>?,
    selection: BackupSelection,
    hasAccess: Boolean,
    onSelection: (BackupSelection) -> Unit,
    onAllow: () -> Unit,
    onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }

    Scaffold(topBar = { AutoVaultTopBar(stringResource(R.string.folders), onBack) }) { padding ->
        if (folders == null) {
            LoadingState(Modifier.padding(padding))
            return@Scaffold
        }
        val paths = folders.map { it.path }
        val shown = folders.filter { it.name.contains(query, true) || it.path.contains(query, true) }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = Spacing.screenCompact, vertical = Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!hasAccess) {
                item(key = "access") {
                    Notice(
                        Tone.WARNING,
                        stringResource(R.string.perm_media_title),
                        Modifier.contentWidth(),
                        body = stringResource(R.string.watching_no_access_detail),
                    ) {
                        PrimaryButton(stringResource(R.string.perm_media_button), onAllow, Modifier.fillMaxWidth())
                    }
                }
            }
            item(key = "presets") {
                Column(Modifier.contentWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        Preset(R.string.folders_everything, selection.mode == BackupMode.EVERYTHING) {
                            onSelection(BackupSelection(BackupMode.EVERYTHING))
                        }
                        Preset(R.string.folders_camera, selection.mode == BackupMode.CAMERA) {
                            onSelection(BackupSelection(BackupMode.CAMERA))
                        }
                        Preset(R.string.folders_custom, selection.mode == BackupMode.CUSTOM) {
                            onSelection(selection.toCustom(paths))
                        }
                    }
                    Text(
                        stringResource(R.string.folders_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (folders.size > SEARCH_THRESHOLD) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text(stringResource(R.string.folders_search)) },
                            singleLine = true,
                            shape = Radius.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            if (selection.mode == BackupMode.CUSTOM) {
                item(key = "include-new") {
                    SwitchCard(
                        R.drawable.ic_sync,
                        stringResource(R.string.folders_include_new),
                        null,
                        selection.includeNew,
                    ) { onSelection(selection.withIncludeNew(it, paths)) }
                }
            }
            if (folders.isEmpty()) {
                item(key = "none") {
                    EmptyState(
                        R.drawable.ic_folder,
                        stringResource(R.string.folders_none_title),
                        stringResource(R.string.folders_none),
                    )
                }
            }
            items(shown, key = { it.path }) { folder ->
                SwitchCard(
                    R.drawable.ic_folder,
                    folder.name,
                    stringResource(R.string.folders_items, folder.path.trim('/').ifEmpty { "/" }, folder.count),
                    selection.includes(folder.path),
                ) { onSelection(selection.withFolder(folder.path, it, paths)) }
            }
        }
    }
}

@Composable
private fun Preset(label: Int, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(stringResource(label)) })
}

/** A selected folder is tinted as well as switched on. */
@Composable
private fun SwitchCard(icon: Int, title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    AutoVaultCard(
        Modifier.contentWidth(),
        color = if (checked) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        padding = 0.dp,
    ) {
        SettingsRow(
            icon,
            title,
            Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange),
            hint = detail,
            tone = if (checked) Tone.INFO else Tone.NEUTRAL,
            trailing = { SwitchTrailing(checked) },
        )
    }
}
