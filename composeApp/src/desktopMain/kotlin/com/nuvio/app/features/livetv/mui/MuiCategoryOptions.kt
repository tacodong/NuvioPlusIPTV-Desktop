// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiCategoryOptions.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.model.*
import com.nuvio.app.features.livetv.ui.LiveGroupSection
import com.nuvio.app.features.livetv.ui.LiveTvViewState
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

private enum class CategoryPanel { Options, Sort, Rename, New, Delete, Copy, Favorites }

@Composable
internal fun MuiCategoryOptions(section: LiveGroupSection, onClose: () -> Unit, onManage: () -> Unit, onFavorites: (() -> Unit)?) {
    val group = section.group
    val state by LiveTvViewState.list.collectAsStateWithLifecycle()
    val user by LiveTvPreferences.userState.collectAsStateWithLifecycle()
    val settings by LiveTvPreferences.settings.collectAsStateWithLifecycle()
    val profile = remember(group.id) { LiveTvPreferences.activeProfile.value }
    var panel by remember(group.id) { mutableStateOf(CategoryPanel.Options) }
    val back = { panel = CategoryPanel.Options }
    fun save(action: () -> Unit) {
        if (LiveTvPreferences.activeProfile.value == profile) action()
        onClose()
    }
    val order = remember(state.sections) { state.sections.filter { !it.group.special }.map { it.group.id } }
    val index = order.indexOf(group.id)
    when (panel) {
        CategoryPanel.Rename -> MuiTextPrompt(stringResource(Res.string.mui_rename_category), group.title,
            onDone = { name -> save { LiveTvPreferences.setGroupName(group.id, name.trim().ifBlank { null }) } }, onClose = back)
        CategoryPanel.New -> MuiTextPrompt(stringResource(Res.string.livetv_group_new), "",
            onDone = { name -> save { if (name.isNotBlank()) LiveTvPreferences.createCustomGroup(name.trim()) } }, onClose = back)
        CategoryPanel.Delete -> MuiConfirmDialog(stringResource(Res.string.mui7_delete_group), group.title,
            stringResource(Res.string.mui7_delete_group), onConfirm = { save { LiveTvPreferences.deleteCustomGroup(group.id) } }, onClose = back)
        CategoryPanel.Favorites -> MuiChecklist(stringResource(Res.string.iptv_guide_pick_favorites), group.title,
            section.channels.map { it.key to it.name }, state.favoriteKeys, onBack = back,
            onSave = { keys -> save { LiveTvPreferences.setFavoritesIn(section.channels.map { it.key }, keys) } })
        CategoryPanel.Copy -> MuiCopySeveral(section.channels, profile, back, onClose)
        CategoryPanel.Sort -> MuiMenu(stringResource(Res.string.mui7_cat_sort_title), subtitle = group.title, onClose = back, items = buildList {
            listOf("playlist", "name", "custom").forEach { mode ->
                add(MuiItem(labelOfSort(mode), selected = mode == settings.groupSort) {
                    save { LiveTvPreferences.updateSettings { it.copy(groupSort = mode) } }
                })
            }
            add(MuiItem(stringResource(Res.string.mui7_sort_channels), header = true))
            ChannelSort.entries.forEach { sort ->
                val label = when (sort) {
                    ChannelSort.PLAYLIST -> Res.string.mui7_sort_ch_playlist
                    ChannelSort.NUMBER -> Res.string.mui7_sort_ch_number
                    ChannelSort.NAME -> Res.string.livetv_sort_a_z
                }
                add(MuiItem(stringResource(label), selected = settings.channelSort == sort) {
                    save { LiveTvPreferences.updateSettings { it.copy(channelSort = sort) } }
                })
            }
        })
        CategoryPanel.Options -> MuiMenu(group.title, subtitle = stringResource(Res.string.mui_category_options), onClose = onClose, items = buildList {
            if (group.id == ChannelGroup.RECENT) {
                add(MuiItem(stringResource(Res.string.livetv_recent_clear), icon = Icons.Filled.DeleteSweep) { save(LiveTvPreferences::clearRecent) })
            }
            if (!group.special) {
                val favorite = group.id in user.favoriteGroups
                add(MuiItem(stringResource(if (favorite) Res.string.livetv_remove_favorite_group else Res.string.livetv_add_favorite_group),
                    icon = Icons.Filled.Star) { save { LiveTvPreferences.setGroupFavorite(group.id, !favorite) } })
                if (onFavorites != null) add(MuiItem(stringResource(Res.string.iptv_guide_pick_favorites), icon = Icons.Filled.StarBorder) { panel = CategoryPanel.Favorites })
                add(MuiItem(stringResource(Res.string.mui_rename_category), icon = Icons.Filled.Edit) { panel = CategoryPanel.Rename })
            }
            if (index > 0) add(MuiItem(stringResource(Res.string.mui7_cat_move_up), icon = Icons.Filled.ArrowUpward) {
                if (LiveTvPreferences.activeProfile.value == profile) LiveTvPreferences.moveGroup(group.id, -1, order)
            })
            if (index in 0 until order.lastIndex) add(MuiItem(stringResource(Res.string.mui7_cat_move_down), icon = Icons.Filled.ArrowDownward) {
                if (LiveTvPreferences.activeProfile.value == profile) LiveTvPreferences.moveGroup(group.id, 1, order)
            })
            add(MuiItem(stringResource(Res.string.mui7_cat_sort), hint = labelOfSort(settings.groupSort), icon = Icons.Filled.Sort) { panel = CategoryPanel.Sort })
            if (section.channels.isNotEmpty() && state.sections.any { !it.group.special && !it.group.locked && it.group.id != group.id }) {
                add(MuiItem(stringResource(Res.string.livetv_action_copy_to_group), icon = Icons.Filled.ContentCopy) { panel = CategoryPanel.Copy })
            }
            add(MuiItem(stringResource(Res.string.livetv_group_new), icon = Icons.Filled.LibraryAdd) { panel = CategoryPanel.New })
            add(MuiItem(stringResource(Res.string.mui7_group_dupes), selected = settings.groupDuplicateChannels, icon = Icons.Filled.FilterNone) {
                save { LiveTvPreferences.updateSettings { it.copy(groupDuplicateChannels = !it.groupDuplicateChannels) } }
            })
            if (!group.special) add(MuiItem(stringResource(Res.string.mui_hide_category), danger = true, icon = Icons.Filled.VisibilityOff) {
                save { LiveTvPreferences.setGroupHidden(group.id, true) }
            })
            if (group.id.startsWith(ChannelGroup.CUSTOM_PREFIX)) add(MuiItem(stringResource(Res.string.mui7_delete_group), danger = true,
                icon = Icons.Filled.Delete) { panel = CategoryPanel.Delete })
            add(MuiItem(stringResource(Res.string.details_actions_menu_label), icon = Icons.Filled.MoreHoriz, onClick = onManage))
        })
    }
}

@Composable
private fun labelOfSort(mode: String): String = stringResource(when (mode) {
    "playlist" -> Res.string.mui7_sort_ch_playlist
    "name" -> Res.string.livetv_sort_a_z
    else -> Res.string.mui7_sort_custom
})

@Composable
internal fun MuiChecklist(title: String, subtitle: String, choices: List<Pair<String, String>>, initial: Set<String>,
    onBack: () -> Unit, onSave: (Set<String>) -> Unit,
) {
    var chosen by remember(choices) { mutableStateOf(initial) }
    MuiMenu(title, subtitle = subtitle, onClose = onBack, items = buildList {
        add(MuiItem(stringResource(Res.string.action_save), icon = Icons.Filled.Check) { onSave(chosen) })
        choices.forEach { (key, label) ->
            add(MuiItem(label, selected = key in chosen, icon = if (key in chosen) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank) {
                chosen = if (key in chosen) chosen - key else chosen + key
            })
        }
    })
}
