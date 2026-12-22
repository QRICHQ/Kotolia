import XCTest
@testable import Kotolia

@MainActor
final class DownloadTests: XCTestCase {
  func testQueueFillsVacanciesInOrder() async throws {
    let store = LibraryStore()
    let saved = UserDefaults.standard.object(forKey: "videoLimit")
    defer { UserDefaults.standard.set(saved, forKey: "videoLimit") }
    UserDefaults.standard.removeObject(forKey: "videoLimit")
    let videos = (0..<6).map { index in
      PlaybackDownload(URL(string: "https://example.org/\(index).mp4")!, "Test", 0, UUID().uuidString)
    }
    for video in videos { video.queued = true }
    store.transfers = videos
    store.startQueuedDownloads()
    XCTAssertEqual(videos.map(\.queued), [false, false, false, true, true, true])
    videos[1].completed = true
    store.startQueuedDownloads()
    XCTAssertFalse(videos[3].queued)
    XCTAssertTrue(videos[4].queued)
    UserDefaults.standard.set(1, forKey: "videoLimit")
    store.startQueuedDownloads()
    XCTAssertTrue(videos[4].queued)
    UserDefaults.standard.set(6, forKey: "videoLimit")
    store.startQueuedDownloads()
    XCTAssertFalse(videos.contains(where: { $0.queued }))
  }

  func testDownloadsShareRequestSlots() async throws {
    let budgets = (0..<6).map { _ in DownloadBudget() }
    var active = 0, peak = 0
    try await withThrowingTaskGroup(of: Void.self) { group in
      for budget in budgets {
        for _ in 0..<16 {
          group.addTask { @MainActor in
            try await budget.run {
              active += 1
              peak = max(peak, active)
              defer { active -= 1 }
              try await Task.sleep(for: .milliseconds(30))
            }
          }
        }
      }
      try await group.waitForAll()
    }
    XCTAssertEqual(peak, 24)
    XCTAssertEqual(active, 0)
  }

  func testCancellingWaiterReturnsSlot() async throws {
    let slots = DownloadSlots(1)
    try await slots.run {
      let waiting = Task { try await slots.run { XCTFail("Cancelled request was started") } }
      await Task.yield()
      waiting.cancel()
      do {
        try await waiting.value
        XCTFail("Cancellation was ignored")
      } catch is CancellationError {}
    }
    let result = try await slots.run { 42 }
    XCTAssertEqual(result, 42)
  }

  func testBackoffAndRecovery() async throws {
    let budget = DownloadBudget()
    var tries = 0
    try await budget.run {
      tries += 1
      if tries == 1 { throw DownloadThrottle() }
    }
    XCTAssertEqual(tries, 2)
    XCTAssertTrue(budget.limited)
  }
}
