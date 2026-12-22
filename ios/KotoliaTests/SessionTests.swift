import XCTest
@testable import Kotolia

final class SessionTests: XCTestCase {
  func testConfirmedReadWinsAndReselectionInvalidatesBoth() throws {
    let reads = SubtitleReads()
    let poll = try XCTUnwrap(reads.begin(confirmed: false))
    XCTAssertNil(reads.begin(confirmed: false))
    let confirmation = try XCTUnwrap(reads.begin(confirmed: true))
    XCTAssertFalse(reads.accepts(poll))
    reads.finish(poll)
    XCTAssertTrue(reads.accepts(confirmation))
    reads.invalidate()
    reads.invalidate()
    let next = try XCTUnwrap(reads.begin(confirmed: false))
    XCTAssertFalse(reads.accepts(confirmation))
    reads.finish(confirmation)
    XCTAssertTrue(reads.accepts(next))
  }

  func testClockAppliesOffsetOnceAndThrottlesOnlyForwardSamples() {
    var clock = PlaybackClock()
    clock.select(start: 31000, length: 60000)
    XCTAssertTrue(clock.recordOnce())
    XCTAssertFalse(clock.recordOnce())
    XCTAssertEqual(clock.captionPosition(offset: 2000), 29000)
    XCTAssertEqual(clock.captionPosition(offset: -1000), 32000)
    _ = clock.follow("first", at: 29000)
    XCTAssertNil(clock.priority(29249, seek: false))
    XCTAssertEqual(clock.priority(29250, seek: false)?.revision, 1)
    XCTAssertEqual(clock.priority(29249, seek: false)?.revision, 2)
    XCTAssertTrue(clock.sample(900, now: 0.1))
    XCTAssertEqual(clock.captionPosition(offset: 2000), 0)
    XCTAssertEqual(clock.priority(0, seek: true)?.session, "first")
    clock.stopFollowing()
    XCTAssertNil(clock.priority(3000, seek: true))
    clock.select(start: 0, length: 12000)
    XCTAssertTrue(clock.recordOnce())
    XCTAssertEqual(clock.duration, 12000)
  }
}
