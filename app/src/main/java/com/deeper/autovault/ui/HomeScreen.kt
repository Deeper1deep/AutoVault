package com.deeper.autovault.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deeper.autovault.R
import com.deeper.autovault.crypto.KeyState
import com.deeper.autovault.capture.AccessLevel
import com.deeper.autovault.capture.MediaAccess
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.data.PassError
import com.deeper.autovault.data.SettingsState
import com.deeper.autovault.data.VaultItem
import com.deeper.autovault.update.UpdateProblem
import com.deeper.autovault.update.UpdateState
import com.deeper.autovault.update.Updater
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    items: List<VaultItem>,
    listState: LazyListState,
    snackbarHost: @Composable () -> Unit,
    onSettings: () -> Unit,
    onOpen: (VaultItem) -> Unit,
) {
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val running by viewModel.isRunning.collectAsStateWithLifecycle()

    val mediaLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { viewModel.refreshPermissions() }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.dismissNotificationCard()
        viewModel.refreshPermissions()
    }

    val keyState by viewModel.keyState.collectAsStateWithLifecycle()
    val update by Updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(items.size) { viewModel.refreshStorage() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(
                            painterResource(R.drawable.ic_settings),
                            contentDescription = stringResource(R.string.settings),
                        )
                    }
                },
            )
        },
        snackbarHost = snackbarHost,
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (keyState == KeyState.LOST) {
                item(key = "vault-lost") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.vault_lost_title), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.vault_lost_body))
                        }
                    }
                }
            }
            if (update.available != null) {
                item(key = "update") { UpdateBanner(update) }
            }
            if (permissions.media != AccessLevel.FULL) {
                item(key = "media-permission") {
                    MediaPermissionCard(permissions.media) { mediaLauncher.launch(MediaAccess.requestPermissions()) }
                }
            } else if (!permissions.notifications && !settings.notificationCardDismissed) {
                item(key = "notification-permission") {
                    NoticeCard(
                        title = stringResource(R.string.perm_notify_title),
                        body = stringResource(R.string.perm_notify_body),
                        action = stringResource(R.string.perm_notify_button),
                        onAction = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        secondary = stringResource(R.string.not_now),
                        onSecondary = viewModel::dismissNotificationCard,
                    )
                }
            }
            item(key = "status") {
                StatusCard(
                    settings = settings,
                    hasAccess = permissions.media == AccessLevel.FULL || permissions.media == AccessLevel.ONE_TYPE,
                    running = running,
                    batteryExempt = permissions.batteryExempt,
                    onToggle = viewModel::setEnabled,
                    onRun = viewModel::runNow,
                    onBattery = { openBatterySettings(context) },
                )
            }
            item(key = "storage") {
                StorageCard(items.size, items.sumOf { it.sizeBytes }, permissions.freeBytes)
            }
            if (items.isEmpty()) {
                item(key = "empty") { EmptyState() }
            } else {
                items(items, key = { it.id }) { item ->
                    VaultRow(item, viewModel) { onOpen(item) }
                }
            }
        }
    }
}

@Composable
private fun MediaPermissionCard(level: AccessLevel, onRequest: () -> Unit) {
    val context = LocalContext.current
    val partial = level == AccessLevel.PARTIAL || level == AccessLevel.ONE_TYPE
    NoticeCard(
        title = stringResource(if (partial) R.string.perm_partial_title else R.string.perm_media_title),
        body = stringResource(
            when (level) {
                AccessLevel.PARTIAL -> R.string.perm_partial_body
                AccessLevel.ONE_TYPE -> R.string.perm_one_type_body
                else -> R.string.perm_media_body
            },
        ),
        action = stringResource(if (partial) R.string.perm_partial_button else R.string.perm_media_button),
        onAction = onRequest,
        // Android stops showing the dialog after repeated refusals; settings always works.
        secondary = stringResource(R.string.open_settings),
        onSecondary = { openAppSettings(context) },
    )
}

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    )
}

@Composable
private fun NoticeCard(
    title: String,
    body: String,
    action: String,
    onAction: () -> Unit,
    secondary: String,
    onSecondary: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAction) { Text(action) }
                TextButton(onClick = onSecondary) {
                    Text(secondary, color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
        }
    }
}

