import XCTest
import UIKit
@testable import Kotolia

final class BrowserInteractionTests: XCTestCase {
  func testInlineActionsBelongToTheCurrentVideoAndDocument() throws {
    let source = try XCTUnwrap(URL(string: "https://example.org/video.mp4"))
    func action(_ name: String, live: Int = 0, duration: Int = 5000,
                ticket: String = "page", video: String? = nil) -> InlineVideoAction? {
      let intent: Record = ["name": name, "ticket": ticket, "source": video ?? source.absoluteString,
                            "time": 1200, "cover": "image"]
      let result: Record = ["inlineIntent": intent, "videoKey": "key", "time": 1500,
                            "liveStream": live, "duration": duration]
      return InlineVideoAction(result, ticket: "page", source: source)
    }
    XCTAssertNil(action("save", ticket: "previous"))
    XCTAssertNil(action("stop", video: "other"))
    XCTAssertNil(action("unknown"))
    XCTAssertNil(InlineVideoAction([:], ticket: "page", source: source))
    XCTAssertEqual(action("generate", live: 1), .generate)
    XCTAssertEqual(action("stop", live: 1), .stop)
    XCTAssertNil(action("save", live: 1))
    XCTAssertNil(action("download", live: 1))
    XCTAssertNil(action("save", duration: 0))
    XCTAssertEqual(action("download", duration: 0), .download)
    XCTAssertEqual(action("save"), .save(.init(videoKey: "key", duration: 5000, position: 1500,
                                               cover: "image", coverTime: 1200)))
  }

  func testPlaybackAudioIsBoundToThisPlayerAndCannotSaveOrDownload() throws {
    let link = try XCTUnwrap(URL(string: "https://example.org/video.mp4"))
    func decode(_ name: String, key: String = "player", ticket: String = "page",
                url: URL? = nil, blocked: Bool = false) -> InlineVideoAction? {
      let intent: Record = ["name": name, "ticket": ticket, "webSource": key]
      let result: Record = ["inlineControls": 1, "webSource": "player", "blocked": blocked, "inlineIntent": intent]
      return InlineVideoAction(result, ticket: "page", source: url)
    }
    XCTAssertEqual(decode("generate"), .audio(key: "player", start: true))
    XCTAssertEqual(decode("stop", url: link), .audio(key: "player", start: false))
    XCTAssertNil(decode("generate", key: "other"))
    XCTAssertNil(decode("generate", ticket: "previous"))
    XCTAssertNil(decode("generate", url: link))
    XCTAssertNil(decode("generate", blocked: true))
    XCTAssertNil(decode("save"))
    XCTAssertNil(decode("download"))
    XCTAssertNil(decode("download", url: link))
  }

  func testBufferedCaptionsFollowTheClockAfterPauseSeekAndTranslation() {
    let rows: [Record] = [["start": 1000, "end": 2000], ["start": 6000, "end": 7000]]
    let timeline = SubtitleTimeline(rows)
    let timed = WebCaptionTiming.select(live: true, readsAhead: true, previous: "old", run: "new")
    XCTAssertEqual(timed.indices(timeline, position: 1000, offset: 100, showLatest: true), [])
    XCTAssertEqual(timed.indices(timeline, position: 1100, offset: 100, showLatest: false), [0])
    XCTAssertEqual(timed.indices(timeline, position: 2100, offset: 100, showLatest: true), [])
    let translated = SubtitleTimeline(rows.map { $0.merging(["translation": "done"]) { _, new in new } },
                                      reusing: timeline.timing)
    XCTAssertEqual(timed.indices(translated, position: 6100, offset: 100, showLatest: true), [1])
    XCTAssertEqual(timed.indices(translated, position: 1200, offset: 100, showLatest: true), [0])
    XCTAssertEqual(WebCaptionTiming.select(live: true, readsAhead: true, previous: "old", run: "old"), .waiting)
    XCTAssertEqual(WebCaptionTiming.select(live: true, readsAhead: true, previous: nil, run: "old"), .waiting)
    let live = WebCaptionTiming.select(live: true, readsAhead: false, previous: "old", run: "new")
    XCTAssertEqual(live.indices(translated, position: 1200, offset: 100, showLatest: true), [1])
    XCTAssertEqual(live.indices(translated, position: 1200, offset: 100, showLatest: false), [])
    XCTAssertEqual(WebCaptionTiming.select(live: false, readsAhead: false, previous: nil, run: "old"), .timeline)
  }

  func testSearchEngineLogosLoadFromCatalog() {
    for engine in SearchEngine.allCases {
      let logo = UIImage(resource: engine.logoResource)
      XCTAssertGreaterThan(logo.size.width, 0, engine.rawValue)
      XCTAssertGreaterThan(logo.size.height, 0, engine.rawValue)
    }
  }

  func testMovingBookmarkFolderExcludesAllDescendants() {
    let folders: [Record] = [
      ["id": "a", "parent": ""], ["id": "b", "parent": "a"],
      ["id": "c", "parent": "b"], ["id": "d", "parent": ""],
    ]
    let move = BookmarkDestination.moveFolder(folders[0])
    XCTAssertEqual(move.availableFolders(folders).map(\.identifier), ["d"])
    let save = BookmarkDestination.save(["url": "https://example.org"])
    XCTAssertEqual(save.availableFolders(folders).count, 4)
  }

  func testAddressRecognizesVideoAndRejectsInvalidOrPrivateCredentials() throws {
    let link = try BrowserAddress.parse("  example.org/Video.MP4?time=45  ")
    XCTAssertEqual(link.scheme, "https")
    XCTAssertTrue(link.isVideo)
    XCTAssertFalse(try BrowserAddress.parse("https://example.org/app").isVideo)
    for text in ["", "https://", "file:///abc", "https://name:pass@example.org",
                 "https://example.org/path\nhttps://example.org/two"] {
      XCTAssertThrowsError(try BrowserAddress.parse(text), text)
    }
  }

  func testBrowserBarNeedsSustainedScrollAndReopensAfterReverseScroll() {
    var scroll = BrowserScroll()
    let size = CGSize(width: 360, height: 780)
    func compact(_ y: CGFloat, _ current: Bool) -> Bool {
      scroll.update(position: y, limit: 600, size: size, compact: current)
    }
    XCTAssertFalse(compact(0, false))
    XCTAssertFalse(compact(60, false))
    XCTAssertTrue(compact(90, false))
    XCTAssertTrue(compact(93, true))
    XCTAssertTrue(compact(89, true))
    XCTAssertFalse(compact(73, true))
    XCTAssertFalse(compact(81, false))
    XCTAssertTrue(compact(112, false))
    XCTAssertFalse(compact(-60, true))
  }

  func testLayoutChangesAndRubberBandTravelDoNotCollapseOrExpand() {
    var scroll = BrowserScroll()
    let flat = CGSize(width: 640, height: 860)
    let folded = CGSize(width: 310, height: 860)
    XCTAssertFalse(scroll.update(position: 100, limit: 600, size: flat, compact: false))
    XCTAssertFalse(scroll.update(position: 210, limit: 600, size: folded, compact: false))
    XCTAssertTrue(scroll.update(position: 600, limit: 600, size: folded, compact: false))
    XCTAssertTrue(scroll.update(position: 700, limit: 600, size: folded, compact: true))
    XCTAssertTrue(scroll.update(position: 600, limit: 600, size: folded, compact: true))
    scroll.reset()
    XCTAssertFalse(scroll.update(position: 0, limit: 0, size: folded, compact: false))
    XCTAssertFalse(scroll.update(position: 200, limit: 0, size: folded, compact: false))
  }
}
