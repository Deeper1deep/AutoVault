package com.deeper.autovault.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.deeper.autovault.R
import com.deeper.autovault.data.VaultItem

/** Every copy, as a grid or a list. [items] is null until the database has answered. */
@Composable
internal fun GalleryScreen(
    items: List<VaultItem>?,
    grid: Boolean,
    gridState: LazyGridState = rememberLazyGridState(),
    listState: LazyListState = rememberLazyListState(),
    snackbarHost: @Composable () -> Unit = {},
    thumbnail: @Composable (VaultItem, Modifier) -> Unit,
    onToggle: () -> Unit,
    onBack: () -> Unit,
    onOpen: (VaultItem) -> Unit,
) {
    Scaffold(
        topBar = {
            AutoVaultTopBar(stringResource(R.string.gallery), onBack) {
                BarIcon(
                    if (grid) R.drawable.ic_list else R.drawable.ic_grid,
                    stringResource(if (grid) R.string.show_list else R.string.show_grid),
                    onToggle,
                )
            }
        },
        snackbarHost = snackbarHost,
    ) { padding ->
        val content = Modifier.fillMaxSize().padding(padding)
        val margins = PaddingValues(horizontal = Spacing.screenCompact, vertical = Spacing.xs)
        when {
            items != null && items.isEmpty() -> EmptyState(
                R.drawable.ic_vault,
                stringResource(R.string.empty_title),
                stringResource(R.string.empty_body),
                Modifier.padding(padding),
            )
            grid -> LazyVerticalGrid(
                columns = GridCells.Adaptive(100.dp),
                state = gridState,
                modifier = content,
                contentPadding = margins,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                if (items == null) {
                    items(12) { Skeleton(Modifier.aspectRatio(1f)) }
                } else {
                    items(items, key = { it.id }) { item ->
                        MediaTile(item, Modifier.aspectRatio(1f), thumbnail) { onOpen(item) }
                    }
                }
            }
            else -> LazyColumn(
                state = listState,
                modifier = content,
                contentPadding = margins,
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (items == null) {
                    items(6) { Row(Modifier.contentWidth()) { Skeleton(Modifier.fillMaxWidth().height(88.dp)) } }
                } else {
                    items(items, key = { it.id }) { item ->
                        MediaRow(item, Modifier.contentWidth(), thumbnail) { onOpen(item) }
                    }
                }
            }
        }
    }
}
