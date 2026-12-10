package com.nuvio.app.features.auth

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal actual fun PlatformAccountSwitcher(modifier: Modifier, signingIn: Boolean) = Unit

@Composable
internal actual fun PlatformProfilePickerAccountSwitcher(modifier: Modifier, enabled: Boolean) = Unit

@Composable
internal actual fun PlatformSidebarAccountSwitcher() = Unit
