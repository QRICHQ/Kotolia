
import Foundation
import Combine

@MainActor
final class PlaybackDownload: ObservableObject {
  static func mediaURL(_ text: String) throws -> URL {
    if text.hasPrefix("nas://"), let url = URL(string: text), url.host != nil { return url }
    return try webURL(text)
  }

  static func supports(_ source: URL) -> Bool {
    ["m3u8","mp4","m4v","mov","webm","mkv"].contains(source.pathExtension.lowercased())
  }

  let key: String
  private enum Phase { case queued, transferring, finalizing, completed }
  private enum Purpose { case preview, promoted, save }
  private enum Transport { case seekable, plain, live }

  @Published private var phase = Phase.transferring
  private var purpose = Purpose.save
  @Published private var transport = Transport.seekable
  var queued: Bool { phase == .queued }
  var completed: Bool { phase == .completed }
  // A retained completed preview must still hide pause and play actions.
  var finalizing: Bool { phase == .finalizing || completed }
  var occupiesSlot: Bool { phase == .transferring || phase == .finalizing }
  var plainTransfer: Bool { transport == .plain }
  var live: Bool { transport == .live }
  // The native session keeps its original wait mode even after promotion.
  var onDemand: Bool { purpose != .save }
  var promoted: Bool { purpose == .promoted }
  var streaming: Bool { purpose == .preview }

  func preparePreview() {
    precondition(phase == .transferring && purpose == .save)
    purpose = .preview
  }

  func promote() {
    precondition(streaming)
    purpose = .promoted
  }

  func enqueue() {
    precondition(phase == .transferring && !onDemand)
    phase = .queued
  }

  func admit() {
    precondition(queued)
    phase = .transferring
    admission.continuation.finish()
  }

  func markLive() { transport = .live }

  func beginFinalization() {
    // HLS starts finalization before merging. Direct downloads enter at the file move.
    if phase == .transferring { phase = .finalizing }
  }

  func complete() {
    precondition(phase == .finalizing)
    phase = .completed
  }

  let admission = AsyncStream<Void>.makeStream()
  let budget = DownloadBudget()
  private weak var traffic: PlaybackTraffic?
  let token = UUID().uuidString
  let source: URL
  let title: String
  let position: Int
  var mediaID = ""
  private var requestedStart = 0
  private var opening = false
  func startingPlayback(_ store: LibraryStore) -> Bool {
    streaming || (!plainTransfer && endpoint.isEmpty &&
      (store.pendingPlayback == token || store.selectedMedia?.cacheToken == token))
  }

  var registerSave: (() async throws -> Void)?
  @Published var endpoint = ""
  @Published var bytes = 0
  @Published var total = 0
  @Published var count = 0
  @Published var segments = 0
  @Published var downloaded = [Record]()
  @Published var speed = 0
  var received = 0

  func measure() async {
    var start = ProcessInfo.processInfo.systemUptime
    var previous = 0
    while !Task.isCancelled {
      do { try await Task.sleep(for: .seconds(1)) } catch { return }
      let now = ProcessInfo.processInfo.systemUptime
      speed = Int(Double(received - previous) / max(0.001, now - start))
      previous = received
      start = now
    }
  }

  // In-memory index only. Never persist signed segment URLs.
  var cachedParts = [String: URL]()
  var captionManifest: String?
  private(set) var windows: HLSWindows?
  var rangeValidator = ""
  var mergedVideo: URL?
  var percent: Int {
    if completed { return 100 }
    if count > 0 { return segments * 100 / count }
    return total > 0 ? min(100, bytes * 100 / total) : 0
  }
  var worker: Task<Void, Never>?
  var file: URL { Core.root.appending(path: "incoming/" + key) }

  init(_ source: URL, _ title: String, _ position: Int, _ key: String) {
    self.source = source
    self.title = title
    self.position = position
    self.key = key
  }

  func begin(_ store: LibraryStore, _ options: Record) async throws {
    traffic = store.playbackTraffic
    var args = options
    args["onDemand"] = onDemand
    args["token"] = token
    args["id"] = key
    endpoint = try await Core.call("previewOpen", args).s("url")
    if let plan = options["plan"] as? Record { windows = HLSWindows(endpoint: endpoint, plan: plan, cache: file) }
    try Task.checkCancellation()
    store.attachPreview(self)
    if store.pendingPlayback == token { requestPlay(store, start: requestedStart) }
  }

