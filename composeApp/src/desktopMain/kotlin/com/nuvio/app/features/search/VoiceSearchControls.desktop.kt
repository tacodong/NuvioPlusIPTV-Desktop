package com.nuvio.app.features.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nuvio.app.controller.ControllerFocusZone
import com.nuvio.app.controller.controllerFocusable
import com.nuvio.app.core.ui.DialogButton
import com.nuvio.app.core.ui.DialogButtonStyle
import com.nuvio.app.core.ui.DialogSurface
import com.nuvio.app.core.ui.LocalScreenActive
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.player.desktop.DesktopHostOs
import com.nuvio.app.features.profiles.ProfileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** Gives the buttons a light color: the search page sets none, so plain icons would be black on black. */
@Composable
internal fun VoiceSearchRow(content: @Composable RowScope.() -> Unit) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
        Row(content = content)
    }
}

// Ported from TV SearchScreen.kt and SearchViewModel.kt. The desktop screen owns the mic session.
@Composable
internal actual fun VoiceSearchControls(onQueryChange: (String) -> Unit) {
    if (!LocalScreenActive.current) return
    val profile by ProfileRepository.state.collectAsState()
    val profileId = profile.activeProfile?.profileIndex ?: ProfileRepository.activeProfileId
    key(profileId) { ProfileVoiceSearchControls(profileId, onQueryChange) }
}

@Composable
private fun ProfileVoiceSearchControls(profileId: Int, onQueryChange: (String) -> Unit) {
    var options by remember { mutableStateOf<Map<String, String>?>(null) }
    LaunchedEffect(Unit) {
        options = withContext(Dispatchers.IO) { NativeVoiceSearch.availableLocales()?.let(::supportedVoiceSearchLanguages) }
    }
    val supported = options ?: return
    var languages by remember { mutableStateOf(VoiceSearchLanguageDataStore.load(profileId)) }
    var showPicker by remember { mutableStateOf(false) }
    var listeningTag by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<Pair<String, String>?>(null) }
    val updateQuery by rememberUpdatedState(onQueryChange)
    val listening = listeningTag != null
    val micLabel = stringResource(if (listening) Res.string.search_voice_stop else Res.string.search_voice_start)
    val toggle: () -> Unit = {
        if (listening) listeningTag = null
        else if (languages.active in supported) listeningTag = languages.active
        else error = "language" to languages.active
    }
    val openPicker = { showPicker = true }
    val save: (VoiceSearchLanguages) -> Unit = {
        VoiceSearchLanguageDataStore.save(profileId, it)
        languages = it
    }

    listeningTag?.let { tag ->
        // Layout disposal (navigation or profile change) and the Stop button both release the mic.
        DisposableEffect(tag) {
            NativeVoiceSearch.start(supported.getValue(tag))
            onDispose { NativeVoiceSearch.cancel() }
        }
        LaunchedEffect(tag) {
            var previous = ""
            while (true) {
                val (status, transcript) = NativeVoiceSearch.poll()
                if (transcript.isNotBlank() && transcript != previous) {
                    updateQuery(transcript)
                    previous = transcript
                }
                if (status != "listening") {
                    if (status != "done") error = status to tag
                    listeningTag = null
                    break
                }
                delay(80)
            }
        }
    }

    VoiceSearchRow {
        IconButton(
            onClick = toggle,
            modifier = Modifier.controllerFocusable(
                id = "search_voice_mic", zone = ControllerFocusZone.Content, groupKey = "search_header",
                selectLabel = micLabel, onSelect = toggle,
            ),
        ) {
            Icon(if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = micLabel)
        }
        // The button only has room for a code, so say the language's full name when it's switched.
        val next = languages.cycle()
        val nextName = stringResource(Res.string.cd_voice_search_language, voiceSearchLanguageName(next.active))
        VoiceSearchLanguageChip(languages.active, languages.chosen, listening, {
            if (languages.chosen.size > 1) {
                save(next)
                NuvioToastController.show(nextName)
            } else openPicker()
        }, openPicker)
    }

    if (showPicker) {
        VoiceSearchLanguageDialog(
            chosen = languages.chosen,
            supported = supported.keys.toList(),
            onSave = { tags ->
                save(VoiceSearchLanguages.normalize(tags, languages.active))
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }
    error?.let { (status, tag) ->
        val message = when (status) {
            "language" -> stringResource(Res.string.voice_search_language_unsupported, voiceSearchLanguageName(tag))
            "mic_permission" -> stringResource(Res.string.search_voice_mic_permission)
            "speech_permission" -> stringResource(Res.string.search_voice_speech_permission)
            "online_privacy" -> stringResource(Res.string.search_voice_online_privacy)
            "no_mic" -> stringResource(Res.string.search_voice_no_mic)
            "unavailable" -> stringResource(Res.string.search_voice_unavailable)
            else -> stringResource(Res.string.search_voice_failed)
        }
        val dismiss = { error = null }
        val close = stringResource(Res.string.action_close)
        val settingsPage = voicePrivacyPage(DesktopHostOs.current, status)
        DialogSurface(onDismissRequest = dismiss, message = message) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (settingsPage != null) {
                    val open = stringResource(Res.string.search_voice_open_settings)
                    val openSettings = {
                        openVoicePrivacyPage(settingsPage)
                        dismiss()
                    }
                    DialogButton(open, openSettings, Modifier.controllerFocusable(
                        id = "search_voice_error_settings", zone = ControllerFocusZone.Overlay,
                        isDefaultFocus = true, selectLabel = open, onSelect = openSettings,
                    ), style = DialogButtonStyle.Primary)
                }
                DialogButton(close, dismiss, Modifier.controllerFocusable(
                    id = "search_voice_error_close", zone = ControllerFocusZone.Overlay,
                    isDefaultFocus = settingsPage == null, selectLabel = close, onSelect = dismiss,
                ))
            }
        }
    }
}
