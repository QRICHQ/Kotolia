package com.siulyn.kotolia.downloads

import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Test

class DownloadQueueTest {
    private fun transfer(index: Int) =
        PlaybackDownload("https://example.org/$index.mp4", "Test", 0, "save-$index")

    @Test fun changesInCapacitySkipCancelledJobsAndKeepAdmittedOnes() {
        val queue = DownloadQueue()
        val items = List(5, ::transfer)
        for (item in items) {
            item.queued = true
            queue.add(item)
        }
        items[2].worker = Job().apply { cancel() }
        queue.admit(2)
        assertEquals(listOf(false, false, true, true, true), items.map { it.queued })
        queue.admit(1)
        assertFalse(queue.hasRoom(1))
        items[0].completed = true
        queue.admit(2)
        assertTrue(items[3].admission.isCompleted)
        assertFalse(items[4].admission.isCompleted)
        assertFalse(items[2].admission.isCompleted)
        queue.admit(3)
        assertTrue(items[4].admission.isCompleted)
        assertFalse(items[2].admission.isCompleted)
        assertFalse(queue.hasRoom(3))
    }

    @Test fun lookupUsesSourceMediaOrCheckpointAndRemovalIsIdempotent() {
        val queue = DownloadQueue()
        val item = transfer(0)
        queue.add(item)
        assertNull(queue.matching(null, ""))
        assertSame(item, queue.matching(item.source, ""))
        assertSame(item, queue.matching(null, "", item.key))
        item.mediaId = "original"
        assertSame(item, queue.matching("https://example.org/other.mp4", "original"))
        assertTrue(queue.remove(item))
        assertFalse(queue.remove(item))
        assertTrue(queue.transfers.isEmpty())
    }
}
