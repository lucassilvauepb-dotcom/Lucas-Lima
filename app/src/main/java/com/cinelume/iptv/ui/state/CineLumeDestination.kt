package com.cinelume.iptv.ui.state

import com.cinelume.iptv.domain.model.PlaybackRequest

sealed interface CineLumeDestination {
    data object Home : CineLumeDestination

    data class Details(
        val mediaId: String
    ) : CineLumeDestination

    data class Player(
        val request: PlaybackRequest
    ) : CineLumeDestination

    data object Sources : CineLumeDestination
    data object Profiles : CineLumeDestination
    data object EpgGuide : CineLumeDestination
    data object History : CineLumeDestination
    data object TvSearch : CineLumeDestination
    data object TmdbSettings : CineLumeDestination
}
