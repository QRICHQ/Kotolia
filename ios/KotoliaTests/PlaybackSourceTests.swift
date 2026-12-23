import XCTest
@testable import Kotolia

final class PlaybackSourceTests: XCTestCase {
  private let next = PlaybackSource(row: ["id": "a"])
  private func source(_ fields: Record = [:]) -> PlaybackSource {
    let stream: Record = ["id": "a", "kind": "online_stream", "url": "https://example.org/video.mp4"]
    return PlaybackSource(row: stream.merging(fields) { _, value in value })
  }

  func testOnlyTheSameNonLiveTimelineCanContinueInTheNativePlayer() {
    XCTAssertTrue(next.continuesTimeline(from: source(), captionsActive: false))
    XCTAssertTrue(next.continuesTimeline(from: source(["kind": "local", "webCaptionSource": "page"]), captionsActive: false))
    XCTAssertFalse(next.continuesTimeline(from: next, captionsActive: false))
    XCTAssertTrue(next.continuesTimeline(from: next, captionsActive: true))
    XCTAssertFalse(next.continuesTimeline(from: nil, captionsActive: true))
    XCTAssertFalse(next.continuesTimeline(from: source(["id": "b"]), captionsActive: true))
    XCTAssertFalse(next.continuesTimeline(from: source(["webLive": true]), captionsActive: true))
    XCTAssertFalse(next.continuesTimeline(from: source(["browserMedia": true]), captionsActive: true))
    XCTAssertFalse(source(["webLive": true]).continuesTimeline(from: next, captionsActive: true))
    XCTAssertFalse(source(["webCaptionSource": "page"]).continuesTimeline(from: next, captionsActive: true))
    let empty = PlaybackSource(row: [:])
    XCTAssertFalse(empty.continuesTimeline(from: empty, captionsActive: true))
  }

  func testNativePreviewAndCacheRetentionAreSeparateDecisions() throws {
    let url = try XCTUnwrap(URL(string: source().url))
    XCTAssertFalse(next.supportsPreview)
    XCTAssertTrue(source().supportsPreview)
    XCTAssertTrue(source(["webLive": true]).supportsPreview)
    XCTAssertTrue(source(["webCaptionSource": "page"]).supportsPreview)
    let live = source(["webLive": true, "webCaptionSource": "page"])
    XCTAssertFalse(live.supportsPreview)
    XCTAssertFalse(live.keepsPreview(url))
    let browser = source(["browserMedia": true])
    XCTAssertFalse(browser.supportsPreview)
    XCTAssertTrue(browser.keepsPreview(url))
    XCTAssertFalse(browser.keepsPreview(url.appendingPathComponent("other")))
  }
}
