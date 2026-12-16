package com.siulyn.kotolia.subtitles

import com.siulyn.kotolia.AudioCore
import com.siulyn.kotolia.R
import com.siulyn.kotolia.core.checkForUser
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.RowData
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.*

private fun URL.openRange(start: Long, count: Int) = (openConnection() as HttpURLConnection).apply {
    connectTimeout = 15000
    readTimeout = 20000
    setRequestProperty("Accept-Encoding", "identity")
    setRequestProperty("Range", "bytes=$start-${start + count - 1}")
}

internal suspend fun LibraryStore.rangePlan(url: URL): RowData? {
    val duration = playbackDuration
    if (duration !in 1..86400000L) return null
    return withContext(Dispatchers.IO) {
        val connection = url.openRange(0, 1)
        try {
            if (connection.responseCode != 206) return@withContext null
            val range = connection.getHeaderField("Content-Range") ?: return@withContext null
            val length = range.removePrefix("bytes 0-0/").toLongOrNull() ?: return@withContext null
            if (length < 1) return@withContext null
            val validator = connection.getHeaderField("ETag") ?: connection.getHeaderField("Last-Modified").orEmpty()
            request("rangePlan", "length" to length, "duration" to duration, "validator" to validator)
        } catch (_: IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }
}

internal suspend fun LibraryStore.feedRanges(url: URL, session: String, length: Long) =
    withContext(Dispatchers.IO) {
        while (isActive) {
            val range = request("streamRange", "session" to session)
            if (range.optBoolean("done")) break
            val start = range.getLong("start")
            if (start < 0) continue
            val count = range.getInt("count")
            val connection = url.openRange(start, count)
            try {
                checkForUser(connection.responseCode == 206 &&
                    connection.getHeaderField("Content-Range") == "bytes $start-${start + count - 1}/$length"
                ) { message(R.string.seek_unsupported) }
                val bytes = ByteArray(count)
                java.io.DataInputStream(connection.inputStream).use { it.readFully(bytes) }
                ensureActive()
                checkForUser(AudioCore.push(session, bytes, count) == 1) { message(R.string.audio_session_ended) }
            } finally {
                connection.disconnect()
            }
        }
    }
