package com.cinelume.iptv.player

import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cinelume.iptv.domain.model.MediaType
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

/** Foreground-only Android media controls; never publishes IPTV URLs or credentials. */
@OptIn(UnstableApi::class)
@Composable
internal fun PlaybackVoiceSession(
    controller: CineLumePlayerController,
    mediaType: MediaType,
    hasNextEpisode: Boolean,
    onNextEpisode: () -> Unit,
    onSwitchChannel: (Int) -> Unit,
    enabled: Boolean
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val nextEpisode = rememberUpdatedState(onNextEpisode)
    val switchChannel = rememberUpdatedState(onSwitchChannel)
    val canSkipEpisode = rememberUpdatedState(hasNextEpisode)
    DisposableEffect(controller, mediaType, enabled, lifecycle) {
        if (!enabled || controller.exoPlayer == null) {
            onDispose { }
        } else {
            val session = MediaSession(context.applicationContext, "CineLumePlayback")
            val live = mediaType == MediaType.LIVE_CHANNEL
            var active = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            fun allowed() = active
            fun seekable() = !live && controller.snapshot.value.durationMs > 0L &&
                controller.exoPlayer?.isCurrentMediaItemSeekable == true
            session.setCallback(object : MediaSession.Callback() {
                override fun onPlay() { if (allowed()) controller.play() }
                override fun onPause() { if (allowed()) controller.pause() }
                override fun onStop() { if (allowed()) controller.pause() }
                override fun onSeekTo(pos: Long) { if (allowed() && seekable()) controller.seekTo(pos) }
                override fun onFastForward() { if (allowed() && seekable()) controller.seekBy(10_000L) }
                override fun onRewind() { if (allowed() && seekable()) controller.seekBy(-10_000L) }
                override fun onSkipToNext() {
                    if (!allowed()) return
                    if (live) switchChannel.value(1) else if (canSkipEpisode.value) nextEpisode.value()
                }
                override fun onSkipToPrevious() { if (allowed() && live) switchChannel.value(-1) }
            })
            session.setMetadata(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "CineLume IPTV").build())
            fun publish(snapshot: PlayerSnapshot) {
                val state = when {
                    snapshot.status is PlaybackStatus.Error -> PlaybackState.STATE_ERROR
                    snapshot.status is PlaybackStatus.Loading || snapshot.status is PlaybackStatus.Buffering -> PlaybackState.STATE_BUFFERING
                    snapshot.isPlaying -> PlaybackState.STATE_PLAYING
                    else -> PlaybackState.STATE_PAUSED
                }
                var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
                if (seekable()) actions = actions or PlaybackState.ACTION_SEEK_TO or
                    PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND
                if (live || canSkipEpisode.value) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
                if (live) actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
                session.setPlaybackState(PlaybackState.Builder().setActions(actions)
                    .setState(state, snapshot.positionMs, if (snapshot.isPlaying) 1f else 0f).build())
            }
            publish(controller.snapshot.value)
            session.isActive = active
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> { active = true; session.isActive = true }
                    Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> { active = false; session.isActive = false }
                    else -> Unit
                }
            }
            lifecycle.addObserver(observer)
            val job = scope.launch { controller.snapshot.collect { publish(it) } }
            onDispose {
                active = false
                job.cancel()
                lifecycle.removeObserver(observer)
                session.isActive = false
                session.setCallback(null)
                session.release()
            }
        }
    }
}
