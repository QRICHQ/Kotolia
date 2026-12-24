import Foundation

/// Only accept actions from this document for the video currently displayed.
enum InlineVideoAction: Equatable {
  struct Save: Equatable {
    let videoKey: String
    let duration: Int
    let position: Int
    let cover: String
    let coverTime: Int
  }

  case audio(key: String, start: Bool)
  case generate, stop, download
  case save(Save)

  init?(_ result: Record, ticket: String, source: URL?) {
    guard let intent = result["inlineIntent"] as? Record, intent.s("ticket") == ticket else { return nil }
    if intent["webSource"] != nil {
      let key = result.s("webSource")
      guard !key.isEmpty, intent.s("webSource") == key, intent["source"] == nil,
            result.n("inlineControls") == 1, result.n("blocked") == 0 else { return nil }
      switch intent.s("name") {
      case "generate" where source == nil && result.s("source").isEmpty: self = .audio(key: key, start: true)
      case "stop": self = .audio(key: key, start: false)
      default: return nil
      }
      return
    }
    guard let source, intent.s("source") == source.absoluteString else { return nil }
    let live = result.n("liveStream") != 0
    switch intent.s("name") {
    case "generate": self = .generate
    case "stop": self = .stop
    case "download" where !live: self = .download
    case "save" where !live && result.n("duration") > 0:
      self = .save(Save(videoKey: result.s("videoKey"), duration: result.n("duration"),
                        position: result.n("time"), cover: intent.s("cover"), coverTime: intent.n("time")))
    default: return nil
    }
  }
}
