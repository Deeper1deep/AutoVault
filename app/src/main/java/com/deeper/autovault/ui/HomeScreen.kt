package com.deeper.autovault.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider

import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deeper.autovault.R
import com.deeper.autovault.capture.AccessLevel
import com.deeper.autovault.capture.MediaAccess
import com.deeper.autovault.crypto.KeyState
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.data.PassError
import com.deeper.autovault.data.SettingsState
import com.deeper.autovault.data.VaultItem
import com.deeper.autovault.update.UpdateAction

import com.deeper.autovault.update.UpdatePhase
import com.deeper.autovault.update.UpdateState
import com.deeper.autovault.update.Updater
import kotlinx.coroutines.delay

/** Everything the dashboard shows. */
internal data class HomeState(
    /** Null until the database has answered. */
    val items: List<VaultItem>?,
    val settings: SettingsState,
    val media: AccessLevel,
    val notifications: Boolean,
    val batteryExempt: Boolean,
    val freeBytes: Long,
    val running: Boolean,
    val keyLost: Boolean,
    val update: UpdateState,
    val now: Long,
)

internal class HomeActions(
    val settings: () -> Unit = {},
    val gallery: () -> Unit = {},
    val open: (VaultItem) -> Unit = {},
    val allowMedia: () -> Unit = {},
    val appSettings: () -> Unit = {},
    val allowNotifications: () -> Unit = {},
    val dismissNotifications: () -> Unit = {},
    val setEnabled: (Boolean) -> Unit = {},
    val runNow: () -> Unit = {},
    val battery: () -> Unit = {},
    val download: () -> Unit = {},

    val install: () -> Unit = {},
)

/** How many of the newest copies the dashboard shows. */
private const val RECENT = 6
private const val COLUMNS = 3

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    items: List<VaultItem>?,
    listState: LazyListState,
    snackbarHost: @Composable () -> Unit,
    onSettings: () -> Unit,
    onGallery: () -> Unit,
    onOpen: (VaultItem) -> Unit,
) {
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val running by viewModel.isRunning.collectAsStateWithLifecycle()
    val keyState by viewModel.keyState.collectAsStateWithLifecycle()
    val update by Updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(items?.size) { viewModel.refreshStorage() }

    val mediaLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { viewModel.refreshPermissions() }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.dismissNotificationCard()

        viewModel.refreshPermissions()
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(settings.lastCopyAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(15_000)
        }
    }

    HomeContent(
        state = HomeState(
            items, settings, permissions.media, permissions.notifications, permissions.batteryExempt,
            permissions.freeBytes, running, keyState == KeyState.LOST, update, now,
        ),
        actions = HomeActions(
            settings = onSettings,
            gallery = onGallery,
            open = onOpen,
            allowMedia = { mediaLauncher.launch(MediaAccess.requestPermissions()) },
            appSettings = { openAppSettings(context) },
            allowNotifications = {
                if (Build.VERSION.SDK_INT >= 33) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            dismissNotifications = viewModel::dismissNotificationCard,
            setEnabled = viewModel::setEnabled,
            runNow = viewModel::runNow,
            battery = { openBatterySettings(context) },
            download = { Updater.download(context) },

            install = { Updater.install(context) },
        ),
        listState = listState,
        snackbarHost = snackbarHost,
        thumbnail = { item, modifier -> Thumbnail(item, viewModel.previews, modifier) },
    )
}

@Composable
internal fun HomeContent(
    state: HomeState,
    actions: HomeActions,
    thumbnail: @Composable (VaultItem, Modifier) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    snackbarHost: @Composable () -> Unit = {},
) {
    Scaffold(
        topBar = {
            AutoVaultTopBar(stringResource(R.string.app_name)) {
                BarIcon(R.drawable.ic_settings, stringResource(R.string.settings), actions.settings)
            }
        },
        snackbarHost = snackbarHost,
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = Spacing.screenCompact, vertical = Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (state.keyLost) {

                item(key = "vault-lost") {
                    Notice(
                        Tone.ERROR,
                        stringResource(R.string.vault_lost_title),
                        Modifier.contentWidth(),
                        body = stringResource(R.string.vault_lost_body),
                    )
                }
            }
            if (state.update.available != null) {
                item(key = "update") { UpdateBanner(state.update, actions) }
            }
            if (state.media != AccessLevel.FULL) {
                item(key = "media-permission") { MediaPermission(state.media, actions) }
            } else if (!state.notifications && !state.settings.notificationCardDismissed) {
                item(key = "notification-permission") { NotificationPermission(actions) }
            }
            item(key = "summary") { VaultSummaryCard(state.items, state.freeBytes) }
            item(key = "status") { WatcherStatusCard(state, actions) }
            item(key = "last-copy") { LastCopyCard(state.settings.lastCopyAt, state.now) }
            item(key = "battery") { BatteryRow(state.batteryExempt, actions.battery) }
            item(key = "recent") { Recent(state.items, actions, thumbnail) }
        }
    }
}

