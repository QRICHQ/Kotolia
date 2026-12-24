package com.siulyn.kotolia.downloads

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class WebTransferTest {
    @Test fun webHeadersUseOnlyThePageOriginOnSecureRequests() {
        // The desktop JDK filters Origin. Capture the headers handed to the Android connection.
        fun connection(url: String) = object : HttpURLConnection(URL(url)) {
            override fun connect() = Unit
            override fun usingProxy() = false
            override fun disconnect() = Unit
        }
        val context = WebRequestContext.from("https://video.example:8443/watch?secret=123#time", "Test WebView")!!
        for (path in listOf("index.m3u8", "audio.ts", "movie.mp4")) {
            val request = connection("https://media.example/$path")
            request.setRequestProperty("Range", "bytes=0-0")
            context.applyTo(request)
            assertEquals("https://video.example:8443/", request.getRequestProperty("Referer"))
            assertEquals("https://video.example:8443", request.getRequestProperty("Origin"))
            assertEquals("Test WebView", request.getRequestProperty("User-Agent"))
            assertEquals("bytes=0-0", request.getRequestProperty("Range"))
            assertNull(request.getRequestProperty("Cookie"))
        }
        val insecure = connection("http://media.example/movie.mp4")
        context.applyTo(insecure)
        assertNull(insecure.getRequestProperty("Referer"))
        assertNull(WebRequestContext.from("https://name:password@example.org/", "Test"))
    }

    @Test fun cancellationDisconnectsEvenDuringABlockedRead() = runBlocking {
        val reading = CompletableDeferred<Unit>()
        val disconnected = CountDownLatch(1)
        val connection = object : HttpURLConnection(URL("https://example.org/movie.mp4")) {
            override fun connect() = Unit
            override fun usingProxy() = false
            override fun disconnect() = disconnected.countDown()
        }
        val job = launch(Dispatchers.IO) {
            connection.useConnection {
                reading.complete(Unit)
                check(disconnected.await(5, TimeUnit.SECONDS))
            }
        }
        withTimeout(3000) {
            reading.await()
            job.cancelAndJoin()
        }
        assertEquals(0L, disconnected.count)
    }

    @Test fun removalCancelsActiveOrQueuedTransfersButNeverTheFinalSave() {
        for (queued in listOf(true, false)) {
            val queue = DownloadQueue()
            val session = PlaybackDownload("https://example.org/movie.mp4", "Test", 0, "save")
            session.worker = Job()
            if (queued) session.enqueue()
            queue.add(session)
            assertTrue(queue.beginRemoval(session.key, session.source))
            assertTrue(session.worker!!.isCancelled)
            assertTrue(queue.isRemoving("new", session.source))
            assertFalse(queue.beginRemoval(session.key, session.source))
            queue.admit(2)
            assertEquals(queued, session.queued)
            queue.finishRemoval(session.key)
            assertFalse(queue.isRemoving(session.key, session.source))
        }
        val queue = DownloadQueue()
        val saving = PlaybackDownload("https://example.org/movie.mp4", "Test", 0, "save")
        queue.add(saving)
        saving.beginFinalization()
        assertFalse(queue.beginRemoval(saving.key, saving.source))
    }
}
