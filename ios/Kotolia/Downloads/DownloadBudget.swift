import Foundation

struct DownloadThrottle: Error {
  var seconds: Int = 0

  static func check(_ response: HTTPURLResponse) throws {
    if [429, 503].contains(response.statusCode) {
      throw DownloadThrottle(seconds: Int(response.value(forHTTPHeaderField: "Retry-After") ?? "") ?? 0)
    }
  }
}

/// FIFO permits. Cancellation removes a waiter or returns its already granted slot.
@MainActor
final class DownloadSlots {
  private var available: Int
  private var waiting: [(UUID, CheckedContinuation<Void, Error>)] = []

  init(_ count: Int) { available = count }

  func run<T>(_ body: () async throws -> T) async throws -> T {
    try Task.checkCancellation()
    if available > 0 {
      available -= 1
    } else {
      let id = UUID()
      try await withTaskCancellationHandler {
        try await withCheckedThrowingContinuation { waiting.append((id, $0)) }
      } onCancel: {
        Task { @MainActor in
          if let index = self.waiting.firstIndex(where: { $0.0 == id }) {
            self.waiting.remove(at: index).1.resume(throwing: CancellationError())
          }
        }
      }
    }
    defer {
      if waiting.isEmpty { available += 1 }
      else { waiting.removeFirst().1.resume() }
    }
    try Task.checkCancellation()
    return try await body()
  }
}

@MainActor
final class DownloadBudget {
  private static let requests = DownloadSlots(24)
  private struct RetrySerially: Error {}
  private let recovery = DownloadSlots(1)
  private var retryAt: TimeInterval = 0
  private var limitedUntil: TimeInterval = 0
  private var now: TimeInterval { ProcessInfo.processInfo.systemUptime }
  var limited: Bool { now < limitedUntil }

  func run<T>(_ body: () async throws -> T) async throws -> T {
    for attempt in 0...2 {
      do {
        if !limited {
          do {
            return try await Self.requests.run {
              guard !limited else { throw RetrySerially() }
              return try await body()
            }
          } catch is RetrySerially {
            // A sibling reported throttling while this request waited for a slot.
          }
        }
        return try await recovery.run {
          let delay = retryAt - now
          if delay > 0 { try await Task.sleep(for: .seconds(delay)) }
          return try await Self.requests.run(body)
        }
      } catch let throttle as DownloadThrottle {
        retryAt = max(retryAt, now + Double(max(1 << attempt, min(60, throttle.seconds))))
        limitedUntil = retryAt + 30
        if attempt == 2 || throttle.seconds > 60 { break }
      }
    }
    throw Problem(AppLanguage.text("Download failed. Check the link."))
  }
}
