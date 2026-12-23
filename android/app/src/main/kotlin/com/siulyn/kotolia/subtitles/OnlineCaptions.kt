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
    start: CaptionStart, missing: List<ModelRecord>, options: RecognitionOptions = RecognitionOptions(),
) {
    if (!canEditStudio) return
    val media = selectedMedia ?: return
    val local = start.local
    val automatic = start.automatic
    val cue = start.cue
    val fresh = options.fresh
    val inputLanguage = options.language ?: subtitleVersion.watchLanguage.ifEmpty { language }
    val style = options.style ?: preferredStyle
    val split = options.split ?: captionSplit(!fresh)
    beginCaptions(start.operation, follow = true)
    val mediaId = media.id
    val version = subtitleVersion
    val capture = webAudio?.takeIf { media.browserMedia && webLive }
    val model = modelId("asr")
    val vad = modelId("vad")
    val resumeRun = version.resumeRun(fresh)
    val prior = if (resumeRun.isEmpty()) emptyList() else version.recognizedWindows
    val edition = if (fresh) UUID.randomUUID().toString() else version.edition
    val detectOverlap = split && playbackDuration > 0
    val useCloud = start.bilingual && cloud.enabled
    val localTranslation = start.bilingual && !useCloud
    val llm = if (localTranslation) modelId("translation") else ""
    val prompt = if (localTranslation) translationPrompt else ""
    val backend = translationBackend
    perform(LibraryTask.Watch, message(R.string.preparing_subtitles), translating = localTranslation) {
        installMissingModels(missing)
        if (id != mediaId) return@perform
        val input = PlaybackInput(this)
        val source = CaptionSource(input, media, local, start.position, capture)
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
                edition = edition, overlap = detectOverlap, automatic = automatic, foreignOnly = start.foreignOnly,
                pipeline = cue == null && plan.windows.isNotEmpty() && supportsCaptionPipeline,
                language = inputLanguage, target = target, style = style, localTranslation = localTranslation,
                llm = llm, backend = backend, prompt = prompt, context = translationContext,
                fingerprint = source.fingerprint, windowCount = plan.windows.size,
                fromStream = source.first?.optBoolean("fromStream") == true,
                rangeLength = plan.length, regenerate = cue?.selection,
            )
            val worker = CaptionWorker(input, source, config)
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
                    captions.before = if (prior.isEmpty()) subtitleVersion.run else ""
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
