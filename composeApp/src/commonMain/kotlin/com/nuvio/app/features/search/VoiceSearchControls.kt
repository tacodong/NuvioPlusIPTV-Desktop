package com.nuvio.app.features.search

import androidx.compose.runtime.Composable

/** Whether this device can offer voice search (desktop on macOS and Windows). */
internal expect val voiceSearchAvailable: Boolean

@Composable
internal expect fun VoiceSearchControls(onQueryChange: (String) -> Unit)

/** The settings row that opens the voice search language list. Shown only if [voiceSearchAvailable]. */
@Composable
internal expect fun VoiceSearchLanguagesSettingsRow(isTablet: Boolean)
