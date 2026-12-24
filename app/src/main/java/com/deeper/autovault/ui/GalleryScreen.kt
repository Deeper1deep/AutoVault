package com.deeper.autovault.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.deeper.autovault.R
import com.deeper.autovault.data.VaultItem

@Composable
internal fun GalleryScreen(
    items: List<VaultItem>,
    listState: LazyListState,
    snackbarHost: @Composable () -> Unit,
    thumbnail: @Composable (VaultItem, Modifier) -> Unit,
    onBack: () -> Unit,
    onOpen: (VaultItem) -> Unit,
) {
    Scaffold(
        topBar = { AutoVaultTopBar(stringResource(R.string.gallery), onBack) },
        snackbarHost = snackbarHost,
    ) { padding ->
        if (items.isEmpty()) {
            EmptyState(
                R.drawable.ic_vault,
                stringResource(R.string.empty_title),
                stringResource(R.string.empty_body),
                Modifier.padding(padding),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(Spacing.screenCompact),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(items, key = { it.id }) { item ->
                    MediaRow(item, Modifier.contentWidth(), thumbnail) { onOpen(item) }
                }
            }
        }
    }
}
