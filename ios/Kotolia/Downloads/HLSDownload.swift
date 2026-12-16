import CryptoKit
import Foundation

extension LibraryStore {
  func fetchHLS(_ link: URL, to file: URL, preview: PlaybackDownload) async throws {
    var base = link
    let manifest = file.appendingPathExtension("m3u8")
    let marker = file.appendingPathExtension("plan")
    var audio: URL?
    for _ in 0..<4 {
      base = try await transfer(base, to: manifest, limit: 8 * 1024 * 1024, video: preview)
      var plan = try await Core.call(
        "playlist", ["content": try String(contentsOf: manifest, encoding: .utf8)])
      try? manager.removeItem(at: manifest)
      if let next = plan.list("variants").first {
        if !next.s("audio").isEmpty { audio = try webURL(next.s("audio"), relativeTo: base) }
        base = try webURL(next.s("url"), relativeTo: base)
        continue
      }
      if let audio {
        let source = try await transfer(audio, to: manifest, limit: 8 * 1024 * 1024, video: preview)
        let track = try await Core.call(
          "playlist", ["content": try String(contentsOf: manifest, encoding: .utf8)])
        try? manager.removeItem(at: manifest)
        guard !track.list("parts").isEmpty else { throw Problem(AppLanguage.text("Invalid audio playlist")) }
        var items = plan.list("parts")
        plan["split"] = items.count
        plan["audioFragmented"] = track["fragmented"]
        for var part in track.list("parts") {
          for key in ["url", "key"] where !part.s(key).isEmpty {
            part[key] = try webURL(part.s(key), relativeTo: source).absoluteString
          }
          items.append(part)
        }
        plan["parts"] = items
      }
      let snapshot = Data(
        SHA256.hash(
          data: try JSONSerialization.data(
            withJSONObject: [base.absoluteString, plan], options: .sortedKeys)))
      if (try? Data(contentsOf: marker)) != snapshot {
        cleanDownload(file.lastPathComponent)
        try snapshot.write(to: marker, options: .atomic)
      }
      let parts = plan.list("parts")
      var keys = [URL]()
      defer { for key in keys { try? manager.removeItem(at: key) } }
      preview.count = parts.count
      try await preview.begin(self, ["plan": plan])
      var order = try await preview.next()
      var keyFiles = [URL:URL]()
      for n in parts.indices {
        let i = order.n("index")
        let part = parts[i]
        try Task.checkCancellation()
        let target = file.appendingPathExtension(String(i))
        if !manager.fileExists(atPath: target.path) {
          try await transfer(
            webURL(part.s("url"), relativeTo: base), to: target, limit: 64 * 1024 * 1024, video: preview)
        }
        if !part.s("key").isEmpty {
          let key = target.appendingPathExtension("key")
          keys.append(key)
          let keyURL = try webURL(part.s("key"), relativeTo: base)
          if let cached = keyFiles[keyURL] {
            try Data(contentsOf: cached).write(to: key, options: .atomic)
          } else {
            try await transfer(keyURL, to: key, expected: 16, video: preview)
            keyFiles[keyURL] = key
          }
        }
        order = try await preview.next(i)
        preview.bytes += (try target.resourceValues(forKeys: [.fileSizeKey])).fileSize ?? 0
        preview.segments = n + 1
        downloadPercent = (n + 1) * 100 / parts.count
      }
      try Task.checkCancellation()
      preview.finalizing = true
      _ = try await Core.call("merge", ["id": file.lastPathComponent, "plan": plan, "preview":true])
      return
    }
    throw Problem(AppLanguage.text("Too many nested playlists"))
  }
  func cleanDownload(_ key: String) {
    guard UUID(uuidString: key) != nil else { return }
    let dir = Core.root.appending(path: "incoming")
    for name in (try? manager.contentsOfDirectory(atPath: dir.path)) ?? []
    where name == key || name.hasPrefix(key + ".") {
      try? manager.removeItem(at: dir.appending(path: name))
    }
  }
}
