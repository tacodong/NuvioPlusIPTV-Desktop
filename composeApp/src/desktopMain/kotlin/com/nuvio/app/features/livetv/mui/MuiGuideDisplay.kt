// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiGuideDisplay.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.features.livetv.modern.ModernPrefs
import com.nuvio.app.features.livetv.ui.DesktopGuidePreviewSetting
import com.nuvio.app.features.livetv.ui.GuideBackdrops
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val interfaceSizes = listOf("compact", "default", "large", "xlarge")

@Composable
internal fun MuiGuideDisplayPanel(onClose: () -> Unit) {
    val settings by LiveTvPreferences.settings.collectAsStateWithLifecycle()
    MuiSidePanel(stringResource(Res.string.mui_disp_title), stringResource(Res.string.mui_disp_subtitle), onClose) {
        item {
            MuiText(stringResource(Res.string.mui_disp_look), size = 17, color = Mui.accent, strong = true)
            val backgrounds = GuideBackdrops.all
            MuiChoiceRow(stringResource(Res.string.mui_disp_background), null, listOf(
                stringResource(Res.string.iptv_settings_backdrop_match_theme), stringResource(Res.string.iptv_settings_backdrop_onyx),
                stringResource(Res.string.iptv_settings_backdrop_original), stringResource(Res.string.iptv_settings_backdrop_arctic),
                stringResource(Res.string.iptv_settings_backdrop_emerald), stringResource(Res.string.iptv_settings_backdrop_rose),
                stringResource(Res.string.iptv_settings_backdrop_copper), stringResource(Res.string.iptv_settings_backdrop_graphite),
            ), backgrounds.indexOf(GuideBackdrops.normalize(settings.guideBackdrop)),
                onSelect = { index -> LiveTvPreferences.updateSettings { it.copy(guideBackdrop = backgrounds[index]) } })
            MuiChoiceRow(stringResource(Res.string.iptv_settings_modern_size), null, listOf(
                stringResource(Res.string.iptv_settings_modern_size_compact), stringResource(Res.string.iptv_settings_modern_size_default),
                stringResource(Res.string.iptv_settings_modern_size_large), stringResource(Res.string.iptv_settings_modern_size_xlarge),
            ), interfaceSizes.indexOf(ModernPrefs.size), onSelect = { ModernPrefs.size = interfaceSizes[it] },
                modifier = Modifier.testTag("modern-display-size"))
            MuiSwitchRow(stringResource(Res.string.iptv_settings_modern_flags), null, ModernPrefs.flags,
                { ModernPrefs.flags = !ModernPrefs.flags }, Modifier.testTag("modern-display-flags"))
        }
        item {
            MuiText(stringResource(Res.string.mui_disp_group_list), size = 17, color = Mui.accent, strong = true)
            DisplayToggle(Res.string.mui_disp_counts, settings.showGroupCounts) { s, v -> s.copy(showGroupCounts = v) }
            DisplayToggle(Res.string.mui_set_group_icons, settings.groupIcons) { s, v -> s.copy(groupIcons = v) }
            DisplayToggle(Res.string.mui_disp_by_playlist, settings.groupPlaylistHeadings) { s, v -> s.copy(groupPlaylistHeadings = v) }
        }
        item {
            MuiText(stringResource(Res.string.mui_disp_channel_rows), size = 17, color = Mui.accent, strong = true)
            DisplayToggle(Res.string.mui_disp_numbers, settings.showChannelNumbers) { s, v -> s.copy(showChannelNumbers = v) }
            DisplayToggle(Res.string.mui_disp_logos, settings.showChannelLogos) { s, v -> s.copy(showChannelLogos = v) }
            DisplayToggle(Res.string.mui_disp_names, settings.showChannelNames) { s, v -> s.copy(showChannelNames = v) }
            DisplayToggle(Res.string.livetv_tv_guide_display_times, settings.showProgramTimes) { s, v -> s.copy(showProgramTimes = v) }
            DisplayToggle(Res.string.livetv_tv_guide_display_now_line, settings.showNowLine) { s, v -> s.copy(showNowLine = v) }
        }
        item {
            MuiText(stringResource(Res.string.mui_disp_info_panel), size = 17, color = Mui.accent, strong = true)
            DisplayToggle(Res.string.mui_disp_show_info, settings.showProgramDetails) { s, v -> s.copy(showProgramDetails = v) }
            DisplayToggle(Res.string.mui_disp_poster, settings.showPosters) { s, v -> s.copy(showPosters = v) }
            DisplayToggle(Res.string.mui_disp_24h, settings.use24HourClock) { s, v -> s.copy(use24HourClock = v) }
            DisplayToggle(Res.string.mui_disp_playlist_name, settings.showPlaylistInInfo) { s, v -> s.copy(showPlaylistInInfo = v) }
            if (DesktopGuidePreviewSetting.supported) {
                val on by DesktopGuidePreviewSetting.enabled.collectAsState()
                MuiSwitchRow(stringResource(Res.string.livetv_tv_guide_preview), stringResource(Res.string.livetv_tv_guide_preview_warning),
                    on, { DesktopGuidePreviewSetting.set(!on) })
            }
        }
        item {
            MuiText(stringResource(Res.string.mui_disp_parts), size = 17, color = Mui.accent, strong = true)
            val hidden = settings.guideInfoHidden.split(',').filter { it.isNotBlank() }.toSet()
            listOf(
                "channel" to stringResource(Res.string.mui_disp_part_channel), "tags" to stringResource(Res.string.mui_disp_part_tags),
                "title" to stringResource(Res.string.mui_disp_part_title), "time" to stringResource(Res.string.mui_disp_part_time),
                "left" to stringResource(Res.string.mui_disp_part_left), "category" to stringResource(Res.string.mui_disp_part_category),
                "progress" to stringResource(Res.string.mui_disp_part_progress), "description" to stringResource(Res.string.mui_disp_part_description),
            ).forEach { (key, label) ->
                MuiSwitchRow(label, null, key !in hidden, {
                    val updated = if (key in hidden) hidden - key else hidden + key
                    LiveTvPreferences.updateSettings { it.copy(guideInfoHidden = updated.joinToString(",")) }
                })
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun DisplayToggle(label: StringResource, checked: Boolean, apply: (LiveTvSettings, Boolean) -> LiveTvSettings) {
    MuiSwitchRow(stringResource(label), null, checked, { LiveTvPreferences.updateSettings { apply(it, !checked) } })
}
