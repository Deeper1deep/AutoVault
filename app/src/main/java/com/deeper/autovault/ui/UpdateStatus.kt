package com.deeper.autovault.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.deeper.autovault.R
import com.deeper.autovault.update.InstallFailure
import com.deeper.autovault.update.UpdateAction
import com.deeper.autovault.update.UpdatePhase
import com.deeper.autovault.update.UpdateState

@Composable
internal fun updateStatus(update: UpdateState): Pair<String, Tone>? = when (update.phase) {
    UpdatePhase.IDLE -> null
    UpdatePhase.CHECKING -> stringResource(R.string.checking) to Tone.INFO
    UpdatePhase.UP_TO_DATE -> stringResource(R.string.up_to_date) to Tone.SUCCESS
    UpdatePhase.AVAILABLE ->
        stringResource(R.string.update_available, update.available?.version.orEmpty()) to Tone.INFO
    UpdatePhase.DOWNLOADING ->
        stringResource(R.string.update_downloading, ((update.progress ?: 0f) * 100).toInt()) to Tone.INFO
    UpdatePhase.DOWNLOADED -> stringResource(R.string.update_ready) to Tone.SUCCESS
    UpdatePhase.INSTALL_BLOCKED -> stringResource(R.string.install_blocked) to Tone.WARNING
    UpdatePhase.INSTALLING -> stringResource(

        if (update.usedViewer) R.string.install_viewer else R.string.install_started,
    ) to Tone.INFO
    UpdatePhase.INSTALL_CANCELLED -> stringResource(R.string.install_cancelled) to Tone.WARNING
    UpdatePhase.INSTALL_FAILED -> failureText(update) to Tone.ERROR
    UpdatePhase.CHECK_FAILED -> stringResource(R.string.check_failed) to Tone.ERROR
    UpdatePhase.DOWNLOAD_FAILED -> stringResource(R.string.download_failed) to Tone.ERROR
}

@Composable
private fun failureText(update: UpdateState): String {
    val reason = stringResource(
        when (update.failure) {
            InstallFailure.FILE_MISSING -> R.string.failed_file_missing
            InstallFailure.UNREADABLE -> R.string.failed_unreadable
            InstallFailure.SIGNATURE -> R.string.failed_signature
            InstallFailure.NOT_NEWER -> R.string.failed_not_newer
            InstallFailure.NO_INSTALLER -> R.string.failed_no_installer
            InstallFailure.BLOCKED -> R.string.failed_blocked
            InstallFailure.CONFLICT -> R.string.failed_conflict
            InstallFailure.INCOMPATIBLE -> R.string.failed_incompatible
            InstallFailure.INVALID -> R.string.failed_invalid
            InstallFailure.STORAGE -> R.string.failed_storage
            InstallFailure.TIMEOUT -> R.string.failed_timeout
            InstallFailure.OTHER, null -> R.string.failed_other
        },
    )
    val code = update.errorCode ?: return reason
    return stringResource(R.string.failed_with_code, reason, code)
}

@Composable
internal fun updateActionLabel(update: UpdateState): String = stringResource(

    when (update.action) {
        UpdateAction.CHECK -> R.string.check_now
        UpdateAction.DOWNLOAD -> R.string.download
        UpdateAction.INSTALL -> when (update.phase) {
            UpdatePhase.INSTALL_BLOCKED, UpdatePhase.INSTALLING,
            UpdatePhase.INSTALL_CANCELLED, UpdatePhase.INSTALL_FAILED,
            -> R.string.install_again
            else -> R.string.install
        }
        UpdateAction.NONE ->
            if (update.phase == UpdatePhase.DOWNLOADING) R.string.download else R.string.checking
    },
)

/** The rows of the updates card in Settings. */
@Composable
internal fun UpdatesRows(autoUpdate: Boolean, update: UpdateState, version: String, actions: SettingsActions) {
    val context = LocalContext.current
    SettingsRow(
        R.drawable.ic_shield,
        stringResource(R.string.auto_update),
        Modifier.toggleable(autoUpdate, role = Role.Switch, onValueChange = actions.autoUpdate),
        hint = stringResource(R.string.auto_update_hint),
        trailing = { SwitchTrailing(autoUpdate) },
    )
    HorizontalDivider(Modifier.padding(horizontal = Spacing.md), color = AutoVaultTheme.colors.border)

    val latest = update.latest?.let { "\n" + stringResource(R.string.update_latest, it.removePrefix("v")) }.orEmpty()
    val checked = if (update.lastChecked > 0) {
        stringResource(R.string.update_last_checked, formatDate(context, update.lastChecked))
    } else {
        stringResource(R.string.update_never_checked)

    }
    val perform: (() -> Unit)? = when (update.action) {
        UpdateAction.CHECK -> actions.checkNow
        UpdateAction.DOWNLOAD -> actions.download
        UpdateAction.INSTALL -> actions.install
        UpdateAction.NONE -> null
    }
    SettingsRow(
        R.drawable.ic_info,
        updateActionLabel(update),
        hint = stringResource(R.string.version, version) + latest + "\n" + checked,
        onClick = perform,
    )
    val line = Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.xs)
    updateStatus(update)?.let { (text, tone) -> StatusLine(text, tone, line) }
    update.progress?.let { progress -> LinearProgressIndicator(progress = { progress }, modifier = line) }
    val offersOther = update.action == UpdateAction.DOWNLOAD || update.action == UpdateAction.INSTALL
    if (offersOther && update.phase != UpdatePhase.INSTALLING) {
        TextButton(onClick = actions.checkNow, modifier = Modifier.padding(horizontal = Spacing.xs)) {
            Text(stringResource(R.string.check_now))
        }
    }
}
