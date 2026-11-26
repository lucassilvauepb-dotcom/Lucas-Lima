package com.cinelume.iptv.player

import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import com.cinelume.iptv.R
import com.cinelume.iptv.domain.model.PlaybackRequest
import com.cinelume.iptv.domain.model.MediaType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(UnstableApi::class)
enum class AspectRatioMode(
    @StringRes val labelRes: Int,
    val media3ResizeMode: Int
) {
    FIT(R.string.player_aspect_fit, AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL(R.string.player_aspect_fill, AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM(R.string.player_aspect_zoom, AspectRatioFrameLayout.RESIZE_MODE_ZOOM);

    fun next(): AspectRatioMode = when (this) {
        FIT -> FILL
        FILL -> ZOOM
        ZOOM -> FIT
    }
}

data class TrackChoice(
    val id: String,
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean
)

sealed interface PlaybackStatus {
    data object Loading : PlaybackStatus
    data object Buffering : PlaybackStatus
    data object Ready : PlaybackStatus
    data class Error(val detail: String) : PlaybackStatus
}

data class PlayerSnapshot(
    val status: PlaybackStatus = PlaybackStatus.Loading,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val audioTracks: List<TrackChoice> = emptyList(),
    val subtitleTracks: List<TrackChoice> = emptyList(),
    val subtitlesDisabled: Boolean = true
)

interface CineLumePlayerController {
    val snapshot: StateFlow<PlayerSnapshot>
    val exoPlayer: ExoPlayer?
    fun load(request: PlaybackRequest)
    fun togglePlayPause()
    fun pause()
    fun seekBy(deltaMs: Long)
    fun seekTo(positionMs: Long)
    fun retry()
    fun cycleAspectRatio()
    fun selectAudioTrack(choice: TrackChoice)
    fun selectSubtitleTrack(choice: TrackChoice?)
    fun syncProgress()
    fun release()
}

@OptIn(UnstableApi::class)
class Media3PlayerController(
    context: Context
) : CineLumePlayerController {

    private val appContext = context.applicationContext

    private val _snapshot = MutableStateFlow(PlayerSnapshot())
    override val snapshot: StateFlow<PlayerSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var useBrowserFallbackUa: Boolean = false

    private val defaultDataSourceFactory: DataSource.Factory by lazy {
        CineLumeMediaSourceConfig.buildDataSourceFactory(appContext, useBrowserFallbackUserAgent = false)
    }

    private val browserDataSourceFactory: DataSource.Factory by lazy {
        CineLumeMediaSourceConfig.buildDataSourceFactory(appContext, useBrowserFallbackUserAgent = true)
    }

    private val dynamicDataSourceFactory = DataSource.Factory {
        if (useBrowserFallbackUa) {
            browserDataSourceFactory.createDataSource()
        } else {
            defaultDataSourceFactory.createDataSource()
        }
    }

    private val player: ExoPlayer = ExoPlayer.Builder(appContext)
        .setMediaSourceFactory(DefaultMediaSourceFactory(dynamicDataSourceFactory))
        .build()

    override val exoPlayer: ExoPlayer = player

    private var lastRequest: PlaybackRequest? = null
    private var attemptPlanner: PlaybackAttemptPlanner? = null
    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var preflightJob: Job? = null
    private var released = false
    private var wantsPlayback = true

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val status = when (playbackState) {
                Player.STATE_IDLE -> PlaybackStatus.Loading
                Player.STATE_BUFFERING -> PlaybackStatus.Buffering
                Player.STATE_READY -> PlaybackStatus.Ready
                Player.STATE_ENDED -> PlaybackStatus.Ready
                else -> PlaybackStatus.Loading
            }
            _snapshot.update { state ->
                state.copy(
                    status = if (state.status is PlaybackStatus.Error && playbackState == Player.STATE_IDLE) {
                        state.status
                    } else {
                        status
                    },
                    isPlaying = player.isPlaying,
                    positionMs = player.currentPosition.coerceAtLeast(0L),
                    durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: state.durationMs
                )
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _snapshot.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onTracksChanged(tracks: Tracks) {
            extractTracks(tracks)
        }

        override fun onPlayerError(error: PlaybackException) {
            val planner = attemptPlanner
            val isAccessDenied = CineLumeMediaSourceConfig.isHttpForbiddenOrUnauthorized(error)
            when (val nextAction = planner?.onFailure(isAccessDenied)) {
                is PlaybackAttemptPlanner.NextAction.Retry -> {
                    val resumePos = player.currentPosition.coerceAtLeast(lastRequest?.startPositionMs ?: 0L)
                    prepareCandidate(
                        url = nextAction.url,
                        useBrowserUa = nextAction.useBrowserUserAgent,
                        startPositionMs = resumePos
                    )
                }
                PlaybackAttemptPlanner.NextAction.Exhausted, null -> {
                    val friendlyMessage = CineLumeMediaSourceConfig.formatPlaybackErrorDetail(error)
                    _snapshot.update {
                        it.copy(
                            status = PlaybackStatus.Error(friendlyMessage),
                            isPlaying = false
                        )
                    }
                }
            }
        }
    }

    init {
        player.addListener(listener)
        player.playWhenReady = true
    }

    override fun load(request: PlaybackRequest) {
        if (released) return
        preflightJob?.cancel()
        wantsPlayback = true
        attemptPlanner = null
        player.stop()
        player.clearMediaItems()
        lastRequest = request
        val planner = PlaybackAttemptPlanner(
            primaryUrl = request.streamUrl,
            fallbackUrls = request.fallbackStreamUrls
        )
        attemptPlanner = planner
        _snapshot.update {
            it.copy(
                status = PlaybackStatus.Loading,
                positionMs = request.startPositionMs,
                durationMs = 0L,
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                subtitlesDisabled = true,
                isPlaying = false
            )
        }
        val startPos = request.startPositionMs.coerceAtLeast(0L)
        preflightJob = controllerScope.launch {
            val defaultUa = CineLumeMediaSourceConfig.defaultMedia3UserAgent(appContext)
            when (val resolution = StreamUrlProber.resolvePlayableAttempt(planner, defaultUa)) {
                is StreamUrlProber.ProbeResolution.Ready -> {
                    prepareCandidate(
                        url = resolution.url,
                        useBrowserUa = resolution.useBrowserUserAgent,
                        startPositionMs = startPos
                    )
                }
                is StreamUrlProber.ProbeResolution.Failed -> {
                    val detail = when (resolution.httpCode) {
                        401 -> "Autenticação recusada (HTTP 401)"
                        403 -> "Acesso recusado pelo servidor (HTTP 403)"
                        404, 410 -> "Stream não encontrado (HTTP ${resolution.httpCode})"
                        in 500..599 -> "Servidor de mídia indisponível (HTTP ${resolution.httpCode})"
                        else -> "Stream indisponível no momento"
                    }
                    _snapshot.update {
                        it.copy(
                            status = PlaybackStatus.Error(detail),
                            isPlaying = false
                        )
                    }
                }
            }
        }
    }

    private fun prepareCandidate(
        url: String,
        useBrowserUa: Boolean,
        startPositionMs: Long
    ) {
        useBrowserFallbackUa = useBrowserUa
        _snapshot.update {
            it.copy(
                status = PlaybackStatus.Loading,
                isPlaying = false
            )
        }
        if (released) return
        val mediaItem = Media3Item.fromUri(url)
        val position = if (lastRequest?.mediaType == MediaType.LIVE_CHANNEL) C.TIME_UNSET
            else startPositionMs.coerceAtLeast(0L)
        player.setMediaItem(mediaItem, position)
        player.prepare()
        player.playWhenReady = wantsPlayback
    }

    override fun togglePlayPause() {
        if (wantsPlayback) {
            wantsPlayback = false
            player.pause()
        } else {
            wantsPlayback = true
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.play()
        }
        syncProgress()
    }

    override fun pause() {
        if (released) return
        wantsPlayback = false
        player.pause()
        syncProgress()
    }

    override fun seekBy(deltaMs: Long) {
        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        val target = (player.currentPosition + deltaMs).coerceIn(0L, duration)
        player.seekTo(target)
        syncProgress()
    }

    override fun seekTo(positionMs: Long) {
        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        player.seekTo(positionMs.coerceIn(0L, duration))
        syncProgress()
    }

    override fun retry() {
        val request = lastRequest ?: return
        val resumePos = player.currentPosition.coerceAtLeast(request.startPositionMs)
        load(request.copy(startPositionMs = resumePos))
    }

    override fun cycleAspectRatio() {
        _snapshot.update { it.copy(aspectRatioMode = it.aspectRatioMode.next()) }
    }

    override fun selectAudioTrack(choice: TrackChoice) {
        val group = player.currentTracks.groups.getOrNull(choice.groupIndex) ?: return
        if (group.type != C.TRACK_TYPE_AUDIO || choice.trackIndex !in 0 until group.length ||
            !group.isTrackSupported(choice.trackIndex)) return
        val updatedParams = player.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, choice.trackIndex))
            .build()
        player.trackSelectionParameters = updatedParams
        extractTracks(player.currentTracks)
    }

    override fun selectSubtitleTrack(choice: TrackChoice?) {
        val builder = player.trackSelectionParameters.buildUpon()
        if (choice == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val group = player.currentTracks.groups.getOrNull(choice.groupIndex) ?: return
            if (group.type != C.TRACK_TYPE_TEXT || choice.trackIndex !in 0 until group.length ||
                !group.isTrackSupported(choice.trackIndex)) return
            builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, choice.trackIndex))
        }
        player.trackSelectionParameters = builder.build()
        _snapshot.update { it.copy(subtitlesDisabled = choice == null) }
        extractTracks(player.currentTracks)
    }

    override fun syncProgress() {
        if (released || player.mediaItemCount == 0) return
        _snapshot.update { state ->
            state.copy(
                isPlaying = player.isPlaying,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: state.durationMs
            )
        }
    }

    override fun release() {
        if (released) return
        released = true
        preflightJob?.cancel()
        controllerScope.cancel()
        player.removeListener(listener)
        player.release()
    }

    private fun extractTracks(tracks: Tracks) {
        val audio = mutableListOf<TrackChoice>()
        val subtitles = mutableListOf<TrackChoice>()
        tracks.groups.forEachIndexed { groupIdx, group ->
            for (trackIdx in 0 until group.length) {
                if (!group.isTrackSupported(trackIdx)) continue
                val format = group.getTrackFormat(trackIdx)
                val lang = format.language?.uppercase(Locale.ROOT) ?: "UND"
                val label = format.label ?: lang
                val selected = group.isTrackSelected(trackIdx)
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> audio += TrackChoice(
                        id = "audio_${groupIdx}_$trackIdx",
                        label = "$label (${format.channelCount.coerceAtLeast(2)}ch)",
                        groupIndex = groupIdx,
                        trackIndex = trackIdx,
                        isSelected = selected
                    )
                    C.TRACK_TYPE_TEXT -> subtitles += TrackChoice(
                        id = "sub_${groupIdx}_$trackIdx",
                        label = label,
                        groupIndex = groupIdx,
                        trackIndex = trackIdx,
                        isSelected = selected
                    )
                }
            }
        }
        _snapshot.update { state ->
            state.copy(
                audioTracks = audio,
                subtitleTracks = subtitles,
                subtitlesDisabled = subtitles.none { it.isSelected }
            )
        }
    }
}

