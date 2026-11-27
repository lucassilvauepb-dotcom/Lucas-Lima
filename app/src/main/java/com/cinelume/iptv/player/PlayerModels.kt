package com.cinelume.iptv.player

import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import com.cinelume.iptv.R
import com.cinelume.iptv.data.remote.CredentialRedactor
import com.cinelume.iptv.domain.model.PlaybackRequest
import com.cinelume.iptv.domain.model.PlaybackVerifiedTelemetry
import com.cinelume.iptv.domain.model.VideoQuality
import com.cinelume.iptv.domain.model.classifyVideoResolution
import com.cinelume.iptv.domain.model.MediaType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

@OptIn(UnstableApi::class)
enum class AspectRatioMode(
    @StringRes val labelRes: Int,
    val media3ResizeMode: Int
) {
    FIT(R.string.player_aspect_fit, AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL(R.string.player_aspect_fill, AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM(R.string.player_aspect_zoom, AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    WIDTH(R.string.player_aspect_width, AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH),
    HEIGHT(R.string.player_aspect_height, AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT);

    fun next(): AspectRatioMode = when (this) {
        FIT -> FILL
        FILL -> ZOOM
        ZOOM -> WIDTH
        WIDTH -> HEIGHT
        HEIGHT -> FIT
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
    val subtitlesDisabled: Boolean = true,
    val verifiedTelemetry: PlaybackVerifiedTelemetry? = null
)

interface CineLumePlayerController {
    val snapshot: StateFlow<PlayerSnapshot>
    val exoPlayer: ExoPlayer?
    fun load(request: PlaybackRequest)
    fun togglePlayPause()
    fun play() { if (!snapshot.value.isPlaying) togglePlayPause() }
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

    @Volatile
    private var currentStreamHeaders: Map<String, String> = emptyMap()

    private val playbackCookieJar = PlaybackCookieJar()

    private val defaultDataSourceFactory: DataSource.Factory by lazy {
        CineLumeMediaSourceConfig.buildDataSourceFactory(
            context = appContext,
            useBrowserFallbackUserAgent = false,
            cookieJar = playbackCookieJar,
            streamHeadersProvider = { currentStreamHeaders }
        )
    }

    private val browserDataSourceFactory: DataSource.Factory by lazy {
        CineLumeMediaSourceConfig.buildDataSourceFactory(
            context = appContext,
            useBrowserFallbackUserAgent = true,
            cookieJar = playbackCookieJar,
            streamHeadersProvider = { currentStreamHeaders }
        )
    }

    private val dynamicDataSourceFactory = DataSource.Factory {
        if (useBrowserFallbackUa) {
            browserDataSourceFactory.createDataSource()
        } else {
            defaultDataSourceFactory.createDataSource()
        }
    }

    private val player: ExoPlayer = ExoPlayer.Builder(appContext)
        .setMediaSourceFactory(CineLumeMediaSourceConfig.buildMediaSourceFactory(dynamicDataSourceFactory))
        .build()

    override val exoPlayer: ExoPlayer = player

    private var lastRequest: PlaybackRequest? = null
    private var attemptPlanner: PlaybackAttemptPlanner? = null
    private var latestVideoWidth: Int = 0
    private var latestVideoHeight: Int = 0
    private var released = false
    private var wantsPlayback = true
    private var hasReachedReady = false

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) hasReachedReady = true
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
            if (playbackState == Player.STATE_READY) {
                refreshVerifiedTelemetry(player.currentTracks)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _snapshot.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                latestVideoWidth = videoSize.width
                latestVideoHeight = videoSize.height
                refreshVerifiedTelemetry(player.currentTracks)
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            extractTracks(tracks)
            refreshVerifiedTelemetry(tracks)
        }

        override fun onPlayerError(error: PlaybackException) {
            val planner = attemptPlanner
            val isUnauthorized = CineLumeMediaSourceConfig.isHttpUnauthorized(error)
            val isForbidden = CineLumeMediaSourceConfig.isHttpForbidden(error)
            when (
                val nextAction = planner?.onFailure(
                    isHttpAccessDenied = isForbidden,
                    isHttpUnauthorized = isUnauthorized
                )
            ) {
                is PlaybackAttemptPlanner.NextAction.Retry -> {
                    val resumePos = if (hasReachedReady) player.currentPosition.coerceAtLeast(0L)
                        else lastRequest?.startPositionMs ?: 0L
                    prepareCandidate(
                        url = nextAction.url,
                        headers = nextAction.headers,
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
        wantsPlayback = true
        hasReachedReady = false
        attemptPlanner = null
        player.stop()
        player.clearMediaItems()
        lastRequest = request
        playbackCookieJar.clear()

        val primaryEndpoint = CredentialRedactor.parseStreamEndpoint(request.streamUrl)
        val mergedPrimaryHeaders = CredentialRedactor.mergeHeaders(
            base = primaryEndpoint.headers,
            override = request.httpHeaders
        )
        val headerLookup = linkedMapOf<String, Map<String, String>>()
        headerLookup[primaryEndpoint.url] = mergedPrimaryHeaders
        val cleanFallbacks = request.fallbackStreamUrls.map { rawFallback ->
            val fbEndpoint = CredentialRedactor.parseStreamEndpoint(rawFallback)
            val fbHeaders = CredentialRedactor.mergeHeaders(
                base = fbEndpoint.headers,
                override = request.fallbackStreamHeaders[rawFallback]
                    ?: request.fallbackStreamHeaders[fbEndpoint.url]
                    ?: emptyMap()
            )
            headerLookup[fbEndpoint.url] = fbHeaders
            fbEndpoint.url
        }

        val planner = PlaybackAttemptPlanner(
            primaryUrl = primaryEndpoint.url,
            fallbackUrls = cleanFallbacks,
            headerMap = headerLookup
        )
        attemptPlanner = planner
        latestVideoWidth = 0
        latestVideoHeight = 0
        _snapshot.update {
            it.copy(
                status = PlaybackStatus.Loading,
                positionMs = request.startPositionMs,
                durationMs = 0L,
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                subtitlesDisabled = true,
                isPlaying = false,
                verifiedTelemetry = null
            )
        }
        val startPos = request.startPositionMs.coerceAtLeast(0L)
        if (planner.currentUrl.isBlank()) {
            _snapshot.update {
                it.copy(
                    status = PlaybackStatus.Error("Endereço de stream inválido"),
                    isPlaying = false
                )
            }
            return
        }
        // Start playback directly via unified OkHttp DataSource without any preflight GET
        // so single-connection IPTV accounts and single-use redirect tokens are never consumed.
        prepareCandidate(
            url = planner.currentUrl,
            headers = planner.currentHeaders,
            useBrowserUa = false,
            startPositionMs = startPos
        )
    }

    private fun prepareCandidate(
        url: String,
        headers: Map<String, String>,
        useBrowserUa: Boolean,
        startPositionMs: Long
    ) {
        val endpoint = CredentialRedactor.parseStreamEndpoint(url)
        currentStreamHeaders = CredentialRedactor.mergeHeaders(endpoint.headers, headers)
        useBrowserFallbackUa = useBrowserUa
        latestVideoWidth = 0
        latestVideoHeight = 0
        _snapshot.update {
            it.copy(
                status = PlaybackStatus.Loading,
                isPlaying = false,
                verifiedTelemetry = null
            )
        }
        if (released) return
        val cleanPath = endpoint.url.substringBefore('?').lowercase(Locale.ROOT)
        val mediaItemBuilder = Media3Item.Builder().setUri(endpoint.url)
        when {
            cleanPath.endsWith(".m3u8") -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            cleanPath.endsWith(".mpd") -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
        }
        val position = if (lastRequest?.mediaType == MediaType.LIVE_CHANNEL) C.TIME_UNSET
            else startPositionMs.coerceAtLeast(0L)
        player.setMediaItem(mediaItemBuilder.build(), position)
        player.prepare()
        player.playWhenReady = wantsPlayback
    }

    override fun togglePlayPause() {
        if (wantsPlayback) pause() else play()
    }

    override fun play() {
        if (released) return
        if (_snapshot.value.status is PlaybackStatus.Error) {
            retry()
            return
        }
        wantsPlayback = true
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
        player.play()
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
        playbackCookieJar.clear()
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

    private fun refreshVerifiedTelemetry(tracks: Tracks) {
        var selectedVideoFormat: Format? = null
        var selectedAudioFormat: Format? = null
        tracks.groups.forEach { group ->
            for (i in 0 until group.length) {
                if (group.isTrackSelected(i)) {
                    val format = group.getTrackFormat(i)
                    when (group.type) {
                        C.TRACK_TYPE_VIDEO -> if (selectedVideoFormat == null) selectedVideoFormat = format
                        C.TRACK_TYPE_AUDIO -> if (selectedAudioFormat == null) selectedAudioFormat = format
                    }
                }
            }
        }
        val widthPx = if (latestVideoWidth > 0) latestVideoWidth else (selectedVideoFormat?.width ?: 0).coerceAtLeast(0)
        val heightPx = if (latestVideoHeight > 0) latestVideoHeight else (selectedVideoFormat?.height ?: 0).coerceAtLeast(0)
        val verifiedQuality = classifyVideoResolution(widthPx, heightPx)
        val hdrFormat = detectHdrFromFormat(selectedVideoFormat)
        val audioLabel = formatAudioTelemetryLabel(selectedAudioFormat)
        val formatTag = inferContainerTag(lastRequest?.streamUrl.orEmpty())
        val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L

        if (verifiedQuality == VideoQuality.UNKNOWN && hdrFormat == null && audioLabel == null && durationMs <= 0L) {
            return
        }

        _snapshot.update { state ->
            val prev = state.verifiedTelemetry
            val unchanged = prev != null &&
                prev.verifiedQuality == verifiedQuality &&
                prev.widthPx == widthPx &&
                prev.heightPx == heightPx &&
                prev.hdrFormat == hdrFormat &&
                prev.verifiedAudioLabel == audioLabel &&
                prev.verifiedFormatTag == formatTag &&
                prev.durationMs == durationMs
            if (unchanged) {
                state
            } else {
                state.copy(
                    verifiedTelemetry = PlaybackVerifiedTelemetry(
                        verifiedQuality = verifiedQuality,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        hdrFormat = hdrFormat,
                        verifiedAudioLabel = audioLabel,
                        verifiedFormatTag = formatTag,
                        durationMs = durationMs,
                        verifiedAtMs = prev?.verifiedAtMs ?: System.currentTimeMillis()
                    )
                )
            }
        }
    }

    private fun detectHdrFromFormat(format: Format?): String? {
        format ?: return null
        val mime = format.sampleMimeType.orEmpty().lowercase(Locale.ROOT)
        val codecs = format.codecs.orEmpty().lowercase(Locale.ROOT)
        if (mime == MimeTypes.VIDEO_DOLBY_VISION || codecs.startsWith("dvhe") || codecs.startsWith("dvh1")) {
            return "Dolby Vision"
        }
        return when (format.colorInfo?.colorTransfer) {
            C.COLOR_TRANSFER_ST2084 -> "HDR10"
            C.COLOR_TRANSFER_HLG -> "HLG"
            else -> null
        }
    }

    private fun formatAudioTelemetryLabel(format: Format?): String? {
        format ?: return null
        val lang = format.language?.trim()?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotBlank() && it != "und" }
            ?.let {
                when (it) {
                    "por", "pt", "pt-br" -> "PT"
                    "eng", "en" -> "EN"
                    "spa", "es" -> "ES"
                    else -> it.uppercase(Locale.ROOT)
                }
            }
        val channels = when {
            format.channelCount >= 8 -> "7.1"
            format.channelCount >= 6 -> "5.1"
            format.channelCount == 2 -> "2.0"
            format.channelCount == 1 -> "Mono"
            else -> null
        }
        val codec = when (format.sampleMimeType?.lowercase(Locale.ROOT)) {
            MimeTypes.AUDIO_E_AC3_JOC -> "Atmos"
            MimeTypes.AUDIO_E_AC3 -> "E-AC3"
            MimeTypes.AUDIO_AC3 -> "AC3"
            MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD -> "DTS"
            MimeTypes.AUDIO_AAC -> "AAC"
            MimeTypes.AUDIO_OPUS -> "Opus"
            else -> null
        }
        return listOfNotNull(lang, channels, codec)
            .takeIf { it.isNotEmpty() }
            ?.joinToString(" • ")
    }

    private fun inferContainerTag(rawUrl: String): String? {
        val clean = CredentialRedactor.parseStreamEndpoint(rawUrl).url
            .substringBefore('?')
            .lowercase(Locale.ROOT)
        return when {
            clean.endsWith(".m3u8") -> "HLS"
            clean.endsWith(".mpd") -> "DASH"
            clean.endsWith(".mkv") -> "MKV"
            clean.endsWith(".mp4") -> "MP4"
            clean.endsWith(".ts") -> "MPEG-TS"
            else -> null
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
