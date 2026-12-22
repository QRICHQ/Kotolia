import Foundation

extension LibraryStore {
  func cleanAbandonedPreviews() {
    let preferences = UserDefaults.standard
    for name in ["transientPreview", "finishedPreview"] {
      if let key = preferences.string(forKey: name) {
        cleanDownload(key)
        preferences.removeObject(forKey: name)
      }
    }
  }

  // Select a native-only endpoint. Never pass its token to page scripts.
  func prepareStream(_ item: inout Record) {
    guard item.s("kind") == "online_stream", item.n("webLive") == 0 || item.s("webCaptionSource").isEmpty,
          let source = try? PlaybackDownload.mediaURL(item.s("url")), PlaybackDownload.supports(source) else { return }
    if let session = (transfers + [streamCache].compactMap({ $0 })).first(where: {
      ($0.source == source || (!$0.mediaID.isEmpty && $0.mediaID == item.identifier)) && !$0.completed && !$0.queued
    }) {
      if session.mediaID.isEmpty { session.mediaID = item.identifier }
      if !session.endpoint.isEmpty {
        item.removeValue(forKey: "waitingForCache")
        item["preview"] = session.endpoint
      }
      else if !session.plainTransfer && !session.finalizing { item["waitingForCache"] = session.token }
      return
    }
    guard source.scheme == "nas" || !state.list("tasks").contains(where: { $0.s("url") == source.absoluteString }) else { return }
    let key = UUID().uuidString
    let session = PlaybackDownload(source, item.s("title"), item.n("position"), key)
    session.mediaID = item.identifier
    session.onDemand = true
    item["waitingForCache"] = session.token
    downloads.preview = session
    UserDefaults.standard.set(key, forKey: "transientPreview")
    runTransfer(session)
  }

  func releasePlaybackDownload(_ finished: PlaybackDownload? = nil) {
    guard let session = finished ?? saving, session.completed, downloads.remove(session) else { return }
    launch {
      _ = try await Core.call("previewClose", ["token": session.token])
      self.cleanDownload(session.key)
      if UserDefaults.standard.string(forKey: "finishedPreview") == session.key {
        UserDefaults.standard.removeObject(forKey: "finishedPreview")
      }
    }
  }

  func downloadVideo(_ source: URL, title: String, position: Int = 0, key: String = UUID().uuidString, play: Bool = false,
                     streamID: String = "") {
    if let session = downloads.existing(key: key, source: source, media: streamID) {
      if session.queued { note = AppLanguage.text("Queued") }
      else if play {
        session.requestPlay(self, start: position)
      } else { note = AppLanguage.text("Another video is downloading") }
      return
    }
    guard PlaybackDownload.supports(source) else { note = AppLanguage.text("This video can only be streamed"); return }
    if let item = media.first(where: { $0.s("kind") == "downloaded" && $0.s("url") == source.absoluteString }) {
      if play { select(item) } else { note = AppLanguage.text("Video already downloaded") }
      return
    }
    let existing = state.list("tasks").first { $0.s("url") == source.absoluteString }
    let key = existing?.identifier ?? key
    guard UUID(uuidString: key) != nil else { return }
    // A paused NAS download owns its checkpoint. Resume that ID instead of
    // promoting an independent playback cache into a duplicate download.
    if canDownload, let stream = streamCache, stream.source == source || (!streamID.isEmpty && stream.mediaID == streamID),
       existing == nil || stream.key == key {
      guard !stream.live else { note = AppLanguage.text("This video can only be streamed"); return }
      downloads.promote(stream)
      if !play { note = AppLanguage.text("Added to downloads") }
      else { stream.requestPlay(self, start: position) }
      return
    }
    let session = PlaybackDownload(source, title, position, key)
    session.mediaID = streamID
    session.queued = !canDownload
    if session.queued {
      session.bytes = existing?.n("downloaded_bytes") ?? 0
      session.total = existing?.n("total_bytes") ?? 0
      session.segments = existing?.n("completed_segments") ?? 0
      session.count = existing?.n("total_segments") ?? 0
      note = AppLanguage.text("Queued")
    } else if !play { note = AppLanguage.text("Added to downloads") }
    downloads.add(session)
    if play && !session.queued { session.requestPlay(self, start: position) }
    runTransfer(session)
  }

