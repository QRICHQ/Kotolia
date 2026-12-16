package com.siulyn.kotolia.playback

import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.s

/** Keep speaker and language rows independent, so a long translation cannot hide a second speaker. */
internal fun captionLines(active: List<RowData>, mode: String, label: (String) -> String): List<String> {
    if (mode == "hidden") return emptyList()
    return buildList {
        for (row in active.take(2)) {
            val speaker = if (active.size > 1) label(row.s("speaker")) else ""
            val source = row.s("text")
            val target = row.s("translation")
            val lines = when (mode) {
                "original" -> listOf(source)
                "translation" -> listOf(target.ifBlank { source })
                else -> listOf(target, source).filter { it.isNotBlank() }.distinct()
            }
            lines.forEachIndexed { index, line ->
                val prefix = if (index == 0 && speaker.isNotBlank()) "$speaker  " else ""
                add(prefix + line.replace('\n', ' ').replace('\r', ' '))
            }
        }
    }
}

/** Reserve one line for each track before sharing the rest of the space between wrapped lines. */
internal fun captionBudgets(heights: List<Int>, available: Int, lineHeight: Int): List<Int> {
    if (heights.isEmpty() || available <= 0) return List(heights.size) { 0 }
    val unit = lineHeight.coerceAtLeast(1)
    val minimum = minOf(unit, available / heights.size)
    val budget = IntArray(heights.size) { minimum }
    var remaining = available - minimum * heights.size
    while (remaining >= unit) {
        val waiting = heights.indices.filter { budget[it] < heights[it] }
        if (waiting.isEmpty()) break
        for (row in waiting) {
            if (remaining < unit) break
            budget[row] += unit
            remaining -= unit
        }
    }
    return budget.mapIndexed { index, height ->
        height + remaining / heights.size + if (index < remaining % heights.size) 1 else 0
    }
}
