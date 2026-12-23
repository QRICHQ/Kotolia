package com.siulyn.kotolia.playback

import com.siulyn.kotolia.core.obj
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSourceTest {
    private val next = PlaybackSource(obj("id" to "a"))
    private fun source(vararg fields: Pair<String, Any>) =
        PlaybackSource(obj("id" to "a", "kind" to "online_stream", *fields))

    @Test fun onlyTheSameNonLiveTimelineCanContinueInTheNativePlayer() {
        assertTrue(next.continuesTimeline(source(), false))
        assertTrue(next.continuesTimeline(source("kind" to "local", "webCaptionSource" to "page"), false))
        assertFalse(next.continuesTimeline(next, false))
        assertTrue(next.continuesTimeline(next, true))
        assertFalse(next.continuesTimeline(null, true))
        assertFalse(next.continuesTimeline(source("id" to "b"), true))
        assertFalse(next.continuesTimeline(source("webLive" to true), true))
        assertFalse(next.continuesTimeline(source("browserMedia" to true), true))
        assertFalse(source("webLive" to true).continuesTimeline(next, true))
        assertFalse(source("webCaptionSource" to "page").continuesTimeline(next, true))
        val empty = PlaybackSource(obj())
        assertFalse(empty.continuesTimeline(empty, true))
    }

    @Test fun nativePreviewExcludesBrowserMediaAndInlineLiveCaptions() {
        assertFalse(next.supportsPreview)
        assertTrue(source().supportsPreview)
        assertTrue(source("webLive" to true).supportsPreview)
        assertTrue(source("webCaptionSource" to "page").supportsPreview)
        assertFalse(source("webLive" to true, "webCaptionSource" to "page").supportsPreview)
        assertFalse(source("browserMedia" to true).supportsPreview)
    }
}
