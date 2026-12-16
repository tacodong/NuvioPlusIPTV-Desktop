package com.nuvio.app.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioBottomSheetActionRow
import com.nuvio.app.core.ui.NuvioModalBottomSheet
import com.nuvio.app.core.ui.dismissNuvioBottomSheet
import com.nuvio.app.features.player.AvailableLanguageOptions
import com.nuvio.app.features.player.LanguagePreferenceOption
import com.nuvio.app.features.tmdb.normalizeLanguage
import com.nuvio.app.features.tmdb.normalizeOriginalLanguageOnly
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_cancel
import nuvio.composeapp.generated.resources.action_save
import nuvio.composeapp.generated.resources.settings_tmdb_language_picker_all
import nuvio.composeapp.generated.resources.settings_tmdb_language_picker_chinese_cantonese
import nuvio.composeapp.generated.resources.settings_tmdb_language_picker_default
import nuvio.composeapp.generated.resources.settings_tmdb_language_picker_english_australia
import nuvio.composeapp.generated.resources.settings_tmdb_language_picker_english_canada
import nuvio.composeapp.generated.resources.settings_tmdb_language_picker_english_uk
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// Android TV's TMDB catalog is the shared player list plus these three regional choices.
private val metadataLanguages = AvailableLanguageOptions + listOf(
    LanguagePreferenceOption("en-AU", Res.string.settings_tmdb_language_picker_english_australia),
    LanguagePreferenceOption("en-CA", Res.string.settings_tmdb_language_picker_english_canada),
    LanguagePreferenceOption("en-GB", Res.string.settings_tmdb_language_picker_english_uk),
)

private val originalLanguages = AvailableLanguageOptions.filter { it.code.length == 2 }.map {
    if (it.code == "zh") it.copy(labelRes = Res.string.settings_tmdb_language_picker_chinese_cantonese) else it
}

internal data class TmdbLanguageChoice(val code: String, val label: String)

// Keep values entered on mobile (or synced in) even if the picker catalog doesn't include them.
internal fun tmdbLanguageChoice(choices: List<TmdbLanguageChoice>, code: String): TmdbLanguageChoice {
    val normalized = normalizeLanguage(code)
    return choices.firstOrNull { it.code.equals(normalized, ignoreCase = true) }
        ?: TmdbLanguageChoice(code, code)
}

internal fun tmdbOriginalLanguageCodes(value: String): List<String> = normalizeOriginalLanguageOnly(value.split(','))

@Composable
internal actual fun PlatformTmdbLanguageRow(
    isTablet: Boolean,
    value: String,
    enabled: Boolean,
    title: StringResource,
    multiple: Boolean,
    onLanguageCommitted: (String) -> Unit,
    textField: @Composable () -> Unit,
) {
    val titleText = stringResource(title)
    val emptyLabel = stringResource(
        if (multiple) Res.string.settings_tmdb_language_picker_all else Res.string.settings_tmdb_language_picker_default,
    )
    val catalog = if (multiple) originalLanguages else metadataLanguages
    val selectedCodes = remember(value, multiple) {
        if (multiple) tmdbOriginalLanguageCodes(value) else listOfNotNull(value.takeUnless { it.isBlank() })
    }
    val selectedChoices = selectedCodes.map { code ->
        val option = catalog.firstOrNull { it.code.equals(normalizeLanguage(code), ignoreCase = true) }
        TmdbLanguageChoice(option?.code ?: code, option?.let { stringResource(it.labelRes) } ?: code)
    }
    var showPicker by remember(enabled) { mutableStateOf(false) }

    SettingsNavigationRow(
        title = titleText,
        description = selectedChoices.joinToString(", ") { it.label }.ifEmpty { emptyLabel },
        enabled = enabled,
        isTablet = isTablet,
        onClick = { showPicker = true },
    )

    if (showPicker) {
        val choices = catalog.map { TmdbLanguageChoice(it.code, stringResource(it.labelRes)) }
        TmdbLanguagePicker(
            title = titleText,
            choices = listOf(TmdbLanguageChoice("", emptyLabel)) +
                (choices + selectedCodes.map { tmdbLanguageChoice(choices, it) })
                    .distinctBy { it.code }
                    .sortedBy { it.label.lowercase() },
            selectedCodes = selectedChoices.map { it.code }.toSet(),
            multiple = multiple,
            onCommit = onLanguageCommitted,
            onDismiss = { showPicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TmdbLanguagePicker(
    title: String,
    choices: List<TmdbLanguageChoice>,
    selectedCodes: Set<String>,
    multiple: Boolean,
    onCommit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val dismiss = { scope.launch { dismissNuvioBottomSheet(sheetState, onDismiss) }; Unit }
    var draft by remember(selectedCodes) { mutableStateOf(selectedCodes) }

    NuvioModalBottomSheet(onDismissRequest = dismiss, sheetState = sheetState) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
            items(choices, key = { it.code }) { choice ->
                val checked = if (choice.code.isEmpty()) draft.isEmpty() else choice.code in draft
                NuvioBottomSheetActionRow(
                    title = choice.label,
                    selected = checked,
                    modifier = Modifier.semantics {
                        if (multiple) {
                            role = Role.Checkbox
                            toggleableState = ToggleableState(checked)
                        } else {
                            role = Role.RadioButton
                            selected = checked
                        }
                    },
                    onClick = {
                        if (multiple) {
                            draft = when {
                                choice.code.isEmpty() -> emptySet()
                                checked -> draft - choice.code
                                else -> draft + choice.code
                            }
                        } else {
                            if (!checked) onCommit(choice.code)
                            dismiss()
                        }
                    },
                    trailingContent = {
                        if (multiple) {
                            Checkbox(checked = checked, onCheckedChange = null)
                        } else if (checked) {
                            Icon(Icons.Default.Check, contentDescription = null)
                        }
                    },
                )
            }
        }
        if (multiple) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End),
            ) {
                TextButton(onClick = dismiss) { Text(stringResource(Res.string.action_cancel)) }
                Button(
                    enabled = draft != selectedCodes,
                    onClick = {
                        onCommit(draft.sorted().joinToString(", "))
                        dismiss()
                    },
                ) { Text(stringResource(Res.string.action_save)) }
            }
        }
    }
}
