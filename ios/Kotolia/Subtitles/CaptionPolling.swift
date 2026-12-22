import Foundation

extension LibraryStore {
  func pollCaptionTask(translating: Bool, inferring: () -> Bool) async throws {
    var waiting = translating
    var checks = 0
    var previousCloudCount: Int?
    while !Task.isCancelled {
      try await Task.sleep(for: .milliseconds(waiting ? 60 : 500))
      let attempt = captionTask.attempt
      let result = try await Core.call("status")
      try Task.checkCancellation()
      guard attempt === captionTask.attempt, attempt?.interrupted != true else { continue }
      if captionActive {
        var next = captionProgress
        next.observe(result)
        if next != captionProgress { captionProgress = next }
        let end = result.n("readyWindowEnd")
        if end > 0 && result.n("running") == 1 { attempt?.confirm(end) }
      }
      if waiting && (inferring() || listening) {
        waiting = result.n("firstTranslation") == 0
        checks += 1
        if waiting && (!listening || checks % 8 != 0) { continue }
      }
      if captionActive {
        // Network-only jobs cannot change rows until a write is accepted.
        let cloudCount = !listening && cloudSession != nil ? captionProgress.translated : nil
        if cloudCount == nil || cloudCount != previousCloudCount {
          try await refreshSubtitles(id)
          previousCloudCount = cloudCount
        }
      }
      if result.n("running") == 1 { progress = Double(result.n("percent")) / 100 }
    }
  }
}