/**
 * Lightweight controller used strictly in JVM Robolectric test environments
 * where hardware MediaCodec decoders are unavailable.
 */
class RobolectricFallbackPlayerController : CineLumePlayerController {
    private val _snapshot = MutableStateFlow(
        PlayerSnapshot(
            status = PlaybackStatus.Ready,
            isPlaying = true,
            positionMs = 0L,
            durationMs = 734_000L,
            audioTracks = listOf(
                TrackChoice("audio_pt", "Português (BR) • Stereo", 0, 0, true),
                TrackChoice("audio_en", "English • Original", 0, 1, false)
            ),
            subtitleTracks = listOf(
                TrackChoice("sub_pt", "Português (BR)", 1, 0, false)
            ),
            subtitlesDisabled = true
        )
    )
    override val snapshot: StateFlow<PlayerSnapshot> = _snapshot.asStateFlow()
    override val exoPlayer: ExoPlayer? = null

    override fun load(request: PlaybackRequest) {
        _snapshot.update {
            it.copy(
                status = PlaybackStatus.Ready,
                isPlaying = true,
                positionMs = request.startPositionMs
            )
        }
    }

    override fun togglePlayPause() {
        _snapshot.update { it.copy(isPlaying = !it.isPlaying) }
    }

    override fun pause() {
        _snapshot.update { it.copy(isPlaying = false) }
    }

