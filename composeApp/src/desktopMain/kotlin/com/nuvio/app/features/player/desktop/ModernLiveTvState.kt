package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.features.livetv.model.LiveUserState
import com.nuvio.app.features.livetv.ui.lockedAway
import kotlinx.serialization.Serializable
import java.nio.charset.CharacterCodingException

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
    val sleepOn: Boolean,
    val optionGroups: List<ModernLiveTvGroup>,
    val moreOptionGroups: Boolean,
    val optionGroupPage: Int,
    /** The replayed show, null when live. A replay has a fixed length, so it is sought without the live buffer. */
    val replay: String?,
    val channelKeysSession: Int? = null,
    val channelNumberMatch: ModernLiveTvNumberMatch? = null,
)

@Serializable
internal data class ModernLiveTvNumberMatch(val number: Int, val name: String)

@Serializable
internal data class ModernLiveTvGroup(val token: Int, val name: String, val selected: Boolean)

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

internal enum class ModernLiveTvVerb(val wire: String?, val payload: Boolean = false) {
    PreviousChannel(null), PreviewChannelNumber(null), TuneChannelNumber(null),
    OpenChannels("channels"), OpenBackups("backups"), Close("close"), More("more"),
    Category("category", true), Page("page", true), CategoryPage("categoryPage", true), Tune("tune", true),
    Favorite("favorite"), Record("record"), StartOver("startOver"), GoLive("goLive"), Multiview("multiview"), Style("style"),
    Quick("quick", true), Guide("guide"), Recent("recent"), Remind("remind"), Reload("reload"), Hide("hide"),
    Options("options"), OptionGroup("optionGroup", true), OptionGroupPage("optionGroupPage", true),
    Rename("rename", true), Number("number", true), NewGroup("newGroup", true), Sleep("sleep", true), RecordUntil("recordUntil", true), Sync("sync", true),
}

internal data class ModernLiveTvCommand(val verb: ModernLiveTvVerb, val argument: Int, val text: String? = null)

internal fun parseModernLiveTvCommand(type: String, value: Double): ModernLiveTvCommand? {
    if (!type.startsWith("liveTv:")) return null
    val wire = type.removePrefix("liveTv:")
    val verb = ModernLiveTvVerb.entries.firstOrNull { it.wire == wire.substringBefore(':') } ?: return null
    val textEdit = verb in setOf(ModernLiveTvVerb.Rename, ModernLiveTvVerb.Number, ModernLiveTvVerb.NewGroup)
    if (textEdit != (':' in wire)) return null
    if (!value.isFinite() || value !in 0.0..Int.MAX_VALUE.toDouble() || value != value.toInt().toDouble()) return null
    if (!verb.payload && value != 0.0) return null
    val text = if (textEdit) {
        val hex = wire.substringAfter(':')
        if (hex.length > 768 || hex.length % 2 != 0 || hex.any { it !in '0'..'9' && it !in 'a'..'f' }) return null
        val decoded = try { hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray().decodeToString(throwOnInvalidSequence = true) }
        catch (_: CharacterCodingException) { return null }
        if (decoded.length > 128 || decoded.any(Char::isISOControl)) return null
        decoded.trim()
    } else null
    if (verb == ModernLiveTvVerb.Number && !text.isNullOrEmpty() && (text.toIntOrNull() ?: 0) <= 0) return null
    if (verb == ModernLiveTvVerb.NewGroup && text.isNullOrEmpty()) return null
    return ModernLiveTvCommand(verb, value.toInt(), text)
}

internal fun mayEditModernLiveTvChannel(channel: LiveChannel, owner: Long, activeOwner: Long, present: Boolean,
    user: LiveUserState, settings: LiveTvSettings, unlocked: Set<String>): Boolean =
    owner == activeOwner && present && safeModernLiveTvChannel(channel, user, settings, unlocked) != null
