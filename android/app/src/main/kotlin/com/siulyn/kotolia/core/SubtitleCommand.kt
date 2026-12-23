package com.siulyn.kotolia.core

import org.json.JSONArray

/** Loading and selecting share a wire operation. Only selection sends a run to persist. */
internal sealed class SubtitleCommand(val op: String, vararg val args: Pair<String, Any>) {
    data object Load : SubtitleCommand("studio")
    class Select(run: String, translation: String? = null) : SubtitleCommand(
        "studio", "run" to run, *translation?.let { arrayOf("translation" to it) }.orEmpty(),
    )
    class Save(rows: JSONArray, offset: Int) : SubtitleCommand("save", "offset" to offset, "rows" to rows)
    class Import(content: String) : SubtitleCommand("import", "content" to content)
    class Offset(ms: Int) : SubtitleCommand("offset", "offset" to ms)
    class ClearCue(id: Long) : SubtitleCommand("clearCueTranslation", "cue" to id)
    class UndoCue(id: Long) : SubtitleCommand("undoCueTranslation", "cue" to id)
    data object ClearTranslation : SubtitleCommand("clearTranslation")
    data object DeleteTranslation : SubtitleCommand("deleteTranslation")
    data object DeleteRun : SubtitleCommand("deleteRun")
}
