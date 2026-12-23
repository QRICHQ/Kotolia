package com.siulyn.kotolia.downloads

import android.os.SystemClock
import androidx.compose.runtime.*
import com.siulyn.kotolia.R
import com.siulyn.kotolia.core.checkForUser
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.list
import com.siulyn.kotolia.core.s
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.*
import org.json.JSONObject

internal class PlaybackDownload(
    val source: String, val title: String, private val position: Long, val key: String,
) {
    private var requestedStart = 0L
    private var opening = false
    private enum class Phase { Queued, Transferring, Finalizing, Completed }
    private enum class Purpose { Preview, Promoted, Save }
    private enum class Transport { Seekable, Plain, Live }

    private var phase by mutableStateOf(Phase.Transferring)
    @Volatile private var purpose = Purpose.Save
    private var transport by mutableStateOf(Transport.Seekable)
    val queued get() = phase == Phase.Queued
    val completed get() = phase == Phase.Completed
    // A retained completed preview must still hide pause and play actions.
    val finalizing get() = phase == Phase.Finalizing || completed
    val occupiesSlot get() = phase == Phase.Transferring || phase == Phase.Finalizing
    val plainTransfer get() = transport == Transport.Plain
    val live get() = transport == Transport.Live
    // The native session keeps its original wait mode even after promotion.
    val onDemand get() = purpose != Purpose.Save
    val promoted get() = purpose == Purpose.Promoted
    val streaming get() = purpose == Purpose.Preview

    fun preparePreview() {
        check(phase == Phase.Transferring && purpose == Purpose.Save)
        purpose = Purpose.Preview
    }

    fun promote() {
        check(streaming)
        purpose = Purpose.Promoted
    }

    fun enqueue() {
        check(phase == Phase.Transferring && !onDemand)
        phase = Phase.Queued
    }

    fun admit() {
        check(queued)
        phase = Phase.Transferring
        admission.complete(Unit)
    }

    fun markLive() { transport = Transport.Live }

    fun beginFinalization() {
        // HLS starts finalization before merging. Direct downloads enter at the file move.
        if (phase == Phase.Transferring) phase = Phase.Finalizing
    }

    fun complete() {
        check(phase == Phase.Finalizing)
        phase = Phase.Completed
    }

    val admission = CompletableDeferred<Unit>()
    val budget = DownloadBudget()
    val token = UUID.randomUUID().toString()
    val cachedParts = java.util.concurrent.ConcurrentHashMap<String, File>()
    @Volatile var captionManifest: String? = null
    @Volatile var rangeValidator = ""
    var mediaId = ""
    fun startingPlayback(store: LibraryStore) =
        streaming || (!plainTransfer && endpoint.isEmpty() &&
            (store.pendingPlayback == token || store.selectedMedia?.cacheToken == token))

    var registerSave: (suspend () -> Unit)? = null
    var endpoint by mutableStateOf("")
    var bytes by mutableLongStateOf(0L)
    var total by mutableLongStateOf(0L)
    var downloaded by mutableStateOf<List<JSONObject>>(emptyList())
    var segments by mutableIntStateOf(0)
    var count by mutableIntStateOf(0)
    var speed by mutableLongStateOf(0L)
    val percent get() = when {
        completed -> 100
        count > 0 -> segments * 100 / count
        total > 0 -> (bytes * 100 / total).toInt().coerceIn(0, 100)
        else -> 0
    }
    var worker: Job? = null
    val received = java.util.concurrent.atomic.AtomicLong()

    suspend fun measure() {
        var time = SystemClock.elapsedRealtime()
        var previous = 0L
        while (true) {
            delay(1000)
            val now = SystemClock.elapsedRealtime()
            val current = received.get()
            speed = (current - previous) * 1000 / (now - time).coerceAtLeast(1)
            previous = current
            time = now
        }
    }

    suspend fun begin(store: LibraryStore, vararg args: Pair<String, Any>) {
        val url = store.request("previewOpen", "id" to key, "token" to token, "onDemand" to onDemand, *args).s("url")
        withContext(Dispatchers.Main) {
            endpoint = url
            store.attachPreview(this@PlaybackDownload)
            if (store.pendingPlayback == token) requestPlay(store, requestedStart)
        }
    }

    fun requestPlay(store: LibraryStore, start: Long) {
        store.pendingPlayback = token
        requestedStart = start
        if (plainTransfer) {
            store.pendingPlayback = null
            store.note = store.message(R.string.play_when_downloaded)
            return
        }
        // Opening a player must never fail the transfer or block its producer.
        if (endpoint.isEmpty() || opening) return
        opening = true
        store.launch {
            try { show(store) } finally { opening = false }
        }
    }

    private suspend fun show(store: LibraryStore) {
        if (store.pendingPlayback != token || this !in store.transfers) return
        val selected = store.selectedMedia
        if (selected?.preview == endpoint) {
            store.pendingPlayback = null
            if (selected.inlineCaptions) store.select(selected.forPlayer().row)
            return
        }
        if (mediaId.isEmpty()) mediaId = store.request("add", "url" to source, "title" to title, "playOnly" to true).s("id")
        store.reload()
        if (store.pendingPlayback != token || this !in store.transfers) return
        val item = store.playableMedia.first { it.s("id") == mediaId }
        val row = JSONObject(item.toString())
        if (item.s("kind") == "online_stream") row.put("preview", endpoint)
        if (store.id == mediaId) row.put("position", store.playbackMs)
        else if (requestedStart > 0) row.put("position", requestedStart)
        else if (position > 0 && row.optLong("position") == 0L) row.put("position", position)
        store.select(row)
    }

    suspend fun next(store: LibraryStore, done: Int = -1, parallel: Boolean = false): JSONObject {
        var finished = done
        while (true) {
            currentCoroutineContext().ensureActive()
            val save = promoted
            if (save && registerSave != null) {
                withContext(Dispatchers.Main) { registerSave?.invoke() }
                registerSave = null
            }
            val plan = store.request("previewNext", "token" to token, "done" to finished, "save" to save, "wait" to onDemand, "parallel" to parallel,
                "connections" to if (budget.limited || store.playbackTraffic.lowBuffer) 1 else store.downloads.segmentLimit)
            if (plan.has("downloaded")) downloaded = plan.list("downloaded")
            if (!plan.optBoolean("idle")) return plan
            finished = -1
            yield()
        }
    }

    suspend fun direct(store: LibraryStore, file: File, ext: String) = withContext(Dispatchers.IO) {
        fun open(from: Long, end: Long) = (URL(source).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Range", "bytes=$from-$end")
            setRequestProperty("Accept-Encoding", "identity")
        }
        suspend fun plain() {
            if (streaming) throw CancellationException()
            withContext(Dispatchers.Main) {
                transport = Transport.Plain
                store.finishCacheWait(token)
                if (promoted) {
                    registerSave?.invoke()
                    registerSave = null
                }
                if (store.pendingPlayback == token) requestPlay(store, requestedStart)
            }
            File(file.path + ".ranges").delete()
            store.transfer(source, file, video = this@PlaybackDownload)
        }
        if (File(file.path + ".resume").exists()) return@withContext plain()
        val probe = budget.run(playback = startingPlayback(store)) {
            val request = open(0, 0)
            try {
                request.checkThrottle()
                val header = request.getHeaderField("Content-Range").orEmpty()
                if (request.responseCode == 206 && header.startsWith("bytes 0-0/")) {
                    val validator = request.getHeaderField("ETag")?.takeUnless { it.startsWith("W/") }
                        ?: request.getHeaderField("Last-Modified")
                    header.substringAfter('/').toLong() to validator
                } else null
            } finally {
                request.disconnect()
            }
        } ?: return@withContext plain()
        val (length, validator) = probe
        rangeValidator = validator.orEmpty()
        total = length
        begin(store, "length" to length, "ext" to ext, "source" to source, "validator" to rangeValidator)
        fetchRanges(store, file, length, parallel = true) { start, count, chunk ->
            val end = start + count - 1
            val request = open(start, end)
            try {
                if (validator != null) request.setRequestProperty("If-Range", validator)
                request.checkThrottle()
                checkForUser(request.responseCode == 206 &&
                    request.getHeaderField("Content-Range") == "bytes $start-$end/$length") {
                    store.message(R.string.video_changed)
                }
                request.inputStream.use { input ->
                    chunk.outputStream().use { output ->
                        val buffer = ByteArray(65536)
                        var remaining = count
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            remaining -= n
                            checkForUser(remaining >= 0) { store.message(R.string.file_size_mismatch) }
                            output.write(buffer, 0, n)
                            received.addAndGet(n.toLong())
                        }
                        checkForUser(remaining == 0) { store.message(R.string.resume_incomplete_file) }
                    }
                }
            } finally {
                request.disconnect()
            }
        }
    }
}
