import AVKit
import SwiftUI

private final class PictureView: UIView {
  override class var layerClass: AnyClass { AVPlayerLayer.self }
  var video: AVPlayerLayer { layer as! AVPlayerLayer }
}

private struct Picture: UIViewRepresentable {
  let player: AVPlayer
  let gravity: AVLayerVideoGravity

  func makeUIView(context: Context) -> PictureView { PictureView() }
  func updateUIView(_ view: PictureView, context: Context) {
    if view.video.player !== player { view.video.player = player }
    view.video.videoGravity = gravity
  }
}

private extension View {
  @ViewBuilder func playbackGlass(interactive: Bool = false) -> some View {
    if #available(iOS 26, *) {
      glassEffect(interactive ? .clear.interactive() : .clear, in: Capsule())
    } else {
      background(.ultraThinMaterial, in: Capsule()).environment(\.colorScheme, .dark)
    }
  }

  @ViewBuilder func groupedGlass() -> some View {
    if #available(iOS 26, *) {
      GlassEffectContainer(spacing: 4) { self }
    } else {
      self
    }
  }
}

struct PlayerSurface: View {
  let player: AVPlayer
  let time: Int
  let duration: Int
  let caption: String
  let seekable: Bool
  let divided: Bool
  @Binding var options: PlaybackOptions
  @Binding var fullscreen: Bool
  @ObservedObject var orientation: PlaybackOrientation
  @EnvironmentObject private var store: LibraryStore
  @Environment(\.accessibilityVoiceOverEnabled) private var voiceOver
  let seek: (Int) -> Void

  @Environment(\.accessibilityReduceMotion) private var reduceMotion
  @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
  @State private var controls = true
  @State private var choosingDirection = false
  @State private var playing = false
  @AppStorage("swipeToSeek") private var swipe = true
  @State private var preview: SeekPreview?
  @AppStorage("holdSpeed") private var storedHoldSpeed = 3.0
  private var holdSpeed: Double { PlaybackSpeed.hold(storedHoldSpeed) }
  @State private var held = false
  private var accelerating: Bool { held && playing }
  @State private var drag: Double?
  @State private var revision = 0
  private var fit: Int { options.fit }
  private var speed: Double { options.speed }
  private var muted: Bool { options.muted }
  private var mode: String { options.mode }
  private var length: Int { seekable ? duration : 0 }
  private var visible: Bool { controls && !accelerating && preview == nil && !options.adjustingBox && !options.drawer }
  private var autoHide: Bool { !voiceOver && visible && playing && drag == nil && !choosingDirection }
  private var gravity: AVLayerVideoGravity {
    fit == 0 ? .resizeAspect : fit == 1 ? .resizeAspectFill : .resize
  }

