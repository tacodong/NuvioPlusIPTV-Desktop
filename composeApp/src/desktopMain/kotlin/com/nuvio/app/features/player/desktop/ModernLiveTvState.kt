package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.features.livetv.model.LiveUserState
import com.nuvio.app.features.livetv.ui.lockedAway
import kotlinx.serialization.Serializable

@Serializable
internal data class ModernLiveTvState(
    val enabled: Boolean,
    val openPanel: String,
    val revision: Int,
    val style: String,
    val accent: String,
    val card: String,
    val background: String,
    val channel: ModernLiveTvRow?,
    val labels: Map<String, String>,
    val actions: Set<String>,
    val quick: List<ModernLiveTvRow>,
    val tabs: List<ModernLiveTvTab>,
    val rows: List<ModernLiveTvRow>,
    val page: Int,
    val pageSize: Int,
    val selectedCategory: Int,
    val score: String?,
    val goal: List<String>?,
    val keepOpen: Boolean,
    val categoryPage: Int,
    val moreCategories: Boolean,
    val quickTabs: List<ModernLiveTvTab>,
    val selectedQuick: Int,
    val rowCount: Int,
    val timeLeft: String?,
)

@Serializable
internal data class ModernLiveTvTab(val title: String, val token: Int)

@Serializable
internal data class ModernLiveTvRow(
    val token: Int,
    val number: Int,
    val name: String,
    val logo: String?,
    val now: String?,
    val next: String?,
    val times: String?,
    val nextTime: String?,
    val startTime: String?,
    val progress: Float,
    val description: String?,
    val quality: String?,
    val heading: String? = null,
    val playing: Boolean = false,
)

internal const val LIVE_TV_PAGE_SIZE = 24
internal fun <T> List<T>.modernLiveTvPage(index: Int): List<T> {
    if (index < 0 || index > lastIndex / LIVE_TV_PAGE_SIZE || isEmpty()) return emptyList()
    val start = index * LIVE_TV_PAGE_SIZE
    return subList(start, start + minOf(size - start, LIVE_TV_PAGE_SIZE))
}

internal fun <T> List<T>.modernLiveTvWindow(offset: Int): List<T> =
    if (offset !in indices) emptyList() else subList(offset, offset + minOf(size - offset, LIVE_TV_PAGE_SIZE))

internal fun safeModernLiveTvChannel(channel: LiveChannel, user: LiveUserState, settings: LiveTvSettings, unlocked: Set<String>) =
    channel.takeUnless { lockedAway(it, user, settings, unlocked) }

internal enum class ModernLiveTvVerb(val wire: String, val payload: Boolean = false) {
    OpenChannels("channels"), OpenBackups("backups"), Close("close"), More("more"),
    Category("category", true), Page("page", true), CategoryPage("categoryPage", true), Tune("tune", true),
    Favorite("favorite"), Record("record"), StartOver("startOver"), GoLive("goLive"), Multiview("multiview"), Style("style"),
    Quick("quick", true), Guide("guide"), Recent("recent"), Remind("remind"), Reload("reload"), Hide("hide"),
    Options("options"), Sleep("sleep", true), RecordUntil("recordUntil", true), Sync("sync", true),
}

internal data class ModernLiveTvCommand(val verb: ModernLiveTvVerb, val argument: Int)

internal fun parseModernLiveTvCommand(type: String, value: Double): ModernLiveTvCommand? {
    if (!type.startsWith("liveTv:")) return null
    val verb = ModernLiveTvVerb.entries.firstOrNull { it.wire == type.removePrefix("liveTv:") } ?: return null
    if (!value.isFinite() || value !in 0.0..Int.MAX_VALUE.toDouble() || value != value.toInt().toDouble()) return null
    if (!verb.payload && value != 0.0) return null
    return ModernLiveTvCommand(verb, value.toInt())
}
