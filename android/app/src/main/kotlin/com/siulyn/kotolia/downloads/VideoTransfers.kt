package com.siulyn.kotolia.downloads

import com.siulyn.kotolia.R
import com.siulyn.kotolia.library.remoteTransfer
import com.siulyn.kotolia.library.serverError
import com.siulyn.kotolia.core.UserFailure
import com.siulyn.kotolia.core.checkForUser
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.list
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.diagnostics.Diagnostics
import java.io.File
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.*
import org.json.JSONObject

internal suspend fun LibraryStore.cleanAbandonedPreviews() {
    prefs.getString("transientPreview", null)?.let { key ->
        discardStreamFiles(key)
        if (prefs.getString("transientPreview", null) == key)
            prefs.edit().remove("transientPreview").apply()
    }
    // A terminated player can leave its completed HLS cache behind.
    val old = prefs.getString("finishedPreview", null)
    if (old != null && runCatching { UUID.fromString(old).toString() }.getOrNull() == old) {
        withContext(Dispatchers.IO) { File(root, "incoming/$old.parts").deleteRecursively() }
        if (prefs.getString("finishedPreview", null) == old)
            prefs.edit().remove("finishedPreview").apply()
    }
}

internal fun LibraryStore.prepareStream(item: JSONObject): JSONObject {
    val source = item.s("url")
    val inlineLive = item.optBoolean("browserMedia") || item.optBoolean("webLive") && item.s("webCaptionSource").isNotEmpty()
    if (streamCache?.source != source || item.s("kind") != "online_stream" || inlineLive) {
        downloads.discardPreview()
    }
    if (item.s("kind") != "online_stream" || inlineLive) return item
    val ext = downloadableExtension(source) ?: return item
    val shared = (transfers + listOfNotNull(streamCache)).firstOrNull { (it.source == source || (it.mediaId.isNotEmpty() && it.mediaId == item.s("id"))) && !it.completed && !it.queued }
    if (shared != null) {
        if (shared.mediaId.isEmpty()) shared.mediaId = item.s("id")
        if (shared.endpoint.isNotEmpty()) return JSONObject(item.toString()).put("preview", shared.endpoint).apply {
            remove("waitingForCache")
        }
        if (!shared.plainTransfer && !shared.finalizing) return JSONObject(item.toString()).put("waitingForCache", shared.token)
        return item
    }
    if (!source.startsWith("nas://") && state.list("tasks").any { it.s("url") == source }) return item
    val key = UUID.randomUUID().toString()
    val session = PlaybackDownload(source, item.s("title"), item.optLong("position"), key)
    session.onDemand = true
    session.mediaId = item.s("id")
    downloads.preview = session
    prefs.edit().putString("transientPreview", key).apply()
    runTransfer(session, ext)
    return JSONObject(item.toString()).put("waitingForCache", session.token)
}

private suspend fun LibraryStore.discardStreamFiles(key: String) = withContext(Dispatchers.IO) {
    if (runCatching { UUID.fromString(key).toString() }.getOrNull() == key) {
        val dir = File(root, "incoming")
        for (suffix in listOf("", ".block", ".ranges", ".resume", ".m3u8", ".m3u8.resume"))
            File(dir, key + suffix).delete()
        File(dir, "$key.parts").deleteRecursively()
        File(dir, "$key.blocks").deleteRecursively()
    }
}

internal fun LibraryStore.releasePlaybackDownload(completed: PlaybackDownload? = saving) {
    val session = completed ?: return
    if (!session.completed || !downloads.queue.remove(session)) return
    launch {
        request("previewClose", "token" to session.token)
        withContext(Dispatchers.IO) { File(root, "incoming/${session.key}.parts").deleteRecursively() }
        if (prefs.getString("finishedPreview", null) == session.key)
            prefs.edit().remove("finishedPreview").apply()
    }
}

internal fun downloadableExtension(source: String): String? =
    if (source.startsWith("nas://")) source.substringAfterLast('.').takeIf {
        it in setOf("mp4", "m4v", "mov", "mkv", "webm")
    } else runCatching { URL(source) }.getOrNull()?.takeIf {
        it.protocol in setOf("https", "http") && it.userInfo == null && it.host.isNotEmpty()
    }?.path?.substringAfterLast('.', "")?.lowercase()?.takeIf {
        it in setOf("m3u8", "mp4", "m4v", "mov", "mkv", "webm")
    }

