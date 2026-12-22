package com.deeper.autovault.ui

import androidx.compose.runtime.Composable
import com.deeper.autovault.designsystem.AutoVaultDesignTheme

/** Backward-compatible app theme entry point backed by the shared design system. */
@Composable
fun AutoVaultTheme(content: @Composable () -> Unit) {
    AutoVaultDesignTheme(content = content)
}
