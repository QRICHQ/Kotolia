package com.siulyn.kotolia.playback

import android.net.Uri
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.diagnostics.Diagnostics
import com.siulyn.kotolia.library.adjacentEpisode
import com.siulyn.kotolia.library.openMedia
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal class PlaybackSession(val player: Player, positionState: MutableLongState) {
    var position by positionState
    var failed by mutableStateOf(false)
    var live by mutableStateOf(false)
    var seekable by mutableStateOf(false)
}

@Composable
internal fun rememberPlaybackSession(store: LibraryStore, media: RowData): PlaybackSession {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val id = media.s("id")
    val online = media.s("kind") == "online_stream"
    val uri = remember(media) {
        when {
            online -> Uri.parse(media.s("preview").ifEmpty { media.s("url") })
            media.s("reference").isNotEmpty() -> Uri.parse(media.s("reference"))
            else -> Uri.fromFile(File(store.root, media.s("path")))
        }
    }
    val position = rememberSaveable { mutableLongStateOf(media.optLong("position")) }
    var resume by rememberSaveable { mutableStateOf(true) }
    val session = remember(uri) { PlaybackSession(ExoPlayer.Builder(context).build(), position) }
    val player = session.player
    DisposableEffect(player, lifecycle) {
        fun savePosition() {
            val duration = player.duration.coerceAtLeast(0)
            val now = player.currentPosition.coerceAtLeast(0)
            val pos = if (duration - now < 1000 || player.isCurrentMediaItemLive) 0L else now
            store.change("position", "id" to id, "duration" to duration, "position" to pos)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    resume = player.playWhenReady && player.playbackState != Player.STATE_ENDED
                    player.pause()
                    savePosition()
                }
                Lifecycle.Event.ON_RESUME -> if (resume) player.play()
                else -> Unit
            }
        }
        Diagnostics.event(if (online) "player.open_remote" else "player.open_local")
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) Diagnostics.event("player.ready")
                if (playbackState == Player.STATE_ENDED && player.playWhenReady && !session.failed &&
                    !player.isCurrentMediaItemLive && store.id == id &&
                    lifecycle.currentState == Lifecycle.State.RESUMED && store.prefs.getBoolean("autoPlayNext", true)) {
                    adjacentEpisode(store.media, media)?.let { store.openMedia(it) }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Diagnostics.event("player.failed", error.errorCode)
                session.failed = true
            }

            override fun onEvents(player: Player, events: Player.Events) {
                session.live = player.isCurrentMediaItemLive
                session.seekable = player.isCurrentMediaItemSeekable && player.duration > 0
            }
        })
        player.setMediaItem(MediaItem.fromUri(uri), session.position)
        player.prepare()
        lifecycle.addObserver(observer)
        onDispose {
            savePosition()
            lifecycle.removeObserver(observer)
            Diagnostics.event("player.close")
            player.release()
        }
    }
    LaunchedEffect(player) {
        while (isActive) {
            session.position = player.currentPosition.coerceAtLeast(0)
            if (player.isPlaying) store.recordPlayback(id)
            if (!player.isCurrentMediaItemLive) {
                store.playbackPosition(id, session.position, player.duration)
                if (!player.isCurrentMediaItemDynamic) store.followPlayback(id, player.isPlaying)
            }
            delay(130)
        }
    }
    return session
}
