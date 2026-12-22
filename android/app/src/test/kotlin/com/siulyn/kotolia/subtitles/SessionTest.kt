package com.siulyn.kotolia.subtitles

import com.siulyn.kotolia.playback.PlaybackClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SessionTest {
    @Test fun confirmedReadWinsAndReselectionInvalidatesBoth() = runBlocking {
        val reads = SubtitleReads()
        val delayed = CompletableDeferred<String>()
        var displayed = ""
        val poll = launch(start = CoroutineStart.UNDISPATCHED) {
            val token = requireNotNull(reads.begin(false))
            val snapshot = delayed.await()
            if (reads.accepts(token)) displayed = snapshot
            reads.finish(token)
        }
        assertNull(reads.begin(false))
        val confirmation = requireNotNull(reads.begin(true))
        displayed = "confirmed"
        delayed.complete("stale")
        poll.join()
        assertEquals("confirmed", displayed)
        assertTrue(reads.accepts(confirmation))
        reads.invalidate()
        reads.invalidate()
        val next = requireNotNull(reads.begin(false))
        assertFalse(reads.accepts(confirmation))
        reads.finish(confirmation)
        assertTrue(reads.accepts(next))
    }

    @Test fun clockAppliesOffsetOnceAndThrottlesOnlyForwardSamples() {
        val clock = PlaybackClock()
        clock.select(31000, 60000)
        assertTrue(clock.recordOnce())
        assertFalse(clock.recordOnce())
        assertEquals(29000L, clock.captionPosition(2000))
        assertEquals(32000L, clock.captionPosition(-1000))
        clock.follow("first", 29000)
        assertNull(clock.priority(29249, false))
        assertEquals(1L, clock.priority(29250, false)?.revision)
        assertEquals(2L, clock.priority(29249, false)?.revision)
        assertTrue(clock.sample(900, 60000, 100))
        assertEquals(0L, clock.captionPosition(2000))
        assertEquals("first", clock.priority(0, true)?.session)
        clock.stopFollowing()
        assertNull(clock.priority(3000, true))
        clock.select(0, 12000)
        assertTrue(clock.recordOnce())
        assertEquals(12000L, clock.duration)
    }
}
