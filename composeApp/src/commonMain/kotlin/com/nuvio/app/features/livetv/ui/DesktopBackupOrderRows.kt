package com.nuvio.app.features.livetv.ui

import androidx.compose.runtime.Composable

@Composable
internal expect fun <T : Any> DesktopBackupOrderRows(
    order: List<T>,
    title: @Composable (T) -> String,
    onMove: (List<T>) -> Unit,
    row: @Composable (T, @Composable () -> Unit) -> Unit,
)
