import Foundation

// Retain access for as long as the player or a caption task is using this URL.
final class OriginalVideo: @unchecked Sendable {
  let url: URL
  private let scoped: Bool
  init(_ url: URL) {
    self.url = url
    scoped = url.startAccessingSecurityScopedResource()
  }
  deinit { if scoped { url.stopAccessingSecurityScopedResource() } }

  func bookmark() throws -> String {
    let path = url.standardizedFileURL.path
    guard url.isFileURL,
          !path.hasPrefix(FileManager.default.temporaryDirectory.standardizedFileURL.path + "/"),
          !path.hasPrefix(URL.documentsDirectory.appending(path: "Inbox").standardizedFileURL.path + "/")
    else { throw Problem(AppLanguage.text("Temporary file access only")) }
    return try url.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil,
                                relativeTo: nil).base64EncodedString()
  }

  static func resolve(_ text: String) throws -> (video: OriginalVideo, stale: Bool) {
    guard let data = Data(base64Encoded: text) else { throw Problem(AppLanguage.text("Invalid video reference")) }
    var stale = false
    let url = try URL(resolvingBookmarkData: data, options: .withoutUI, relativeTo: nil,
                      bookmarkDataIsStale: &stale)
    guard url.isFileURL else { throw Problem(AppLanguage.text("Invalid video reference")) }
    return (OriginalVideo(url), stale)
  }
}
