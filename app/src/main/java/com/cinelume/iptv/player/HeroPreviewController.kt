package com.cinelume.iptv.player

import android.content.Context
import android.os.Build
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.cinelume.iptv.R
import com.cinelume.iptv.data.AuthorizedDemoStreams
import com.cinelume.iptv.domain.model.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface HeroPreviewStatus {
    data object Idle : HeroPreviewStatus
    data object WaitingDwell : HeroPreviewStatus
    data object Preparing : HeroPreviewStatus
    data object FirstFrameRendered : HeroPreviewStatus
    data object Failed : HeroPreviewStatus
}

data class HeroPreviewUiSnapshot(
    val activeMediaId: String? = null,
    val generation: Long = 0L,
    val status: HeroPreviewStatus = HeroPreviewStatus.Idle,
    val exoPlayer: ExoPlayer? = null
) {
    fun shouldAttachSurfaceFor(mediaId: String): Boolean =
        activeMediaId == mediaId &&
            (status is HeroPreviewStatus.Preparing || status is HeroPreviewStatus.FirstFrameRendered)

    fun shouldShowVideoFor(mediaId: String): Boolean =
        activeMediaId == mediaId && status is HeroPreviewStatus.FirstFrameRendered
}

interface HeroPreviewBackend {
    val exoPlayer: ExoPlayer?
    fun prepareAndPlay(
        streamUrl: String,
        generation: Long,
        onFirstFrameRendered: (Long) -> Unit,
        onPlaybackFailed: (Long) -> Unit
    )
    fun stopAndClear()
    fun release()
}

@OptIn(UnstableApi::class)
class Media3HeroPreviewBackend(
    context: Context
) : HeroPreviewBackend {

    private val appContext = context.applicationContext

    @Volatile
    private var useBrowserFallbackUa: Boolean = false
    private var retriedBrowserUa: Boolean = false
    private var activeStreamUrl: String? = null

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

    private val backendScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var probeJob: Job? = null

    private var player: ExoPlayer? = null
    @Volatile
    private var activeGeneration: Long = 0L
    private var firstFrameCallback: ((Long) -> Unit)? = null
    private var failedCallback: ((Long) -> Unit)? = null

    override val exoPlayer: ExoPlayer?
        get() = player

    private val listener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            val gen = activeGeneration
            if (gen != 0L) {
                firstFrameCallback?.invoke(gen)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val gen = activeGeneration
            val url = activeStreamUrl
            if (gen != 0L &&
                url != null &&
                !retriedBrowserUa &&
                CineLumeMediaSourceConfig.isHttpForbiddenOrUnauthorized(error)
            ) {
                retriedBrowserUa = true
                useBrowserFallbackUa = true
                player?.let { exo ->
                    exo.setMediaItem(Media3Item.fromUri(url))
                    exo.prepare()
                    exo.playWhenReady = true
                    return
                }
            }
            if (gen != 0L) {
                failedCallback?.invoke(gen)
            }
        }
    }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        return ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dynamicDataSourceFactory))
            .build()
            .apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = true
                setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
                addListener(listener)
                player = this
            }
    }

    override fun prepareAndPlay(
        streamUrl: String,
        generation: Long,
        onFirstFrameRendered: (Long) -> Unit,
        onPlaybackFailed: (Long) -> Unit
    ) {
        probeJob?.cancel()
        val exo = ensurePlayer()
        activeGeneration = generation
        activeStreamUrl = streamUrl
        retriedBrowserUa = false
        useBrowserFallbackUa = false
        firstFrameCallback = onFirstFrameRendered
        failedCallback = onPlaybackFailed

        val fallbacks = if (streamUrl in AuthorizedDemoStreams.ALL_DEMO_URLS) {
            AuthorizedDemoStreams.FALLBACK_STREAMS.filter { it != streamUrl }
        } else {
            emptyList()
        }
        val planner = PlaybackAttemptPlanner(streamUrl, fallbacks)
        probeJob = backendScope.launch {
            val defaultUa = CineLumeMediaSourceConfig.defaultMedia3UserAgent(appContext)
            when (val resolution = StreamUrlProber.resolvePlayableAttempt(planner, defaultUa)) {
                is StreamUrlProber.ProbeResolution.Ready -> {
                    if (activeGeneration != generation) return@launch
                    activeStreamUrl = resolution.url
                    useBrowserFallbackUa = resolution.useBrowserUserAgent
                    retriedBrowserUa = resolution.useBrowserUserAgent
                    exo.volume = 0f
                    exo.repeatMode = Player.REPEAT_MODE_ONE
                    exo.setMediaItem(Media3Item.fromUri(resolution.url))
                    exo.prepare()
                    exo.playWhenReady = true
                }
                is StreamUrlProber.ProbeResolution.Failed -> {
                    if (activeGeneration == generation) {
                        failedCallback?.invoke(generation)
                    }
                }
            }
        }
    }

    override fun stopAndClear() {
        probeJob?.cancel()
        activeGeneration = 0L
        activeStreamUrl = null
        retriedBrowserUa = false
        useBrowserFallbackUa = false
        firstFrameCallback = null
        failedCallback = null
        player?.apply {
            playWhenReady = false
            stop()
            clearMediaItems()
        }
    }

    override fun release() {
        probeJob?.cancel()
        backendScope.cancel()
        activeGeneration = 0L
        firstFrameCallback = null
        failedCallback = null
        player?.let { exo ->
            exo.removeListener(listener)
            exo.playWhenReady = false
            exo.stop()
            exo.clearMediaItems()
            exo.release()
        }
        player = null
    }
}

