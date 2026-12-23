package com.siulyn.kotolia.playback

import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.s

/** Read-only view of a selection. Keep the original record for platform and subtitle fields. */
internal class PlaybackSource(val row: RowData) {
    val id = row.s("id")
    val url = row.s("url")
    val preview = row.s("preview")
    private val stream = row.s("kind") == "online_stream"
    private val live = row.optBoolean("webLive")
    private val browserMedia = row.optBoolean("browserMedia")
    private val inlineCaptions = row.s("webCaptionSource").isNotEmpty()

    val supportsPreview get() = stream && !browserMedia && !(live && inlineCaptions)

    fun continuesTimeline(current: PlaybackSource?, captionsActive: Boolean): Boolean {
        if (id.isEmpty() || current == null || current.id != id) return false
        if (live || current.live || inlineCaptions || current.browserMedia) return false
        return current.inlineCaptions || current.stream || captionsActive
    }
}