@Composable
private fun MediaPermission(level: AccessLevel, actions: HomeActions) {
    val partial = level == AccessLevel.PARTIAL || level == AccessLevel.ONE_TYPE
    Notice(
        Tone.WARNING,
        stringResource(if (partial) R.string.perm_partial_title else R.string.perm_media_title),

        Modifier.contentWidth(),
        body = stringResource(
            when (level) {
                AccessLevel.PARTIAL -> R.string.perm_partial_body
                AccessLevel.ONE_TYPE -> R.string.perm_one_type_body
                else -> R.string.perm_media_body
            },
        ),
        icon = R.drawable.ic_photo,
    ) {
        PrimaryButton(
            stringResource(if (partial) R.string.perm_partial_button else R.string.perm_media_button),
            actions.allowMedia,
            Modifier.fillMaxWidth(),
        )
        // Android stops showing the dialog after repeated refusals; settings always works.
        TextButton(onClick = actions.appSettings, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.open_settings))
        }
    }
}

@Composable
private fun NotificationPermission(actions: HomeActions) {
    Notice(
        Tone.INFO,
        stringResource(R.string.perm_notify_title),
        Modifier.contentWidth(),
        body = stringResource(R.string.perm_notify_body),
        icon = R.drawable.ic_info,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {

            PrimaryButton(stringResource(R.string.perm_notify_button), actions.allowNotifications)
            TextButton(onClick = actions.dismissNotifications) { Text(stringResource(R.string.not_now)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VaultSummaryCard(items: List<VaultItem>?, freeBytes: Long) {
    val context = LocalContext.current
    AutoVaultCard(Modifier.contentWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_vault)
            Spacer(Modifier.width(Spacing.sm))
            Text(
                stringResource(R.string.vault_summary),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
        }
        if (items == null) {
            Skeleton(Modifier.width(160.dp).height(40.dp))
            Skeleton(Modifier.fillMaxWidth().height(24.dp))
        } else {
            Text(
                Formatter.formatShortFileSize(context, items.sumOf { it.sizeBytes }),
                style = MaterialTheme.typography.displayLarge,
            )
            // Wraps as whole counts, so large text never splits a word.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xl)) {
                Count(R.drawable.ic_photo, R.string.photos_count, items.count { it.kind == MediaKind.IMAGE })
                Count(R.drawable.ic_video, R.string.videos_count, items.count { it.kind == MediaKind.VIDEO })

            }
        }
        HorizontalDivider(color = AutoVaultTheme.colors.border)
        Text(
            stringResource(R.string.free_on_phone, Formatter.formatShortFileSize(context, freeBytes)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Count(icon: Int, label: Int, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = AutoVaultTheme.colors.accent,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(stringResource(label, count), style = MaterialTheme.typography.titleSmall)
    }
}

/** What automatic copying is set to do. It does not claim the watcher is alive right now. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WatcherStatusCard(state: HomeState, actions: HomeActions) {
    val context = LocalContext.current
    val settings = state.settings
    val hasAccess = state.media == AccessLevel.FULL || state.media == AccessLevel.ONE_TYPE

    AutoVaultCard(Modifier.contentWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .toggleable(value = settings.enabled, role = Role.Switch, onValueChange = actions.setEnabled),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(R.drawable.ic_sync)
            Spacer(Modifier.width(Spacing.sm))
            Text(
                stringResource(R.string.auto_copy),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            SwitchTrailing(settings.enabled)
        }
        StatusLine(
            stringResource(
                when {
                    !hasAccess -> R.string.status_blocked
                    settings.enabled -> R.string.status_on
                    else -> R.string.status_paused
                },
            ),
            when {
                !hasAccess -> Tone.WARNING
                settings.enabled -> Tone.INFO
                else -> Tone.NEUTRAL
            },
        )
        Text(
            stringResource(
                when {

                    !hasAccess -> R.string.watching_no_access_detail
                    !settings.enabled -> R.string.watching_paused_detail
                    else -> R.string.watching_on_detail
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!settings.keepWatching) {
            StatusLine(stringResource(R.string.keep_watching_off), Tone.WARNING)
        }
        if (settings.failedCount > 0) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatusLine(
                    stringResource(R.string.failed_copies, settings.failedCount),
                    Tone.ERROR,
                    Modifier.align(Alignment.CenterVertically),
                )
                TextButton(onClick = actions.runNow, enabled = hasAccess && !state.running) {
                    Text(stringResource(R.string.retry))
                }
            }
        }
        if (settings.lastError != PassError.NONE) {
            StatusLine(
                stringResource(if (settings.lastError == PassError.SPACE) R.string.error_space else R.string.error_copy),
                Tone.ERROR,
            )
        }
        SecondaryButton(
            stringResource(if (state.running) R.string.running else R.string.run_now),
            actions.runNow,

            Modifier.fillMaxWidth(),
            enabled = hasAccess && !state.running,
            icon = R.drawable.ic_sync,
            busy = state.running,
        )
        if (state.running) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (settings.lastRunAt > 0) {
            Text(
                stringResource(R.string.last_run, formatDate(context, settings.lastRunAt)),
                style = MaterialTheme.typography.labelMedium,
                color = AutoVaultTheme.colors.textMuted,
            )
        }
    }
}

@Composable
private fun LastCopyCard(at: Long, now: Long) {
    val context = LocalContext.current
    AutoVaultCard(Modifier.contentWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_check, if (at > 0) Tone.SUCCESS else Tone.NEUTRAL)
            Spacer(Modifier.width(Spacing.sm))
            Column {
                Text(
                    when {
                        at <= 0 -> stringResource(R.string.last_copy_never)
                        now - at < DateUtils.MINUTE_IN_MILLIS ->
                            stringResource(R.string.last_copy, stringResource(R.string.just_now))
                        else -> stringResource(
                            R.string.last_copy,
                            DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString(),

                        )
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
                if (at > 0) {
                    Text(
                        formatDate(context, at),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun BatteryRow(exempt: Boolean, onClick: () -> Unit) {
    AutoVaultCard(Modifier.contentWidth(), padding = 0.dp) {
        SettingsRow(
            R.drawable.ic_battery,
            stringResource(R.string.battery_setting),
            hint = stringResource(if (exempt) R.string.battery_exempt else R.string.battery_not_exempt),
            tone = if (exempt) Tone.SUCCESS else Tone.WARNING,
            onClick = onClick,
        )
    }
}

@Composable
private fun Recent(
    items: List<VaultItem>?,

    actions: HomeActions,
    thumbnail: @Composable (VaultItem, Modifier) -> Unit,
) {
    Column(Modifier.contentWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        if (items != null && items.isEmpty()) {
            EmptyState(
                R.drawable.ic_vault,
                stringResource(R.string.empty_title),
                stringResource(R.string.empty_body),
            )
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(stringResource(R.string.latest_in_vault), Modifier.weight(1f))
            if (items != null) {
                TextButton(onClick = actions.gallery) { Text(stringResource(R.string.view_all)) }
            }
        }
        val cells: List<VaultItem?> = items?.take(RECENT) ?: List(COLUMNS) { null }
        cells.chunked(COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                row.forEach { item ->
                    val cell = Modifier.weight(1f).aspectRatio(1f)
                    if (item == null) {
                        Skeleton(cell)
                    } else {
                        MediaTile(item, cell, thumbnail) { actions.open(item) }
                    }
                }
                repeat(COLUMNS - row.size) { Box(Modifier.weight(1f)) }
            }
        }

    }
}

@Composable
private fun UpdateBanner(update: UpdateState, actions: HomeActions) {
    val release = update.available ?: return
    AutoVaultCard(Modifier.contentWidth(), color = MaterialTheme.colorScheme.primaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_import), contentDescription = null)
            Spacer(Modifier.width(Spacing.sm))
            Text(
                stringResource(R.string.update_available, release.version),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (release.notes.isNotEmpty()) {
            Text(release.notes, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        // The title already says that an update is available.
        if (update.phase != UpdatePhase.AVAILABLE) {
            updateStatus(update)?.let { (text, tone) -> StatusLine(text, tone) }
        }
        update.progress?.let { progress ->
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        when (update.action) {
            UpdateAction.DOWNLOAD -> PrimaryButton(updateActionLabel(update), actions.download)
            UpdateAction.INSTALL -> PrimaryButton(updateActionLabel(update), actions.install)
            UpdateAction.CHECK, UpdateAction.NONE -> Unit
        }
    }
}


private fun openAppSettings(context: Context) {
    openSystemScreen(
        context,
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    )
}

fun formatDate(context: Context, millis: Long): String = DateUtils.formatDateTime(
    context,
    millis,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
)
