import SwiftUI

@MainActor
final class LibraryStore: ObservableObject {
  @Published var packDownload = PackDownload.restored()
  @Published var playbackPreparation: PlaybackPreparation?
  var downloadingPack: Bool { packDownload?.paused == false }

  @Published var state: Record = [:]
  var webAudio: WebCapture?
  var webLive: Bool { selected?.n("webLive") == 1 }
  var previousWebRun: String?
  var webCaptionSource: String { selected?.s("webCaptionSource") ?? "" }
  @Published var openingCover: CoverOpening?
  @Published var selected: Record?
  @Published var subtitles = SubtitleSession()
  var subtitleRevision: Int { subtitles.reads.revision }
  var sourceTracks: [Record] { subtitles.sourceTracks }
  var pictureTrack: String { subtitles.pictureTrack }
  var pictureCues: [Record] { subtitles.pictureCues }
  var studio: Record { subtitles.snapshot.studio }
  var timeline: SubtitleTimeline { subtitles.snapshot.timeline }

  @Published var captionTask = CaptionTask()
  var captionProgress: CaptionProgress {
    get { captionTask.progress }
    set { captionTask.progress = newValue }
  }
  @Published private(set) var cloudEnabled = CloudConsent.active
  @Published var cloudFailures = CloudFailures()
  var cloudSession: CloudSession? {
    get { captionTask.cloud }
    set { captionTask.cloud = newValue }
  }

  func setCloudEnabled(_ enabled: Bool) {
    cloudSession?.cancel()
    cloudEnabled = enabled
    CloudConsent.save(enabled)
  }
  @Published var note = ""
  var inferring: Bool { captionTask.input == .inference }
  var captionActive: Bool {
    !id.isEmpty && captionTask.media == id && (listening || inferring || cloudSession?.mediaID == id)
  }
  var following: Bool { captionTask.following }
  let playbackCaptions = PlaybackCaptions()
  @Published var autoOffer: [Record] = []
  var playableMedia: [Record] { media + state.list("streams") }
  var playbackHistory: [Record] {
    playableMedia.filter { $0.n("playedOrder") > 0 }.sorted { $0.n("playedOrder") > $1.n("playedOrder") }
  }
  private var playback = PlaybackClock()
  func recordPlayback(_ key: String) {
    guard key == id, playback.recordOnce() else { return }
    change("played", ["id": key])
  }
  var generating: Bool { captionTask.generating }

  var autoTranslate: Bool { SubtitlePreferences().autoTranslate }
  var canAutoTranslate: Bool {
    autoTranslate && studio.n("translationPaused") == 0
      && (!cloudEnabled || cloudFailures.count(run: studio.s("run"), target: translationTarget) == 0)
  }

  func beginCaptions(_ bilingual: Bool, follow: Bool, generate: Bool = false) {
    if generate { subtitles.clearPictures() }
    captionTask = CaptionTask(input: .preparing, media: id, generating: generate, following: follow)
    playbackPreparation = nil
    autoOffer = []
    playbackCaptions.afterRecognition(translate: !bilingual && autoTranslate, live: webLive)
  }

  var playbackMs: Int { playback.position }
  var playbackDuration: Int {
    get { playback.duration }
    set { playback.duration = newValue }
  }
  var captionPosition: Int { playback.captionPosition(offset: studio.n("offset")) }

  func playbackPosition(_ mediaID: String, _ ms: Int) {
    guard mediaID == id else { return }
    let seek = playback.sample(ms, now: ProcessInfo.processInfo.systemUptime)
    let position = captionPosition
    guard mediaID == captionTask.media else { return }
    if seek, let attempt = captionTask.attempt, attempt.interrupt(at: position) {
      let token = attempt.token
      Task { _ = try? await Core.call("interruptWindow", ["session": token]) }
    }
    guard let priority = playback.priority(position, seek: seek) else { return }
    let args: Record = ["session": priority.session, "position": position, "revision": priority.revision]
    launch { _ = try await Core.call("translationPosition", args) }
  }

