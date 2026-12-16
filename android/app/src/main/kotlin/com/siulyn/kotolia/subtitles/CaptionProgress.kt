package com.siulyn.kotolia.subtitles

import androidx.compose.runtime.*
import com.siulyn.kotolia.cloud.CloudProgress
import com.siulyn.kotolia.core.RowData

/** A seek must not count any of the skipped video as processed. */
internal data class WindowCoverage(
    val completedMs: Long, val durationMs: Long, val currentEndMs: Long,
) {
    companion object {
        fun from(completed: Collection<RowData>, durationMs: Long, currentEndMs: Long): WindowCoverage {
            var span = 0L
            var end = 0L
            for (window in completed.sortedBy { it.getLong("anchor") }) {
                val start = maxOf(end, window.getLong("anchor"))
                val until = window.getLong("end").coerceAtMost(durationMs)
                if (until > start) {
                    span += until - start
                    end = until
                }
            }
            return WindowCoverage(span, durationMs, currentEndMs)
        }
    }
}

internal class CaptionProgress {
    var status by mutableStateOf<RowData?>(null)
    var coverage by mutableStateOf<WindowCoverage?>(null)
    var sequential by mutableStateOf(false)
    var sourceComplete by mutableStateOf(false)
    var cloud by mutableStateOf<CloudProgress?>(null)
    var onTimeline: ((RowData) -> Unit)? = null

    fun reset() {
        status = null
        coverage = null
        sequential = false
        sourceComplete = false
        cloud = null
        onTimeline = null
    }
}
