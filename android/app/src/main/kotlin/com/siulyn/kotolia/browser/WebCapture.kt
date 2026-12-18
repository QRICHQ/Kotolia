package com.siulyn.kotolia.browser

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import android.media.MediaMetadataRetriever
import android.util.Base64
import android.webkit.WebView
import com.siulyn.kotolia.AudioCore
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

/** Pull one bounded chunk at a time. Page scripts never receive a file handle or a native interface. */
internal class WebCapture(private val web: WebView, val source: String, private val kind: String) {
    private val token = UUID.randomUUID().toString()
    private val handle = "document[Symbol.for('kotolia.webPlayer')]?.sessions?.get('$token')"
    private val failed get() = UserFailure(web.context.getString(when (kind) {
        "text" -> R.string.track_unavailable
        "download" -> R.string.web_direct_failed
        else -> R.string.web_capture_failed
    }))

    private suspend fun evaluate(script: String) = withTimeout(8000) {
        suspendCancellableCoroutine<String> { continuation ->
            web.evaluateJavascript(script) { if (continuation.isActive) continuation.resume(it ?: "null") }
        }
    }

    suspend fun start(): String {
        val script = withContext(Dispatchers.IO) { web.context.assets.open("capture.js").bufferedReader().use { it.readText() } }
        if (evaluate("$script(${JSONObject.quote(source)},'$kind','$token')") != "true") throw failed
        if (kind != "audio") return ""
        val format = evaluate("$handle?.read().format").trim('"')
        if (format !in setOf("mp4", "webm")) throw failed
        return format
    }

    fun end(save: Boolean = false) {
        web.evaluateJavascript("$handle?." + (if (save) "stop()" else "cancel()"), null)
    }

    private suspend fun drain(consume: suspend (ByteArray) -> Unit): String {
        var idle = 0
        while (true) {
            val raw = evaluate("$handle?.read()")
            if (raw.length > 270000 || !raw.startsWith("{")) throw failed
            val part = JSONObject(raw)
            if (part.optBoolean("error")) throw failed
            if (part.optBoolean("done")) return part.s("format")
            if (part.has("data")) {
                val bytes = withContext(Dispatchers.Default) { Base64.decode(part.s("data"), Base64.DEFAULT) }
                consume(bytes)
                idle = 0
            } else {
                if (kind in setOf("text", "download") && ++idle > 300) throw failed
                delay(if (kind == "audio") 120L else 35L)
            }
        }
    }

    suspend fun audio(session: String) = drain { bytes ->
        while (true) {
            when (AudioCore.push(session, bytes, bytes.size)) {
                0 -> delay(25)
                1 -> break
                else -> throw failed
            }
        }
    }

    suspend fun text(): String {
        val out = ByteArrayOutputStream()
        try {
            start()
            drain {
                if (out.size() + it.size > 8388608) throw failed
                out.write(it)
            }
            return out.toString("UTF-8")
        } finally { end() }
    }

    suspend fun save(store: LibraryStore, title: String) {
        val temp = File(store.root, "incoming/$token.part")
        var output: File? = null
        try {
            start()
            val file = withContext(Dispatchers.IO) { temp.parentFile?.mkdirs(); temp.outputStream() }
            val format = try {
                drain { bytes -> withContext(Dispatchers.IO) { file.write(bytes) } }
            } finally { withContext(NonCancellable + Dispatchers.IO) { file.close() } }
            if (format !in setOf("webm", "mp4")) throw failed
            val path = "media/$token.$format"
            withContext(Dispatchers.IO) {
                val probe = MediaMetadataRetriever()
                try {
                    probe.setDataSource(temp.absolutePath)
                    if (probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes" ||
                        kind == "record" && probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != "yes")
                        throw failed
                } finally { probe.release() }
                val destination = File(store.root, path)
                destination.parentFile?.mkdirs()
                if (!temp.renameTo(destination)) throw failed
                output = destination
            }
            withContext(NonCancellable) {
                store.request("add", "title" to title, "path" to path)
                output = null
            }
            store.reload()
            store.note = store.message(R.string.saved_to_library)
        } finally {
            end()
            withContext(NonCancellable + Dispatchers.IO) { temp.delete(); output?.delete() }
        }
    }
}

