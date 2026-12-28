package com.nuvio.app.features.livetv.ui

import com.nuvio.app.features.livetv.model.ChannelGroup
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.features.livetv.model.OpenGroup
import com.nuvio.app.features.livetv.sync.LiveTvDriveHttp

/** Where Live TV opens (Live TV display > Open Live TV on tab, Open on group). */
internal object LiveTvOpening {
    private const val LastTabKey = "live_tv_last_tab"

    /** Whether opening Live TV goes straight to the guide. Only the Modern Interface has the two as tabs. */
    fun startsOnGuide(settings: LiveTvSettings): Boolean =
        platformLiveTvModernChrome != null && startsOnGuide(settings.openLiveTvTab, lastTab())

    fun startsOnGuide(choice: String, last: String?): Boolean = when (choice) {
        "guide" -> true
        "last" -> last != "channels"
        else -> false
    }

    /** The tab last used, kept on this device only. */
    fun rememberTab(guide: Boolean) {
        runCatching { LiveTvDriveHttp.putString(LastTabKey, if (guide) "guide" else "channels") }
    }

    private fun lastTab(): String? = runCatching { LiveTvDriveHttp.getString(LastTabKey) }.getOrNull()

    /** The group to open on. Null: the screen's own first group. */
    fun group(choice: OpenGroup, last: () -> String?): String? = when (choice) {
        OpenGroup.LAST -> last()
        OpenGroup.FAVORITES -> ChannelGroup.FAVORITES
        OpenGroup.DEFAULT -> null
    }
}
