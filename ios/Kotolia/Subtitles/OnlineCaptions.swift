import Foundation

extension LibraryStore {
  func listen(_ start: CaptionStart, missing: [ModelRecord] = [], options: RecognitionOptions = .init()) {
    guard !taskRunning, let media = selectedMedia else { return }
    let split = options.split ?? captionSplit(resuming: !options.fresh)
    if !missing.isEmpty {
      preparePlaybackResources(missing, automatic: start.automatic) { store in
        // Resume at the current clock, keeping the overlap choice made before installation.
        var resumed = start
        resumed.position = store.playbackMs
        var settings = options
        settings.split = split
        store.listen(resumed, options: settings)
      }
      return
    }
    let local = start.local
    let automatic = start.automatic
    let cue = start.cue
    beginCaptions(start.operation, follow: true)
    let version = subtitleVersion
    let capture = media.browserMedia && webLive ? webAudio : nil
    let key = media.id
    let resumeRun = version.resumeRun(fresh: options.fresh)
    let prior = resumeRun.isEmpty ? [] : version.recognizedWindows
    let priorLanguage = version.watchLanguage
    let model = modelID("asr")
    let vad = modelID("vad")
    let edition = options.fresh ? UUID().uuidString : version.edition
    let detectOverlap = playbackOverlapMode(split) == 2
    let cloud = start.bilingual && cloudEnabled
    let useLocalMT = start.bilingual && !cloud
    let llm = modelID("translation")
    let prompt = translationPrompt
    let backend = TranslationBackend.current
    perform(.watch, AppLanguage.text("Preparing subtitles…"), translating: useLocalMT) { [self] in
      guard key == id else { return }
      while !local && selectedMedia?.isWaitingForCache == true {
        try await Task.sleep(for: .milliseconds(60))
      }
      let source = try CaptionSource(access: self, media: media, local: local, position: start.position, capture: capture)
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
        streaming: true, before: prior.isEmpty && cue == nil ? subtitleVersion.run : "")
      let language = options.language ?? (priorLanguage.isEmpty
        ? preferences.language : priorLanguage)
      let style = options.style ?? preferences.style
      if cloud && cloudEnabled && cue == nil {
        cloudSession = CloudSession(store: self, style: style, watch: true, automatic: automatic || options.language != nil)
      }
      let request = CaptionRequest(
        mediaID: key, local: local, format: prepared.format, model: model, vad: vad, edition: edition,
        overlap: detectOverlap, pipeline: cue == nil && !plan.windows.isEmpty && supportsCaptionPipeline,
        automatic: automatic, foreignOnly: start.foreignOnly, language: language,
        target: translationTarget, style: style, localTranslation: useLocalMT,
        llm: llm, backend: backend.rawValue, prompt: prompt, context: translationContext,
        fingerprint: prepared.fingerprint, windowCount: plan.windows.count,
        fromStream: prepared.first?.n("fromStream") == 1, rangeLength: plan.length,
        regenerate: cue?.selection)
      let worker = CaptionWorker(runtime: self, source: source, prepared: prepared, request: request)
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
      if captionActive, subtitleSnapshot.heardNothing { note = CoreFailure.label("No speech detected") }
    }
  }
}
