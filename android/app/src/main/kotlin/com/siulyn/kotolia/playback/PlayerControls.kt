package com.siulyn.kotolia.playback

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.shared.clock
import kotlin.math.roundToLong

@Composable
internal fun PlayerControls(
    session: PlaybackSession, options: PlayerOptions, status: String, playing: Boolean,
    togglePlay: () -> Unit, seek: (Long) -> Unit, interact: () -> Unit, sliding: (Boolean) -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        BoxWithConstraints(Modifier.fillMaxSize().testTag("player.controls")) {
            val full = options.fullscreen
            val small = maxWidth < 440.dp
            val canRotate = full && options.rotationAvailable && maxWidth >= 200.dp
            val roomForCaptions = maxWidth >= if (canRotate) 248.dp else 200.dp
            val roomForSound = maxWidth >= if (canRotate) 296.dp else 248.dp
            val captions = options.mode != "hidden"
            Row(Modifier.align(Alignment.TopEnd).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    { if (full) options.exitFullscreen() else options.fullscreen = true; interact() },
                    Modifier.testTag("player.fullscreen"),
                ) {
                    Icon(if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        stringResource(if (full) R.string.exit_full_screen else R.string.full_screen))
                }
                Text(if (full && !small) status else "", Modifier.weight(1f), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                if (roomForSound) IconButton({ options.muted = !options.muted; interact() }) {
                    Icon(if (options.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        stringResource(if (options.muted) R.string.unmute else R.string.mute))
                }
                if (roomForCaptions) IconButton({ options.toggleCaptions(); interact() }) {
                    Icon(if (captions) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled,
                        stringResource(if (captions) R.string.hide_subtitles else R.string.show_subtitles))
                }
                if (canRotate) DirectionMenu(options, interact)
                if (canRotate) IconButton({
                    options.rotationLocked = !options.rotationLocked
                    interact()
                }, Modifier.testTag("player.rotationLock")) {
                    Icon(if (options.rotationLocked) Icons.Rounded.ScreenLockRotation else Icons.Rounded.LockOpen,
                        stringResource(if (options.rotationLocked) R.string.unlock_rotation else R.string.lock_rotation))
                }
                IconButton({ options.drawer = true; interact() }, Modifier.testTag("player.more")) {
                    Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.player_options))
                }
            }
            if (small && full && status.isNotEmpty()) Text(
                status, Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 48.dp, end = 12.dp),
                style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!small && session.seekable) IconButton({ seek(session.position - 10000) }) {
                    Icon(Icons.Rounded.Replay10, stringResource(R.string.back_10_seconds))
                }
                IconButton(togglePlay, Modifier.testTag("player.play")) {
                    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        stringResource(if (playing) R.string.pause else R.string.play), Modifier.size(30.dp))
                }
                if (!small && session.seekable) IconButton({ seek(session.position + 10000) }) {
                    Icon(Icons.Rounded.Forward10, stringResource(R.string.forward_10_seconds))
                }
                PlayerTimeline(session, seek, sliding, roomForSound)
            }
        }
    }
}

@Composable
internal fun DirectionMenu(options: PlayerOptions, interact: () -> Unit) {
    Box {
        IconButton({ options.directionMenu = true; interact() },
            Modifier.testTag("player.orientation"), enabled = !options.rotationLocked) {
            Icon(Icons.Rounded.ScreenRotation, stringResource(R.string.screen_orientation),
                tint = Color.White.copy(alpha = if (options.rotationLocked) .38f else 1f))
        }
        DropdownMenu(options.directionMenu, { options.directionMenu = false; interact() }) {
            ScreenDirection.entries.forEach { direction ->
                val label = when (direction) {
                    ScreenDirection.System -> R.string.orientation_system
                    ScreenDirection.Video -> R.string.orientation_video
                    ScreenDirection.Landscape -> R.string.orientation_landscape
                    ScreenDirection.Portrait -> R.string.orientation_portrait
                }
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    trailingIcon = { if (options.direction == direction) Icon(Icons.Rounded.Check, null) },
                    onClick = { options.directionMenu = false; options.chooseDirection(direction); interact() },
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun RowScope.PlayerTimeline(
    session: PlaybackSession, seek: (Long) -> Unit, sliding: (Boolean) -> Unit, durationVisible: Boolean,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = session.player.duration.coerceAtLeast(0L)
    val elapsed = dragging?.let { (it.toDouble() * duration).roundToLong() } ?: session.position
    Text(clock(elapsed), fontSize = 12.sp, maxLines = 1)
    if (session.seekable && duration > 0) {
        val positionLabel = stringResource(R.string.playback_position)
        Slider(
            dragging ?: (session.position.toFloat() / duration).coerceIn(0f, 1f),
            { sliding(true); dragging = it },
            Modifier.weight(1f).padding(horizontal = 8.dp).semantics { contentDescription = positionLabel }
                .testTag("player.timeline"),
            track = {
                Canvas(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)) {
                    val width = size.width
                    val height = size.height
                    fun Path.span(start: Long, end: Long) {
                        val x = width * start.coerceIn(0L, duration) / duration
                        val right = width * end.coerceIn(0L, duration) / duration
                        if (right > x) addRect(Rect(x, 0f, right, height))
                    }
                    val video = Path().apply {
                        span(if (session.online) session.position else 0L, session.bufferedEnd)
                        session.downloaded.forEach { span(it.optLong("start"), it.optLong("end")) }
                    }
                    val captions = Path().apply {
                        session.captionRanges.forEach { span(it.optLong("start"), it.optLong("end")) }
                    }
                    drawRect(Color(0xFF444444))
                    drawPath(video, Color(0xFF777777))
                    drawPath(captions, Color(0xFFAAAAAA))
                    clipPath(video) { drawPath(captions, Color(0xFFDDDDDD)) }
                    drawRect(Color.White, size = Size(width * elapsed.coerceIn(0L, duration) / duration, size.height))
                }
            },
            onValueChangeFinished = {
                dragging?.let { seek((it.toDouble() * duration).roundToLong()) }
                dragging = null
                sliding(false)
            },
            colors = SliderDefaults.colors(
                thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(.4f),
            ),
        )
        if (durationVisible) Text(clock(duration), Modifier.padding(end = 8.dp), fontSize = 12.sp, maxLines = 1)
    }
    DisposableEffect(Unit) { onDispose { sliding(false) } }
}
