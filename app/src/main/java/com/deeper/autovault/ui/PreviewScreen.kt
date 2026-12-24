package com.deeper.autovault.ui

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deeper.autovault.R
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.data.VaultItem

/** What the viewer has of the picture so far. */
internal sealed interface Picture {
    data object Loading : Picture
    data object Missing : Picture
    data object Failed : Picture
    data class Ready(val bitmap: Bitmap) : Picture
}

@Composable
fun PreviewScreen(
    viewModel: MainViewModel,
    item: VaultItem,
    snackbarHost: @Composable () -> Unit,
    onBack: () -> Unit,
) {
    val restoring by viewModel.restoring.collectAsStateWithLifecycle()
    val picture by produceState<Picture>(Picture.Loading, item.fileName) {
        value = if (!viewModel.previews.isAvailable(item)) {
            Picture.Missing
        } else {
            viewModel.previews.full(item)?.let { Picture.Ready(it) } ?: Picture.Failed
        }
    }
    LightSystemBarIcons()
    PreviewContent(
        item = item,
        picture = picture,
        restoring = item.id in restoring,
        snackbarHost = snackbarHost,
        onBack = onBack,
        onRestore = { viewModel.restore(item) },
        onDelete = {
            onBack()
            viewModel.delete(item)
        },
    )
}

/** The viewer is dark in both themes, so the system bar icons must be light while it shows. */
@Composable
private fun LightSystemBarIcons() {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, view)
        val status = bars.isAppearanceLightStatusBars
        val navigation = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = status
            bars.isAppearanceLightNavigationBars = navigation
        }
    }
}

@Composable
internal fun PreviewContent(
    item: VaultItem,
    picture: Picture,
    restoring: Boolean,
    onBack: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
    snackbarHost: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val video = item.kind == MediaKind.VIDEO

    AutoVaultTheme(dark = true) {
        Scaffold(
            topBar = { AutoVaultTopBar(item.displayName, onBack) },
            snackbarHost = snackbarHost,
        ) { padding ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
                // With large text or a short window the details would squeeze the picture out,
                // so the whole page scrolls and the picture keeps a fixed share of it.
                val scrolls = maxHeight < 480.dp || LocalDensity.current.fontScale > 1.3f
                val pictureHeight = maxHeight * 0.6f
                Column(
                    Modifier.fillMaxSize().then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val frame = if (scrolls) Modifier.height(pictureHeight) else Modifier.weight(1f)
                    Box(frame.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        when (picture) {
                            Picture.Loading -> CircularProgressIndicator()
                            Picture.Missing -> Unavailable(stringResource(R.string.file_missing))
                            Picture.Failed -> Unavailable(stringResource(R.string.preview_failed))
                            is Picture.Ready -> Image(
                                picture.bitmap.asImageBitmap(),
                                contentDescription = item.displayName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Column(
                        Modifier.contentWidth().padding(Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Text(
                            stringResource(if (video) R.string.video else R.string.photo) + " · " +
                                Formatter.formatShortFileSize(context, item.sizeBytes) + " · " +
                                formatDate(context, item.dateTaken),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (video) StatusLine(stringResource(R.string.video_no_playback), Tone.INFO)
                        // Stacked, so that neither label has to wrap.
                        PrimaryButton(
                            stringResource(R.string.restore),
                            onRestore,
                            Modifier.fillMaxWidth(),
                            enabled = !restoring && picture != Picture.Missing,
                            icon = R.drawable.ic_restore,
                            busy = restoring,
                        )
                        SecondaryButton(
                            stringResource(R.string.delete_copy),
                            { confirmDelete = true },
                            Modifier.fillMaxWidth(),
                            enabled = !restoring,
                            icon = R.drawable.ic_delete,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(stringResource(R.string.delete_title)) },
                text = { Text(stringResource(R.string.delete_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDelete = false
                        onDelete()
                    }) { Text(stringResource(R.string.delete_confirm), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
    }
}

@Composable
private fun Unavailable(text: String) {
    Column(
        Modifier.padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        IconBadge(R.drawable.ic_warning, Tone.WARNING)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = Color.White, textAlign = TextAlign.Center)
    }
}
