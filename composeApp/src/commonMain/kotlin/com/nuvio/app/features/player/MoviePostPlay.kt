package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.player.skip.NextEpisodeThresholdMode
import com.nuvio.app.features.player.skip.PlayerNextEpisodeRules
import com.nuvio.app.features.player.skip.SkipInterval
import kotlin.math.ceil

internal fun moviePostPlayPosition(
    durationMs: Long,
    intervals: List<SkipInterval>,
    tailMode: NextEpisodeThresholdMode,
    tailPercent: Float,
    tailMinutes: Float,
): Long {
    val valid = intervals.filter {
        it.startTime >= 0 && it.endTime.isFinite() && it.endTime > it.startTime && it.startTime * 1000 < durationMs
    }
    val credits = valid.filter {
        (it.type == "movie-credits" ||
            (it.type in PlayerNextEpisodeRules.OUTRO_SEGMENT_TYPES && it.startTime * 1000 >= durationMs / 2.0)) &&
            it.endTime * 1000 <= durationMs + 1_000
    }
    val firstCredits = credits.minOfOrNull { it.startTime }
    val scenes = valid.filter { it.type == "post-credits" && (firstCredits == null || it.startTime >= firstCredits) }
    if (scenes.isNotEmpty()) return (scenes.maxOf { it.endTime } * 1000).toLong().coerceAtMost(durationMs)
    if (credits.isEmpty()) return ceil(durationMs * 0.96).toLong()
    val end = (credits.maxOf { it.endTime } * 1000).toLong()
    val tail = when (tailMode) {
        NextEpisodeThresholdMode.PERCENTAGE -> ((1 - tailPercent.coerceIn(97f, 100f) / 100.0) * durationMs).toLong()
        NextEpisodeThresholdMode.MINUTES_BEFORE_END -> (tailMinutes.coerceIn(0f, 3.5f) * 60_000).toLong()
    }
    return if (durationMs - end > tail) (durationMs - tail).coerceAtLeast(end)
    else (credits.minOf { it.startTime } * 1000).toLong()
}

@Composable
internal fun PlayerScreenRuntime.BindMoviePostPlay() {
    val enabled = playerSettingsUiState.postPlayRecommendationsEnabled && parentMetaType.equals("movie", true) &&
        activeEpisodeNumber == null && !isLiveTv && args.onOpenRecommendation != null
    val snapshot = playbackSnapshot
    val duration = snapshot.durationMs
    val trigger = if (duration > 0 && enabled) moviePostPlayPosition(duration, skipIntervals,
        playerSettingsUiState.nextEpisodeThresholdMode, playerSettingsUiState.nextEpisodeThresholdPercent,
        playerSettingsUiState.nextEpisodeThresholdMinutesBeforeEnd) else Long.MAX_VALUE
    val prefetch = enabled && (snapshot.isEnded || (duration > 0 && snapshot.positionMs >= trigger - duration / 20))
    LaunchedEffect(prefetch, parentMetaId, profileId) {
        if (!prefetch) return@LaunchedEffect
        val id = parentMetaId
        postPlayMovieRecommendation = MetaDetailsRepository.movieRecommendations(id).firstOrNull {
            it.type.equals("movie", true) && it.id != id && it.id != playerMeta?.id
        }
    }
    val shouldShow = enabled && !postPlayMovieDismissed && initialLoadCompleted &&
        errorMessage == null && scrubbingPositionMs == null && (snapshot.isEnded || snapshot.positionMs >= trigger)
    LaunchedEffect(shouldShow) { showMovieRecommendation = shouldShow }
}
