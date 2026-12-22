import XCTest
@testable import Kotolia

final class TaskCoordinatorTests: XCTestCase {
  func testAllOperationsKeepExclusiveOwnershipUntilCleanup() throws {
    for kind in LibraryTask.allCases {
      var tasks = TaskCoordinator()
      let run = try XCTUnwrap(tasks.begin(kind, media: "A", revision: 2, label: ""))
      XCTAssertTrue(tasks.busy)
      XCTAssertEqual(tasks.phase, .preparing)
      XCTAssertEqual(run.usesCore, kind != .cloud)
      tasks.started(run)
      tasks.label = "Changed"
      XCTAssertEqual(tasks.phase, .running)
      for other in LibraryTask.allCases {
        XCTAssertNil(tasks.begin(other, media: "B", revision: 3, label: ""))
      }
      XCTAssertTrue(tasks.stop() === run)
      XCTAssertNil(tasks.stop())
      tasks.started(run)
      XCTAssertEqual(tasks.phase, .cancelling)
      tasks.finishing(run, .failed)
      XCTAssertNil(tasks.stop())
      XCTAssertNil(tasks.begin(kind, media: "A", revision: 2, label: ""))
      tasks.release(run)
      XCTAssertEqual(tasks.lastOutcome, .cancelled)
      XCTAssertFalse(tasks.busy)
    }
  }

  func testLateCleanupCannotReleaseAnotherOwnerEvenOnTheSameMedia() throws {
    var tasks = TaskCoordinator()
    let old = try XCTUnwrap(tasks.begin(.watch, media: "A", revision: 1, label: ""))
    XCTAssertTrue(tasks.stop() === old)
    tasks.finishing(old, .cancelled)
    tasks.release(old)
    let current = try XCTUnwrap(tasks.begin(.watch, media: "A", revision: 3, label: ""))
    XCTAssertFalse(old.matches("A", 3))
    XCTAssertFalse(old.matches("B", 1))
    XCTAssertTrue(current.matches("A", 3))
    tasks.finishing(old, .succeeded)
    tasks.release(old)
    XCTAssertTrue(tasks.owner === current)
    tasks.finishing(current, .failed)
    tasks.release(current)
    XCTAssertEqual(tasks.lastOutcome, .failed)
    XCTAssertEqual(tasks.phase, .idle)
  }
}