internal fun LibraryStore.downloadVideo(
    source: String, title: String, position: Long = 0, key: String = UUID.randomUUID().toString(), play: Boolean = false,
    streamId: String = "",
) {
    downloads.queue.matching(source, streamId, key)?.let { active ->
        if (active.queued) note = message(R.string.download_queued)
        else if (play) active.requestPlay(this, position)
        else note = message(R.string.another_video_is_downloading)
        return
    }
    val ext = downloadableExtension(source)
    if (ext == null) {
        note = message(R.string.stream_only)
        return
    }
    media.find { it.s("kind") == "downloaded" && it.s("url") == source }?.let {
        if (play) select(it) else note = message(R.string.video_already_downloaded)
        return
    }
    // Resume a paused NAS task with its checkpoint instead of promoting
    // an independent playback cache into a second download.
    val existing = state.list("tasks").find { it.s("url") == source }
    streamCache?.takeIf { canDownload && (it.source == source || (streamId.isNotEmpty() && it.mediaId == streamId)) && (existing == null || it.key == existing.s("id")) }?.let { stream ->
        if (stream.live) {
            note = message(R.string.stream_only)
            return
        }
        downloads.promote(stream)
        if (!play) note = message(R.string.added_to_downloads)
        else stream.requestPlay(this, position)
        return
    }
    val session = PlaybackDownload(source, title, position, existing?.s("id") ?: key)
    session.mediaId = streamId
    if (runCatching { UUID.fromString(session.key).toString() }.getOrNull() != session.key) return
    session.queued = !canDownload
    if (session.queued) {
        session.bytes = existing?.optLong("downloaded_bytes") ?: 0
        session.total = existing?.optLong("total_bytes") ?: 0
        session.segments = existing?.optInt("completed_segments") ?: 0
        session.count = existing?.optInt("total_segments") ?: 0
        note = message(R.string.download_queued)
    } else if (!play) note = message(R.string.added_to_downloads)
    downloads.queue.add(session)
    if (play && !session.queued) session.requestPlay(this, position)
    runTransfer(session, ext)
}

private fun LibraryStore.runTransfer(session: PlaybackDownload, ext: String) {
    val source = session.source
    val title = session.title
    session.worker = launch {
        val key = session.key
        var meter: Job? = null
        val hls = ext == "m3u8"
        val path = "media/$key." + if (hls) "mp4" else ext
        val file = File(root, "incoming/$key")
        suspend fun status(value: String) {
            request("task","id" to key,"url" to source,"title" to title,
                "kind" to if (hls) "hls" else "direct", "status" to value,
                "bytes" to session.bytes, "total" to session.total,
                "segments" to session.segments, "count" to session.count)
        }
        suspend fun register() {
            Diagnostics.event("download.started")
            status("downloading")
            if (prefs.getString("transientPreview", null) == key)
                prefs.edit().remove("transientPreview").apply()
            reload()
        }
        try {
            if (session.queued) {
                status("queued")
                reload()
                session.admission.await()
                currentCoroutineContext().ensureActive()
            }
            meter = CoroutineScope(currentCoroutineContext()).launch { session.measure() }
            if (session.onDemand) session.registerSave = { register() } else register()
            when {
                source.startsWith("nas://") -> remoteTransfer(session, file, ext)
                hls -> downloadHls(source, file, session)
                else -> session.direct(this, file, ext)
            }
            currentCoroutineContext().ensureActive()
            session.finalizing = true
            withContext(NonCancellable) {
                checkForUser(file.renameTo(File(root,path))) { message(R.string.unable_to_save_video) }
                val saved = request("add","url" to source,"path" to path,"title" to title,"preview" to true,
                    "streamId" to session.mediaId)
                status("completed")
                Diagnostics.event("download.completed")
                session.completed = true
                session.mediaId = saved.s("id")
                if (session.endpoint.isEmpty() || selected?.s("preview") != session.endpoint) releasePlaybackDownload(session)
                else if (hls) prefs.edit().putString("finishedPreview", key).apply()
                note = message(R.string.saved_to_library)
            }
        } catch (e: Exception) {
            withContext(NonCancellable) {
                if (pendingPlayback == session.token) pendingPlayback = null
                if (selected?.s("waitingForCache") == session.token)
                    selected = JSONObject(selected.toString()).apply { remove("waitingForCache") }
                if (session.endpoint.isNotEmpty() && selected?.s("preview") == session.endpoint) {
                    selected = JSONObject(selected.toString()).put("position", playbackMs).apply { remove("preview") }
                }
                runCatching { request("previewClose","token" to session.token) }
                if (session.onDemand && !session.promoted) {
                    if (source.startsWith("nas://") && streamCache === session && e !is CancellationException) {
                        if (selected?.s("url") == source) close()
                        note = message(serverError(e))
                    }
                    if (streamCache === session) downloads.preview = null
                    discardStreamFiles(key)
                    if (prefs.getString("transientPreview", null) == key)
                        prefs.edit().remove("transientPreview").apply()
                    return@withContext
                }
                if (!hls && !File(file.path + ".resume").exists() && !File(file.path + ".ranges").exists()) {
                    file.delete()
                    session.bytes = 0L
                }
                Diagnostics.event(if (e is CancellationException) "download.paused" else "download.failed")
                runCatching { status(if (e is CancellationException) "paused" else "failed") }
                downloads.queue.remove(session)
                if (e is CancellationException) note = message(R.string.download_paused)
            }
            if (!session.onDemand || session.promoted) {
                if (e is DownloadThrottle) throw UserFailure(message(R.string.download_failed))
                throw e
            }
        } finally {
            session.registerSave = null
            meter?.cancel()
            downloads.queue.admit(downloads.videoLimit)
            session.worker = null
            if (!session.onDemand || session.promoted) withContext(NonCancellable) {
                reload()
                if (session.completed && pendingPlayback == session.token)
                    media.firstOrNull { it.s("id") == session.mediaId }?.let { select(it) }
            }
        }
    }
}