  func jump(_ offset: Int) {
    guard length > 0 else { return }
    seek(min(duration, max(0, time + offset)))
    revision += 1
  }
  func togglePlay() {
    if playing { player.pause() }
    else {
      if duration > 0 && time >= duration - 100 { seek(0) }
      player.playImmediately(atRate: Float(speed))
    }
    revision += 1
  }
  func icon(_ label: String, _ name: String, size: CGFloat = 18, action: @escaping () -> Void) -> some View {
    Button(action: action) {
      Image(systemName: name).font(.system(size: size, weight: .medium)).frame(width: 44, height: 44)
        .contentShape(Rectangle())
    }.accessibilityLabel(label)
  }
  private func tools(inline: Bool, width: CGFloat) -> some View {
    HStack(spacing: 4) {
      HStack(spacing: 0) {
        icon(muted ? AppLanguage.text("Unmute") : AppLanguage.text("Mute"), muted ? "speaker.slash.fill" : "speaker.wave.2.fill") {
          options.muted.toggle()
          player.isMuted = muted
          revision += 1
        }
        icon(mode == "hidden" ? AppLanguage.text("Show subtitles") : AppLanguage.text("Hide subtitles"),
             mode == "hidden" ? "captions.bubble" : "captions.bubble.fill") {
          options.mode = mode == "hidden" ? options.lastMode : "hidden"
          revision += 1
        }
      }.padding(.horizontal, 4).playbackGlass()
      Spacer(minLength: 0)
      if inline {
        let showSkip = length > 0 && width >= (fullscreen && !divided ? 454 : 366)
        HStack(spacing: 0) {
          if showSkip {
            icon(AppLanguage.text("Back 10 seconds"), "gobackward.10") { jump(-10000) }
          }
          playButton(diameter: 44)
          if showSkip {
            icon(AppLanguage.text("Forward 10 seconds"), "goforward.10") { jump(10000) }
          }
        }.playbackGlass()
        Spacer(minLength: 0)
      }
      HStack(spacing: 0) {
        if fullscreen && !divided {
          icon(AppLanguage.text("Screen orientation"), "rotate.right") {
            choosingDirection = true
            revision += 1
          }
          .accessibilityIdentifier("player.orientation")
          .accessibilityValue(orientation.direction.title)
          .disabled(orientation.locked)
          .confirmationDialog("Screen orientation", isPresented: $choosingDirection, titleVisibility: .visible) {
            ForEach(ScreenDirection.allCases, id: \.self) { choice in
              Button(choice.title) {
                let size = player.currentItem?.presentationSize ?? .zero
                let rejected = { store.note = AppLanguage.text("Rotation is managed by the system in this window.") }
                if !orientation.choose(choice, video: size, rejected: rejected) { rejected() }
                revision += 1
              }
            }
          }
          icon(orientation.locked ? AppLanguage.text("Unlock rotation") : AppLanguage.text("Lock rotation"),
               orientation.locked ? "lock.rotation" : "lock.open") {
            if !orientation.toggleLock() { store.note = AppLanguage.text("Rotation is managed by the system in this window.") }
            revision += 1
          }.accessibilityIdentifier("player.lockRotation")
        }
        icon(fullscreen ? AppLanguage.text("Exit full screen") : AppLanguage.text("Full screen"), fullscreen ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right") {
          fullscreen.toggle()
          revision += 1
        }.accessibilityIdentifier("player.fullscreen")
        icon(AppLanguage.text("Playback settings"), "ellipsis") {
          options.drawer = true
          revision += 1
        }.accessibilityIdentifier("player.more")
      }.padding(.horizontal, 5).playbackGlass()
    }.padding(.horizontal, 12)
  }

  private func playButton(diameter: CGFloat) -> some View {
    Button(action: togglePlay) {
      Image(systemName: playing ? "pause.fill" : "play.fill")
        .font(.system(size: diameter < 50 ? 18 : 24, weight: .semibold))
        .frame(width: diameter, height: diameter).contentShape(Circle())
    }
    .accessibilityLabel(playing ? AppLanguage.text("Pause") : AppLanguage.text("Play"))
    .accessibilityIdentifier("player.playPause")
    .accessibilityActions {
      if length > 0 {
        Button("Back 10 seconds") { jump(-10000) }
        Button("Forward 10 seconds") { jump(10000) }
      }
    }
  }

  private var transport: some View {
    HStack(spacing: 20) {
      if length > 0 {
        icon(AppLanguage.text("Back 10 seconds"), "gobackward.10", size: 21) { jump(-10000) }
          .playbackGlass(interactive: true)
      }
      playButton(diameter: 56).playbackGlass(interactive: true)
      if length > 0 {
        icon(AppLanguage.text("Forward 10 seconds"), "goforward.10", size: 21) { jump(10000) }
          .playbackGlass(interactive: true)
      }
    }
  }

