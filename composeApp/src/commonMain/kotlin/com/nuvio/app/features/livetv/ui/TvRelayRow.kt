package com.nuvio.app.features.livetv.ui

import androidx.compose.runtime.Composable

@Composable
internal expect fun TvRelayRow(isTablet: Boolean, available: Boolean, withLogins: (() -> Unit) -> Unit)
