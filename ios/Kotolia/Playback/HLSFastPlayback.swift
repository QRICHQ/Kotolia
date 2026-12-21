import AVFoundation
import Combine

// Native HLS may switch to sparse I-frame playback above 2x. Keep the HLS
// timeline for seeking and render a rolling pair of local, stream-copied
// clips at the requested rate. No timer advances the playhead.
@MainActor
final class HLSFastPlayback: ObservableObject {
  let player = AVPlayer()
  @Published private(set) var queue: AVQueuePlayer?
  @Published private(set) var preparing = false
  var active: AVPlayer { queue ?? player }
  private var producer: Task<Void, Never>?
  private var starts = [ObjectIdentifier: Int]()
  private var bufferedEnd = 0
  private var rate: Float = 1

  private var pendingSeek: CMTime?
  private var seekGeneration = 0

  func seek(to time: CMTime, tolerance: CMTime = .zero) {
    seekGeneration &+= 1
    let generation = seekGeneration
    pendingSeek = time
    player.currentItem?.cancelPendingSeeks()
    player.seek(to: time, toleranceBefore: tolerance, toleranceAfter: tolerance) { [weak self] _ in
      Task { @MainActor in
        guard let self, self.seekGeneration == generation else { return }
        self.pendingSeek = nil
      }
    }
  }

  var seconds: Double {
    if let pendingSeek { return pendingSeek.seconds }
    guard let queue else { return player.currentTime().seconds }
    guard let item = queue.currentItem, let start = starts[ObjectIdentifier(item)] else {
      return Double(bufferedEnd) / 1000
    }
    return Double(start) / 1000 + max(0, item.currentTime().seconds)
  }

  func pause() {
    stop()
    player.pause()
  }

  func stop(sync: Bool = true) {
    if !sync {
      seekGeneration &+= 1
      pendingSeek = nil
    }
    producer?.cancel()
    producer = nil
    if preparing { preparing = false }
    detach(sync: sync)
  }

  private func detach(sync: Bool) {
    guard let queue else { return }
    queue.pause()
    let time = seconds
    self.queue = nil
    starts.removeAll()
    queue.removeAllItems()
    if sync {
      seek(to: CMTime(seconds: time, preferredTimescale: 1000),
           tolerance: CMTime(value: 80, timescale: 1000))
    }
  }

  func play(_ speed: Double, store: LibraryStore) {
    rate = Float(speed)
    guard speed > 2, let item = player.currentItem, !item.canPlayFastForward,
          let url = (item.asset as? AVURLAsset)?.url,
          let transfer = [store.streamCache, store.saving].compactMap({ $0 })
            .first(where: { $0.endpoint == url.absoluteString }), let source = transfer.windows else {
      stop()
      player.playImmediately(atRate: rate)
      return
    }
    if producer != nil {
      queue?.defaultRate = rate
      queue?.playImmediately(atRate: rate)
      return
    }
    // Accelerate immediately while the first high-rate clip is being prepared.
    player.playImmediately(atRate: 2)
    preparing = true
    producer = Task {
      do {
        try await feed(source, merged: transfer.mergedVideo)
        try Task.checkCancellation()
        producer = nil
        preparing = false
        player.play()
      } catch {
        guard !Task.isCancelled else { return }
        stop()
        store.note = AppLanguage.text("This player doesn’t support that speed.")
        player.playImmediately(atRate: rate)
      }
    }
  }

  private func feed(_ source: HLSWindows, merged: URL?) async throws {
    let clips = AVQueuePlayer()
    clips.automaticallyWaitsToMinimizeStalling = false
    var files = [ObjectIdentifier: URL]()
    defer {
      // An old, cancelled producer must never detach a newer queue.
      if queue === clips { detach(sync: true) }
      else { clips.removeAllItems() }
      for file in files.values { try? FileManager.default.removeItem(at: file) }
    }
    while pendingSeek != nil { try await Task.sleep(for: .milliseconds(16)) }
    let initial = player.currentTime().seconds
    guard initial.isFinite else { throw URLError(.cannotDecodeContentData) }
    var cursor = Int(max(0, initial) * 1000)
    while true {
      try Task.checkCancellation()
      guard clips.status != .failed, clips.currentItem?.status != .failed else { throw URLError(.cannotDecodeContentData) }
      let items = clips.items()
      for (key, file) in files where !items.contains(where: { ObjectIdentifier($0) == key }) {
        try? FileManager.default.removeItem(at: file)
        files[key] = nil
        starts[key] = nil
      }
      if items.count < 2, let window = source.window(at: cursor, duration: queue == nil ? max(3000, Int(rate * 750)) : 20000) {
        // Once the transfer finishes, use its complete movie without replacing
        // the playing HLS item. Only temporary clips belong to this producer.
        let file: URL
        if let merged { file = merged } else { file = try await source.render(window) }
        let start = merged == nil ? window.start : 0
        let end = merged == nil ? window.end : source.video.last?.end ?? window.end
        if Task.isCancelled {
          if merged == nil { try? FileManager.default.removeItem(at: file) }
          throw CancellationError()
        }
        if queue == nil && player.currentTime().seconds * 1000 >= Double(end) {
          if merged == nil { try? FileManager.default.removeItem(at: file) }
          cursor = Int(player.currentTime().seconds * 1000)
          continue
        }
        let item = AVPlayerItem(url: file)
        let key = ObjectIdentifier(item)
        if merged == nil { files[key] = file }
        starts[key] = start
        item.forwardPlaybackEndTime = CMTime(value: Int64(end - start), timescale: 1000)
        clips.insert(item, after: nil)
        bufferedEnd = end
        cursor = end
        if queue == nil {
          let deadline = ContinuousClock.now + .seconds(10)
          while item.status == .unknown && ContinuousClock.now < deadline {
            try await Task.sleep(for: .milliseconds(20))
          }
          guard item.status == .readyToPlay else { throw URLError(.cannotDecodeContentData) }
          try Task.checkCancellation()
          let now = player.currentTime().seconds
          guard now.isFinite else { throw URLError(.cannotDecodeContentData) }
          if now * 1000 >= Double(end) {
            clips.removeAllItems()
            cursor = Int(now * 1000)
            continue
          }
          let offset = now - Double(start) / 1000
          if offset > 0 {
            guard await clips.seek(to: CMTime(seconds: offset, preferredTimescale: 1000),
                                   toleranceBefore: .zero, toleranceAfter: .zero) else {
              throw URLError(.cannotDecodeContentData)
            }
          }
          try Task.checkCancellation()
          // The queue may start the next item before the main run loop updates the view.
          clips.volume = player.volume
          clips.isMuted = player.isMuted
          queue = clips
          preparing = false
          player.pause()
        }
        clips.defaultRate = rate
        if clips.rate == 0 { clips.playImmediately(atRate: rate) }
      } else if items.isEmpty {
        return
      } else {
        try await Task.sleep(for: .milliseconds(80))
      }
    }
  }
}