  private var coverage: some View {
    let source = store.selected?.s("url")
    let cached = store.saving.flatMap { $0.source.absoluteString == source ? $0.downloaded : nil } ?? []
    let local = store.selected?.s("kind") != "online_stream"
    let buffered = player.currentItem?.loadedTimeRanges.map { $0.timeRangeValue } ?? []
    let captions = store.studio.list("captionRanges")
    // The system slider owns the thumb and played fill above this track.
    return Canvas { context, size in
      func span(_ start: Double, _ end: Double, in path: inout Path) {
        guard start.isFinite, end.isFinite, duration > 0 else { return }
        let scale = size.width / Double(duration)
        let x = max(0, start) * scale, right = min(size.width, end * scale)
        if x < right { path.addRect(CGRect(x: x, y: 0, width: right - x, height: size.height)) }
      }
      var video = Path(), subtitles = Path()
      if local { span(0, Double(duration), in: &video) }
      for range in buffered { span(range.start.seconds * 1000, range.end.seconds * 1000, in: &video) }
      for row in cached { span(Double(row.n("start")), Double(row.n("end")), in: &video) }
      for row in captions { span(Double(row.n("start")), Double(row.n("end")), in: &subtitles) }
      context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(Color(white: 0.267)))
      context.fill(video, with: .color(Color(white: 0.467)))
      context.fill(subtitles, with: .color(Color(white: 0.667)))
      context.clip(to: video)
      context.fill(subtitles, with: .color(Color(white: 0.867)))
    }.frame(height: 6).clipShape(Capsule()).allowsHitTesting(false)
  }

  private var timeline: some View {
    HStack(spacing: 10) {
      Text(timeLabel(Int(drag ?? Double(time))))
      Slider(value: Binding(get: { drag ?? Double(min(duration, time)) }, set: { drag = $0 }),
             in: 0...Double(duration)) { active in
        if !active {
          if let drag { seek(Int(drag)) }
          drag = nil
          revision += 1
        }
      }.accessibilityLabel("Playback progress").accessibilityIdentifier("player.timeline").tint(.white).environment(\.colorScheme, .dark)
        .background {
          TimelineView(.periodic(from: .now, by: 0.5)) { _ in coverage }
        }
      Text(timeLabel(duration))
    }.monospacedDigit().font(.caption.weight(.medium)).lineLimit(1)
      .padding(.horizontal, 16).frame(height: 44)
  }

  private var picture: some View {
    GeometryReader { box in
      let bounds = CGRect(origin: .zero, size: box.size)
      let frame = fit < 3 ? bounds : AVMakeRect(
        aspectRatio: fit == 3 ? CGSize(width: 16, height: 9) : CGSize(width: 4, height: 3),
        insideRect: bounds)
      Picture(player: player, gravity: gravity)
        .frame(width: frame.width, height: frame.height)
        .scaleEffect(options.zoom)
        .position(x: frame.midX, y: frame.midY)
    }.allowsHitTesting(false)
  }

  private var gestures: some View {
    PlayerGestures(time: time, duration: length, swipe: swipe, voiceOver: voiceOver,
                   preview: $preview, held: $held) {
      controls.toggle()
    } doubleTap: { fraction in
      if fraction < 0.35 { jump(-10000) }
      else if fraction > 0.65 { jump(10000) }
      else { togglePlay() }
      controls = true
    } seek: { target in
      seek(target)
      controls = true
      revision += 1
    }
  }

  private var overlay: some View {
    GeometryReader { frame in
      // A compact phone has room for a single row of buttons above the text.
      let size = frame.size
      let inline = size.height < 280
      VStack(spacing: 0) {
        tools(inline: inline, width: size.width)
        if fullscreen && !divided, let download = store.playbackDownload {
          PlaybackResourceStatus(download: download)
            .frame(maxWidth: 360).padding(.horizontal, 12).padding(.vertical, 4)
            .background(.black.opacity(0.72), in: RoundedRectangle(cornerRadius: 14))
            .padding(.horizontal, 8).tint(.white)
        } else if fullscreen && !divided && store.captionActive {
          CaptionProgressView(time: time, compact: true)
            .padding(.horizontal, 12).padding(.vertical, 4)
            .background(.black.opacity(0.72), in: Capsule())
            .padding(.horizontal, 8).allowsHitTesting(false)
        }
        Spacer(minLength: 0)
        if !inline {
          transport
          Spacer(minLength: 0)
          if !caption.isEmpty && mode != "hidden" {
            Color.clear.frame(maxHeight: 56).allowsHitTesting(false)
          }
        }
        if length > 0 { timeline }
      }
      .padding(.top, 8).padding(.bottom, 4)
      .groupedGlass()
    }
    .transition(.opacity)
  }

  var body: some View {
    ZStack {
      Color.black
      picture
      if visible { Color.black.opacity(reduceTransparency ? 0.55 : 0.35).allowsHitTesting(false) }
      if !options.adjustingBox { gestures }
      if !store.pictureCues.isEmpty && mode != "hidden" {
        PictureOverlay(rows: store.pictureCues, time: time)
      } else if options.adjustingBox || (!caption.isEmpty && mode != "hidden") {
        SubtitleBox(caption: caption, fontSize: options.fontSize, showControls: visible,
                    adjusting: $options.adjustingBox)
      }
      if let preview {
        Text(preview.label).font(.headline.monospacedDigit())
          .padding(.horizontal, 16).padding(.vertical, 10)
          .background(.black.opacity(0.8), in: Capsule()).allowsHitTesting(false)
          .accessibilityIdentifier("player.seekPreview")
      } else if accelerating {
        Text(holdSpeed.formatted() + "×  " + (holdSpeed > 1 ? AppLanguage.text("Fast-forwarding") : AppLanguage.text("Playing")))
          .font(.subheadline.bold())
          .padding(.horizontal, 14).padding(.vertical, 7)
          .background(.black.opacity(0.68), in: Capsule()).padding(.top, 12)
          .frame(maxHeight: .infinity, alignment: .top).allowsHitTesting(false)
      } else if visible {
        overlay
      }
    }
    .animation(reduceMotion ? nil : .easeOut(duration: 0.18), value: visible)
    .clipped().foregroundStyle(.white).buttonStyle(.plain)
    .onReceive(player.publisher(for: \.timeControlStatus)) { status in
      playing = status != .paused
      if !playing { controls = true }
    }
    .onChange(of: accelerating) { active in
      guard player.timeControlStatus != .paused else { return }
      player.rate = Float(active ? holdSpeed : speed)
    }
    .onChange(of: speed) { speed in
      player.defaultRate = Float(speed)
      if playing && !accelerating { player.rate = Float(speed) }
      revision += 1
    }
    .task(id: store.studio.s("run") + String(store.pictureCues.isEmpty)) {
      guard let item = player.currentItem, !store.studio.s("run").isEmpty || !store.pictureCues.isEmpty,
            let group = try? await item.asset.loadMediaSelectionGroup(for: .legible) else { return }
      item.select(nil, in: group)
    }
    .onChange(of: mode) { [old = mode] value in
      if old != "hidden" { options.lastMode = old }
      guard let item = player.currentItem else { return }
      Task {
        guard let group = try? await item.asset.loadMediaSelectionGroup(for: .legible) else { return }
        if value == "hidden" || !store.studio.s("run").isEmpty || !store.pictureCues.isEmpty { item.select(nil, in: group) }
        else if old == "hidden" { item.selectMediaOptionAutomatically(in: group) }
      }
    }
    .onChange(of: voiceOver) { if $0 { controls = true } }
    .onDisappear {
      if accelerating && player.timeControlStatus != .paused { player.rate = Float(speed) }
    }
    .task(id: autoHide ? revision : -1) {
      guard autoHide else { return }
      try? await Task.sleep(for: .seconds(3.2))
      if !Task.isCancelled { controls = false }
    }
  }
}
