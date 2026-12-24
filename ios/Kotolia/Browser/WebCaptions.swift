import SwiftUI
import WebKit

// Buffered web audio uses the streaming worker, but its cues have media timestamps.
enum WebCaptionTiming {
  case waiting, timeline, latest

  static func select(live: Bool, readsAhead: Bool, previous: String?, run: String) -> Self {
    guard live else { return .timeline }
    guard let previous, previous != run else { return .waiting }
    return readsAhead ? .timeline : .latest
  }

  func indices(_ timeline: SubtitleTimeline, position: Int, offset: Int, showLatest: Bool) -> [Int] {
    switch self {
    case .waiting: return []
    case .timeline: return timeline.selection(at: position - offset).active
    case .latest: return showLatest && !timeline.rows.isEmpty ? [timeline.rows.count - 1] : []
    }
  }
}

// The web page supplies timing and geometry only. Keep transcript text in SwiftUI.
struct WebCaptions: View {
  @ObservedObject var page: BrowserPage
  @ObservedObject var viewport: WebVideoViewport
  let insets: EdgeInsets
  @EnvironmentObject private var store: LibraryStore
  @State private var recent = ""
  @State private var expires = Date.distantPast
  @State private var frame: Record = [:]
  @AppStorage(.subtitleMode) private var mode: String

  private var shareLive: Bool {
    guard case .link(let url) = page.captionPrompt else { return false }
    return url.pathExtension.lowercased() == "m3u8" && page.info.n("liveStream") == 1
  }

  private var playbackAudio: Bool {
    if case .audio = page.captionPrompt { return true }
    return false
  }

  private func start(inPlayer: Bool = false) {
    guard let target = page.captionPrompt else { return }
    page.captionPrompt = nil
    guard page.captionTarget == target, page.info.n("inlineControls") == 1,
          UserDefaults.standard[.inlinePlayer] else { return }
    if case .audio(let key) = target {
      page.attach(store, source: key)
      return
    }
    guard case .link(let url) = target else { return }
    guard !store.hasActiveTask else {
      store.note = AppLanguage.text("Wait for the current task to finish.")
      return
    }
    let ext = url.pathExtension.lowercased()
    let live = ext == "flv" || (ext == "m3u8" && page.info.n("liveStream") == 1)
    guard live || page.info.n("duration") > 0 else {
      store.note = AppLanguage.text("Wait for the video to load and try again.")
      return
    }
    let address = page.current
    let title = page.web.title ?? address.host ?? AppLanguage.text("Web video")
    store.launch {
      let key = try await Core.call(.addPlayable(
          url: url.absoluteString, title: title, page: address.absoluteString, videoKey: page.info.s("videoKey"))).identifier
      try await store.reload()
      guard store.browser === page, page.current == address, page.activeVideo == url,
            store.selectedMedia == nil, page.info.n("inlineControls") == 1,
            var item = store.playableMedia.first(where: { $0.identifier == key }) else { return }
      item["webLive"] = live ? 1 : 0
      if !inPlayer { item["webCaptionSource"] = url.absoluteString }
      item["webTracks"] = page.info.list("subtitles")
      store.select(item)
    }
  }

  private var timing: WebCaptionTiming {
    .select(live: store.webLive, readsAhead: store.webAudio?.readsAhead == true,
            previous: store.previousWebRun, run: store.subtitleVersion.run)
  }

  private func follow(_ source: String) async {
    frame = [:]
    recent = ""
    expires = .distantPast
    guard !source.isEmpty else { return }
    let player = store.selectedMedia?.browserMedia == true ? "webPlayer" : "inline"
    while !Task.isCancelled {
      let result = try? await page.web.evaluateJavaScript("document[Symbol.for('kotolia.\(player)')]?.frame()")
      guard !Task.isCancelled, store.webCaptionSource == source else { return }
      guard let row = result as? Record, row.s("source") == source else { store.close(); return }
      if timing == .latest, let last = store.timeline.rows.last {
        let key = String(last.startMs) + last.translation
        if recent != key { recent = key; expires = Date().addingTimeInterval(5.5) }
      }
      store.playbackTraffic.update(row.n("needsBuffer") == 1)
      frame = row
      store.playbackDuration = row.n("duration")
      store.playbackPosition(store.id, row.n("time"))
      if player == "inline", row.n("playing") == 1 { store.recordPlayback(store.id) }
      store.followPlayback(store.id, playing: row.n("playing") == 1)
      try? await Task.sleep(for: .milliseconds(180))
    }
  }

  private var captions: [CaptionLine] {
    let active = timing.indices(store.timeline, position: frame.n("time"), offset: store.subtitleSnapshot.offsetMs,
                                showLatest: frame.n("playing") == 1 && expires > Date())
    return store.timeline.captions(active, mode: mode == "hidden" ? "bilingual" : mode)
  }

  var body: some View {
    GeometryReader { geometry in
      let layout = WebVideoLayout(frame, size: geometry.size, insets: insets, position: viewport.position)
      let bottom = layout.rect.maxY - layout.bar
      if !store.webCaptionSource.isEmpty, frame.n("hide") == 0, (0...geometry.size.height).contains(bottom),
         layout.rect.width > 0, !captions.isEmpty {
        CaptionText(lines: captions, size: 16).lineLimit(4)
          .padding(.horizontal, 9).padding(.vertical, 4)
          .background(.black.opacity(0.66), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
          .padding(8)
          .frame(width: layout.rect.width, height: bottom, alignment: .bottom)
          .offset(x: layout.rect.minX)
      }
    }
    .allowsHitTesting(false)
    .task(id: store.webCaptionSource) { await follow(store.webCaptionSource) }
    .alert(playbackAudio ? Text("Generate from playing audio") : Text("Generate while watching"), isPresented: Binding(
      get: { page.captionPrompt != nil }, set: { _ in }
    )) {
      if shareLive {
        Button("Play and caption in Kotolia") { start(inPlayer: true) }
        Button("Stay on webpage") { start() }
      } else { Button("Start") { start() } }
      Button("Cancel", role: .cancel) { page.captionPrompt = nil }
    } message: {
      if playbackAudio {
        Text("Play the video at normal speed. Translation follows your subtitle settings.")
      } else if shareLive {
        Text("Kotolia can reuse live segments for subtitles. Staying on the webpage may use extra data.")
      } else {
        Text("Use extra data to read the video audio and show subtitles here. Existing subtitles are reused.")
      }
    }
    .alert("Download offline subtitle models?", isPresented: Binding(
      get: { !store.webCaptionSource.isEmpty && !store.autoOffer.isEmpty }, set: { _ in }
    )) {
      Button("Download and start") { store.resolveOffer(true) }
      Button("Not now", role: .cancel) { store.resolveOffer(false) }
    } message: {
      let size = sizeLabel(store.autoOffer.reduce(0) { $0 + $1.transferBytes })
      if store.cloudEnabled {
        Text(String(format: AppLanguage.text("Download %@ for on-device speech recognition. Cloud translation sends only subtitle text and instructions."), size))
      } else {
        Text(String(format: AppLanguage.text("Download %@ to continue automatically. Videos and subtitles stay on your device."), size))
      }
    }
  }
}
