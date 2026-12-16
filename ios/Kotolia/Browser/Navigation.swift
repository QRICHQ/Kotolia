import Foundation

enum BrowserAddress {
  static func parse(_ input: String) throws -> URL {
    let text = input.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !text.isEmpty, !text.contains(where: { $0.isNewline }) else {
      throw Problem(AppLanguage.text("Enter a valid URL"))
    }
    let url = try webURL(text.contains("://") ? text : "https://" + text)
    guard url.host?.isEmpty == false else { throw Problem(AppLanguage.text("Enter a valid URL")) }
    return url
  }
}

extension URL {
  var isVideo: Bool {
    ["mp4", "m4v", "mov", "m3u8", "webm", "flv", "mkv"].contains(pathExtension.lowercased())
  }
}
extension LibraryStore {
  func watch(_ url: URL, _ title: String, start: Int = 0, page: String = "", videoKey: String = "", tracks: [Record] = []) {
    launch {
      let key = try await Core.call("add", ["title": title, "url": url.absoluteString, "playOnly": true,
                                           "page": page, "videoKey": videoKey]).identifier
      if start > 0 { _ = try await Core.call("position", ["id": key, "position": start, "duration": 0]) }
      try await self.reload()
      if var item = self.playableMedia.first(where: { $0.identifier == key }) {
        item["webTracks"] = tracks
        self.select(item)
      }
    }
  }
}
