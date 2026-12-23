import Foundation

/// Read-only view of a selection. Keep the original record for platform and subtitle fields.
struct PlaybackSource {
  let row: Record

  var id: String { row.identifier }
  var url: String { row.s("url") }
  var preview: String { row.s("preview") }
  var inlineCaptions: Bool { !row.s("webCaptionSource").isEmpty }
  private var stream: Bool { row.s("kind") == "online_stream" }
  private var live: Bool { row.n("webLive") == 1 }
  private var browserMedia: Bool { row.n("browserMedia") == 1 }

  // A browser-owned source can keep a matching cache without opening a native endpoint.
  func keepsPreview(_ cachedURL: URL) -> Bool {
    cachedURL.absoluteString == url && stream && !(live && inlineCaptions)
  }

  var supportsPreview: Bool {
    !browserMedia && stream && (row.n("webLive") == 0 || !inlineCaptions)
  }

  func continuesTimeline(from current: PlaybackSource?, captionsActive: Bool) -> Bool {
    guard !id.isEmpty, let current, current.id == id else { return false }
    guard !live, !current.live, !inlineCaptions, !current.browserMedia else { return false }
    return current.inlineCaptions || current.stream || captionsActive
  }
}
