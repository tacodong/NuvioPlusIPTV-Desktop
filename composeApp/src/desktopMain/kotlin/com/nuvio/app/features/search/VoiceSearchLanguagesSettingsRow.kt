package com.nuvio.app.features.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.settings.SettingsNavigationRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

// The same row as Android TV's Search settings (MuiSearch.kt): the picked codes, opening the list.
@Composable
internal actual fun VoiceSearchLanguagesSettingsRow(isTablet: Boolean) {
    if (!voiceSearchAvailable) return
    val profile by ProfileRepository.state.collectAsState()
    val profileId = profile.activeProfile?.profileIndex ?: ProfileRepository.activeProfileId
    key(profileId) {
        var languages by remember { mutableStateOf(VoiceSearchLanguageDataStore.load(profileId)) }
        var supported by remember { mutableStateOf<List<String>?>(null) }
        val scope = rememberCoroutineScope()
        val unavailable = stringResource(Res.string.search_voice_unavailable)
        SettingsNavigationRow(
            title = stringResource(Res.string.voice_search_languages_title),
            description = languages.chosen.map { voiceSearchLanguageLabel(it, languages.chosen) }.joinToString(" · "),
            isTablet = isTablet,
            onClick = {
                scope.launch {
                    val locales = withContext(Dispatchers.IO) { NativeVoiceSearch.availableLocales() }
                    if (locales == null) NuvioToastController.show(unavailable)
                    else supported = supportedVoiceSearchLanguages(locales).keys.toList()
                }
            },
        )
        supported?.let { options ->
            VoiceSearchLanguageDialog(
                chosen = languages.chosen,
                supported = options,
                onSave = { tags ->
                    languages = VoiceSearchLanguages.normalize(tags, languages.active)
                    VoiceSearchLanguageDataStore.save(profileId, languages)
                    supported = null
                },
                onDismiss = { supported = null },
            )
        }
    }
}
