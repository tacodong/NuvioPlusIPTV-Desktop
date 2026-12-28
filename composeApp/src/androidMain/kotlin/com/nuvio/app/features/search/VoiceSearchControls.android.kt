package com.nuvio.app.features.search

import androidx.compose.runtime.Composable

internal actual val voiceSearchAvailable: Boolean = false

@Composable
internal actual fun VoiceSearchControls(onQueryChange: (String) -> Unit) = Unit

@Composable
internal actual fun VoiceSearchLanguagesSettingsRow(isTablet: Boolean) = Unit