class NoOpHeroPreviewBackend : HeroPreviewBackend {
    override val exoPlayer: ExoPlayer? = null

    override fun prepareAndPlay(
        streamUrl: String,
        generation: Long,
        onFirstFrameRendered: (Long) -> Unit,
        onPlaybackFailed: (Long) -> Unit
    ) = Unit

    override fun stopAndClear() = Unit

    override fun release() = Unit
}

object HeroPreviewBackendFactory {
    fun create(context: Context): HeroPreviewBackend {
        return if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            NoOpHeroPreviewBackend()
        } else {
            Media3HeroPreviewBackend(context)
        }
    }
}

class HeroPreviewCoordinator(
    private val backend: HeroPreviewBackend,
    private val scope: CoroutineScope,
    private val dwellDelayMs: Long = DEFAULT_DWELL_DELAY_MS
) {
    private data class TargetKey(
        val mediaId: String,
        val previewUrl: String
    )

    private val lock = Any()
    private val _snapshot = MutableStateFlow(HeroPreviewUiSnapshot())
    val snapshot: StateFlow<HeroPreviewUiSnapshot> = _snapshot.asStateFlow()

    private var currentGeneration: Long = 0L
    private var currentTargetKey: TargetKey? = null
    private var dwellJob: Job? = null

    fun updateTarget(
        isHomeActive: Boolean,
        isPreviewEnabled: Boolean,
        heroItem: MediaItem?
    ) {
        if (!isHomeActive || !isPreviewEnabled) {
            deactivateAndRelease()
            return
        }

        val previewUrl = heroItem?.previewUrl?.takeIf { it.isNotBlank() }
        if (heroItem == null || previewUrl == null) {
            var shouldStopBackend = false
            synchronized(lock) {
                dwellJob?.cancel()
                dwellJob = null
                if (currentTargetKey != null || _snapshot.value.activeMediaId != heroItem?.id ||
                    _snapshot.value.status != HeroPreviewStatus.Idle
                ) {
                    currentTargetKey = null
                    currentGeneration++
                    shouldStopBackend = true
                    _snapshot.value = HeroPreviewUiSnapshot(
                        activeMediaId = heroItem?.id,
                        generation = currentGeneration,
                        status = HeroPreviewStatus.Idle,
                        exoPlayer = null
                    )
                }
            }
            if (shouldStopBackend) {
                backend.stopAndClear()
            }
            return
        }

        val nextKey = TargetKey(mediaId = heroItem.id, previewUrl = previewUrl)
        val gen: Long
        synchronized(lock) {
            if (nextKey == currentTargetKey && _snapshot.value.status != HeroPreviewStatus.Idle) {
                return
            }
            dwellJob?.cancel()
            dwellJob = null
            currentTargetKey = nextKey
            currentGeneration++
            gen = currentGeneration
            _snapshot.value = HeroPreviewUiSnapshot(
                activeMediaId = heroItem.id,
                generation = gen,
                status = HeroPreviewStatus.WaitingDwell,
                exoPlayer = null
            )
        }

        backend.stopAndClear()

        val launchedJob = scope.launch {
            if (dwellDelayMs > 0L) {
                delay(dwellDelayMs)
            }
            val shouldPrepare = synchronized(lock) {
                if (gen != currentGeneration || currentTargetKey != nextKey) {
                    false
                } else {
                    _snapshot.value = HeroPreviewUiSnapshot(
                        activeMediaId = nextKey.mediaId,
                        generation = gen,
                        status = HeroPreviewStatus.Preparing,
                        exoPlayer = null
                    )
                    true
                }
            }
            if (!shouldPrepare) return@launch

            backend.prepareAndPlay(
                streamUrl = nextKey.previewUrl,
                generation = gen,
                onFirstFrameRendered = { callbackGen ->
                    synchronized(lock) {
                        if (callbackGen == currentGeneration && currentTargetKey == nextKey) {
                            _snapshot.value = HeroPreviewUiSnapshot(
                                activeMediaId = nextKey.mediaId,
                                generation = callbackGen,
                                status = HeroPreviewStatus.FirstFrameRendered,
                                exoPlayer = backend.exoPlayer
                            )
                        }
                    }
                },
                onPlaybackFailed = { callbackGen ->
                    val shouldStop = synchronized(lock) {
                        if (callbackGen == currentGeneration && currentTargetKey == nextKey) {
                            _snapshot.value = HeroPreviewUiSnapshot(
                                activeMediaId = nextKey.mediaId,
                                generation = callbackGen,
                                status = HeroPreviewStatus.Failed,
                                exoPlayer = null
                            )
                            true
                        } else {
                            false
                        }
                    }
                    if (shouldStop) {
                        backend.stopAndClear()
                    }
                }
            )

            synchronized(lock) {
                if (gen == currentGeneration &&
                    currentTargetKey == nextKey &&
                    _snapshot.value.status == HeroPreviewStatus.Preparing
                ) {
                    _snapshot.value = _snapshot.value.copy(exoPlayer = backend.exoPlayer)
                }
            }
        }

        synchronized(lock) {
            if (gen == currentGeneration) {
                dwellJob = launchedJob
            } else {
                launchedJob.cancel()
            }
        }
    }

    fun deactivateAndRelease() {
        var needsRelease = false
        synchronized(lock) {
            dwellJob?.cancel()
            dwellJob = null
            if (currentTargetKey != null || _snapshot.value.status != HeroPreviewStatus.Idle ||
                _snapshot.value.exoPlayer != null
            ) {
                currentTargetKey = null
                currentGeneration++
                needsRelease = true
                _snapshot.value = HeroPreviewUiSnapshot(
                    activeMediaId = null,
                    generation = currentGeneration,
                    status = HeroPreviewStatus.Idle,
                    exoPlayer = null
                )
            } else if (backend.exoPlayer != null) {
                needsRelease = true
            }
        }
        if (needsRelease) {
            backend.release()
        }
    }

    companion object {
        const val DEFAULT_DWELL_DELAY_MS = 850L
    }
}

