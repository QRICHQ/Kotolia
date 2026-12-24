import XCTest
import WebKit
@testable import Kotolia

@MainActor
final class WebTransferTests: XCTestCase {
  func testVerificationIsLimitedToChallengeResponsesAndRestoresScripts() async throws {
    let url = URL(string: "https://example.org/")!
    func response(_ headers: [String: String]) -> HTTPURLResponse {
      HTTPURLResponse(url: url, statusCode: 403, httpVersion: nil, headerFields: headers)!
    }
    XCTAssertFalse(BrowserPage.isChallenge(response([:])))
    XCTAssertTrue(BrowserPage.isChallenge(response(["CF-Mitigated": "challenge"])))
    let session = BrowserSession()
    let controller = session.web.configuration.userContentController
    controller.addUserScript(WKUserScript(source: "void 0", injectionTime: .atDocumentStart, forMainFrameOnly: false))
    let scripts = controller.userScripts.map(\.source)
    session.prepareDocument(challenge: true)
    session.prepareDocument(challenge: true)
    XCTAssertTrue(controller.userScripts.isEmpty)
    session.prepareDocument(challenge: false)
    session.prepareDocument(challenge: false)
    XCTAssertTrue(controller.userScripts.map(\.source) == scripts)
  }

  func testWebContextKeepsOnlyOriginAndAgentForSecureRequests() async throws {
    let page = URL(string: "https://video.example:8443/watch?secret=123#time")!
    let context = try XCTUnwrap(WebRequestContext(page: page, agent: "Test WebView"))
    for path in ["movie.mp4", "index.m3u8", "audio.ts"] {
      let url = URL(string: "https://media.example/" + path)!
      let request = context.applying(to: rangeRequest(url, start: 0, count: 1))
      XCTAssertEqual(request.value(forHTTPHeaderField: "Referer"), "https://video.example:8443/")
      XCTAssertEqual(request.value(forHTTPHeaderField: "Origin"), "https://video.example:8443")
      XCTAssertEqual(request.value(forHTTPHeaderField: "User-Agent"), "Test WebView")
      XCTAssertEqual(request.value(forHTTPHeaderField: "Range"), "bytes=0-0")
      XCTAssertNil(request.value(forHTTPHeaderField: "Cookie"))
    }
    let insecure = URLRequest(url: URL(string: "http://media.example/movie.mp4")!)
    XCTAssertNil(context.applying(to: insecure).value(forHTTPHeaderField: "Referer"))
    XCTAssertNil(WebRequestContext(page: URL(string: "https://name:password@example.org/")!, agent: "Test"))
  }

  func testRemovalCancelsActiveOrQueuedTransfersButNeverTheFinalSave() async throws {
    let url = URL(string: "https://media.example/movie.mp4")!
    for queued in [true, false] {
      var downloads = DownloadManager()
      let session = PlaybackDownload(url, "Test", 0, "save")
      session.worker = Task { @MainActor in }
      if queued { session.enqueue() }
      downloads.add(session)
      XCTAssertTrue(downloads.beginRemoval(session.key, url.absoluteString))
      XCTAssertTrue(try XCTUnwrap(session.worker).isCancelled)
      XCTAssertTrue(downloads.isRemoving("new", url.absoluteString))
      XCTAssertFalse(downloads.beginRemoval(session.key, url.absoluteString))
      downloads.admit()
      XCTAssertEqual(session.queued, queued)
      downloads.finishRemoval(session.key)
      XCTAssertFalse(downloads.isRemoving(session.key, url.absoluteString))
    }
    var downloads = DownloadManager()
    let saving = PlaybackDownload(url, "Test", 0, "save")
    downloads.add(saving)
    saving.beginFinalization()
    XCTAssertFalse(downloads.beginRemoval(saving.key, url.absoluteString))
  }
}
