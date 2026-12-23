package com.siulyn.kotolia.subtitles

import com.siulyn.kotolia.core.CoreClient
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.SubtitleVersion
import com.siulyn.kotolia.core.list

/** Publish view and timing index together; parsing and index creation stay on the core client dispatcher. */
internal class SubtitleSnapshot(
    val view: RowData = RowData(),
    private val digest: ByteArray? = null,
    previous: CueTimeline? = null,
) {
    val version = SubtitleVersion(view)
    val timeline = CueTimeline(view.list("rows"), previous)

    suspend fun read(core: CoreClient, op: String, vararg args: Pair<String, Any>): SubtitleSnapshot =
        core.changedStudio(op, digest, args) { result, identity ->
            SubtitleSnapshot(result, identity, timeline)
        } ?: this
}
