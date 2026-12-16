import XCTest
@testable import Kotolia

final class IOSReleaseTests: XCTestCase {
  private func item(_ version: String, draft: Bool = false, prerelease: Bool? = nil,
                    android: Bool = false) -> [String: Any] {
    let name = android ? "Kotolia.apk" : "Kotolia-v\(version)-unsigned.ipa"
    return [
      "tag_name": "v" + version, "draft": draft, "prerelease": prerelease ?? version.contains("-"),
      "assets": [["state": "uploaded", "name": name]], "html_url": "https://example.org"
    ]
  }

  private func best(_ items: [[String: Any]], _ current: String, _ pre: Bool) throws -> IOSRelease.Update? {
    let releases = try IOSRelease.parse(JSONSerialization.data(withJSONObject: items))
    return try IOSRelease.select(releases, installed: current, includePrereleases: pre)
  }

  func testVersionOrder() throws {
    let versions = ["0.9.99", "0.10.0-alpha.1", "0.10.0-beta.2", "0.10.0-rc",
                    "0.10.0-rc.2", "0.10.0-rc.10", "0.10.0", "1.0.0-alpha"]
    for (a, b) in zip(versions, versions.dropFirst()) {
      XCTAssertEqual(try best([item(b)], a, true)?.version, b)
      XCTAssertNil(try best([item(a)], b, true))
    }
  }

  func testHighestEligibleRelease() throws {
    let items = [item("0.3.0-rc.10"), item("0.3.0-rc.2"), item("0.2.0"),
                 item("1.0.0", draft: true), item("3.0.0", android: true), item("9.0.0/other"),
                 item("1.0.0-rc.01"), item("0.3.0-beta", prerelease: false)]
    XCTAssertEqual(try best(items, "0.2.0-rc.1", false)?.version, "0.2.0")
    XCTAssertEqual(try best(items, "0.2.0", true)?.page.absoluteString,
                   "https://github.com/QRICHQ/Kotolia/releases/tag/v0.3.0-rc.10")
    XCTAssertNil(try best(items, "0.3.0-rc.2", false))
    XCTAssertNil(try best(items, "1.0.0", true))
    XCTAssertNil(try best([item("0.3.0", prerelease: true)], "0.2.0", false))
  }
}
