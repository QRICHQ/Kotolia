package com.siulyn.kotolia.browser

import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.library.webCover

internal val videoPattern =
    Regex("\\.(mp4|m4v|mov|webm|m3u8|flv|mkv)(?:[?#]|$)", RegexOption.IGNORE_CASE)

internal fun LibraryStore.watch(link: String, name: String, start: Long = 0L, page: String = "", videoKey: String = "", tracks: org.json.JSONArray? = null) {
    launch {
        val url = address(link)
        val id = request("add", "title" to name, "url" to url, "playOnly" to true,
            "page" to page, "videoKey" to videoKey).s("id")
        if (start > 0) request("position", "id" to id, "position" to start, "duration" to 0)
        reload()
        val item = playableMedia.first { it.s("id") == id }
        select(if (tracks == null) item else org.json.JSONObject(item.toString()).put("webTracks", tracks))
    }
}

internal suspend fun LibraryStore.saveInlineVideo(
    source: String, title: String, page: String, save: InlineVideoAction.Save,
): String {
    val id = request("add", "url" to source, "title" to title, "page" to page,
        "videoKey" to save.videoKey, "playOnly" to true).s("id")
    request("saveMedia", "id" to id)
    webCover(id, save.cover, save.coverTime)
    if (save.position > 0) request("position", "id" to id,
        "position" to save.position, "duration" to save.duration)
    reload()
    return id
}

internal fun LibraryStore.address(text: String) =
    com.siulyn.kotolia.core.address(text) { message(R.string.enter_a_valid_url) }
