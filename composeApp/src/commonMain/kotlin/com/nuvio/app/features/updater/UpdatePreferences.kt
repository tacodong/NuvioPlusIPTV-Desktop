package com.nuvio.app.features.updater

import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.data.MobileSetupSettings
import com.nuvio.app.features.livetv.data.PrefValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class UpdatePreferences(versionName: String = AppUpdaterPlatform.currentVersionName) {
    private val storedChannel = UpdateChannel.fromStoredValue(AppUpdaterPlatform.getUpdateChannel())
    private val singleChannel = AppUpdaterPlatform.hasSingleUpdateChannel
    private val defaultChannel = if (singleChannel) {
        UpdateChannel.ALL_RELEASES
    } else {
        storedChannel ?: UpdateChannel.defaultForVersion(versionName)
    }
    private val _channel = MutableStateFlow(defaultChannel)
    val channel = _channel.asStateFlow()

    init {
        if (AppUpdaterPlatform.isSupported && (storedChannel == null || storedChannel != defaultChannel)) {
            AppUpdaterPlatform.setUpdateChannel(_channel.value.storedValue)
        }
    }

    fun setChannel(channel: UpdateChannel) {
        val selectedChannel = if (singleChannel) UpdateChannel.ALL_RELEASES else channel
        if (_channel.value == selectedChannel) return
        AppUpdaterPlatform.setUpdateChannel(selectedChannel.storedValue)
        AppUpdaterPlatform.setIgnoredTag(null)
        _channel.value = selectedChannel
        // Startup also stores a channel. Only a deliberate selection should initialize an
        // account whose setup otherwise contains nothing but first-run defaults.
        LiveTvPreferences.edit { it[MobileSetupSettings.CHOSE_UPDATE_CHANNEL] = PrefValue.Bool(true) }
    }

    fun reloadAfterRestore() {
        val restored = if (singleChannel) UpdateChannel.ALL_RELEASES
            else UpdateChannel.fromStoredValue(AppUpdaterPlatform.getUpdateChannel()) ?: return
        if (_channel.value != restored) {
            AppUpdaterPlatform.setIgnoredTag(null)
            _channel.value = restored
        }
    }

    companion object {
        val shared by lazy { UpdatePreferences() }
    }
}
