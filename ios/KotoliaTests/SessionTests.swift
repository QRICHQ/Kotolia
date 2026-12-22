import XCTest
@testable import Kotolia

final class SessionTests: XCTestCase {
  func testSnapshotsDistinguishLoadingFromEmptyAndPreserveEditedRows() {
    let loading = SubtitleSnapshot(["run": "old"])
    XCTAssertNil(loading.studio["rows"])
    let empty = SubtitleSnapshot(["rows": [Record]()], previous: loading.reference)
    XCTAssertNotNil(empty.studio["rows"])
    XCTAssertNil(empty.timeline.selection(at: 100).location)
    let row: Record = ["id": 7, "start": 50, "end": 150, "text": "Manual", "edited": 1]
    let edited = SubtitleSnapshot(["run": "new", "rows": [row]], previous: empty.reference)
    XCTAssertEqual(edited.timeline.selection(at: 100).active, [0])
    XCTAssertEqual(edited.timeline.filtered(by: "Manual").first?.n("edited"), 1)
    XCTAssertNil(loading.studio["rows"])
  }

  func testClearingPicturesAndChangingMediaDropEphemeralCues() throws {
    var session = SubtitleSession()
    let picture: Record = ["start": 100, "end": 200]
    let token = try XCTUnwrap(session.reads.begin(confirmed: false))
    session.showPictures("bitmap", [picture])
    XCTAssertEqual(session.pictureCues.first?.n("start"), 100)
    session.clearPictures()
    XCTAssertTrue(session.pictureTrack.isEmpty && session.pictureCues.isEmpty)
    session.showPictures("bitmap", [picture])
    session.reset()
    XCTAssertFalse(session.reads.accepts(token))
    XCTAssertTrue(session.pictureTrack.isEmpty && session.pictureCues.isEmpty)
    XCTAssertNil(session.snapshot.studio["rows"])
  }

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