    override fun seekBy(deltaMs: Long) {
        _snapshot.update { state ->
            val target = (state.positionMs + deltaMs).coerceIn(0L, state.durationMs.coerceAtLeast(1L))
            state.copy(positionMs = target)
        }
    }

    override fun seekTo(positionMs: Long) {
        _snapshot.update { state ->
            state.copy(positionMs = positionMs.coerceIn(0L, state.durationMs.coerceAtLeast(1L)))
        }
    }

    override fun retry() {
        _snapshot.update { it.copy(status = PlaybackStatus.Ready, isPlaying = true) }
    }

    override fun cycleAspectRatio() {
        _snapshot.update { it.copy(aspectRatioMode = it.aspectRatioMode.next()) }
    }

    override fun selectAudioTrack(choice: TrackChoice) {
        _snapshot.update { state ->
            state.copy(audioTracks = state.audioTracks.map { it.copy(isSelected = it.id == choice.id) })
        }
    }

    override fun selectSubtitleTrack(choice: TrackChoice?) {
        _snapshot.update { state ->
            state.copy(
                subtitlesDisabled = choice == null,
                subtitleTracks = state.subtitleTracks.map { it.copy(isSelected = choice != null && it.id == choice.id) }
            )
        }
    }

    override fun syncProgress() = Unit
    override fun release() = Unit
}

object PlayerControllerFactory {
    fun create(context: Context): CineLumePlayerController {
        return if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            RobolectricFallbackPlayerController()
        } else {
            Media3PlayerController(context)
        }
    }
}

fun formatTimecode(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1_000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}