  func requestPlay(_ store: LibraryStore, start: Int) {
    store.pendingPlayback = token
    requestedStart = start
    if plainTransfer {
      store.pendingPlayback = nil
      store.note = AppLanguage.text("This video can play once the download finishes.")
      return
    }
    guard !endpoint.isEmpty, !opening else { return }
    opening = true
    // Opening a player must never fail the transfer or block its producer.
    store.launch {
      defer { self.opening = false }
      try await self.show(store)
    }
  }

  private func show(_ store: LibraryStore) async throws {
    guard store.pendingPlayback == token, store.transfers.contains(where: { $0 === self }) else { return }
    if let selected = store.selectedMedia, selected.preview == endpoint {
      store.pendingPlayback = nil
      if selected.inlineCaptions { store.select(selected.forPlayer().row) }
      return
    }
    if mediaID.isEmpty {
      mediaID = try await Core.call("add", ["url": source.absoluteString, "title": title, "playOnly": true]).identifier
    }
    try await store.reload()
    guard store.pendingPlayback == token, store.transfers.contains(where: { $0 === self }) else { return }
    guard var item = store.playableMedia.first(where: { $0.identifier == mediaID }) else {
      throw Problem(AppLanguage.text("Video not found"))
    }
    if item.s("kind") == "online_stream" { item["preview"] = endpoint }
    if store.id == mediaID { item["position"] = store.playbackMs }
    else if requestedStart > 0 { item["position"] = requestedStart }
    else if position > 0 && item.n("position") == 0 { item["position"] = position }
    store.select(item)
  }

  func next(_ done: Int = -1, parallel: Bool = false) async throws -> Record {
    var finished = done
    while true {
      try Task.checkCancellation()
      if promoted, let registerSave {
        try await registerSave()
        self.registerSave = nil
      }
      let connections = UserDefaults.standard.integer(forKey: "segmentLimit")
      let plan = try await Core.call("previewNext", ["token": token, "done": finished, "save": promoted, "wait": onDemand, "parallel": parallel,
        "connections": budget.limited || traffic?.lowBuffer == true ? 1 : (connections == 0 ? 6 : connections)])
      if plan["downloaded"] != nil { downloaded = plan.list("downloaded") }
      if plan.n("idle") == 0 { return plan }
      finished = -1
      await Task.yield()
    }
  }

  func direct(_ store: LibraryStore) async throws {
    func plain() async throws {
      if streaming { throw CancellationError() }
      transport = .plain
      store.finishCacheWait(token)
      if promoted, let registerSave {
        try await registerSave()
        self.registerSave = nil
      }
      if store.pendingPlayback == token { requestPlay(store, start: requestedStart) }
      try? store.manager.removeItem(at: file.appendingPathExtension("ranges"))
      try await store.transfer(source, to: file, video: self)
    }
    if store.manager.fileExists(atPath: file.appendingPathExtension("resume").path) {
      return try await plain()
    }
    let header = try await budget.run(playback: startingPlayback(store)) {
      let client = URLSession(configuration: .ephemeral)
      defer { client.invalidateAndCancel() }
      let (_, response) = try await client.bytes(for: rangeRequest(source, start: 0, count: 1))
      if let http = response as? HTTPURLResponse { try DownloadThrottle.check(http) }
      return response
    }
    guard let response = header as? HTTPURLResponse, response.statusCode == 206,
          let range = response.value(forHTTPHeaderField: "Content-Range"), range.hasPrefix("bytes 0-0/"),
          let length = Int(range.dropFirst(10)), length > 0 else {
      return try await plain()
    }
    let etag = response.value(forHTTPHeaderField: "ETag")
    let validator = (etag?.hasPrefix("W/") == false ? etag : nil) ?? response.value(forHTTPHeaderField: "Last-Modified")
    rangeValidator = validator ?? ""
    total = length
    try await begin(store, ["length": length, "ext": source.pathExtension.lowercased(),
                            "source":source.absoluteString, "validator":validator ?? ""])
    try await fetchRanges(store, length: length, parallel: true) { [self] from, count, chunk in
      var request = rangeRequest(source, start: from, count: count)
      if let validator { request.setValue(validator, forHTTPHeaderField: "If-Range") }
      let transfer = Transfer(chunk, count, count) { [weak self] delta, _, _ in
        Task { @MainActor in self?.received += delta }
      }
      _ = try await transfer.run(source, request: request, range: "bytes \(from)-\(from+count-1)/\(length)")
    }
  }
}
