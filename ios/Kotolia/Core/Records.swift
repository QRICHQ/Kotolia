import Foundation

typealias Record = [String: Any]
extension Dictionary where Key == String, Value == Any {
  func s(_ key: String) -> String { self[key] as? String ?? "" }
  func n(_ key: String) -> Int { (self[key] as? NSNumber)?.intValue ?? 0 }
  func list(_ key: String) -> [Record] { self[key] as? [Record] ?? [] }
  var identifier: String { s("id") }
}

/// The state response is replaced as one unit after a reload.
struct LibrarySnapshot {
  private let data: Record
  let bookmarks: [BookmarkRecord]
  let history: [BookmarkRecord]
  let series: [SeriesRecord]
  let downloads: [DownloadRecord]

  init(_ data: Record = [:]) {
    self.data = data
    bookmarks = data.list("bookmarks").map(BookmarkRecord.init)
    history = data.list("history").map(BookmarkRecord.init)
    series = data.list("series").map(SeriesRecord.init)
    downloads = data.list("tasks").map(DownloadRecord.init)
  }

  var media: [Record] { data.list("media") }
  var streams: [Record] { data.list("streams") }
  var models: [Record] { data.list("models") }
  var modelPacks: [Record] { data.list("modelPacks") }
  var folders: [Record] { data.list("folders") }
  var bookmarkFolders: [Record] { data.list("bookmarkFolders") }
  var historyDays: Int { data.n("historyDays") }
  var faithfulPrompt: String { data.s("faithfulPrompt") }
  var defaults: Record? { data["defaults"] as? Record }
}

struct BookmarkRecord {
  let row: Record
  var id: String { row.identifier }
  var url: String { row.s("url") }
  var title: String { row.s("title") }
}

struct SeriesRecord {
  let row: Record
  var id: String { row.identifier }
  var folder: String { row.s("folder") }
  var favorite: Bool { row.n("favorite") == 1 }
}

struct DownloadRecord {
  let row: Record
  var id: String { row.identifier }
  var title: String { row.s("title") }
  var url: String { row.s("url") }
  var createdAt: Int { row.n("created_at") }
  var bytes: Int { row.n("downloaded_bytes") }
  var total: Int { row.n("total_bytes") }
  var segments: Int { row.n("completed_segments") }
  var count: Int { row.n("total_segments") }
  var failed: Bool { row.s("status") == "failed" }
}
