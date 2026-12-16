package com.nuvio.app.features.settings

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.StringResource

@Composable
internal actual fun PlatformTmdbLanguageRow(
    isTablet: Boolean,
    value: String,
    enabled: Boolean,
    title: StringResource,
    multiple: Boolean,
    onLanguageCommitted: (String) -> Unit,
    textField: @Composable () -> Unit,
) = textField()