@Composable
private fun StatusCard(
    settings: SettingsState,
    hasAccess: Boolean,
    running: Boolean,
    batteryExempt: Boolean,
    onToggle: (Boolean) -> Unit,
    onRun: () -> Unit,
    onBattery: () -> Unit,
) {
    val context = LocalContext.current
    val watching = settings.enabled && hasAccess
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(12.dp).clip(CircleShape).background(
                        if (watching) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    ),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(if (watching) R.string.watching_on else R.string.watching_off),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                stringResource(
                    when {
                        !hasAccess -> R.string.watching_no_access_detail
                        !settings.enabled -> R.string.watching_paused_detail
                        else -> R.string.watching_on_detail
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!settings.keepWatching) {
                Text(
                    stringResource(R.string.keep_watching_off),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            LastCopy(settings.lastCopyAt)
            if (settings.failedCount > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.failed_copies, settings.failedCount),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRun, enabled = hasAccess && !running) {
                        Text(stringResource(R.string.retry))
                    }
                }
            }
            Text(
                stringResource(if (batteryExempt) R.string.battery_exempt else R.string.battery_not_exempt),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.clickable(onClick = onBattery).padding(vertical = 4.dp),
            )
            Row(
                Modifier.fillMaxWidth().toggleable(value = settings.enabled, role = Role.Switch, onValueChange = onToggle),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.auto_copy),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = settings.enabled, onCheckedChange = null, modifier = Modifier.padding(8.dp))
            }
            FilledTonalButton(onClick = onRun, enabled = hasAccess && !running, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (running) R.string.running else R.string.run_now))
            }
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (settings.lastError != PassError.NONE) {
                Text(
                    stringResource(if (settings.lastError == PassError.SPACE) R.string.error_space else R.string.error_copy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (settings.lastRunAt > 0) {
                Text(
                    stringResource(R.string.last_run, formatDate(context, settings.lastRunAt)),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
private fun LastCopy(at: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(at) {
        while (true) {
            now = System.currentTimeMillis()
            delay(15_000)
        }
    }
    val text = when {
        at <= 0 -> stringResource(R.string.last_copy_never)
        now - at < DateUtils.MINUTE_IN_MILLIS ->
            stringResource(R.string.last_copy, stringResource(R.string.just_now))
        else -> stringResource(
            R.string.last_copy,
            DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString(),
        )
    }
    Text(text, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun StorageCard(count: Int, totalBytes: Long, freeBytes: Long) {
    val context = LocalContext.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.storage), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Stat(stringResource(R.string.copies), count.toString())
                Stat(stringResource(R.string.total_size), Formatter.formatShortFileSize(context, totalBytes))
                Stat(stringResource(R.string.free_space), Formatter.formatShortFileSize(context, freeBytes))
            }
        }
    }
}

@Composable
private fun UpdateBanner(update: UpdateState) {
    val release = update.available ?: return
    val context = LocalContext.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.update_available, release.version),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (release.notes.isNotEmpty()) {
                Text(release.notes, style = MaterialTheme.typography.bodySmall, maxLines = 12, overflow = TextOverflow.Ellipsis)
            }
            val progress = update.progress
            when {
                progress != null -> LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                update.downloaded != null -> Button(onClick = { Updater.install(context) }) {
                    Text(stringResource(R.string.install))
                }
                else -> Button(onClick = { Updater.download(context) }) { Text(stringResource(R.string.download)) }
            }
            if (update.problem == UpdateProblem.DOWNLOAD_FAILED) {
                Text(
                    stringResource(R.string.download_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun EmptyState() {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painterResource(R.drawable.ic_vault),
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun VaultRow(item: VaultItem, viewModel: MainViewModel, onClick: () -> Unit) {
    val context = LocalContext.current
    val thumbnail by produceState<Bitmap?>(viewModel.previews.cached(item), item.fileName) {
        value = viewModel.previews.thumbnail(item)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(72.dp).clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = thumbnail
                if (bitmap != null) {
                    Image(
                        bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(painterResource(R.drawable.ic_vault), contentDescription = null)
                }
                if (item.kind == MediaKind.VIDEO) {
                    Icon(
                        painterResource(R.drawable.ic_play),
                        contentDescription = stringResource(R.string.video),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(22.dp)
                            .clip(CircleShape).background(MaterialTheme.colorScheme.primary).padding(4.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    Formatter.formatShortFileSize(context, item.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    formatDate(context, item.dateTaken),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

fun formatDate(context: Context, millis: Long): String = DateUtils.formatDateTime(
    context,
    millis,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
)
