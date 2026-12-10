package com.nuvio.app.features.auth

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal expect fun PlatformAccountSwitcher(modifier: Modifier = Modifier, signingIn: Boolean = false)

@Composable
internal expect fun PlatformProfilePickerAccountSwitcher(modifier: Modifier, enabled: Boolean)

@Composable
internal expect fun PlatformSidebarAccountSwitcher()