  var listening: Bool { captionTask.input == .listening }
  @Published var tasks = TaskCoordinator()
  var taskLabel: String {
    get { tasks.label }
    set { tasks.label = newValue }
  }
  var stopping: Bool { tasks.stopping }
  let playbackTraffic = PlaybackTraffic()
  @Published var streamCache: PlaybackDownload?
  @Published var transfers = [PlaybackDownload]()
  var pendingPlayback: String?
  var saving: PlaybackDownload? {
    transfers.first { $0.source.absoluteString == selected?.s("url") || (!id.isEmpty && $0.mediaID == id) }
  }
  var downloadPercent: Int { saving?.percent ?? 0 }
  var canDownload: Bool {
    let limit = max(1, min(6, UserDefaults.standard.object(forKey: "videoLimit") as? Int ?? 3))
    return transfers.filter { !$0.completed && !$0.queued }.count < limit
  }
  var progress: Double {
    get { tasks.progress }
    set { tasks.progress = newValue }
  }
  @Published var seriesArtwork = Set<String>()
  var checkedSeriesArtwork = false
  @Published var coverRevision = 0
  @Published var hiddenBookmarks = Set(UserDefaults.standard.stringArray(forKey: "hiddenBookmarks") ?? []) {
    didSet { UserDefaults.standard.set(Array(hiddenBookmarks), forKey: "hiddenBookmarks") }
  }
  @Published var webTabs = LibraryStore.restoredTabs()
  @Published var browser: BrowserPage?
  @Published var copyOffer: OriginalVideo?
  var taskRunning: Bool { tasks.busy }
  var media: [Record] { state.list("media") }
  var models: [Record] { state.list("models") }
  var translationPrompt: String {
    let prefs = UserDefaults.standard
    guard prefs.bool(forKey: "promptEnabled") else { return "" }
    return (prefs.string(forKey: "translationPrompt") ?? state.s("faithfulPrompt"))
      .trimmingCharacters(in: .whitespacesAndNewlines)
  }
  var id: String { selected?.identifier ?? "" }
  let manager = FileManager.default
  init() {
    do {
      for path in ["media", "incoming", "models"] {
        var url = Core.root.appending(path: path)
        try manager.createDirectory(at: url, withIntermediateDirectories: true)
        if path != "media" {
          var values = URLResourceValues()
          values.isExcludedFromBackup = true
          try url.setResourceValues(values)
        }
      }
      if let key = UserDefaults.standard.string(forKey: "transientPreview") {
        cleanDownload(key)
        UserDefaults.standard.removeObject(forKey: "transientPreview")
      }
      if let key = UserDefaults.standard.string(forKey: "finishedPreview") {
        cleanDownload(key)
        UserDefaults.standard.removeObject(forKey: "finishedPreview")
      }
      launch {
        if !UserDefaults.standard.bool(forKey: "sharedTranslationV1") {
          if self.cloudEnabled {
            if let profile = try? await CloudVault.shared.profile() {
              SubtitlePreferences().shareTranslationSettings(legacy: profile.options)
            } else {
              self.setCloudEnabled(false)
              self.note = CloudIssue.storage.localizedDescription
            }
          } else {
            SubtitlePreferences().shareTranslationSettings(legacy: nil)
          }
        }
        try await self.reload()
        SubtitlePreferences().reconcile(catalog: self.models, packs: self.state.list("modelPacks"))
        if let pending = self.packDownload, self.setup(pending.id) == nil {
          self.discardPausedSetup()
        }
        _ = try await Core.call("migrate")
        #if DEBUG && targetEnvironment(simulator)
          try await ViewingFixture.installIfRequested()
        #endif
        try await self.reload()
      }
    } catch { note = failureMessage(error) }
  }
  func reload() async throws {
    state = try await Core.call("state", ["preferCN": Locale.current.region?.identifier == "CN"])
    await reconcileSeriesArtwork()
  }
  func launch(_ work: @escaping () async throws -> Void) {
    Task {
      do { try await work() } catch { note = failureMessage(error) }
    }
  }
  func change(_ op: String, _ args: Record = [:]) {
    launch {
      _ = try await Core.call(op, args)
      try await self.reload()
    }
  }
  func select(_ source: Record, original: OriginalVideo? = nil) {
    pendingPlayback = nil
    let switching = selected != nil && source.identifier != id
    if !id.isEmpty, !switching, !webLive, source.n("webLive") != 1,
       source.s("webCaptionSource").isEmpty, selected?.n("browserMedia") != 1,
       !webCaptionSource.isEmpty || selected?.s("kind") == "online_stream" || captionActive {
      // Hand the same timeline to the native player without resetting the clock or subtitles.
      selected?["position"] = playbackMs
      selected?.removeValue(forKey: "webCaptionSource")
      if !source.s("preview").isEmpty {
        selected?["preview"] = source.s("preview")
        selected?.removeValue(forKey: "waitingForCache")
      }
      browser?.suspendForPlayer()
      return
    }
    if switching && (listening || following || cloudSession != nil) { cancel() }
    if switching { releasePlaybackDownload() }
    playbackPreparation = nil
    if source.s("webCaptionSource").isEmpty { browser?.suspendForPlayer() }
    var item = source
    if let original { item["original"] = original }
    if let cache = streamCache, cache.source.absoluteString != item.s("url") || item.s("kind") != "online_stream" || (item.n("webLive") == 1 && !item.s("webCaptionSource").isEmpty) {
      cache.worker?.cancel()
      streamCache = nil
    }
    if item.n("browserMedia") != 1 { prepareStream(&item) }
    playback.select(start: item.n("position"), length: item.n("duration"))
    playbackCaptions.select(sameSeries: item.isEpisode && selected?.collectionID == item.collectionID)
    autoOffer = []
    previousWebRun = nil
    selected = item
    subtitles.reset()
    update("studio")
  }
  func close() {
    pendingPlayback = nil
    webAudio?.end()
    webAudio = nil
    streamCache?.worker?.cancel()
    streamCache = nil
    releasePlaybackDownload()
    playbackPreparation = nil
    autoOffer = []
    if listening || following || cloudSession != nil { cancel() }
    openingCover = nil
    selected = nil
    subtitles.reset()
    launch { try await self.reload() }
  }
  func finishCaptions() {
    playback.stopFollowing()
    captionTask = CaptionTask()
  }

  var hasActiveTask: Bool { taskRunning || subtitles.choosingTrack || (selected != nil && studio["rows"] == nil) }

  func prepareTranslation(_ key: String, session: String = UUID().uuidString) -> (String, Int) {
    let position = key == id ? captionPosition : 0
    return playback.follow(session, at: position)
  }
}
