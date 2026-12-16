import XCTest
import UIKit
@testable import Kotolia

final class BrowserInteractionTests: XCTestCase {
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
