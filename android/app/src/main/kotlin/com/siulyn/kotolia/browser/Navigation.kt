package com.siulyn.kotolia.browser

import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.s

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

internal fun LibraryStore.address(text: String) =
    com.siulyn.kotolia.core.address(text) { message(R.string.enter_a_valid_url) }
