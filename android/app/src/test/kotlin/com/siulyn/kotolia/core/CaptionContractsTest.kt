package com.siulyn.kotolia.core

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class CaptionContractsTest {
    @Test fun boundaryValidationAndSparseReplies() {
        assertNull(CaptionWindow.decode(obj("end" to 10)))
        assertNull(CaptionWindow.decode(obj("anchor" to 10, "end" to 10)))
        val row = obj("anchor" to 10, "end" to 20, "extra" to true)
        val window = requireNotNull(CaptionWindow.decode(row))
        assertSame(row, window.row)
        assertTrue(window.contains(10))
        assertFalse(window.contains(20))
        assertTrue(WindowResult(obj("deferred" to true)).completed.isEmpty())
        assertEquals(listOf(10L), WindowResult(obj("completed" to JSONArray(listOf(row)))).completed)
        val version = SubtitleVersion(obj("watch" to true, "run" to "source"))
        assertEquals("source", version.resumeRun(false))
        assertEquals("", version.resumeRun(true))
    }

    @Test fun cloudRecognitionCannotLeakLocalTranslationOptions() {
        val request = CaptionRequest(
            "video", false, "ts", "asr", "vad", "edition", true, false, false, true,
            "ja", "en", "natural", false, "model", "gpu", "instructions", 2, "key", 2, false, 0, null,
        )
        assertEquals("listen", request.operation)
        val args = request.arguments("session", 40, 30, 60, 0, false, true, JSONArray()).toMap()
        assertEquals("", args["llm"])
        assertEquals("", args["translationPrompt"])
        assertEquals("cpu", args["translationBackend"])
        assertEquals(0, args["contextLines"])
        assertEquals(true, args["overlapOnly"])
        assertEquals(false, args["explicit"])
        assertFalse(args.containsKey("regenerate"))
    }
}
