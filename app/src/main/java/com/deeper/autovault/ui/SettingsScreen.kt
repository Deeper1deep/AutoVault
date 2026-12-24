package com.deeper.autovault.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings as SystemSettings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deeper.autovault.R
import com.deeper.autovault.data.SettingsState
import com.deeper.autovault.update.UpdateProblem
import com.deeper.autovault.update.UpdateState
import com.deeper.autovault.update.Updater

fun openBatterySettings(context: Context) {
    openSystemScreen(context, Intent(SystemSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
}

/** Some phones leave a system screen out; say so instead of crashing. */
internal fun openSystemScreen(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.system_screen_unavailable, Toast.LENGTH_LONG).show()
    }
}

internal class SettingsActions(
    val back: () -> Unit = {},
    val keepWatching: (Boolean) -> Unit = {},
    val folders: () -> Unit = {},
    val battery: () -> Unit = {},
    val changePin: () -> Unit = {},
    val export: () -> Unit = {},
    val import: () -> Unit = {},
    val autoUpdate: (Boolean) -> Unit = {},
    val checkNow: () -> Unit = {},
)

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
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val update by Updater.state.collectAsStateWithLifecycle()
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }

    SettingsContent(
        settings = settings,
        batteryExempt = permissions.batteryExempt,
        update = update,
        version = version,
        actions = SettingsActions(
            back = onBack,
            keepWatching = viewModel::setKeepWatching,
            folders = { viewModel.screen.value = Screen.FOLDERS },
            battery = { openBatterySettings(context) },
            changePin = { viewModel.screen.value = Screen.CHANGE_PIN },
            export = onExport,
            import = onImport,
            autoUpdate = viewModel::setAutoUpdate,
            checkNow = { Updater.checkNow(context) },
        ),
        snackbarHost = snackbarHost,
    )
}

@Composable
internal fun SettingsContent(
    settings: SettingsState,
    batteryExempt: Boolean,
    update: UpdateState,
    version: String,
    actions: SettingsActions,
    snackbarHost: @Composable () -> Unit = {},
) {
    var warnStopWatching by rememberSaveable { mutableStateOf(false) }
    if (warnStopWatching) {
        AlertDialog(
            onDismissRequest = { warnStopWatching = false },
            title = { Text(stringResource(R.string.keep_watching_off_title)) },
            text = { Text(stringResource(R.string.keep_watching_off)) },
            confirmButton = {
                TextButton(onClick = {
                    warnStopWatching = false
                    actions.keepWatching(false)
                }) { Text(stringResource(R.string.turn_off)) }
            },
            dismissButton = {
                TextButton(onClick = { warnStopWatching = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    Scaffold(
        topBar = { AutoVaultTopBar(stringResource(R.string.settings), actions.back) },
        snackbarHost = snackbarHost,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenCompact, vertical = Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Group(R.string.section_background) {
                SettingsRow(
                    R.drawable.ic_sync,
                    stringResource(R.string.keep_watching),
                    Modifier.toggleable(settings.keepWatching, role = Role.Switch) { on ->
                        if (on) actions.keepWatching(true) else warnStopWatching = true
                    },
                    hint = stringResource(
                        if (settings.keepWatching) R.string.keep_watching_hint else R.string.keep_watching_off,
                    ),
                    tone = if (settings.keepWatching) Tone.INFO else Tone.WARNING,
                    trailing = { SwitchTrailing(settings.keepWatching) },
                )
                Divider()
                SettingsRow(R.drawable.ic_folder, stringResource(R.string.folders), onClick = actions.folders)
            }
            Group(R.string.battery_setting) {
                SettingsRow(
                    R.drawable.ic_battery,
                    stringResource(if (batteryExempt) R.string.battery_exempt else R.string.battery_not_exempt),
                    hint = stringResource(
                        if (batteryExempt) R.string.battery_exempt_note else R.string.battery_setting_hint,
                    ),
                    tone = if (batteryExempt) Tone.SUCCESS else Tone.WARNING,
                    onClick = actions.battery,
                )
            }
            Group(R.string.section_security) {
                SettingsRow(R.drawable.ic_lock, stringResource(R.string.change_pin), onClick = actions.changePin)
            }
            Group(R.string.section_backup) {
                SettingsRow(
                    R.drawable.ic_export,
                    stringResource(R.string.export_vault),
                    hint = stringResource(R.string.export_hint),
                    onClick = actions.export,
                )
                Divider()
                SettingsRow(
                    R.drawable.ic_import,
                    stringResource(R.string.import_vault),
                    hint = stringResource(R.string.import_hint),
                    onClick = actions.import,
                )
            }
            Group(R.string.section_updates) {
                SettingsRow(
                    R.drawable.ic_shield,
                    stringResource(R.string.auto_update),
                    Modifier.toggleable(settings.autoUpdate, role = Role.Switch, onValueChange = actions.autoUpdate),
                    hint = stringResource(R.string.auto_update_hint),
                    trailing = { SwitchTrailing(settings.autoUpdate) },
                )
                Divider()
                val available = update.available
                SettingsRow(
                    R.drawable.ic_info,
                    stringResource(R.string.check_now),
                    hint = stringResource(R.string.version, version) + "\n" + when {
                        update.checking -> stringResource(R.string.checking)
                        update.problem == UpdateProblem.CHECK_FAILED -> stringResource(R.string.check_failed)
                        available != null -> stringResource(R.string.update_available, available.version)
                        update.problem == UpdateProblem.UP_TO_DATE -> stringResource(R.string.up_to_date)
                        else -> ""
                    },
                    onClick = actions.checkNow,
                )
            }
        }
    }
}

@Composable
private fun Group(title: Int, content: @Composable () -> Unit) {
    Column(
        Modifier.contentWidth().padding(top = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        SectionHeader(stringResource(title))
        AutoVaultCard(padding = 0.dp, spacing = 0.dp) { content() }
    }
}

@Composable
private fun Divider() {
    HorizontalDivider(Modifier.padding(horizontal = Spacing.md), color = AutoVaultTheme.colors.border)
}
