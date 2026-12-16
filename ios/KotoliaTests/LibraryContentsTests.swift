import XCTest
@testable import Kotolia

final class LibraryContentsTests: XCTestCase {
  let media: [Record] = [
    ["id": "a", "title": "Episode 1", "duration": 500, "position": 500, "favorite": 1],
    ["id": "b", "title": "Episode 2", "duration": 500, "position": 40, "folder": "season"],
    ["id": "c", "title": "Trailer", "position": 30, "favorite": 1],
    ["id": "d", "title": "Episode 3", "folder": "season"],
  ]

  func testResumeExcludesFinishedVideosAndTheGridIncludesEveryTitle() {
    let rows = LibraryContents(media, folder: "all", search: "")
    XCTAssertEqual(rows.inProgress.map(\.identifier), ["b", "c"])
    XCTAssertEqual(rows.videos.map(\.identifier), ["a", "b", "c", "d"])
    XCTAssertEqual(rows.counts, ["all": 4, "favorites": 2, "": 2, "season": 2])
  }

  func testAllTitlesRemainInTheGridWhenEveryVideoHasProgress() {
    let rows = LibraryContents([media[1], media[2]], folder: "all", search: "")
    XCTAssertTrue(rows.showGrid)
    XCTAssertEqual(rows.videos.map(\.identifier), ["b", "c"])
    XCTAssertEqual(rows.inProgress.map(\.identifier), ["b", "c"])
  }

  func testSearchAndFiltersPreserveOrderAndUseWholeLibraryCounts() {
    let search = LibraryContents(media, folder: "all", search: " episode ")
    XCTAssertTrue(search.inProgress.isEmpty)
    XCTAssertEqual(search.videos.map(\.identifier), ["a", "b", "d"])
    let favorites = LibraryContents(media, folder: "favorites", search: "")
    XCTAssertEqual(favorites.videos.map(\.identifier), ["a", "c"])
    let limited = LibraryContents(media, folder: "season", search: "trailer")
    XCTAssertTrue(limited.isEmpty)
    XCTAssertEqual(limited.counts["season"], 2)
  }

  func testRecentQueriesAreTrimmedDeduplicatedAndBounded() {
    let recent = (1...12).reduce([String]()) { $0.recordingQuery("Movie \($1)") }
    XCTAssertEqual(recent.count, 10)
    let updated = recent.recordingQuery(" movie 9 ")
    XCTAssertEqual(updated.first, "movie 9")
    XCTAssertFalse(updated.contains("Movie 9"))
    XCTAssertEqual(updated, updated.recordingQuery("  "))
  }

  func testSeasonHasOneResumeSlotAndOrderedEpisodesInFavorites() {
    let items: [Record] = [3, 1, 2].map { number in
      ["id": "e\(number)", "seriesId": "season", "seriesTitle": "Show", "episode": number,
       "title": "Show EP.\(number)", "position": number == 2 ? 0 : 25, "favorite": 1]
    }
    let single = LibraryContents(items, folder: "all", search: "Show 第 2 集")
    XCTAssertEqual(single.episodes["season"]?.map(\.identifier), ["e2"])
    let rows = LibraryContents(items, folder: "all", search: "")
    XCTAssertEqual(rows.inProgress.map(\.identifier), ["e3"])
    XCTAssertEqual(rows.cover(for: items[0]).identifier, "e1")
    XCTAssertEqual(rows.videos.map(\.identifier), ["e1"])
    XCTAssertFalse(rows.showGrid)
    XCTAssertEqual(rows.counts["favorites"], 1)
    let saved = LibraryContents(items, folder: "favorites", search: "show")
    XCTAssertTrue(saved.showGrid)
    XCTAssertEqual(saved.videos.map(\.identifier), ["e1"])
    XCTAssertEqual(saved.episodes["season"]?.map(\.identifier), ["e1", "e2", "e3"])
  }

  func testEmptySeriesLivesInTheCorrectFolderAndCountsAsOneFavorite() {
    let series: [Record] = [["id":"s", "title":"Harbor", "folder":"f", "favorite":1]]
    let library = LibraryContents([], folder: "f", search: "", series: series)
    XCTAssertFalse(library.isEmpty)
    XCTAssertTrue(library.videos.isEmpty)
    XCTAssertEqual(library.emptySeries.map(\.identifier), ["s"])
    XCTAssertEqual(library.counts["favorites"], 1)
    XCTAssertTrue(LibraryContents([], folder: "", search: "", series: series).isEmpty)
  }

  func testCustomCoverAndQueueUseStableMediaIDsAcrossEpisodeGaps() {
    let first: Record = ["id":"a", "seriesId":"s", "episode":3, "coverId":"b", "position":7]
    let last: Record = ["id":"b", "seriesId":"s", "episode":9, "coverId":"b"]
    let single: Record = ["id":"c", "episode":1]
    let media = [last, single, first]
    let library = LibraryContents(media, folder: "all", search: "", series: [["id":"s"]])
    XCTAssertTrue(library.emptySeries.isEmpty)
    XCTAssertEqual(library.cover(for:first).identifier, "b")
    XCTAssertEqual(library.inProgress.first?.identifier, "a")
    XCTAssertEqual(EpisodeQueue.next(after:first, in:media)?.identifier, "b")
    XCTAssertNil(EpisodeQueue.next(after:last, in:media))
    XCTAssertNil(EpisodeQueue.next(after:single, in:media))
    XCTAssertEqual(LibraryContents([first], folder: "all", search: "").cover(for:first).identifier, "a")
  }
}
