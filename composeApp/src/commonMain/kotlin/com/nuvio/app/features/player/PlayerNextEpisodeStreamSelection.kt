package com.nuvio.app.features.player

import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.StreamsUiState

internal sealed interface NextEpisodeStreamSelectionDecision {
    data class Selected(val stream: StreamItem) : NextEpisodeStreamSelectionDecision
    data object Waiting : NextEpisodeStreamSelectionDecision
    data object ManualSelection : NextEpisodeStreamSelectionDecision
}

internal class NextEpisodeStreamSelectionCoordinator(
    selectAfterDelay: (List<StreamItem>) -> StreamItem?,
    private val selectPreferred: (List<StreamItem>) -> StreamItem?,
    private val orderStreams: (List<AddonStreamGroup>) -> List<StreamItem> = { groups -> groups.flatMap { it.streams } },
    /** True while a source that should get the first chance has not answered yet. */
    private val holdSelection: (StreamsUiState) -> Boolean = { false },
    private val selectFinal: (List<AddonStreamGroup>, Boolean) -> StreamItem? =
        { groups, _ -> selectAfterDelay(orderStreams(groups)) },
) {
    private var selectionDelayElapsed = false
    private var timeIsUp = false

    fun onStreamsChanged(state: StreamsUiState): NextEpisodeStreamSelectionDecision = decide(state)

    /** [timeIsUp]: a wait the user set has run out, so nothing is held back any more. */
    fun onSelectionDelayElapsed(
        state: StreamsUiState,
        timeIsUp: Boolean = false,
    ): NextEpisodeStreamSelectionDecision {
        selectionDelayElapsed = true
        this.timeIsUp = timeIsUp
        return decide(state)
    }

    private fun decide(state: StreamsUiState): NextEpisodeStreamSelectionDecision {
        val isLoading = state.isAnyLoading || state.groups.any { it.isLoading }
        val selected = when {
            isLoading && !timeIsUp && holdSelection(state) -> null
            selectionDelayElapsed || !isLoading -> selectFinal(state.groups, timeIsUp)
            else -> selectPreferred(orderStreams(state.groups))
        }
        return when {
            selected != null -> NextEpisodeStreamSelectionDecision.Selected(selected)
            isLoading -> NextEpisodeStreamSelectionDecision.Waiting
            else -> NextEpisodeStreamSelectionDecision.ManualSelection
        }
    }
}
