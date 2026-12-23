import Foundation

extension LibraryStore {
  func listen(_ position: Int, _ bilingual: Bool, _ missing: [Record], local: Bool = false,
              automatic: Bool = false, foreignOnly: Bool = false, inputLanguage: String? = nil, requestedStyle: String? = nil,
              split: Bool? = nil, cue: CueRequest? = nil, fresh: Bool = false) {
    guard !taskRunning, let item = selected else { return }
    let split = split ?? captionSplit(resuming: !fresh)
    if !missing.isEmpty {
      preparePlaybackResources(missing, automatic: automatic) { store in
        store.listen(store.playbackMs, bilingual, [], local: local, automatic: automatic,
                     foreignOnly: foreignOnly,
                     inputLanguage: inputLanguage, requestedStyle: requestedStyle, split: split, cue: cue, fresh: fresh)
      }
      return
    }
    let operation = CaptionOperation.playback(regenerating: cue != nil, bilingual: bilingual,
                                              local: local, automatic: automatic)
    beginCaptions(operation, follow: true)
    let media = CaptionMedia(row: item)
    let version = SubtitleVersion(studio)
    let capture = media.browser && webLive ? webAudio : nil
    let key = media.id
    let resumeRun = version.resumeRun(fresh: fresh)
    let prior = resumeRun.isEmpty ? [] : studio.list("recognizedWindows")
    let priorLanguage = studio.s("watchLanguage")
    let model = modelID("asr")
    let vad = modelID("vad")
    let edition = fresh ? UUID().uuidString : version.edition
    let detectOverlap = playbackOverlapMode(split) == 2
    let cloud = bilingual && cloudEnabled
    let useLocalMT = bilingual && !cloud
    let llm = modelID("translation")
    let prompt = translationPrompt
    let backend = TranslationBackend.current
    perform(.watch, AppLanguage.text("Preparing subtitles…"), translating: useLocalMT) { [self] in
      guard key == id else { return }
      while !local && selected?.s("waitingForCache").isEmpty == false {
        try await Task.sleep(for: .milliseconds(60))
      }
      let source = try CaptionSource(access: self, media: media, local: local, position: position, capture: capture)
      defer { source.close() }
      let prepared = try await source.prepare(resumeRun)
      try Task.checkCancellation()
      guard id == key, !automatic || prepared.supportsAutomatic else { return }
      captionTask.input = .listening
      taskLabel = local ? AppLanguage.text("Generating bilingual subtitles…") : AppLanguage.text("Transcribing online audio…")
      let plan = prepared.plan
      let recognized = plan.recognized(prior)
      captionProgress = CaptionProgress(
        phase: "recognize", coverage: plan.windows.isEmpty ? nil : plan.coverage(recognized),
        streaming: true, before: prior.isEmpty && cue == nil ? studio.s("run") : "")
      let language = inputLanguage ?? (priorLanguage.isEmpty
        ? preferences.language : priorLanguage)
      let style = requestedStyle ?? preferences.style
      if cloud && cloudEnabled && cue == nil {
        cloudSession = CloudSession(store: self, style: style, watch: true, automatic: automatic || inputLanguage != nil)
      }
      let request = CaptionRequest(
        mediaID: key, local: local, format: prepared.format, model: model, vad: vad, edition: edition,
        overlap: detectOverlap, pipeline: cue == nil && !plan.windows.isEmpty && supportsCaptionPipeline,
        automatic: automatic, foreignOnly: automatic || foreignOnly, language: language,
        target: translationTarget, style: style, localTranslation: useLocalMT,
        llm: llm, backend: backend.rawValue, prompt: prompt, context: translationContext,
        fingerprint: prepared.fingerprint, windowCount: plan.windows.count,
        fromStream: prepared.first?.n("fromStream") == 1, rangeLength: plan.length,
        regenerate: cue?.selection)
      let worker = CaptionWorker(store: self, source: source, prepared: prepared, request: request)
      if let cue {
        guard !prepared.live, let window = cue.window(in: plan.windows.map(\.row)) else {
          throw Problem(AppLanguage.text("Download this video to regenerate a line."))
        }
        captionProgress.coverage = nil
        let result = try await worker.process(window)
        if cloud { try await translateRegenerated(key, style, result.row) }
        return
      }
      if plan.windows.isEmpty {
        _ = try await worker.process(prepared.first)
        await confirmCloudWindow(key)
      } else {
        try await worker.generate(recognized: recognized)
      }
      try await refreshSubtitles(key, confirmed: true)
      if captionActive, studio.heardNothing { note = CoreFailure.label("No speech detected") }
    }
  }
}
