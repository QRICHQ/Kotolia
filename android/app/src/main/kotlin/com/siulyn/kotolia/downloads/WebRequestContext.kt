package com.siulyn.kotolia.downloads

import java.net.HttpURLConnection
import java.net.URI

/** Only the public origin and the actual WebView agent travel with a video, never page URLs or cookies. */
internal class WebRequestContext private constructor(private val origin: String, private val agent: String) {
    companion object {
        fun from(page: String, agent: String): WebRequestContext? {
            val url = runCatching { URI(page) }.getOrNull() ?: return null
            if (url.scheme != "https" || url.host.isNullOrEmpty() || url.userInfo != null) return null
            val port = if (url.port == -1 || url.port == 443) "" else ":${url.port}"
            return WebRequestContext("https://${url.host}$port", agent)
        }
    }

    fun applyTo(connection: HttpURLConnection) {
        if (connection.url.protocol != "https") return
        connection.setRequestProperty("Referer", "$origin/")
        connection.setRequestProperty("Origin", origin)
        if (agent.isNotEmpty()) connection.setRequestProperty("User-Agent", agent)
    }
}
