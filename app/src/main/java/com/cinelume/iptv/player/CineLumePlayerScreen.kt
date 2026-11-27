package com.cinelume.iptv.player

import android.content.Context
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.cinelume.iptv.R
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.PlaybackRequest
import com.cinelume.iptv.domain.model.PlaybackVerifiedTelemetry
import com.cinelume.iptv.domain.model.QualityBadgeInfo
import com.cinelume.iptv.domain.model.VideoQuality
import com.cinelume.iptv.domain.model.formatResolutionShortTag
import com.cinelume.iptv.ui.components.HdrBadge
import com.cinelume.iptv.ui.components.LiveBadge
import com.cinelume.iptv.ui.components.MediaQualityBadge
import com.cinelume.iptv.ui.components.QualityBadge
import com.cinelume.iptv.ui.theme.CinemaCardSurface
import com.cinelume.iptv.ui.theme.CinemaOutline
import com.cinelume.iptv.ui.theme.CinemaSurface
import com.cinelume.iptv.ui.theme.LiveCrimson
import com.cinelume.iptv.ui.theme.LumeAmber
import com.cinelume.iptv.ui.theme.ObsidianBase
import com.cinelume.iptv.ui.theme.OnLumeAmber
import com.cinelume.iptv.ui.theme.ScrimHeavy
import com.cinelume.iptv.ui.theme.ScrimMedium
import com.cinelume.iptv.ui.theme.TextPrimary
import com.cinelume.iptv.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun CineLumePlayerScreen(
    request: PlaybackRequest,
    isTv: Boolean,
    hasNextEpisode: Boolean,
    onProgressUpdate: (mediaId: String, episodeId: String?, positionMs: Long, durationMs: Long) -> Unit,
    onNextEpisode: () -> Unit,
    onSwitchChannel: (Int) -> Unit,
    onBack: () -> Unit,
    onTelemetryVerified: (mediaId: String, variantId: String?, episodeId: String?, PlaybackVerifiedTelemetry) -> Unit = { _, _, _, _ -> },
    controllerFactory: (Context) -> CineLumePlayerController = PlayerControllerFactory::create,
    voiceSessionEnabled: Boolean = true
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // Each playback identity owns its controller. A disposed controller must never
    // be reused by the next episode or channel.
    val controller = remember(context, request.mediaItemId, request.episodeId,
        request.variantId, request.streamUrl, request.fallbackStreamUrls) {
        controllerFactory(context)
    }
    val latestProgressUpdate by rememberUpdatedState(onProgressUpdate)
    val snapshot by controller.snapshot.collectAsStateWithLifecycle()
    PlaybackVoiceSession(
        controller = controller,
        mediaType = request.mediaType,
        hasNextEpisode = hasNextEpisode,
        onNextEpisode = onNextEpisode,
        onSwitchChannel = onSwitchChannel,
        enabled = voiceSessionEnabled
    )

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var showTracksPanel by remember(controller) { mutableStateOf(false) }

    var subtitleSize by rememberSaveable { mutableIntStateOf(100) }
    var subtitleContrast by rememberSaveable { mutableStateOf(false) }

    val playPauseFocusRequester = remember { FocusRequester() }
    val retryFocusRequester = remember { FocusRequester() }

    // Load or reload whenever PlaybackRequest changes
    LaunchedEffect(controller) {
        controller.load(request)
        controlsVisible = true
        interactionTick++
    }

    // Persist ExoPlayer-confirmed resolution, HDR, audio, and duration for this variant/episode
    LaunchedEffect(snapshot.verifiedTelemetry, request.mediaItemId, request.variantId, request.episodeId) {
        val telemetry = snapshot.verifiedTelemetry ?: return@LaunchedEffect
        onTelemetryVerified(request.mediaItemId, request.variantId, request.episodeId, telemetry)
    }

    // Periodically synchronize playback progress and persist to repository
    LaunchedEffect(controller) {
        while (true) {
            delay(1_000L)
            controller.syncProgress()
            val current = controller.snapshot.value
            if (request.mediaType != MediaType.LIVE_CHANNEL && current.positionMs > 0L && current.durationMs > 0L) {
                latestProgressUpdate(
                    request.mediaItemId,
                    request.episodeId,
                    current.positionMs,
                    current.durationMs
                )
            }
        }
    }

    // Auto-hide HUD while playing
    LaunchedEffect(controlsVisible, interactionTick, snapshot.isPlaying, showTracksPanel, snapshot.status) {
        if (controlsVisible && snapshot.isPlaying && !showTracksPanel && snapshot.status is PlaybackStatus.Ready) {
            delay(4_500L)
            controlsVisible = false
        }
    }

    // Focus appropriate control on TV when controls appear or error occurs
    LaunchedEffect(controlsVisible, snapshot.status, showTracksPanel) {
        if (snapshot.status is PlaybackStatus.Error) {
            runCatching { retryFocusRequester.requestFocus() }
        } else if (controlsVisible && !showTracksPanel && isTv) {
            runCatching { playPauseFocusRequester.requestFocus() }
        }
    }

    // Observe lifecycle separately from controller ownership.
    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_PAUSE) {
                controller.pause()
                val current = controller.snapshot.value
                if (request.mediaType != MediaType.LIVE_CHANNEL && current.positionMs > 0L && current.durationMs > 0L) {
                    latestProgressUpdate(
                        request.mediaItemId,
                        request.episodeId,
                        current.positionMs,
                        current.durationMs
                    )
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(controller) {
        onDispose {
            controller.syncProgress()
            val current = controller.snapshot.value
            if (request.mediaType != MediaType.LIVE_CHANNEL && current.positionMs > 0L && current.durationMs > 0L) {
                latestProgressUpdate(
                    request.mediaItemId,
                    request.episodeId,
                    current.positionMs,
                    current.durationMs
                )
            }
            controller.release()
        }
    }

    BackHandler {
        if (showTracksPanel) {
            showTracksPanel = false
        } else {
            onBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("player_screen")
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                when (keyEvent.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    KeyEvent.KEYCODE_SPACE -> {
                        controller.togglePlayPause()
                        controlsVisible = true
                        interactionTick++
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!controlsVisible && request.mediaType != MediaType.LIVE_CHANNEL) {
                            controller.seekBy(-10_000L)
                            controlsVisible = true
                            interactionTick++
                            true
                        } else {
                            interactionTick++
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!controlsVisible && request.mediaType != MediaType.LIVE_CHANNEL) {
                            controller.seekBy(10_000L)
                            controlsVisible = true
                            interactionTick++
                            true
                        } else {
                            interactionTick++
                            false
                        }
                    }
                    KeyEvent.KEYCODE_CHANNEL_UP -> {
                        if (request.mediaType == MediaType.LIVE_CHANNEL) {
                            onSwitchChannel(1)
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        if (request.mediaType == MediaType.LIVE_CHANNEL) {
                            onSwitchChannel(-1)
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (!controlsVisible) {
                            controlsVisible = true
                            interactionTick++
                            true
                        } else {
                            interactionTick++
                            false
                        }
                    }
                    else -> false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (showTracksPanel) {
                    showTracksPanel = false
                } else {
                    controlsVisible = !controlsVisible
                    if (controlsVisible) interactionTick++
                }
            }
    ) {
        // Real Media3 Video Surface
        val exoPlayer = controller.exoPlayer
        if (exoPlayer != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        keepScreenOn = true
                        player = exoPlayer
                        resizeMode = snapshot.aspectRatioMode.media3ResizeMode
                    }
                },
                update = { playerView ->
                    if (playerView.player !== exoPlayer) {
                        playerView.player = exoPlayer
                    }
                    playerView.resizeMode = snapshot.aspectRatioMode.media3ResizeMode
                    playerView.subtitleView?.apply {
                        setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subtitleSize / 100f)
                        if (subtitleContrast) {
                            setStyle(CaptionStyleCompat(android.graphics.Color.WHITE, android.graphics.Color.BLACK,
                                android.graphics.Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                                android.graphics.Color.BLACK, null))
                        } else {
                            setUserDefaultStyle()
                        }
                    }
                },
                onRelease = { playerView ->
                    playerView.player = null
                    playerView.keepScreenOn = false
                }
            )
        } else {
            // Headless JVM test surface backdrop
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(CinemaSurface, ObsidianBase)
                        )
                    )
            )
        }

        // Loading / Buffering State
        if (snapshot.status is PlaybackStatus.Loading || snapshot.status is PlaybackStatus.Buffering) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ScrimHeavy)
                    .padding(horizontal = 24.dp, vertical = 18.dp)
                    .testTag("player_buffering_indicator"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    color = LumeAmber,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(38.dp)
                )
                Text(
                    text = stringResource(
                        if (snapshot.status is PlaybackStatus.Loading) {
                            R.string.player_loading
                        } else {
                            R.string.player_buffering
                        }
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
            }
        }

        // Error State with Clear Retry CTA
        val errorStatus = snapshot.status as? PlaybackStatus.Error
        if (errorStatus != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 460.dp)
                    .testTag("player_error_panel"),
                shape = RoundedCornerShape(18.dp),
                color = CinemaSurface,
                border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.65f))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = LumeAmber,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = stringResource(R.string.player_error_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = "${stringResource(R.string.player_error_subtitle)} (${errorStatus.detail})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { controller.retry() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LumeAmber,
                                contentColor = OnLumeAmber
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .focusRequester(retryFocusRequester)
                                .testTag("player_retry_button")
                        ) {
                            Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.action_retry))
                        }
                        OutlinedButton(
                            onClick = onBack,
                            border = BorderStroke(1.dp, CinemaOutline),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("player_error_back_button")
                        ) {
                            Text(
                                text = stringResource(R.string.action_back),
                                color = TextPrimary
                            )
                        }
                    }
                }
            }
        }

        // Interactive Cinema HUD Overlay
        AnimatedVisibility(
            visible = controlsVisible && errorStatus == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(ScrimHeavy, Color.Transparent, ScrimMedium, ScrimHeavy)
                        )
                    )
                    .safeDrawingPadding()
                    .padding(horizontal = if (isTv) 44.dp else 18.dp, vertical = if (isTv) 28.dp else 14.dp)
            ) {
                // Top Bar: Back + Title + Stream info
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(CinemaCardSurface.copy(alpha = 0.72f))
                                .testTag("player_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                                tint = TextPrimary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = request.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("player_title")
                            )
                            if (request.subtitle.isNotBlank()) {
                                Text(
                                    text = request.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (request.mediaType == MediaType.LIVE_CHANNEL) {
                            LiveBadge()
                        }
                        val verified = snapshot.verifiedTelemetry
                        val verifiedBadgeInfo = if (verified != null && verified.verifiedQuality != VideoQuality.UNKNOWN) {
                            val resTag = formatResolutionShortTag(verified.widthPx, verified.heightPx)
                            val base = if (resTag == "1440p") "QHD" else verified.verifiedQuality.shortLabel
                            val label = if (resTag != null) "$base • $resTag" else base
                            QualityBadgeInfo(
                                label = label,
                                compactLabel = base,
                                isVerified = true,
                                isDeclared = false,
                                quality = verified.verifiedQuality,
                                resolutionLabel = resTag,
                                hdrFormat = verified.hdrFormat,
                                isHdrVerified = verified.hdrFormat != null
                            )
                        } else if (!request.declaredQualityLabel.isNullOrBlank()) {
                            QualityBadgeInfo(
                                label = request.declaredQualityLabel,
                                compactLabel = request.declaredQualityLabel,
                                isVerified = false,
                                isDeclared = true,
                                quality = VideoQuality.UNKNOWN
                            )
                        } else {
                            null
                        }
                        if (verifiedBadgeInfo != null) {
                            MediaQualityBadge(
                                info = verifiedBadgeInfo,
                                showOriginHint = true,
                                badgeTag = "player_quality_badge"
                            )
                        }
                        val effectiveHdr = verified?.hdrFormat ?: request.declaredHdrFormat
                        if (!effectiveHdr.isNullOrBlank()) {
                            HdrBadge(
                                hdrFormat = effectiveHdr,
                                isVerified = verified?.hdrFormat != null
                            )
                        }
                        val effectiveAudio = verified?.verifiedAudioLabel ?: request.declaredAudioLabel
                        if (!effectiveAudio.isNullOrBlank()) {
                            QualityBadge(label = effectiveAudio)
                        }
                        val effectiveFormat = verified?.verifiedFormatTag ?: request.formatTag
                        if (!effectiveFormat.isNullOrBlank()) {
                            QualityBadge(label = effectiveFormat)
                        }
                        QualityBadge(
                            label = stringResource(snapshot.aspectRatioMode.labelRes),
                            highlighted = true
                        )
                    }
                }

                // Center Transport Controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isTv) 28.dp else 20.dp)
                ) {
                    if (request.mediaType == MediaType.LIVE_CHANNEL) {
                        IconButton(
                            onClick = {
                                interactionTick++
                                onSwitchChannel(-1)
                            },
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(CinemaCardSurface.copy(alpha = 0.78f))
                                .testTag("player_prev_channel_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = stringResource(R.string.action_previous_channel),
                                tint = TextPrimary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                interactionTick++
                                controller.seekBy(-10_000L)
                            },
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(CinemaCardSurface.copy(alpha = 0.78f))
                                .testTag("player_rewind_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay10,
                                contentDescription = stringResource(R.string.action_rewind_10),
                                tint = TextPrimary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            interactionTick++
                            controller.togglePlayPause()
                        },
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(LumeAmber)
                            .focusRequester(playPauseFocusRequester)
                            .testTag("player_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (snapshot.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(
                                if (snapshot.isPlaying) R.string.action_pause else R.string.action_play
                            ),
                            tint = OnLumeAmber,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    if (request.mediaType == MediaType.LIVE_CHANNEL) {
                        IconButton(
                            onClick = {
                                interactionTick++
                                onSwitchChannel(1)
                            },
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(CinemaCardSurface.copy(alpha = 0.78f))
                                .testTag("player_next_channel_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = stringResource(R.string.action_next_channel),
                                tint = TextPrimary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                interactionTick++
                                controller.seekBy(10_000L)
                            },
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(CinemaCardSurface.copy(alpha = 0.78f))
                                .testTag("player_forward_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forward10,
                                contentDescription = stringResource(R.string.action_forward_10),
                                tint = TextPrimary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }

                // Bottom Scrub Bar + Utility Controls
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (request.mediaType != MediaType.LIVE_CHANNEL && snapshot.durationMs > 0L) {
                        val sliderMax = snapshot.durationMs.coerceAtLeast(1L).toFloat()
                        val sliderValue = snapshot.positionMs.coerceIn(0L, snapshot.durationMs).toFloat()
                        Slider(
                            value = sliderValue,
                            onValueChange = { newValue ->
                                interactionTick++
                                controller.seekTo(newValue.toLong())
                            },
                            valueRange = 0f..sliderMax,
                            colors = SliderDefaults.colors(
                                thumbColor = LumeAmber,
                                activeTrackColor = LumeAmber,
                                inactiveTrackColor = TextPrimary.copy(alpha = 0.28f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("player_seek_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatTimecode(snapshot.positionMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = formatTimecode(snapshot.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                            OutlinedButton(
                                onClick = {
                                    interactionTick++
                                    showTracksPanel = true
                                },
                                border = BorderStroke(1.dp, CinemaOutline),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("player_tracks_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Subtitles,
                                    contentDescription = null,
                                    tint = TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.action_audio_subtitles),
                                    color = TextPrimary
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    interactionTick++
                                    controller.cycleAspectRatio()
                                },
                                border = BorderStroke(1.dp, CinemaOutline),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("player_aspect_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AspectRatio,
                                    contentDescription = null,
                                    tint = LumeAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${stringResource(R.string.action_aspect_ratio)}: ${stringResource(snapshot.aspectRatioMode.labelRes)}",
                                    color = TextPrimary
                                )
                            }

                        if (request.mediaType == MediaType.SERIES && hasNextEpisode) {
                            Button(
                                onClick = {
                                    interactionTick++
                                    onNextEpisode()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LumeAmber,
                                    contentColor = OnLumeAmber
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("player_next_episode_button")
                            ) {
                                Text(text = stringResource(R.string.action_next_episode))
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = null
                                )
                            }
                        }
                    }
                }
            }
        }

        // Audio & Subtitle Selection Panel
        if (showTracksPanel) {
            TracksSelectionOverlay(
                audioTracks = snapshot.audioTracks,
                subtitleTracks = snapshot.subtitleTracks,
                subtitlesDisabled = snapshot.subtitlesDisabled,
                subtitleSize = subtitleSize,
                subtitleContrast = subtitleContrast,
                onSubtitleSize = { subtitleSize = it.coerceIn(80, 140) },
                onSubtitleContrast = { subtitleContrast = !subtitleContrast },
                onSelectAudio = {
                    controller.selectAudioTrack(it)
                    showTracksPanel = false
                },
                onSelectSubtitle = {
                    controller.selectSubtitleTrack(it)
                    showTracksPanel = false
                },
                onDismiss = { showTracksPanel = false }
            )
        }
    }
}

@Composable
private fun TracksSelectionOverlay(
    audioTracks: List<TrackChoice>,
    subtitleTracks: List<TrackChoice>,
    subtitlesDisabled: Boolean,
    subtitleSize: Int,
    subtitleContrast: Boolean,
    onSubtitleSize: (Int) -> Unit,
    onSubtitleContrast: () -> Unit,
    onSelectAudio: (TrackChoice) -> Unit,
    onSelectSubtitle: (TrackChoice?) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimHeavy)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .testTag("player_tracks_dialog"),
            shape = RoundedCornerShape(18.dp),
            color = CinemaSurface,
            border = BorderStroke(1.dp, CinemaOutline)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.player_tracks_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )

                Text(
                    text = stringResource(R.string.player_audio_heading),
                    style = MaterialTheme.typography.labelLarge,
                    color = LumeAmber
                )
                if (audioTracks.isEmpty()) {
                    Text(
                        text = stringResource(R.string.player_track_auto),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        audioTracks.forEach { track ->
                            OutlinedButton(
                                onClick = { onSelectAudio(track) },
                                border = BorderStroke(
                                    width = if (track.isSelected) 2.dp else 1.dp,
                                    color = if (track.isSelected) LumeAmber else CinemaOutline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = track.label,
                                    color = if (track.isSelected) LumeAmber else TextPrimary
                                )
                            }
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.player_subtitles_heading),
                    style = MaterialTheme.typography.labelLarge,
                    color = LumeAmber
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { onSelectSubtitle(null) },
                        border = BorderStroke(
                            width = if (subtitlesDisabled) 2.dp else 1.dp,
                            color = if (subtitlesDisabled) LumeAmber else CinemaOutline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = stringResource(R.string.player_subtitles_off),
                            color = if (subtitlesDisabled) LumeAmber else TextPrimary
                        )
                    }
                    subtitleTracks.forEach { track ->
                        OutlinedButton(
                            onClick = { onSelectSubtitle(track) },
                            border = BorderStroke(
                                width = if (track.isSelected) 2.dp else 1.dp,
                                color = if (track.isSelected) LumeAmber else CinemaOutline
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = track.label,
                                color = if (track.isSelected) LumeAmber else TextPrimary
                            )
                        }
                    }
                }

                Text(stringResource(R.string.player_subtitle_size, subtitleSize), color = TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onSubtitleSize(subtitleSize - 10) }, enabled = subtitleSize > 80) { Text("−") }
                    OutlinedButton(onClick = { onSubtitleSize(subtitleSize + 10) }, enabled = subtitleSize < 140) { Text("+") }
                }
                OutlinedButton(onClick = onSubtitleContrast) {
                    Text(stringResource(if (subtitleContrast) R.string.player_subtitle_high_contrast_on else R.string.player_subtitle_high_contrast_off))
                }
                if (subtitleTracks.isEmpty()) {
                    Text(stringResource(R.string.player_subtitle_unavailable), color = TextSecondary)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LumeAmber,
                            contentColor = OnLumeAmber
                        ),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(text = stringResource(R.string.action_close))
                    }
                }
            }
        }
    }
}