  private func runTransfer(_ session: PlaybackDownload) {
    let source = session.source, title = session.title, key = session.key
    let ext = source.pathExtension.lowercased()
    session.worker = Task { [self] in
      var meter: Task<Void, Never>?
      defer {
        meter?.cancel()
        downloads.admit()
        session.registerSave = nil
        session.worker = nil
      }
      let path = "media/" + key + "." + (ext == "m3u8" ? "mp4" : ext)
      let hls = ext == "m3u8"
      func status(_ value: String) async throws {
        _ = try await Core.call("task", ["id":key, "url":source.absoluteString, "title":title,
          "kind": hls ? "hls" : "direct", "status":value, "bytes":session.bytes,
          "total":session.total, "segments":session.segments, "count":session.count])
      }
      func register() async throws {
        Diagnostics.event("download.started")
        try await status("downloading")
        if UserDefaults.standard.string(forKey: "transientPreview") == key {
          UserDefaults.standard.removeObject(forKey: "transientPreview")
        }
        try await reload()
      }
      do {
        if session.queued {
          try await status("queued")
          try await reload()
          for await _ in session.admission.stream {}
          try Task.checkCancellation()
        }
        meter = Task { await session.measure() }
        if session.onDemand { session.registerSave = register }
        else { try await register() }
        if source.scheme == "nas" { try await remoteTransfer(session) }
        else if hls { try await fetchHLS(source, to: session.file, preview: session) }
        else { try await session.direct(self) }
        try Task.checkCancellation()
        session.finalizing = true
        let dest = Core.root.appending(path: path)
        try manager.moveItem(at: session.file, to: dest)
        let saved = try await Core.call("add", ["path":path, "url":source.absoluteString, "title":title, "preview":true,
                                        "streamId":session.mediaID])
        try await status("completed")
        Diagnostics.event("download.completed")
        if hls && manager.fileExists(atPath: dest.path) { session.mergedVideo = dest }
        session.completed = true
        session.mediaID = saved.identifier
        if session.endpoint.isEmpty || selected?.s("preview") != session.endpoint { releasePlaybackDownload(session) }
        else if hls { UserDefaults.standard.set(key, forKey: "finishedPreview") }
        note = AppLanguage.text("Saved to library")
      } catch {
        if pendingPlayback == session.token { pendingPlayback = nil }
        if selected?.s("waitingForCache") == session.token { selected?.removeValue(forKey: "waitingForCache") }
        if selected?.s("preview") == session.endpoint && !session.endpoint.isEmpty {
          selected?["position"] = playbackMs
          selected?.removeValue(forKey: "preview")
        }
        _ = try? await Core.call("previewClose", ["token":session.token])
        if session.onDemand && !session.promoted {
          if source.scheme == "nas", streamCache === session, !Task.isCancelled {
            if selected?.s("url") == source.absoluteString { close() }
            note = AppLanguage.text("Could not read this server. Check the address, permissions and network.")
          }
          if streamCache === session { downloads.preview = nil }
          cleanDownload(key)
          if UserDefaults.standard.string(forKey: "transientPreview") == key {
            UserDefaults.standard.removeObject(forKey: "transientPreview")
          }
          return
        }
        if !hls && !manager.fileExists(atPath: session.file.appendingPathExtension("ranges").path) {
          try? manager.removeItem(at: session.file)
          if !manager.fileExists(atPath: session.file.appendingPathExtension("resume").path) { session.bytes = 0 }
        }
        Diagnostics.event(Task.isCancelled ? "download.paused" : "download.failed", code: (error as NSError).code)
        try? await status(Task.isCancelled ? "paused" : "failed")
        downloads.remove(session)
        note = Task.isCancelled ? AppLanguage.text("Download paused") : failureMessage(error)
      }
      try? await reload()
      if session.completed, pendingPlayback == session.token,
         let saved = media.first(where: { $0.identifier == session.mediaID }) { select(saved) }
    }
  }
}
