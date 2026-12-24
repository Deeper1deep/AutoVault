package com.deeper.autovault.ui

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.deeper.autovault.R
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.data.VaultItem
import com.deeper.autovault.media.Previews

private data class Thumb(val bitmap: Bitmap?, val failed: Boolean)

/** For a copy that cannot be shown: its file is gone or does not decode. */
@Composable
fun UnavailableThumbnail(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Icon(
            painterResource(R.drawable.ic_warning),
            contentDescription = stringResource(R.string.preview_unavailable),
            tint = AutoVaultTheme.colors.warning,
        )
    }
}

/** The decrypted thumbnail of [item], or a placeholder for its kind if there is none. */
@Composable
fun Thumbnail(item: VaultItem, previews: Previews, modifier: Modifier = Modifier) {
    val loaded by produceState(Thumb(previews.cached(item), false), item.fileName) {
        value = if (!previews.isAvailable(item)) {
            Thumb(null, true)
        } else {
            previews.thumbnail(item).let { Thumb(it, it == null) }
        }
    }
    val image = loaded.bitmap
    when {
        image != null ->
            Image(image.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
        loaded.failed -> UnavailableThumbnail(modifier)
        else -> ThumbnailPlaceholder(item.kind, modifier)
    }
}

@Composable
fun ThumbnailPlaceholder(kind: MediaKind, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Icon(
            painterResource(if (kind == MediaKind.VIDEO) R.drawable.ic_video else R.drawable.ic_photo),
            contentDescription = null,
            tint = AutoVaultTheme.colors.textMuted,
        )
    }
}

/** A square cell of a grid. */
@Composable
fun MediaTile(
    item: VaultItem,
    modifier: Modifier,
    thumbnail: @Composable (VaultItem, Modifier) -> Unit,
    onClick: () -> Unit,
) {
    val name = item.displayName
    Box(
        modifier
            .clip(Radius.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name },
    ) {
        thumbnail(item, Modifier.fillMaxSize())
        if (item.kind == MediaKind.VIDEO) PlayBadge(Modifier.align(Alignment.BottomStart).padding(6.dp))
    }
}

@Composable
private fun PlayBadge(modifier: Modifier) {
    Icon(
        painterResource(R.drawable.ic_play),
        contentDescription = stringResource(R.string.video),
        tint = Color.White,
        modifier = modifier.size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(5.dp),
    )
}

/** One line of the list view. */
@Composable
fun MediaRow(
    item: VaultItem,
    modifier: Modifier,
    thumbnail: @Composable (VaultItem, Modifier) -> Unit,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    AutoVaultCard(modifier, onClick = onClick, padding = Spacing.sm) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(Radius.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                thumbnail(item, Modifier.fillMaxSize())
                if (item.kind == MediaKind.VIDEO) PlayBadge(Modifier.align(Alignment.BottomStart).padding(4.dp))
            }
            Spacer(Modifier.width(Spacing.sm))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(if (item.kind == MediaKind.VIDEO) R.string.video else R.string.photo) +
                        " · " + Formatter.formatShortFileSize(context, item.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    formatDate(context, item.dateTaken),
                    style = MaterialTheme.typography.bodySmall,
                    color = AutoVaultTheme.colors.textMuted,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
