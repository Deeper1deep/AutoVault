package com.deeper.autovault.ui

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
                title = stringResource(R.string.export_vault),
                export = true,
                onCancel = viewModel::abandonExport,
                onStart = { password, _ -> viewModel.startExport(password) },
            )
            importSource != null -> PasswordDialog(
                title = stringResource(R.string.import_vault),
                export = false,
                onCancel = { viewModel.pendingImport.value = null },
                onStart = viewModel::startImport,
            )
        }
    }
}

@Composable
private fun PasswordDialog(
    title: String,
    export: Boolean,
    onCancel: () -> Unit,
    onStart: (CharArray, Boolean) -> Unit,
) {
    // Deliberately not saveable: the password must not end up in saved instance state.
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var toGallery by remember { mutableStateOf(false) }
    val valid = if (export) password.length >= MIN_PASSWORD && password == repeat else password.isNotEmpty()

    AlertDialog(
        onDismissRequest = {},
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (export) R.string.export_password_body else R.string.import_password_body))
                PasswordField(password, stringResource(R.string.password)) { password = it }
                if (export) {
                    PasswordField(repeat, stringResource(R.string.password_again)) { repeat = it }
                } else {
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(toGallery, role = Role.Checkbox, onValueChange = { toGallery = it }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = toGallery, onCheckedChange = null)
                        Text(stringResource(R.string.also_gallery))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onStart(password.toCharArray(), toGallery) }) {
                Text(stringResource(R.string.start))
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PasswordField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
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
    AlertDialog(
        onDismissRequest = {},
        title = {
            Text(stringResource(if (state.kind == TransferKind.EXPORT) R.string.exporting else R.string.importing))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(progress = { state.fraction }, modifier = Modifier.fillMaxWidth())
                Text("${(state.fraction * 100).toInt()}%")
                Text(stringResource(R.string.keep_open))
            }
        },
        confirmButton = {
            TextButton(onClick = TransferManager::cancel) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun Result(text: String) {
    AlertDialog(
        onDismissRequest = TransferManager::dismiss,
        text = { Text(text) },
        confirmButton = { TextButton(onClick = TransferManager::dismiss) { Text(stringResource(R.string.ok)) } },
    )
}
