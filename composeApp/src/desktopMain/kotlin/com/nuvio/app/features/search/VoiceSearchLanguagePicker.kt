package com.nuvio.app.features.search

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nuvio.app.controller.ControllerFocusEngine
import com.nuvio.app.controller.ControllerFocusZone
import com.nuvio.app.controller.controllerFocusable
import com.nuvio.app.core.ui.DialogButton
import com.nuvio.app.core.ui.DialogButtonStyle
import com.nuvio.app.core.ui.DialogOption
import com.nuvio.app.core.ui.DialogSurface
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import java.util.Locale

// Ported from TV VoiceSearchLanguagePicker.kt with desktop Material and controller focus targets.
private fun String.capitalizedIn(locale: Locale): String =
    replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }

private fun nativeName(tag: String): String {
    val locale = Locale.forLanguageTag(tag)
    return locale.getDisplayName(locale).capitalizedIn(locale)
}

private fun localName(tag: String): String =
    Locale.forLanguageTag(tag).getDisplayName(Locale.getDefault()).capitalizedIn(Locale.getDefault())

/**
 * The language's official code for the chip: "EN", "HU", "YUE". The region is added ("EN-US") only
 * when two picked languages would otherwise read the same. Taken from the tag itself, because
 * Locale can give outdated codes ("iw" for Hebrew, "in" for Indonesian).
 */
internal fun voiceSearchLanguageCode(tag: String, chosen: List<String>): String {
    val language = tag.substringBefore('-')
    val sameLanguage = chosen.count { it.substringBefore('-') == language }
    return (if (sameLanguage > 1) tag else language).uppercase(Locale.ROOT)
}

/** The chip's short label: the language's code, or "Auto" for the device language. */
@Composable
internal fun voiceSearchLanguageLabel(tag: String, chosen: List<String>): String =
    if (tag == DEVICE_LANGUAGE) stringResource(Res.string.voice_search_language_auto)
    else voiceSearchLanguageCode(tag, chosen)

/** Full name for messages, the list and the screen reader: "中文 (中国)", or "Device language". */
@Composable
internal fun voiceSearchLanguageName(tag: String): String =
    if (tag == DEVICE_LANGUAGE) stringResource(Res.string.voice_search_language_device) else nativeName(tag)

@Composable
internal fun VoiceSearchLanguageChip(
    activeTag: String,
    chosen: List<String>,
    isVoiceListening: Boolean,
    onClick: () -> Unit,
    onOpenPicker: () -> Unit,
) {
    val label = voiceSearchLanguageLabel(activeTag, chosen)
    val description = stringResource(Res.string.cd_voice_search_language, voiceSearchLanguageName(activeTag))
    val pickerLabel = stringResource(Res.string.voice_search_languages_title)
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val contentAlpha = if (isVoiceListening) 0.38f else 1f
    var focused by remember { mutableStateOf(false) }
    // One pill: the label switches between the picked languages, the arrow opens the list.
    Row(
        Modifier.height(40.dp).clip(shape)
            .border(if (focused) 2.dp else 1.dp, if (focused) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.5f), shape)
            .onFocusChanged { focused = it.hasFocus },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.fillMaxHeight()
                .controllerFocusable(id = "search_voice_language", groupKey = "search_header", enabled = !isVoiceListening, shape = shape,
                    selectLabel = description, secondaryActionLabel = pickerLabel, onSecondaryAction = onOpenPicker, onSelect = onClick)
                .clickable(enabled = !isVoiceListening, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description }
                .padding(start = 14.dp, end = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Wide enough for "EN-US", so the search box doesn't move when the language changes.
            Text(label, Modifier.widthIn(min = 48.dp, max = 120.dp), color = colors.primary.copy(alpha = contentAlpha),
                style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier.fillMaxHeight()
                .controllerFocusable(id = "search_voice_language_picker", groupKey = "search_header",
                    enabled = !isVoiceListening, shape = shape, selectLabel = pickerLabel, onSelect = onOpenPicker)
                .clickable(enabled = !isVoiceListening, role = Role.Button, onClick = onOpenPicker)
                .padding(start = 2.dp, end = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = pickerLabel, tint = LocalContentColor.current.copy(alpha = contentAlpha))
        }
    }
}

@Composable
internal fun VoiceSearchLanguageDialog(chosen: List<String>, supported: List<String>, onSave: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val picked = remember { mutableStateListOf<String>().apply { addAll(chosen.filter { it in supported }) } }
    // Keep selected rows first and don't reorder until the next time the dialog opens.
    val options = remember { picked.toList() + supported.filter { it !in picked } }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focusOption: (Int) -> Boolean = { index ->
        if (index !in options.indices) false else {
            val id = "search_voice_option_${options[index]}"
            if (!ControllerFocusEngine.focusNodeById(id)) {
                scope.launch {
                    listState.scrollToItem(index)
                    repeat(5) {
                        withFrameNanos { }
                        if (ControllerFocusEngine.focusNodeById(id)) return@launch
                    }
                }
            }
            true
        }
    }
    val firstItemRequester = remember { FocusRequester() }
    val saveRequester = remember { FocusRequester() }
    val saveLabel = stringResource(Res.string.action_save)
    val cancelLabel = stringResource(Res.string.action_cancel)
    val save = { onSave(picked.toList()) }

    DialogSurface(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.voice_search_languages_title),
        message = stringResource(Res.string.voice_search_languages_subtitle),
        modifier = Modifier.widthIn(max = 560.dp),
    ) {
        LaunchedEffect(Unit) {
            repeat(10) {
                withFrameNanos { }
                if (firstItemRequester.requestFocus(FocusDirection.Enter)) return@LaunchedEffect
            }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp).weight(1f, fill = false),
            state = listState, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(options, key = { _, tag -> tag }) { index, tag ->
                val checked = tag in picked
                val primary = voiceSearchLanguageName(tag)
                val secondary = if (tag == DEVICE_LANGUAGE) null else localName(tag).takeUnless { it == primary }
                val toggle: () -> Unit = { if (checked) picked.remove(tag) else picked.add(tag) }
                DialogOption(
                    text = primary, description = secondary, selected = checked, onClick = toggle, role = Role.Checkbox,
                    modifier = (if (tag == options.first()) Modifier.focusRequester(firstItemRequester) else Modifier)
                        .focusProperties { right = saveRequester }
                        .controllerFocusable(id = "search_voice_option_$tag", zone = ControllerFocusZone.Overlay,
                            groupKey = "search_voice_options", isDefaultFocus = tag == options.first(), selectLabel = primary,
                            onMoveUp = { focusOption(index - 1) }, onMoveDown = { focusOption(index + 1) },
                            onMoveRight = { ControllerFocusEngine.focusNodeById("search_voice_save") }, onSelect = toggle),
                )
            }
        }
        HorizontalDivider()
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogButton(cancelLabel, onDismiss, Modifier.controllerFocusable(id = "search_voice_cancel",
                    zone = ControllerFocusZone.Overlay, selectLabel = cancelLabel, onSelect = onDismiss))
                DialogButton(saveLabel, save, Modifier.focusRequester(saveRequester).controllerFocusable(id = "search_voice_save",
                    zone = ControllerFocusZone.Overlay, selectLabel = saveLabel, onSelect = save), style = DialogButtonStyle.Primary)
            }
        }
    }
}
