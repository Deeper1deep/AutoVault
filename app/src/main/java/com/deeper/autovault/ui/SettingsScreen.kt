package com.deeper.autovault.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings as SystemSettings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deeper.autovault.R
import com.deeper.autovault.update.UpdateProblem
import com.deeper.autovault.update.Updater

fun openBatterySettings(context: Context) {
    context.startActivity(Intent(SystemSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.back))
            }
        },
    )
}

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    snackbarHost: @Composable () -> Unit,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    val context = LocalContext.current
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val update by Updater.state.collectAsStateWithLifecycle()
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }

    var warnStopWatching by rememberSaveable { mutableStateOf(false) }
    if (warnStopWatching) {
        AlertDialog(
            onDismissRequest = { warnStopWatching = false },
            title = { Text(stringResource(R.string.keep_watching_off_title)) },
            text = { Text(stringResource(R.string.keep_watching_off)) },
            confirmButton = {
                TextButton(onClick = {
                    warnStopWatching = false
                    viewModel.setKeepWatching(false)
                }) { Text(stringResource(R.string.turn_off)) }
            },
            dismissButton = {
                TextButton(onClick = { warnStopWatching = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    Scaffold(
        topBar = { BackBar(stringResource(R.string.settings), onBack) },
        snackbarHost = snackbarHost,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            Section(R.string.section_backup)
            Entry(stringResource(R.string.folders)) { viewModel.screen.value = Screen.FOLDERS }
            Entry(stringResource(R.string.export_vault), stringResource(R.string.export_hint), onExport)
            Entry(stringResource(R.string.import_vault), stringResource(R.string.import_hint), onImport)

            Section(R.string.section_security)
            Entry(stringResource(R.string.change_pin)) { viewModel.screen.value = Screen.CHANGE_PIN }

            Section(R.string.section_background)
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(settings.keepWatching, role = Role.Switch) { on ->
                        if (on) viewModel.setKeepWatching(true) else warnStopWatching = true
                    }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.keep_watching), style = MaterialTheme.typography.bodyLarge)
                    Hint(
                        stringResource(
                            if (settings.keepWatching) R.string.keep_watching_hint else R.string.keep_watching_off,
                        ),
                    )
                }
                Switch(checked = settings.keepWatching, onCheckedChange = null)
            }
            Entry(stringResource(R.string.battery_setting), stringResource(R.string.battery_setting_hint)) {
                openBatterySettings(context)
            }

            Section(R.string.section_updates)
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(settings.autoUpdate, role = Role.Switch, onValueChange = viewModel::setAutoUpdate)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.auto_update), style = MaterialTheme.typography.bodyLarge)
                    Hint(stringResource(R.string.auto_update_hint))
                }
                Switch(checked = settings.autoUpdate, onCheckedChange = null)
            }
            val status = when {
                update.checking -> stringResource(R.string.checking)
                update.problem == UpdateProblem.UP_TO_DATE -> stringResource(R.string.up_to_date)
                update.problem == UpdateProblem.CHECK_FAILED -> stringResource(R.string.check_failed)
                update.available != null ->
                    stringResource(R.string.update_available, update.available!!.version)
                else -> stringResource(R.string.version, version)
            }
            Entry(stringResource(R.string.check_now), status) { Updater.checkNow(context) }
        }
    }
}

@Composable
private fun Section(title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Entry(title: String, hint: String? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (hint != null) Hint(hint)
    }
}
