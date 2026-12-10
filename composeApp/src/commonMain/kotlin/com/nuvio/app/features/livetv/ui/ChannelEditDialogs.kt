package com.nuvio.app.features.livetv.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.Role
import com.nuvio.app.controller.ControllerFocusZone
import com.nuvio.app.controller.controllerFocusable
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import androidx.compose.material3.Text
import com.nuvio.app.core.ui.DialogButton
import com.nuvio.app.core.ui.DialogButtonStyle
import com.nuvio.app.core.ui.DialogButtons
import com.nuvio.app.core.ui.DialogOption
import com.nuvio.app.core.ui.DialogSurface
import com.nuvio.app.core.ui.NuvioInputField
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.livetv.model.ChannelPlacement
import com.nuvio.app.features.livetv.model.LiveChannel
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_cancel
import nuvio.composeapp.generated.resources.action_save
import nuvio.composeapp.generated.resources.livetv_action_renumber
import nuvio.composeapp.generated.resources.livetv_channel_number_hint
import nuvio.composeapp.generated.resources.livetv_action_copy_to_group
import nuvio.composeapp.generated.resources.livetv_copy_group_empty
import nuvio.composeapp.generated.resources.livetv_select_channels
import nuvio.composeapp.generated.resources.livetv_copy_channels_to_group
import org.jetbrains.compose.resources.stringResource

/** Provider destinations exclude hidden, locked, custom and synthetic groups. */
internal fun channelCopyDestinations(channel: LiveChannel, state: LiveTvListState): List<LiveGroupSection> =
    channelCopyDestinations(listOf(channel), state)

private fun channelCopyDestinations(channels: List<LiveChannel>, state: LiveTvListState): List<LiveGroupSection> =
    state.sections.filter { section ->
        val group = section.group
        group.sourceId != null && !group.special && !group.locked && eligibleCopies(channels, section).isNotEmpty()
    }

private fun eligibleCopies(channels: List<LiveChannel>, destination: LiveGroupSection): List<String> {
    val present = destination.channels.mapTo(mutableSetOf()) { ChannelPlacement.baseKeyOf(it.key) }
    return channels.mapNotNull { channel ->
        val base = ChannelPlacement.baseKeyOf(channel.key)
        base.takeIf { channel.groupId != destination.group.id && present.add(base) }
    }
}

@Composable
internal fun SelectChannelsToCopyDialog(
    channels: List<LiveChannel>,
    state: LiveTvListState,
    editProfile: Int,
    onDismiss: () -> Unit,
) {
    var picked by remember { mutableStateOf(emptySet<String>()) }
    var choosingGroup by remember { mutableStateOf(false) }
    val selected = remember(channels, picked) { channels.filter { it.key in picked } }
    if (choosingGroup) {
        CopyChannelsToGroupDialog(
            choices = remember(selected, state) { channelCopyDestinations(selected, state) },
            onDismiss = { choosingGroup = false },
            onCopy = { groupId ->
                if (LiveTvPreferences.activeProfile.value == editProfile) {
                    val latest = LiveTvViewState.list.value
                    val stillVisible = latest.sections.flatMap { it.channels }.associateBy { it.key }
                    val currentSelection = selected.mapNotNull { stillVisible[it.key] }
                    val destination = channelCopyDestinations(currentSelection, latest).firstOrNull { it.group.id == groupId }
                    if (destination != null) {
                        LiveTvPreferences.copyChannels(groupId, eligibleCopies(currentSelection, destination))
                        onDismiss()
                    }
                }
            },
        )
    } else {
        DialogSurface(onDismissRequest = onDismiss, title = stringResource(Res.string.livetv_select_channels)) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                items(channels, key = { it.key }) { channel ->
                    val checked = channel.key in picked
                    val toggle = { picked = if (checked) picked - channel.key else picked + channel.key }
                    DialogOption(
                        text = channel.name,
                        description = channel.sourceName,
                        selected = checked,
                        role = Role.Checkbox,
                        leading = { Checkbox(checked = checked, onCheckedChange = null) },
                        modifier = Modifier.controllerFocusable(
                            id = "copy_channel_${channel.key}", zone = ControllerFocusZone.Content,
                            selectLabel = channel.name, onSelect = toggle,
                        ),
                        onClick = toggle,
                    )
                }
            }
            DialogButtons {
                DialogButton(text = stringResource(Res.string.action_cancel), onClick = onDismiss)
                DialogButton(
                    text = stringResource(Res.string.livetv_copy_channels_to_group, selected.size),
                    enabled = selected.isNotEmpty(), style = DialogButtonStyle.Primary,
                    onClick = { choosingGroup = true },
                )
            }
        }
    }
}

@Composable
internal fun ChannelNumberDialog(initialNumber: Int, onSave: (Int?) -> Unit, onDismiss: () -> Unit) {
    var text by remember(initialNumber) { mutableStateOf(initialNumber.toString()) }
    val number = text.trim().toIntOrNull()
    val valid = text.isBlank() || (number != null && number > 0)
    DialogSurface(onDismissRequest = onDismiss, title = stringResource(Res.string.livetv_action_renumber)) {
        NuvioInputField(value = text, onValueChange = { text = it }, placeholder = stringResource(Res.string.livetv_channel_number_hint))
        DialogButtons {
            DialogButton(text = stringResource(Res.string.action_cancel), onClick = onDismiss)
            DialogButton(
                text = stringResource(Res.string.action_save), style = DialogButtonStyle.Primary, enabled = valid,
                onClick = { if (valid) { onSave(number); onDismiss() } },
            )
        }
    }
}

@Composable
internal fun CopyChannelToGroupDialog(
    channel: LiveChannel,
    state: LiveTvListState,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    CopyChannelsToGroupDialog(
        choices = remember(channel, state) { channelCopyDestinations(channel, state) },
        onCopy = onCopy,
        onDismiss = onDismiss,
    )
}

@Composable
private fun CopyChannelsToGroupDialog(
    choices: List<LiveGroupSection>,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    DialogSurface(onDismissRequest = onDismiss, title = stringResource(Res.string.livetv_action_copy_to_group)) {
        if (choices.isEmpty()) {
            Text(stringResource(Res.string.livetv_copy_group_empty), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.nuvio.colors.textMuted)
        } else {
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(choices, key = { it.group.id }) { section ->
                    DialogOption(
                        text = section.group.title,
                        description = section.channels.firstOrNull { it.sourceId == section.group.sourceId }?.sourceName,
                        selected = false,
                        onClick = { onCopy(section.group.id); onDismiss() },
                    )
                }
            }
        }
        DialogButtons { DialogButton(text = stringResource(Res.string.action_cancel), onClick = onDismiss) }
    }
}