internal fun WebMedia.attach(store: LibraryStore, web: WebView, source: String, load: (suspend () -> String)? = null) {
    if (source.isEmpty() || blocked || source != info.s("webSource") || store.selected != null || store.busy.isNotEmpty()) {
        store.note = store.message(R.string.wait_for_the_current_task_to_finish)
        return
    }
    val page = web.url ?: return
    val title = web.title ?: store.message(R.string.web_video)
    store.launch {
        val text = load?.invoke()
        if (blocked || source != info.s("webSource") || store.selected != null) return@launch
        val id = store.request("add", "url" to page, "title" to title, "playOnly" to true).s("id")
        if (text != null) {
            val result = store.request("reuseText", "id" to id, "manualTrack" to true,
                "segments" to JSONArray().put(obj("content" to text)))
            checkForUser(result.optBoolean("saved")) { store.message(R.string.track_unavailable) }
        }
        store.reload()
        if (blocked || source != info.s("webSource") || store.selected != null) return@launch
        val item = store.playableMedia.firstOrNull { it.s("id") == id } ?: return@launch
        if (text == null) store.webAudio = WebCapture(web, source, "audio")
        store.select(JSONObject(item.toString()).put("webCaptionSource", source).put("webLive", text == null)
            .put("browserMedia", true))
    }
}

@androidx.compose.runtime.Composable
internal fun WebCaptureActions(store: LibraryStore, media: WebMedia, web: WebView, close: () -> Unit) {
    val source = media.info.s("webSource")
    if (media.blocked || source.isEmpty()) return
    val resolver = web.context.contentResolver
    var pending by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) media.attach(store, web, pending) {
            withContext(Dispatchers.IO) {
                resolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(8192)
                    val data = ByteArrayOutputStream()
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        checkForUser(data.size() + count <= 8388608) { store.message(R.string.subtitle_file_is_too_large) }
                        data.write(buffer, 0, count)
                    }
                    data.toString("UTF-8")
                } ?: throw UserFailure(store.message(R.string.unable_to_read_subtitles))
            }
        }
        close()
    }
    fun save(kind: String) {
        val session = WebCapture(web, source, kind)
        val title = web.title ?: store.message(R.string.web_video)
        media.capture = session
        media.recording = kind == "record"
        media.transfer = store.launch {
            try { session.save(store, title) }
            finally { if (media.capture === session) media.capture = null }
        }
        close()
    }
    Column {
        if (store.webCaptionSource.isNotEmpty()) {
            TextButton({ store.close(); close() }) { Text(stringResource(R.string.stop)) }
        } else {
            TextButton({ pending = source; picker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.web_import)) }
            TextButton({
                media.attach(store, web, source) { WebCapture(web, source, "text").text() }
                close()
            }) { Text(stringResource(R.string.web_reuse)) }
            TextButton({ media.attach(store, web, source); close() }) { Text(stringResource(R.string.web_audio)) }
            Text(stringResource(R.string.web_audio_note), style = MaterialTheme.typography.bodySmall)
        }
        if (media.capture != null) {
            TextButton({
                if (media.recording) media.capture?.end(true) else media.transfer?.cancel()
                close()
            }) { Text(stringResource(if (media.recording) R.string.web_record_stop else R.string.cancel)) }
        } else {
            if (media.info.s("source").isEmpty()) {
                TextButton({ save("download") }) { Text(stringResource(R.string.web_full_download)) }
            }
            TextButton({ save("record") }) { Text(stringResource(R.string.web_record)) }
            Text(stringResource(R.string.web_record_note), style = MaterialTheme.typography.bodySmall)
        }
    }
}
