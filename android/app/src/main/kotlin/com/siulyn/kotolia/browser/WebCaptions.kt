package com.siulyn.kotolia.browser

import com.siulyn.kotolia.core.CoreCommand
import com.siulyn.kotolia.core.CueTimeline
import com.siulyn.kotolia.core.Settings
import com.siulyn.kotolia.core.get
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.playback.SubtitleOffer
import com.siulyn.kotolia.playback.captionLines
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.json.JSONObject
import com.siulyn.kotolia.shared.SoftAlert

private fun WebMedia.startCaptions(store: LibraryStore, web: WebView, inPlayer: Boolean = false) {
    val source = prompt
    prompt = ""
    if (source.isEmpty() || blocked || !info.optBoolean("inlineControls") || !store.prefs[Settings.inlinePlayer]) return
    if (info.s("source").isEmpty()) {
        if (source == info.s("webSource")) attach(store, web, source)
        return
    }
    if (source != info.s("source")) return
    if (store.taskRunning) {
        store.note = store.message(R.string.wait_for_the_current_task_to_finish)
        return
    }
    val path = android.net.Uri.parse(source).path.orEmpty().lowercase()
    val live = path.endsWith(".flv") || (path.endsWith(".m3u8") && info.optInt("liveStream") == 1)
    if (!live && info.optLong("duration") <= 0) {
        store.note = store.message(R.string.wait_for_video)
        return
    }
    val epoch = generation
    val page = web.url.orEmpty()
    val title = web.title ?: store.message(R.string.web_video)
    store.launch {
        val id = store.request(CoreCommand.addPlayable(source, title, page, info.s("videoKey"))).s("id")
        store.reload()
        if (epoch != generation || blocked || source != info.s("source") || store.selectedMedia != null ||
            !store.prefs[Settings.inlinePlayer]) return@launch
        val item = store.playableMedia.firstOrNull { it.s("id") == id } ?: return@launch
        store.select(JSONObject(item.toString()).put("webCaptionSource", if (inPlayer) "" else source).put("webLive", live)
            .put("webTracks", info.optJSONArray("subtitles")))
    }
}

// Buffered web audio uses the streaming worker, but its cues have media timestamps.
internal enum class WebCaptionTiming {
    Waiting, Timeline, Latest;

    fun indices(timeline: CueTimeline, position: Long, offset: Long, showLatest: Boolean) = when (this) {
        Waiting -> emptyList()
        Timeline -> timeline.at(position, offset).active
        Latest -> if (showLatest && timeline.rows.isNotEmpty()) listOf(timeline.rows.lastIndex) else emptyList()
    }

    companion object {
        fun select(live: Boolean, readsAhead: Boolean, previous: String?, run: String) = when {
            !live -> Timeline
            previous == null || previous == run -> Waiting
            readsAhead -> Timeline
            else -> Latest
        }
    }
}

// Render in the app layer so that scripts on the page cannot read the transcript.
@Composable
internal fun WebCaptions(store: LibraryStore, media: WebMedia, web: WebView) {
    if (media.prompt.isNotEmpty()) {
        val audio = media.info.s("source").isEmpty()
        val share = !audio && media.info.optInt("liveStream") == 1 &&
            android.net.Uri.parse(media.prompt).path.orEmpty().endsWith(".m3u8", ignoreCase = true)
        SoftAlert(onDismissRequest = { media.prompt = "" },
            title = { Text(stringResource(if (audio) R.string.web_audio else R.string.web_generate)) },
            text = { Text(stringResource(when {
                audio -> R.string.web_audio_note
                share -> R.string.live_cache_note
                else -> R.string.web_generate_note
            })) },
            confirmButton = {
                TextButton({ media.startCaptions(store, web, share) }) {
                    Text(stringResource(if (share) R.string.live_cache_player else R.string.start), textAlign = TextAlign.Center)
                }
            }, alternativeButton = if (!share) null else ({
                TextButton({ media.startCaptions(store, web) }) {
                    Text(stringResource(R.string.live_cache_page), textAlign = TextAlign.Center)
                }
            }), dismissButton = { TextButton({ media.prompt = "" }) { Text(stringResource(R.string.cancel)) } })
    }
    val source = store.webCaptionSource
    if (source.isEmpty()) return
    if (store.autoOffer.isNotEmpty()) SubtitleOffer(store)
    var frame by remember(source) { mutableStateOf(JSONObject()) }
    LaunchedEffect(source, web) {
        val player = if (store.selectedMedia?.browserMedia == true) "webPlayer" else "inline"
        while (isActive) {
            web.evaluateJavascript("document[Symbol.for('kotolia.$player')]?.frame()") { raw ->
                if (!isActive || store.webCaptionSource != source) return@evaluateJavascript
                val row = runCatching { JSONObject(raw) }.getOrNull()
                if (row == null || row.s("source") != source) {
                    store.close()
                    return@evaluateJavascript
                }
                store.playbackTraffic.update(row.optBoolean("needsBuffer"))
                frame = row
                store.playbackPosition(store.id, row.optLong("time"), row.optLong("duration"))
                if (player == "inline" && row.optInt("playing") == 1) store.recordPlayback(store.id)
                store.followPlayback(store.id, row.optInt("playing") == 1)
            }
            delay(180)
        }
    }
    if (frame.optInt("hide") == 1 || !frame.has("time")) return
    val timing = WebCaptionTiming.select(store.webLive, store.webAudio?.readsAhead == true,
        store.previousWebRun, store.subtitleVersion.run)
    val mode = store.prefs[Settings.subtitleMode].takeUnless { it == "hidden" } ?: "bilingual"
    // Recognition may finish after the spoken interval has passed on live streams.
    val rows = store.timeline.rows
    val liveRow = if (timing == WebCaptionTiming.Latest) rows.lastOrNull() else null
    var recent by remember(source) { mutableStateOf(false) }
    LaunchedEffect(liveRow?.startMs, liveRow?.translation) {
        recent = liveRow != null
        delay(5500)
        recent = false
    }
    val active = timing.indices(store.timeline, frame.optLong("time"), store.subtitleSnapshot.offsetMs,
        recent && frame.optInt("playing") == 1).map { rows[it] }
    val text = captionLines(active, mode, label = store::coreLabel).joinToString("\n")
    if (text.isEmpty()) return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        fun value(key: String) = frame.optDouble(key, 0.0).takeIf { it.isFinite() }?.coerceIn(-5.0,5.0)?.toFloat() ?: 0f
        val bottom = value("y") + value("height") - value("bar")
        if (bottom !in 0f..1f || value("width") <= 0f) return@BoxWithConstraints
        Box(Modifier.offset(maxWidth * value("x"), maxHeight * bottom - maxHeight)
            .width(maxWidth * value("width")).fillMaxHeight().padding(8.dp),
            contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
            Text(text, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 4,
                textAlign = TextAlign.Center, modifier = Modifier.background(Color.Black.copy(alpha = .76f),
                    RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 3.dp))
        }
    }
}
