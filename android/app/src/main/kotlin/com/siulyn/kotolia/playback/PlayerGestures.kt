package com.siulyn.kotolia.playback

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import kotlin.math.abs

@Composable
internal fun PlayerGestures(
    player: Player, enabled: Boolean, swipe: Boolean, playing: Boolean, holding: Boolean,
    hold: (Boolean) -> Unit, preview: (SeekPreview?) -> Unit,
    toggleControls: () -> Unit, togglePlay: () -> Unit, seek: (Long) -> Unit,
) {
    if (!enabled) return
    val isPlaying by rememberUpdatedState(playing)
    val isHolding by rememberUpdatedState(holding)
    val jump by rememberUpdatedState(seek)
    val play by rememberUpdatedState(togglePlay)
    val setHolding by rememberUpdatedState(hold)
    val showPreview by rememberUpdatedState(preview)
    val controls by rememberUpdatedState(toggleControls)
    Box(
        Modifier.fillMaxSize()
            .pointerInput(player) {
                detectTapGestures(
                    onPress = {
                        try { tryAwaitRelease() } finally { setHolding(false) }
                    },
                    onLongPress = { if (isPlaying) setHolding(true) },
                    onTap = { controls() },
                    onDoubleTap = { point ->
                        when {
                            point.x < size.width * .35f -> jump(player.currentPosition - 10000)
                            point.x > size.width * .65f -> jump(player.currentPosition + 10000)
                            else -> play()
                        }
                    },
                )
            }
            .pointerInput(player, swipe) {
                if (!swipe) return@pointerInput
                val edge = 24.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = player.currentPosition
                    val duration = player.duration
                    if (!player.isCurrentMediaItemSeekable || duration <= 0L ||
                        down.position.x !in edge..(size.width - edge)) return@awaitEachGesture
                    var target: SeekPreview? = null
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.singleOrNull() ?: break
                            if (change.id != down.id || change.isConsumed || isHolding) break
                            if (change.changedToUp()) {
                                target?.let { change.consume(); jump(it.target) }
                                break
                            }
                            val delta = change.position - down.position
                            if (target == null) {
                                if (delta.getDistance() < viewConfiguration.touchSlop) continue
                                if (abs(delta.x) <= abs(delta.y) * 1.25f) break
                            }
                            if (!change.pressed || !player.isCurrentMediaItemSeekable) break
                            change.consume()
                            target = SeekPreview.from(start, duration, delta.x / size.width)
                            showPreview(target)
                        }
                    } finally {
                        if (target != null) showPreview(null)
                    }
                }
            },
    )
}