@Composable
fun HeroPreviewVideoSurface(
    snapshot: HeroPreviewUiSnapshot,
    item: MediaItem,
    modifier: Modifier = Modifier
) {
    val shouldAttach = snapshot.shouldAttachSurfaceFor(item.id)
    val shouldShow = snapshot.shouldShowVideoFor(item.id)
    if (!shouldAttach) return

    val videoAlpha by animateFloatAsState(
        targetValue = if (shouldShow) 1f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "hero_video_preview_alpha"
    )
    val contentDesc = stringResource(R.string.cd_hero_video_preview, item.title)

    Box(
        modifier = modifier.then(
            if (shouldShow) {
                Modifier.testTag("hero_video_preview_active")
            } else {
                Modifier.testTag("hero_video_preview_preparing")
            }
        )
    ) {
        val exoPlayer = snapshot.exoPlayer
        if (exoPlayer != null) {
            key(item.id, snapshot.generation) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = videoAlpha },
                    factory = { ctx ->
                        (LayoutInflater.from(ctx)
                            .inflate(R.layout.view_hero_preview_player, null, false) as PlayerView).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            contentDescription = contentDesc
                            player = exoPlayer
                        }
                    },
                    update = { playerView ->
                        if (playerView.player !== exoPlayer) {
                            playerView.player = exoPlayer
                        }
                        playerView.contentDescription = contentDesc
                    },
                    onRelease = { playerView ->
                        playerView.player = null
                    }
                )
            }
        }
    }
}
