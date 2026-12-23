import SwiftUI

@MainActor
final class LibraryStore: ObservableObject {
  @Published var modelManager = ModelManager()
  var packDownload: PackDownload? { modelManager.download }

  @Published var state: Record = [:]
  var webAudio: WebCapture?
  var webLive: Bool { selected?.n("webLive") == 1 }
  var previousWebRun: String?
  var webCaptionSource: String { selected?.s("webCaptionSource") ?? "" }
  @Published var openingCover: CoverOpening?
  @Published private(set) var selected: Record?
  @Published var subtitles = SubtitleSession()
  var subtitleRevision: Int { subtitles.reads.revision }
  var sourceTracks: [Record] { subtitles.sourceTracks }
  var pictureTrack: String { subtitles.pictureTrack }
  var pictureCues: [Record] { subtitles.pictureCues }
  var subtitleSnapshot: SubtitleSnapshot { subtitles.snapshot }
  var studio: Record { subtitleSnapshot.studio }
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
    !id.isEmpty && captionTask.media == id && tasks.ownsSelection(id, subtitleRevision) &&
      (listening || inferring || cloudSession?.mediaID == id)
  }
  var following: Bool { captionTask.following }
  let playbackCaptions = PlaybackCaptions()
  @Published var autoOffer: [Record] = []
  var playableMedia: [Record] { media + state.list("streams") }
  var playbackHistory: [MediaRecord] { MediaRecord.history(playableMedia) }
  var selectedMedia: MediaRecord? { selected.map(MediaRecord.init) }
  var subtitleVersion: SubtitleVersion { subtitles.snapshot.version }
  private var playback = PlaybackClock()
  func recordPlayback(_ key: String) {
    guard key == id, playback.recordOnce() else { return }
    change("played", ["id": key])
  }
  var generating: Bool { captionTask.generating }

  let preferences = SubtitlePreferences()
  var autoTranslate: Bool { preferences.autoTranslate }
  var canAutoTranslate: Bool {
    autoTranslate && !subtitleVersion.translationPaused
      && (!cloudEnabled || cloudFailures.count(run: subtitleVersion.run, target: translationTarget) == 0)
  }

  func beginCaptions(_ operation: CaptionOperation, follow: Bool) {
    if operation.generatesTimeline { subtitles.clearPictures() }
    captionTask = CaptionTask(input: .preparing, media: id, generating: operation.generatesTimeline, following: follow)
    forgetPlaybackPreparation()
    autoOffer = []
    playbackCaptions.afterRecognition(translate: operation.allowsAutoTranslation && autoTranslate, live: webLive)
  }

  var playbackMs: Int { playback.position }
  var playbackDuration: Int {
    get { playback.duration }
    set { playback.duration = newValue }
  }
  var captionPosition: Int { playback.captionPosition(offset: subtitleSnapshot.offsetMs) }

  func playbackPosition(_ mediaID: String, _ ms: Int) {
    guard mediaID == id else { return }
    let seek = playback.sample(ms, now: ProcessInfo.processInfo.systemUptime)
    let position = captionPosition
    guard captionActive else { return }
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
  @Published var downloads = DownloadManager()
  var playbackTraffic: PlaybackTraffic { downloads.traffic }
  var streamCache: PlaybackDownload? { downloads.preview }
  var transfers: [PlaybackDownload] { downloads.transfers }
  var pendingPlayback: String? {
    get { downloads.pendingPlayback }
    set { downloads.pendingPlayback = newValue }
  }
  var saving: PlaybackDownload? { downloads.matching(source: selected?.s("url"), media: id) }
  var downloadPercent: Int { saving?.percent ?? 0 }
  var canDownload: Bool { downloads.hasRoom }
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
      cleanAbandonedPreviews()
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
  func attachPreview(_ session: PlaybackDownload) {
    guard let media = selectedMedia, media.cacheToken == session.token else { return }
    if session.live { relinquishLivePage(session.source) }
    selected = session.withPreview(media.row)
  }

  func finishCacheWait(_ token: String) {
    if selectedMedia?.cacheToken == token { selected?.removeValue(forKey: "waitingForCache") }
  }

  // A failed transfer can outlive its selection. Each resource has its own owner.
  func detachPreview(_ session: PlaybackDownload) {
    if pendingPlayback == session.token { pendingPlayback = nil }
    finishCacheWait(session.token)
    if selectedMedia?.usesPreview(session.endpoint) == true {
      selected?["position"] = playbackMs
      selected?.removeValue(forKey: "preview")
    }
  }

  func select(_ source: Record, original: OriginalVideo? = nil) {
    pendingPlayback = nil
    let next = MediaRecord(row: source)
    let switching = selected != nil && next.id != id
    if next.continuesTimeline(from: selectedMedia, captionsActive: captionActive) {
      // Hand the same timeline to the native player without resetting the clock or subtitles.
      selected?["position"] = playbackMs
      selected?.removeValue(forKey: "webCaptionSource")
      if !next.preview.isEmpty {
        selected?["preview"] = next.preview
        selected?.removeValue(forKey: "waitingForCache")
      }
      browser?.suspendForPlayer()
      return
    }
    if switching && (listening || following || cloudSession != nil) { cancel() }
    if switching { releasePlaybackDownload() }
    forgetPlaybackPreparation()
    if !next.inlineCaptions { browser?.suspendForPlayer() }
    var item = source
    if let original { item["original"] = original }
    if let cache = streamCache, !next.keepsPreview(cache.source) { downloads.discardPreview() }
    if next.supportsPreview { prepareStream(&item) }
    playback.select(start: item.n("position"), length: item.n("duration"))
    playbackCaptions.select(sameSeries: item.isEpisode && selected?.collectionID == item.collectionID)
    autoOffer = []
    previousWebRun = nil
    selected = item
    subtitles.reset()
    loadSubtitleSnapshot()
  }
  func close() {
    pendingPlayback = nil
    webAudio?.end()
    webAudio = nil
    downloads.discardPreview()
    releasePlaybackDownload()
    forgetPlaybackPreparation()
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

  var hasActiveTask: Bool { taskRunning || subtitles.choosingTrack || (selected != nil && !subtitleSnapshot.isLoaded) }

  func prepareTranslation(_ key: String, session: String = UUID().uuidString) -> (String, Int) {
    let position = key == id ? captionPosition : 0
    return playback.follow(session, at: position)
  }
}
