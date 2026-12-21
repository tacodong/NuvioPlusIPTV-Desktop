package com.nuvio.app.features.search

import androidx.compose.runtime.Composable

@Composable
internal expect fun VoiceSearchControls(onQueryChange: (String) -> Unit)
