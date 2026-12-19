package com.siulyn.kotolia.browser

import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.playback.PlaybackTimeline
import com.siulyn.kotolia.playback.QuickPlaybackSpeed
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import kotlin.coroutines.resume

/** Only native buttons and the slider consume touches. The picture remains scrollable. */
@Composable
internal fun WebPlayerControls(media: WebMedia, web: WebView, id: Int) {
    var frame by remember { mutableStateOf<JSONObject?>(null) }
    var sliding by remember { mutableStateOf(false) }
    LaunchedEffect(web, id) {
        while (isActive) {
            val next = if (web.isShown && web.hasWindowFocus()) suspendCancellableCoroutine<JSONObject?> { task ->
                web.evaluateJavascript("document[Symbol.for('kotolia.inline')]?.nativeFrame($id)") { raw ->
                    if (task.isActive) task.resume(runCatching { JSONObject(raw) }.getOrNull())
                }
            } else null
            if (next?.optBoolean("visible") == true) frame = next
            else if (!sliding) frame = null
            delay(if (next == null) 180 else 85)
        }
    }
    val state = frame ?: return
    fun unit(name: String) = state.optDouble(name, 0.0).takeIf { it.isFinite() }?.coerceIn(-5.0, 5.0)?.toFloat() ?: 0f
    fun press(action: String, value: Number = 0) = media.press(web, id, action, value)
    val full = state.optBoolean("expanded")
    val rotate = full && state.optBoolean("rotate")
    val locked = state.optBoolean("locked")
    val playing = state.optBoolean("playing")
    val muted = state.optBoolean("muted")
    val captions = state.optBoolean("captions")
    val duration = state.optLong("duration")
    val rate = state.optDouble("rate", 1.0).toFloat()
    @Composable
    fun control(action: String, icon: ImageVector, title: Int, enabled: Boolean = true, modifier: Modifier = Modifier) {
        IconButton({ press(action) }, modifier.testTag("web.player.$action"), enabled = enabled) {
            Icon(icon, stringResource(title), tint = if (enabled) Color.White else Color.White.copy(.42f))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val width = maxWidth * unit("width")
        val height = maxHeight * unit("height")
        if (width < 190.dp || height < 98.dp) return@BoxWithConstraints
        val compact = height < 148.dp
        val safe = if (full) Modifier.displayCutoutPadding() else Modifier
        Box(Modifier.offset(maxWidth * unit("x"), maxHeight * unit("y")).requiredSize(width, height)
            .then(safe).padding(horizontal = 4.dp)) {
            Row(Modifier.align(Alignment.TopCenter), verticalAlignment = Alignment.CenterVertically) {
                control("full", if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    if (full) R.string.exit_full_screen else R.string.full_screen)
                Spacer(Modifier.weight(1f))
                if (width >= if (rotate) 316.dp else 204.dp) {
                    control("sound", if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        if (muted) R.string.unmute else R.string.mute)
                }
                control("cc", if (captions) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled,
                    when {
                        state.optBoolean("active") -> R.string.stop
                        state.optInt("tracks") == 0 -> R.string.create_subtitles
                        captions -> R.string.hide_subtitles
                        else -> R.string.show_subtitles
                    }, state.optBoolean("canCC"))
                if (rotate && width >= 252.dp) {
                    control("rotate", Icons.Rounded.ScreenRotation, R.string.rotate_screen, !locked)
                    control("lock", if (locked) Icons.Rounded.ScreenLockRotation else Icons.Rounded.LockOpen,
                        if (locked) R.string.unlock_rotation else R.string.lock_rotation)
                }
                control("more", Icons.Rounded.MoreVert, R.string.player_options)
            }
            if (!compact) {
                val skip = width >= 312.dp && duration > 0 && state.optBoolean("seekable")
                val shade = Modifier.background(Color.Black.copy(.45f), CircleShape)
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (skip) control("back", Icons.Rounded.Replay10, R.string.back_10_seconds, modifier = shade)
                    FilledIconButton({ press("play") }, Modifier.size(56.dp).testTag("web.player.play"),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(.62f))) {
                        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            stringResource(if (playing) R.string.pause else R.string.play), Modifier.size(32.dp), tint = Color.White)
                    }
                    if (skip) control("forward", Icons.Rounded.Forward10, R.string.forward_10_seconds, modifier = shade)
                }
                if (state.optBoolean("download")) control("download", Icons.Rounded.Download, R.string.download,
                    modifier = Modifier.align(Alignment.CenterEnd).then(shade))
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (compact) control("play", if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (playing) R.string.pause else R.string.play)
                PlaybackTimeline(
                    position = state.optLong("time"), duration = duration, seekable = duration > 0,
                    positionVisible = width >= 310.dp, durationVisible = width >= 330.dp && !compact,
                    seek = { press("seek", it) }, sliding = { sliding = it },
                    buffered = { state.forEachRange("buffered", it) },
                    captions = { state.forEachRange("generated", it) },
                    tag = "web.player.timeline",
                )
                if (width >= 260.dp) QuickPlaybackSpeed(rate) { press("rate") }
            }
        }
    }
}

private inline fun JSONObject.forEachRange(key: String, span: (Long, Long) -> Unit) {
    val ranges = optJSONArray(key) ?: return
    for (i in 0 until minOf(ranges.length(), 192)) {
        val range = ranges.optJSONArray(i) ?: continue
        span(range.optLong(0), range.optLong(1))
    }
}
