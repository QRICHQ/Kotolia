import Foundation
import KotoliaAudio

/// An online reader and its producer must both exit before another window can start.
@MainActor
final class CaptionWorker {
  private let store: LibraryStore
  private let source: CaptionSource
  private let prepared: CaptionSource.Prepared
  private let request: CaptionRequest
  private var ends: [Int]
  private var prefetch: Bool { request.pipeline && request.local && request.localTranslation }

  init(store: LibraryStore, source: CaptionSource, prepared: CaptionSource.Prepared, request: CaptionRequest) {
    self.store = store
    self.source = source
    self.prepared = prepared
    self.request = request
    ends = prepared.plan.ends
  }

  func process(_ input: Record?, attempt: WindowAttempt? = nil, nextEnd: Int = 0,
               deferPast: Bool = false) async throws -> WindowResult {
    try Task.checkCancellation()
    let token = attempt?.token ?? source.session
    let priority = request.localTranslation
      ? store.prepareTranslation(request.mediaID, session: token).1 : store.captionPosition
    let args = request.arguments(session: token, priority: priority,
      anchor: input?.n("anchor") ?? (prepared.live ? source.position : 0),
      end: input?.n("end") ?? 0, nextEnd: nextEnd, deferPast: deferPast,
      preview: prepared.preview, windowEnds: ends)
    var finished = false
    let reader = Task {
      defer { finished = true }
      if store.stopping || attempt?.interrupted == true { throw CancellationError() }
      let row = try await Core.call(request.operation, args, original: source.original)
      ends = []
      return WindowResult(row: row)
    }
    do {
      if request.local { return try await reader.value }
      let open = try await awaitCaptionStream(token, finished: { finished },
        interrupted: { attempt?.interrupted == true }, status: { try await Core.call("status").s("stream") })
      if open { try await source.supply(input, token, prepared, attempt: attempt) }
      return try await reader.value
    } catch {
      if finished {
        // Prefer the decoder's failure code to an error pushing to an already closed stream.
        _ = try await reader.value
      } else {
        _ = try? await Core.call("interruptWindow", ["session": token])
        _ = kt_stream_push(token, nil, 0)
        _ = try? await reader.value
      }
      throw error
    }
  }

  func generate(recognized: Set<Int>) async throws {
    let plan = prepared.plan
    let queue = try CaptionScheduler(plan.windows)
    var heard = recognized
    var interrupted = false
    while true {
      try Task.checkCancellation()
      try await source.yieldToPlayer()
      guard let choice = queue.next(at: store.captionPosition, interrupted: interrupted) else { break }
      let next = prefetch ? choice.nextEnd : 0
      var attempt = WindowAttempt(choice.window, ready: next == 0 ? nil : { [weak store, heard] in
        store?.captionProgress.coverage = plan.coverage(heard.union([choice.window.start]))
      })
      store.captionTask.attempt = attempt
      defer {
        interrupted = attempt.interrupted
        store.captionTask.attempt = nil
      }
      do {
        let result: WindowResult
        if request.local {
          result = try await process(choice.window.row, attempt: attempt, nextEnd: next, deferPast: choice.deferPast)
        } else {
          result = try await retryCaption(changed: { source.changed }, interrupted: { attempt.interrupted }) { retry in
            if retry > 0 {
              attempt = WindowAttempt(choice.window)
              store.captionTask.attempt = attempt
            }
            try await source.reconnect(plan)
            if attempt.interrupted { throw CancellationError() }
            return try await process(choice.window.row, attempt: attempt, deferPast: choice.deferPast)
          }
        }
        try await store.refreshSubtitles(request.mediaID, confirmed: true)
        let remaining = queue.commit(choice, result)
        heard.formUnion(result.completed)
        heard.insert(choice.window.start)
        store.captionProgress.coverage = plan.coverage(heard)
        if remaining == 0 { break }
      } catch {
        try Task.checkCancellation()
        if !attempt.interrupted { throw error }
        // The decoder may have committed individual rows before the seek.
        try await store.refreshSubtitles(request.mediaID)
      }
    }
  }
}

/// The reader can finish from cache while the status request is in flight.
@MainActor
func awaitCaptionStream(_ token: String, finished: () -> Bool, interrupted: () -> Bool,
                        status: () async throws -> String,
                        sleep: () async throws -> Void = { try await Task.sleep(for: .milliseconds(60)) }) async throws -> Bool {
  while !finished() {
    try Task.checkCancellation()
    if interrupted() { throw CancellationError() }
    let current = try await status()
    try Task.checkCancellation()
    if finished() { return false }
    if interrupted() { throw CancellationError() }
    if current == token { return true }
    try await sleep()
  }
  return false
}
