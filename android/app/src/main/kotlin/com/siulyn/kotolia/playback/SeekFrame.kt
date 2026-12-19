package com.siulyn.kotolia.playback

import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.PlayerView
import com.siulyn.kotolia.R
import kotlinx.coroutines.delay

// A paused frame reader uses only a local asset or the active loopback cache.
// Never move the primary player's playhead before the gesture commits.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun SeekFrame(session: PlaybackSession, target: Long) {
    if (session.online && !session.loopback) return
    val item = session.player.currentMediaItem ?: return
    val context = LocalContext.current
    val latest by rememberUpdatedState(target)
    var ready by remember(item) { mutableStateOf(false) }
    val reader = remember(item) {
        val control = DefaultLoadControl.Builder()
            .setBufferDurationsMs(250, 1000, 100, 200)
            .setTargetBufferBytes(2 shl 20)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        ExoPlayer.Builder(context).setLoadControl(control).build().apply {
            volume = 0f
            playWhenReady = false
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .setMaxVideoSize(320, 180).build()
            setSeekParameters(SeekParameters.CLOSEST_SYNC)
            addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { ready = true }
                override fun onPlayerError(error: PlaybackException) { ready = false }
            })
            setMediaItem(item, target)
            prepare()
        }
    }
    DisposableEffect(reader) { onDispose { reader.release() } }
    LaunchedEffect(reader) {
        var previous = target / 500
        snapshotFlow { latest / 500 }.collect { bucket ->
            if (previous != bucket) {
                reader.seekTo(latest)
                previous = bucket
            }
            delay(150)
        }
    }
    AndroidView(
        factory = { host ->
            LayoutInflater.from(host).inflate(R.layout.playback_video, FrameLayout(host), false) as PlayerView
        },
        update = { if (it.player !== reader) it.player = reader },
        onRelease = { it.player = null },
        modifier = Modifier.padding(bottom = if (ready) 4.dp else 0.dp)
            .size(132.dp, if (ready) 74.dp else 1.dp)
            .graphicsLayer { alpha = if (ready) 1f else 0f }
            .clip(RoundedCornerShape(9.dp)),
    )
}
