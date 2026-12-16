import XCTest
@testable import Kotolia

final class FailureMessageTests: XCTestCase {
  func testTechnicalDetailsStayOutOfMessages() {
    let raw = "index bookmark_parent already exists"
    XCTAssertEqual(failureMessage(CoreFailure(raw: raw, code: "database_failure")),
                   AppLanguage.text("Could not access the library. Check available storage and try again."))
    let fallback = AppLanguage.text("Something went wrong. Please try again.")
    XCTAssertEqual(failureMessage(CoreFailure(raw: raw, code: "core_failure")), fallback)
    XCTAssertEqual(failureMessage(NSError(domain: "test", code: 1, userInfo: [NSLocalizedDescriptionKey: raw])), fallback)
    XCTAssertEqual(failureMessage(URLError(.cannotConnectToHost)),
                   AppLanguage.text("Could not connect. Check your network and try again."))
    XCTAssertEqual(failureMessage(CocoaError(.fileReadNoPermission)),
                   AppLanguage.text("Could not access the file. Check permissions and available storage."))
  }

  func testDisplayLabelsSurvive() {
    XCTAssertEqual(CoreFailure.label("Custom"), "Custom")
    XCTAssertEqual(failureMessage(Problem("Translated")), "Translated")
    XCTAssertEqual(failureMessage(CoreFailure(raw: "Invalid video range", code: "range")),
                   CoreFailure.label("Invalid video range"))
  }
}
