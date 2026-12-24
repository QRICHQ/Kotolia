package com.siulyn.kotolia.browser

import com.siulyn.kotolia.core.CueTimeline
import com.siulyn.kotolia.core.obj
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InlineVideoActionTest {
    private val source = "https://example.org/video.mp4"

    private fun action(name: String, live: Int = 0, duration: Long = 5000L,
                       ticket: String = "page", video: String = source): InlineVideoAction? {
        val intent = obj("name" to name, "ticket" to ticket, "source" to video,
            "time" to 1200L, "cover" to "image")
        val result = obj("inlineIntent" to intent, "videoKey" to "key", "time" to 1500L,
            "liveStream" to live, "duration" to duration)
        return InlineVideoAction.decode(result, "page", source)
    }

    @Test fun rejectsUnrelatedOrUnknownActions() {
        assertNull(action("save", ticket = "previous"))
        assertNull(action("stop", video = "other"))
        assertNull(action("unknown"))
        assertNull(InlineVideoAction.decode(obj(), "page", source))
    }

    @Test fun liveVideoCanControlCaptionsButCannotBeSavedOrDownloaded() {
        assertEquals(InlineVideoAction.Generate, action("generate", live = 1))
        assertEquals(InlineVideoAction.Stop, action("stop", live = 1))
        assertNull(action("save", live = 1))
        assertNull(action("download", live = 1))
    }

    @Test fun playbackAudioIsBoundToThisPlayerAndCannotSaveOrDownload() {
        fun decode(name: String, key: String = "player", ticket: String = "page", url: String = "", blocked: Boolean = false) =
            InlineVideoAction.decode(obj("inlineControls" to true, "webSource" to "player", "blocked" to blocked,
                "inlineIntent" to obj("name" to name, "ticket" to ticket, "webSource" to key)), "page", url)
        assertEquals(InlineVideoAction.Audio("player", true), decode("generate"))
        assertEquals(InlineVideoAction.Audio("player", false), decode("stop", url = source))
        assertNull(decode("generate", key = "other"))
        assertNull(decode("generate", ticket = "previous"))
        assertNull(decode("generate", url = source))
        assertNull(decode("generate", blocked = true))
        assertNull(decode("save"))
        assertNull(decode("download"))
        assertNull(decode("download", url = source))
    }

    @Test fun bufferedCaptionsFollowTheClockAfterPauseSeekAndTranslation() {
        val rows = listOf(obj("start" to 1000, "end" to 2000), obj("start" to 6000, "end" to 7000))
        val timeline = CueTimeline(rows)
        val timed = WebCaptionTiming.select(true, true, "old", "new")
        assertEquals(emptyList<Int>(), timed.indices(timeline, 1000, 100, true))
        assertEquals(listOf(0), timed.indices(timeline, 1100, 100, false))
        assertEquals(emptyList<Int>(), timed.indices(timeline, 2100, 100, true))
        val translated = CueTimeline(rows.map { it.put("translation", "done") }, timeline)
        assertEquals(listOf(1), timed.indices(translated, 6100, 100, true))
        assertEquals(listOf(0), timed.indices(translated, 1200, 100, true))
        assertEquals(WebCaptionTiming.Waiting, WebCaptionTiming.select(true, true, "old", "old"))
        assertEquals(WebCaptionTiming.Waiting, WebCaptionTiming.select(true, true, null, "old"))
        val live = WebCaptionTiming.select(true, false, "old", "new")
        assertEquals(listOf(1), live.indices(translated, 1200, 100, true))
        assertEquals(emptyList<Int>(), live.indices(translated, 1200, 100, false))
        assertEquals(WebCaptionTiming.Timeline, WebCaptionTiming.select(false, false, null, "old"))
    }

    @Test fun onlySavingRequiresDurationAndKeepsBothTimes() {
        assertNull(action("save", duration = 0))
        assertEquals(InlineVideoAction.Download, action("download", duration = 0))
        assertEquals(InlineVideoAction.Save("key", 5000, 1500, "image", 1200), action("save"))
    }
}
