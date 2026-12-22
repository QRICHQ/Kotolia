package com.siulyn.kotolia.subtitles

import com.siulyn.kotolia.core.CaptionMedia
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.UserFailure
import com.siulyn.kotolia.core.obj
import java.io.File
import java.net.URL
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CaptionSourceTest {
    @get:Rule val files = TemporaryFolder()

    private class Input(override val root: File) : CaptionInput {
        override var preview = ""
        override val waitingForCache = false
        override val webLive = false
        override val playbackDuration = 30000L
        val calls = mutableListOf<AudioCommand>()
        var end = playbackDuration
        var yields = 0
        override fun audioURL(source: String) = URL(source)
        override fun message(id: Int) = "Fixture error"
        override fun cachedPart(source: String, address: URL) = null
        override suspend fun cachedRange(url: URL, validator: String, length: Long, start: Long, count: Int) = null
        override suspend fun yieldToPlayer() { yields++ }
        override suspend fun manifest(url: URL, file: File): URL {
            file.writeText("fixture")
            return url
        }
        override suspend fun request(command: AudioCommand, vararg args: Pair<String, Any>): RowData {
            calls.add(command)
            when (command) {
                AudioCommand.Playlist -> assertEquals("fixture", args.toMap()["content"])
                AudioCommand.Resume -> assertEquals("original", args.toMap()["run"])
                else -> error("Unexpected audio command")
            }
            return obj("windows" to JSONArray().put(obj("anchor" to 0, "end" to end)),
                "fromStream" to true, "fingerprint" to "saved")
        }
    }

    @Test fun downloadedVideoUsesSavedStreamBoundariesWithoutOpeningNetwork() = runBlocking {
        val access = Input(files.root)
        val media = CaptionMedia(obj("id" to "movie", "kind" to "downloaded", "path" to "movie.mp4"))
        val source = CaptionSource(access, media, true, 0, null)
        try {
            source.prepare("original")
            assertEquals(listOf(AudioCommand.Resume), access.calls)
            assertEquals(0, access.yields)
            assertEquals("saved", source.fingerprint)
            assertEquals(listOf(30000L), source.plan.ends)
        } finally { source.close() }
    }

    @Test fun previewMayChangeLocationButNotWindowTiming() = runBlocking {
        val access = Input(files.root)
        val incoming = files.newFolder("incoming")
        val media = CaptionMedia(obj("id" to "movie", "url" to "https://example.org/first.m3u8"))
        val source = CaptionSource(access, media, false, 0, null)
        try {
            source.prepare("")
            assertEquals(1, access.yields)
            assertFalse(source.previewing)
            access.preview = "https://example.org/next.m3u8"
            assertTrue(source.changed)
            source.reconnect()
            assertTrue(source.previewing)
            source.yieldToPlayer()
            assertEquals(1, access.yields)
            access.preview = ""
            access.end++
            try {
                source.reconnect()
                fail("Different timeline accepted")
            } catch (_: UserFailure) { }
            assertEquals(listOf(30000L), source.plan.ends)
            assertEquals(List(3) { AudioCommand.Playlist }, access.calls)
        } finally { source.close() }
        assertTrue(incoming.listFiles()!!.isEmpty())
    }
}
