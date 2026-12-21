package com.siulyn.kotolia.subtitles

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.shared.clock

@Composable
internal fun captionStatus(store: LibraryStore, compact: Boolean = false): String {
    if (store.stopping && store.captionActive) return stringResource(R.string.stopping_task)
    val view = store.studio
    val status = store.captions.status
    val required = view.optInt("required")
    val translated = view.optInt("translated")
    val failure = store.cloud.paused(view, store.target)
    val cloud = store.captions.cloud
    if (!store.captionActive) {
        if (compact) return ""
        if (view.optBoolean("translationPaused")) return stringResource(R.string.translation_paused)
        if (failure != null) return if (failure.failed > 0)
            stringResource(R.string.cloud_failed, failure.failed, failure.pending)
            else stringResource(R.string.cloud_interrupted)
        if (view.optBoolean("watch") && view.optLong("plannedMs") > 0) {
            val coverage = stringResource(R.string.video_coverage, clock(view.optLong("recognizedMs")), clock(view.optLong("plannedMs")))
            return if (required > 0 && view.s("translation").isNotEmpty())
                coverage + "\n" + stringResource(R.string.translated_count, translated, required) else coverage
        }
        return if (required > 0 && view.s("translation").isNotEmpty())
            stringResource(R.string.translated_count, translated, required) else ""
    }
    if (store.downloadingPack) return if (store.packDownload?.verifying == true)
        stringResource(R.string.verifying_model)
    else stringResource(R.string.model_progress, ((store.packDownload?.fraction ?: 0.0) * 100).toInt())
    val phase = status?.s("phase")
    val waiting = if (cloud != null && cloud.retrying > 0)
        " · " + stringResource(R.string.cloud_retrying, cloud.retrying) else ""
    if (cloud != null && (!store.listening || store.captions.sourceComplete))
        return stringResource(R.string.translating_count, cloud.translated, cloud.required) + waiting
    val label = when (phase) {
        "recognize" -> stringResource(R.string.transcribing)
        "speakers" -> stringResource(R.string.marking_speakers)
        "separate" -> stringResource(R.string.separating_speech)
        "translate" -> stringResource(R.string.translating)
        else -> store.busy
    }
    val windows = store.captions.coverage
    if (windows != null) {
        val covered = stringResource(R.string.video_coverage, clock(windows.completedMs), clock(windows.durationMs))
        if (compact || windows.currentEndMs == 0L) return "$label  $covered"
        val segment = stringResource(R.string.generated_until, clock(windows.currentEndMs))
        val count = when {
            cloud != null -> " · " + stringResource(R.string.translated_count, cloud.translated, cloud.required) + waiting
            failure != null -> " · " + stringResource(R.string.cloud_interrupted)
            required > 0 && view.s("translation").isNotEmpty() ->
                " · " + stringResource(R.string.translated_count, translated, required)
            else -> ""
        }
        return "$label  $covered\n$segment$count"
    }
    if (cloud != null && !store.captions.sequential) return label
    if (phase == "translate" && !store.captions.sequential) {
        val total = status.optInt("required")
        if (total > 0) return stringResource(R.string.translating_count, status.optInt("translated"), total)
        if (required > 0) return stringResource(R.string.translating_count, translated, required)
    }
    if (phase == "speakers" || phase == "separate") return label
    val processed = status?.optLong("processedMs") ?: 0L
    val total = status?.optLong("totalMs") ?: 0L
    if (store.captions.sequential || total <= 0L)
        return if (processed > 0L) label + "  " + clock(processed) else label
    return label + "  " + clock(processed.coerceAtMost(total)) + " / " + clock(total)
}
