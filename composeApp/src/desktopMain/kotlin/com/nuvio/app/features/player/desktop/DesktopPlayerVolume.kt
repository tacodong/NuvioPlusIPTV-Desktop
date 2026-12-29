package com.nuvio.app.features.player.desktop

internal const val DESKTOP_PLAYER_MAX_VOLUME_LEVEL = 2f

internal fun Float.coerceDesktopPlayerVolumeLevel(): Float =
    coerceIn(0f, DESKTOP_PLAYER_MAX_VOLUME_LEVEL)

internal fun desktopOutputVolume(level: Float, gainDb: Int): Float =
    // mpv's loudness is its volume cubed, so a change of [gainDb] is a third as large a step of the volume.
    (level * Math.pow(10.0, gainDb.coerceIn(-12, 6) / 60.0).toFloat()).coerceDesktopPlayerVolumeLevel()

internal fun resolveDesktopPlayerVolumeLevel(
    requestedLevel: Float?,
    currentLevel: Float?,
    rememberedLevel: Float,
): Float =
    (requestedLevel ?: currentLevel ?: rememberedLevel).coerceDesktopPlayerVolumeLevel()

/**
 * The player's mute button. Changing channel starts a new native player and controls page, so the
 * mute is kept here and applied to the next one too.
 */
internal class DesktopPlayerMute {
    private var muted = false

    /** Mute or unmute. A fresh controls page doesn't know the old volume, so unmuting goes back to [remembered]. */
    fun onToggled(level: Float, remembered: Float): Float {
        val wasMuted = muted
        muted = level <= 0f
        return if (!muted && wasMuted && remembered > 0f) remembered else level
    }

    /** The slider or volume keys: any volume chosen that way ends the mute. */
    fun onVolumeChosen() {
        muted = false
    }

    fun startLevel(remembered: Float): Float = if (muted) 0f else remembered
}
