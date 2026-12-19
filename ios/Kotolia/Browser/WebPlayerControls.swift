import SwiftUI
import WebKit

/// Only the buttons and slider take touches. The web view keeps scrolling, pinch,
/// long-press playback and preview frames that cannot leave the page.
struct WebPlayerControls: View {
  let page: BrowserPage
  let id: Int
  let insets: EdgeInsets
  @Environment(\.scenePhase) private var scene
  @State private var state: Record = [:]
  @State private var position: Double?

  private func press(_ action: String, _ value: Double = 0) {
    page.inlineCommand("press", id: id, action: action, value: value)
  }

  private func follow() async {
    guard scene == .active else { return }
    while !Task.isCancelled {
      let raw = try? await page.web.evaluateJavaScript("document[Symbol.for('kotolia.inline')]?.nativeFrame(\(id))")
      guard !Task.isCancelled else { return }
      if let frame = raw as? Record, frame.n("visible") == 1 {
        state = frame
      } else if position == nil && !state.isEmpty {
        state = [:]
      }
      try? await Task.sleep(for: .milliseconds(raw == nil ? 180 : 85))
    }
  }

  var body: some View {
    GeometryReader { frame in
      let bounds = WebVideoLayout(state, size: frame.size, insets: insets).rect
      let width = bounds.width
      let height = bounds.height
      let full = state.n("expanded") == 1
      if width >= 190 && height >= 98 {
        ZStack {
          header(full: full, width: width).frame(maxHeight: .infinity, alignment: .top)
          if height >= 138 {
            transport(width: width).padding(.bottom, 2)
          }
          timeline(width: width, compact: height < 138)
            .frame(maxHeight: .infinity, alignment: .bottom)
        }
        .buttonStyle(.plain).foregroundStyle(.white).tint(.white)
        .padding(.horizontal, width < 310 ? 4 : 10)
        .padding(.vertical, height < 160 ? 1 : 6)
        .padding(full ? insets : EdgeInsets())
        .frame(width: width, height: height)
        .offset(x: bounds.minX, y: bounds.minY)
      }
    }
    .clipped()
    .task(id: scene) { await follow() }
  }

  private func button(_ action: String, _ image: String, _ title: LocalizedStringKey, large: Bool = false) -> some View {
    Button { press(action) } label: {
      Image(systemName: image).font(.system(size: large ? 24 : 18, weight: .semibold))
        .frame(width: large ? 54 : 44, height: large ? 54 : 44).contentShape(Circle())
    }
    .accessibilityLabel(Text(title)).accessibilityIdentifier("web.player." + action)
  }

  private func header(full: Bool, width: CGFloat) -> some View {
    let muted = state.n("muted") == 1
    let on = state.n("captions") == 1
    let locked = state.n("locked") == 1
    let rotate = full && state.n("rotate") == 1
    let captionTitle: LocalizedStringKey = state.n("active") == 1 ? "Stop" :
      state.n("tracks") == 0 ? "Create subtitles" : on ? "Hide subtitles" : "Show subtitles"
    return HStack(spacing: 4) {
      HStack(spacing: 0) {
        if width >= (rotate ? 310 : 226) {
          button("sound", muted ? "speaker.slash.fill" : "speaker.wave.2.fill", muted ? "Unmute" : "Mute")
        }
        button("cc", on ? "captions.bubble.fill" : "captions.bubble", captionTitle)
          .disabled(state.n("canCC") == 0)
      }.playbackGlass()
      Spacer(minLength: 0)
      HStack(spacing: 0) {
        if rotate && width >= 248 {
          button("rotate", "rotate.right", "Rotate screen").disabled(locked)
          button("lock", locked ? "lock.rotation" : "lock.open", locked ? "Unlock rotation" : "Lock rotation")
        }
        button("full", full ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right",
               full ? "Exit full screen" : "Full screen")
        button("more", "ellipsis", "Playback settings")
      }.playbackGlass()
    }
  }

  private var play: some View {
    let playing = state.n("playing") == 1
    return button("play", playing ? "pause.fill" : "play.fill", playing ? "Pause" : "Play", large: true)
      .playbackGlass(interactive: true)
  }

  private func transport(width: CGFloat) -> some View {
    let skip = state.n("seekable") == 1 && state.n("duration") > 0 && width >= 300
    return ZStack(alignment: .trailing) {
      HStack(spacing: 18) {
        if skip { button("back", "gobackward.10", "Back 10 seconds").playbackGlass(interactive: true) }
        play
        if skip { button("forward", "goforward.10", "Forward 10 seconds").playbackGlass(interactive: true) }
      }.frame(maxWidth: .infinity)
      if state.n("download") == 1 {
        button("download", "arrow.down.to.line", "Download").playbackGlass(interactive: true)
      }
    }
  }

  private func timeline(width: CGFloat, compact: Bool) -> some View {
    let duration = state.n("duration")
    let now = position ?? Double(state.n("time"))
    let rate = (state["rate"] as? NSNumber)?.doubleValue ?? 1
    return HStack(spacing: 8) {
      if compact { button("play", state.n("playing") == 1 ? "pause.fill" : "play.fill", "Play or pause") }
      if width >= 296 { Text(timeLabel(Int(now))) }
      if duration > 0 {
        ZStack {
          Canvas { context, size in
            for key in ["buffered", "generated"] {
              for range in (state[key] as? [[Double]] ?? []) where range.count == 2 {
                let x = size.width * range[0] / Double(duration)
                let length = size.width * (range[1] - range[0]) / Double(duration)
                guard x.isFinite, length.isFinite, length > 0 else { continue }
                let rect = CGRect(x: x, y: 0, width: length, height: size.height)
                context.fill(Path(rect), with: .color(.white.opacity(key == "buffered" ? 0.38 : 0.7)))
              }
            }
          }.frame(height: 5).clipShape(Capsule()).padding(.horizontal, 12).allowsHitTesting(false)
          Slider(value: Binding(get: { min(Double(duration), max(0, now)) }, set: { position = $0 }),
                 in: 0...Double(duration), onEditingChanged: { dragging in
            if !dragging, let position { press("seek", position); self.position = nil }
          }).accessibilityLabel("Playback position")
            .accessibilityValue(timeLabel(Int(now)))
        }
        if width >= 320 && !compact { Text(timeLabel(duration)) }
      } else { Spacer() }
      if width >= 260 {
        QuickPlaybackSpeed(rate: rate) { press("rate") }
      }
    }.font(.caption.monospacedDigit().weight(.medium)).lineLimit(1).padding(.horizontal, 6)
  }
}
