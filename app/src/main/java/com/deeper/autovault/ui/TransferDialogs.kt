package com.deeper.autovault.ui

import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deeper.autovault.R
import com.deeper.autovault.transfer.TransferFailure
import com.deeper.autovault.transfer.TransferKind
import com.deeper.autovault.transfer.TransferManager
import com.deeper.autovault.transfer.TransferState

private const val MIN_PASSWORD = 8

@Composable
fun TransferDialogs(viewModel: MainViewModel) {
    val exportTarget by viewModel.pendingExport.collectAsStateWithLifecycle()
    val importSource by viewModel.pendingImport.collectAsStateWithLifecycle()
    val state by TransferManager.state.collectAsStateWithLifecycle()

    when (val current = state) {
        is TransferState.Running -> Progress(current)
        is TransferState.Done -> Result(
            Tone.SUCCESS,
            stringResource(if (current.kind == TransferKind.EXPORT) R.string.export_success else R.string.import_success),
            buildString {
                if (current.kind == TransferKind.EXPORT) {
                    append(stringResource(R.string.export_done, current.items))
                } else {
                    append(stringResource(R.string.import_done, current.items, current.skipped))
                    if (current.galleryFailures > 0) {
                        append('\n').append(stringResource(R.string.gallery_failures, current.galleryFailures))
                    }
                }
            },
        )
        is TransferState.Failed -> Result(
            Tone.ERROR,
            stringResource(if (current.kind == TransferKind.EXPORT) R.string.export_stopped else R.string.import_stopped),
            buildString {
                val reason = when {
                    current.reason == TransferFailure.KEY_MISSING -> R.string.vault_lost_title
                    current.kind == TransferKind.EXPORT -> R.string.export_failed
                    current.reason == TransferFailure.WRONG_PASSWORD -> R.string.import_wrong_password
                    current.reason == TransferFailure.NOT_A_BACKUP -> R.string.import_not_backup
                    current.reason == TransferFailure.SPACE -> R.string.import_space
                    else -> R.string.import_failed
                }
                append(stringResource(reason))
                if (current.kind == TransferKind.IMPORT && current.items > 0) {
                    append('\n').append(stringResource(R.string.imported_before_stop, current.items))
                }
            },
        )
        TransferState.Idle -> when {
            exportTarget != null -> PasswordDialog(
                title = stringResource(R.string.export_title),
                detail = exportSummary(viewModel),
                export = true,
                onCancel = viewModel::abandonExport,
                onStart = { password, _ -> viewModel.startExport(password) },
            )
            importSource != null -> PasswordDialog(
                title = stringResource(R.string.import_vault),
                detail = importSource?.let { fileSummary(it) },
                export = false,
                onCancel = { viewModel.pendingImport.value = null },
                onStart = viewModel::startImport,
            )
        }
    }
}

/** How much the backup will hold, from the vault's own records. */
@Composable
private fun exportSummary(viewModel: MainViewModel): String? {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val context = LocalContext.current
    return items?.let {
        stringResource(
            R.string.export_contents,
            it.size,
            Formatter.formatShortFileSize(context, it.sumOf { item -> item.sizeBytes }),
        )
    }
}

/** The name and size of the chosen file, as far as its provider tells them. */
@Composable
private fun fileSummary(source: Uri): String? {
    val context = LocalContext.current
    val summary by produceState<String?>(null, source) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                context.contentResolver.query(source, columns, null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    val name = cursor.getString(0)
                    if (cursor.isNull(1)) name else "$name · ${Formatter.formatShortFileSize(context, cursor.getLong(1))}"
                }
            }.getOrNull()
        }
    }
    return summary
}

@Composable
internal fun PasswordDialog(
    title: String,
    detail: String?,
    export: Boolean,
    onCancel: () -> Unit,
    onStart: (CharArray, Boolean) -> Unit,
) {
    // Deliberately not saveable: the password must not end up in saved instance state.
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var toGallery by remember { mutableStateOf(false) }
    val valid = if (export) password.length >= MIN_PASSWORD && password == repeat else password.isNotEmpty()

    AlertDialog(
        onDismissRequest = {},
        icon = { IconBadge(if (export) R.drawable.ic_export else R.drawable.ic_import) },
        title = { Text(title, textAlign = TextAlign.Center) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (export) R.string.export_intro else R.string.import_intro))
                if (detail != null) {
                    Text(detail, style = MaterialTheme.typography.titleSmall)
                }
                Text(stringResource(if (export) R.string.export_password_body else R.string.import_password_body))
                PasswordField(password, stringResource(R.string.password), visible, { visible = !visible }) {
                    password = it
                }
                if (export) {
                    PasswordField(repeat, stringResource(R.string.password_again), visible, { visible = !visible }) {
                        repeat = it
                    }
                    if (repeat.isNotEmpty() && repeat != password) {
                        StatusLine(stringResource(R.string.passwords_differ), Tone.ERROR)
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = Spacing.touch)
                            .toggleable(toGallery, role = Role.Checkbox, onValueChange = { toGallery = it }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = toGallery, onCheckedChange = null)
                        Spacer(Modifier.width(Spacing.xs))
                        Text(stringResource(R.string.also_gallery))
                    }
                }
            }
        },
        confirmButton = {
            PrimaryButton(stringResource(R.string.start), { onStart(password.toCharArray(), toGallery) }, enabled = valid)
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PasswordField(
    value: String,
    label: String,
    visible: Boolean,
    onToggle: () -> Unit,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        shape = Radius.medium,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            BarIcon(
                if (visible) R.drawable.ic_eye_off else R.drawable.ic_eye,
                stringResource(if (visible) R.string.hide_password else R.string.show_password),
                onToggle,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Progress(state: TransferState.Running) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val export = state.kind == TransferKind.EXPORT
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(if (export) R.string.exporting else R.string.importing)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(progress = { state.fraction }, modifier = Modifier.fillMaxWidth())
                Text("${(state.fraction * 100).toInt()}%", style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(if (export) R.string.items_written else R.string.items_added, state.items))
                Text(stringResource(R.string.keep_open))
                Text(
                    stringResource(if (export) R.string.cancel_export_note else R.string.cancel_import_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = TransferManager::cancel) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun Result(tone: Tone, title: String, text: String) {
    AlertDialog(
        onDismissRequest = TransferManager::dismiss,
        icon = { IconBadge(if (tone == Tone.SUCCESS) R.drawable.ic_check else R.drawable.ic_error, tone) },
        title = { Text(title, textAlign = TextAlign.Center) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = TransferManager::dismiss) { Text(stringResource(R.string.ok)) } },
    )
}
