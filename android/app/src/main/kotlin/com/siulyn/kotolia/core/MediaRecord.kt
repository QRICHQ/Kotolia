package com.siulyn.kotolia.core

/** Read-only view of a selection. Keep the original record for platform and subtitle fields. */
internal class MediaRecord(val row: RowData) {
    val title get() = row.s("title")
    val position get() = row.optLong("position")
    val duration get() = row.optLong("duration")
    val playedOrder get() = row.optLong("playedOrder")
    val hidden get() = row.optInt("hidden") == 1
    val path get() = row.s("path")
    val linked get() = row.s("reference").isNotEmpty()
    val linkedSize get() = row.getLong("size")
    val fingerprint get() = row.s("fingerprint")
    val downloaded get() = row.s("kind") == "downloaded"
    val id get() = row.s("id")
    val url get() = row.s("url")
    val trackCount get() = row.optInt("tracks")
    val cacheToken get() = row.s("waitingForCache")
    val preview get() = row.s("preview")
    val stream get() = row.s("kind") == "online_stream"
    val live get() = row.optBoolean("webLive")
    val browserMedia get() = row.optBoolean("browserMedia")
    val inlineCaptions get() = row.s("webCaptionSource").isNotEmpty()

    companion object {
        fun history(rows: List<RowData>) = rows.map(::MediaRecord)
            .filter { it.playedOrder > 0 }.sortedByDescending { it.playedOrder }
    }

    fun usesPreview(endpoint: String) = endpoint.isNotEmpty() && preview == endpoint

    fun finishingWait(token: String): RowData? {
        if (cacheToken != token) return null
        return RowData(row.toString()).apply { remove("waitingForCache") }
    }

    fun detachingPreview(endpoint: String, position: Long): RowData? {
        if (!usesPreview(endpoint)) return null
        return RowData(row.toString()).put("position", position).apply { remove("preview") }
    }

    val supportsPreview get() = stream && !browserMedia && !(live && inlineCaptions)

    fun continuesTimeline(current: MediaRecord?, captionsActive: Boolean): Boolean {
        if (id.isEmpty() || current == null || current.id != id) return false
        if (live || current.live || inlineCaptions || current.browserMedia) return false
        return current.inlineCaptions || current.stream || captionsActive
    }
}
