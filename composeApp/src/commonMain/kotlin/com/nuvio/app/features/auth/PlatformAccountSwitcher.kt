package com.nuvio.app.features.auth

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal expect fun PlatformAccountSwitcher(modifier: Modifier = Modifier, signingIn: Boolean = false)
