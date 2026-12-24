package com.siulyn.kotolia.downloads

import com.siulyn.kotolia.core.Settings
import com.siulyn.kotolia.core.get
import com.siulyn.kotolia.core.set
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.core.content.edit

/** Tracks persistent saves separately from the one disposable playback preview. */
internal class DownloadManager(private val prefs: SharedPreferences) {
    val traffic = PlaybackTraffic()
    val queue = DownloadQueue()
    // Keep context for preview promotion and retries in this app session only.
    private val pages = linkedMapOf<String, WebRequestContext>()
    fun rememberPage(source: String, page: String, agent: String) {
        pages.remove(source)
        WebRequestContext.from(page, agent)?.let { pages[source] = it }
        if (pages.size > 64) pages.remove(pages.keys.first())
    }
    fun contextFor(source: String) = pages[source]

    var preview by mutableStateOf<PlaybackDownload?>(null)
    @Volatile var pendingPlayback: String? = null

    var videoLimit by mutableIntStateOf(prefs[Settings.videoLimit].coerceIn(1, 6))
        private set
    var segmentLimit by mutableIntStateOf(prefs[Settings.segmentLimit].coerceIn(1, 16))
        private set
    var requestLimit by mutableIntStateOf(VideoRequests.valid(prefs[Settings.globalRequestLimit]))
        private set

    init { VideoRequests.shared.resize(requestLimit) }

    fun changeVideoLimit(value: Int) {
        videoLimit = value.coerceIn(1, 6)
        queue.admit(videoLimit)
        prefs.edit { this[Settings.videoLimit] = videoLimit }
    }

    fun changeSegmentLimit(value: Int) {
        segmentLimit = value.coerceIn(1, 16)
        prefs.edit { this[Settings.segmentLimit] = segmentLimit }
    }

    fun changeRequestLimit(value: Int) {
        requestLimit = VideoRequests.valid(value)
        VideoRequests.shared.resize(requestLimit)
        prefs.edit { this[Settings.globalRequestLimit] = requestLimit }
    }

    fun discardPreview() {
        preview?.worker?.cancel()
        preview = null
    }

    fun promote(stream: PlaybackDownload) {
        check(preview === stream)
        queue.add(stream)
        preview = null
        stream.promote()
    }
}

internal class DownloadQueue {
    private val removing = mutableStateMapOf<String, String>()
    fun isRemoving(key: String, source: String) = key in removing || source in removing.values

    fun beginRemoval(key: String, source: String): Boolean {
        val active = entries.find { it.key == key }
        if (isRemoving(key, source) || active?.finalizing == true) return false
        removing[key] = source
        active?.worker?.cancel()
        return true
    }

    fun finishRemoval(key: String) { removing.remove(key) }

    private val entries = mutableStateListOf<PlaybackDownload>()
    val transfers: List<PlaybackDownload> get() = entries

    fun matching(source: String?, media: String, key: String? = null) =
        entries.firstOrNull { it.key == key || it.source == source || (media.isNotEmpty() && it.mediaId == media) }

    fun add(session: PlaybackDownload) { entries.add(session) }
    fun remove(session: PlaybackDownload) = entries.remove(session)

    fun hasRoom(limit: Int) = entries.count { it.occupiesSlot } < limit

    fun admit(limit: Int) {
        // Completing a ticket can immediately resume a worker and mutate the list.
        for (session in entries.toList()) {
            if (!hasRoom(limit)) break
            if (session.queued && session.worker?.isCancelled != true) {
                session.admit()
            }
        }
    }
}
