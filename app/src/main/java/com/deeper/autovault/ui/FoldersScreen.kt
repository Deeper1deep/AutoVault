package com.deeper.autovault.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import com.deeper.autovault.data.BackupMode
import com.deeper.autovault.data.BackupSelection

/** Below this many folders a search field is only clutter. */
private const val SEARCH_THRESHOLD = 8

@Composable
fun FoldersScreen(viewModel: MainViewModel, onBack: () -> Unit) {
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val selection = settings.selection
    LaunchedEffect(Unit) { viewModel.loadFolders() }

    Scaffold(topBar = { BackBar(stringResource(R.string.folders), onBack) }) { padding ->
        val all = folders
        if (all == null) {
            CircularProgressIndicator(Modifier.padding(padding).padding(32.dp))
            return@Scaffold
        }
        val paths = all.map { it.path }
        val shown = all.filter { it.name.contains(query, true) || it.path.contains(query, true) }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Preset(R.string.folders_everything, selection.mode == BackupMode.EVERYTHING) {
                            viewModel.setSelection(BackupSelection(BackupMode.EVERYTHING))
                        }
                        Preset(R.string.folders_camera, selection.mode == BackupMode.CAMERA) {
                            viewModel.setSelection(BackupSelection(BackupMode.CAMERA))
                        }
                        Preset(R.string.folders_custom, selection.mode == BackupMode.CUSTOM) {
                            viewModel.setSelection(selection.toCustom(paths))
                        }
                    }
                    Text(
                        stringResource(R.string.folders_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (all.size > SEARCH_THRESHOLD) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text(stringResource(R.string.folders_search)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            if (selection.mode == BackupMode.CUSTOM) {
                item {
                    SwitchRow(stringResource(R.string.folders_include_new), null, selection.includeNew) {
                        viewModel.setSelection(selection.withIncludeNew(it, paths))
                    }
                }
            }
            if (all.isEmpty()) {
                item { Text(stringResource(R.string.folders_none), Modifier.padding(20.dp)) }
            }
            items(shown, key = { it.path }) { folder ->
                SwitchRow(
                    folder.name,
                    stringResource(R.string.folders_items, folder.path.trim('/').ifEmpty { "/" }, folder.count),
                    selection.includes(folder.path),
                ) { viewModel.setSelection(selection.withFolder(folder.path, it, paths)) }
            }
        }
    }
}

@Composable
private fun Preset(label: Int, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(stringResource(label)) })
}

@Composable
private fun SwitchRow(title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
