import Foundation

/// Read-only view of a selection. Keep the original record for platform and subtitle fields.
struct MediaRecord {
  let row: Record

  var title: String { row.s("title") }
  var position: Int { row.n("position") }
  var duration: Int { row.n("duration") }
  var playedOrder: Int { row.n("playedOrder") }
  var hidden: Bool { row.n("hidden") == 1 }
  var path: String { row.s("path") }
  var linkedSize: Int { row.n("size") }
  var fingerprint: String { row.s("fingerprint") }
  var original: OriginalVideo? { row["original"] as? OriginalVideo }
  var downloaded: Bool { row.s("kind") == "downloaded" }
  var id: String { row.identifier }
  var url: String { row.s("url") }
  var trackCount: Int { row.n("tracks") }
  var cacheToken: String { row.s("waitingForCache") }
  func usesPreview(_ endpoint: String) -> Bool { !endpoint.isEmpty && preview == endpoint }
  var preview: String { row.s("preview") }
  var inlineCaptions: Bool { !row.s("webCaptionSource").isEmpty }
  var stream: Bool { row.s("kind") == "online_stream" }
  var live: Bool { row.n("webLive") == 1 }
  var browserMedia: Bool { row.n("browserMedia") == 1 }

  static func history(_ rows: [Record]) -> [MediaRecord] {
    rows.map(MediaRecord.init).filter { $0.playedOrder > 0 }.sorted { $0.playedOrder > $1.playedOrder }
  }

  // A browser-owned source can keep a matching cache without opening a native endpoint.
  func keepsPreview(_ cachedURL: URL) -> Bool {
    cachedURL.absoluteString == url && stream && !(live && inlineCaptions)
  }

  var supportsPreview: Bool {
    !browserMedia && stream && (row.n("webLive") == 0 || !inlineCaptions)
  }

  func continuesTimeline(from current: MediaRecord?, captionsActive: Bool) -> Bool {
    guard !id.isEmpty, let current, current.id == id else { return false }
    guard !live, !current.live, !inlineCaptions, !current.browserMedia else { return false }
    return current.inlineCaptions || current.stream || captionsActive
  }
}
