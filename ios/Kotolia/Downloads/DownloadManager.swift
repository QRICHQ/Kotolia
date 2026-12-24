import Foundation

/// Owns the saved transfer queue and the one disposable preview. A promoted preview
/// remains in the queue when the player closes.
@MainActor
struct DownloadManager {
  let traffic = PlaybackTraffic()
  // Keep context for preview promotion and retries in this app session only.
  private var pages = [(URL, WebRequestContext)]()

  mutating func rememberPage(_ source: URL, page: URL, agent: String) {
    pages.removeAll { $0.0 == source }
    if let context = WebRequestContext(page: page, agent: agent) { pages.append((source, context)) }
    if pages.count > 64 { pages.removeFirst() }
  }

  func contextFor(_ source: URL) -> WebRequestContext? { pages.first { $0.0 == source }?.1 }

  private(set) var transfers = [PlaybackDownload]()
  var preview: PlaybackDownload?
  var pendingPlayback: String?

  private var removing = [String: String]()

  func isRemoving(_ key: String, _ source: String) -> Bool {
    removing[key] != nil || removing.values.contains(source)
  }

  mutating func beginRemoval(_ key: String, _ source: String) -> Bool {
    let active = transfers.first { $0.key == key }
    guard !isRemoving(key, source), active?.finalizing != true else { return false }
    removing[key] = source
    active?.worker?.cancel()
    return true
  }

  mutating func finishRemoval(_ key: String) { removing[key] = nil }

  var hasRoom: Bool {
    let limit = max(1, min(6, UserDefaults.standard[.videoLimit]))
    return transfers.lazy.filter { $0.occupiesSlot }.count < limit
  }

  func matching(source: String?, media: String) -> PlaybackDownload? {
    transfers.first { $0.source.absoluteString == source || (!media.isEmpty && $0.mediaID == media) }
  }

  func existing(key: String, source: URL, media: String) -> PlaybackDownload? {
    transfers.first { $0.key == key || $0.source == source || (!media.isEmpty && $0.mediaID == media) }
  }

  mutating func discardPreview() {
    preview?.worker?.cancel()
    preview = nil
  }

  mutating func promote(_ stream: PlaybackDownload) {
    precondition(preview === stream)
    transfers.append(stream)
    preview = nil
    stream.promote()
  }

  mutating func add(_ session: PlaybackDownload) { transfers.append(session) }

  @discardableResult
  mutating func remove(_ session: PlaybackDownload) -> Bool {
    guard let index = transfers.firstIndex(where: { $0 === session }) else { return false }
    transfers.remove(at: index)
    return true
  }

  func admit() {
    for session in transfers where session.queued && session.worker?.isCancelled != true {
      guard hasRoom else { break }
      session.admit()
    }
  }
}
