import XCTest
@testable import Kotolia

final class DiagnosticsTests: XCTestCase {
  func testExportContainsOnlySafeFields() async throws {
    Diagnostics.event("diagnostics.export")
    Diagnostics.event("private-test-value")
    let report = await Diagnostics.snapshot()
    let text = try XCTUnwrap(report)
    XCTAssertTrue(text.contains("Kotolia "))
    XCTAssertTrue(text.contains("diagnostics.export"))
    XCTAssertFalse(text.contains("private-test-value"))
    let document = DiagnosticDocument(text)
    XCTAssertEqual(document.data, Data(text.utf8))
    XCTAssertTrue(DiagnosticDocument.readableContentTypes.contains(.plainText))
  }
}
