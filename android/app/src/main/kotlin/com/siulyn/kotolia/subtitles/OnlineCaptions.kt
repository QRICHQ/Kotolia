package com.siulyn.kotolia.subtitles

import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.app.LibraryTask
import com.siulyn.kotolia.cloud.followCloud
import com.siulyn.kotolia.cloud.translateRegenerated
import com.siulyn.kotolia.core.*
import com.siulyn.kotolia.models.captionSplit
import com.siulyn.kotolia.models.installMissingModels
import com.siulyn.kotolia.models.modelId
import com.siulyn.kotolia.models.preferredStyle
import com.siulyn.kotolia.models.translationContext
import java.util.UUID

internal fun LibraryStore.listen(
    position: Long, bilingual: Boolean, missing: List<RowData>, local: Boolean,
    automatic: Boolean = false, foreignOnly: Boolean = automatic, inputLanguage: String = studio.s("watchLanguage").ifEmpty { language },
    style: String = preferredStyle, fresh: Boolean = false, split: Boolean = captionSplit(!fresh), cue: CueRequest? = null,
) {
    if (!canEditStudio) return
    val item = selected ?: return
    val operation = CaptionOperation.playback(regenerating = cue != null, bilingual = bilingual,
        local = local, automatic = automatic)
    beginCaptions(operation, follow = true)
    val media = CaptionMedia(item)
    val mediaId = media.id
    val version = SubtitleVersion(studio)
    val capture = webAudio?.takeIf { media.browser && webLive }
    val model = modelId("asr")
    val vad = modelId("vad")
    val resumeRun = version.resumeRun(fresh)
    val prior = if (resumeRun.isEmpty()) emptyList() else studio.list("recognizedWindows")
    val edition = if (fresh) UUID.randomUUID().toString() else version.edition
    val detectOverlap = split && playbackDuration > 0
    val useCloud = bilingual && cloud.enabled
    val localTranslation = bilingual && !useCloud
    val llm = if (localTranslation) modelId("translation") else ""
    val prompt = if (localTranslation) translationPrompt else ""
    val backend = translationBackend
    perform(LibraryTask.Watch, message(R.string.preparing_subtitles), translating = localTranslation) {
        installMissingModels(missing)
        if (id != mediaId) return@perform
        val source = CaptionSource(PlaybackInput(this), media, local, position, capture)
        try {
            source.prepare(resumeRun)
            if (id != mediaId || (automatic && !source.supportsAutomatic)) return@perform
            captionTask.listen()
            taskLabel = if (local) message(R.string.transcribing) else message(R.string.transcribing_online_audio)
            progress = 0f
            val plan = source.plan
            captions.sequential = source.live || plan.windows.isEmpty()
            val config = CaptionRequest(
                mediaId = mediaId, local = local, format = source.format, model = model, vad = vad,
                edition = edition, overlap = detectOverlap, automatic = automatic, foreignOnly = foreignOnly,
                pipeline = cue == null && plan.windows.isNotEmpty() && supportsCaptionPipeline,
                language = inputLanguage, target = target, style = style, localTranslation = localTranslation,
                llm = llm, backend = backend, prompt = prompt, context = translationContext,
                fingerprint = source.fingerprint, windowCount = plan.windows.size,
                fromStream = source.first?.optBoolean("fromStream") == true,
                rangeLength = plan.length, regenerate = cue?.selection,
            )
            val worker = CaptionWorker(this, source, config)
            if (cue != null) {
                val window = cue.window(plan.windows.map { it.row })
                if (source.live || window == null) throw UserFailure(message(R.string.regenerate_unavailable))
                captions.sequential = true
                val result = worker.process(window)
                if (useCloud) translateRegenerated(mediaId, style, result.row)
                return@perform
            }
            followCloud(useCloud, mediaId, style, automatic) { publish ->
                if (plan.windows.isEmpty()) {
                    worker.process(source.first)
                    publish()
                } else {
                    captions.before = if (prior.isEmpty()) studio.s("run") else ""
                    worker.generate(plan.recognized(prior)) {
                        if (useCloud) publish() else refreshSubtitles(mediaId, confirmed = true)
                    }
                }
            }
            if (refreshSubtitles(mediaId, confirmed = true)?.heardNothing == true)
                note = message(R.string.core_no_speech_detected)
        } finally {
            source.close()
        }
    }
}
