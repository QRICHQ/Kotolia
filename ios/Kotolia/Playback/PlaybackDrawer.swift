import SwiftUI
import AVFoundation

/// Keep temporary playback choices with the media session across layout changes.
struct PlaybackOptions {
  var mode = UserDefaults.standard.string(forKey: "subtitleMode") ?? "bilingual"
  var lastMode = "bilingual"
  var fontSize: Double = {
    let saved = UserDefaults.standard.double(forKey: "font")
    return saved.isFinite && saved > 0 ? saved : 18
  }()
  var speed = 1.0
  var muted = false
  var fit = 0
  var zoom = 1.0
  var drawer = false
  var adjustingBox = false
}

struct PlaybackDrawer: View {
  @Binding var options: PlaybackOptions
  let media: Record
  let fullscreen: Bool
  let live: Bool
  let player: AVPlayer
  @EnvironmentObject private var store: LibraryStore
  @AppStorage("holdSpeed") private var holdSpeed = 3.0
  @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

  var body: some View {
    GeometryReader { frame in
      ZStack(alignment: .trailing) {
        if options.drawer {
          Color.black.opacity(0.38)
            .contentShape(Rectangle()).onTapGesture { options.drawer = false }
            .transition(.opacity)
          VStack(spacing: 0) {
            HStack {
              Text("Playback").font(.headline)
              Spacer()
              if fullscreen { PlaybackActions(media: media, live: live) }
              Button { options.drawer = false } label: {
                Image(systemName: "xmark").font(.body.weight(.semibold)).frame(width: 44, height: 44)
              }
              .buttonStyle(.plain).accessibilityLabel("Close").accessibilityIdentifier("player.closeDrawer")
              .keyboardShortcut(.cancelAction)
            }
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 18).onEnded {
              if $0.translation.width > 42 { options.drawer = false }
            })
            Divider()
            ScrollView {
              VStack(alignment: .leading, spacing: 4) {
                if fullscreen { PlaybackEpisodes(media: media) }
                speedSettings
                Divider().padding(.vertical, 6)
                videoSettings
                if !live && store.media.contains(where: { $0.identifier == media.identifier }) {
                  Button("Use current frame as cover") {
                    store.captureCover(media.identifier, player: player)
                    options.drawer = false
                  }
                }
                Divider().padding(.vertical, 6)
                subtitleSettings
              }.padding(.vertical, 8)
            }
          }
          .padding(.horizontal, 16).padding(.vertical, 8)
          .frame(width: min(340, max(0, frame.size.width - 28)))
          .drawerBackground(opaque: reduceTransparency)
          .environment(\.colorScheme, .dark)
          .foregroundStyle(.white).tint(.white)
          .accessibilityAddTraits(.isModal)
          .accessibilityAction(.escape) { options.drawer = false }
          .padding(8)
          .transition(reduceMotion ? .opacity : .move(edge: .trailing))
        }
      }
      .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .trailing)
      .animation(reduceMotion ? nil : .easeInOut(duration: 0.22), value: options.drawer)
    }
    .allowsHitTesting(options.drawer)
  }

  private var speedSettings: some View {
    Group {
      SpeedMenu(rate: options.speed, select: { options.speed = $0 }) {
        row("Playback speed", value: options.speed.formatted() + "×")
      }.accessibilityIdentifier("player.speed")
      SpeedMenu(rate: PlaybackSpeed.hold(holdSpeed), hold: true, select: { holdSpeed = $0 }) {
        row("Long-press speed", value: PlaybackSpeed.hold(holdSpeed).formatted() + "×")
      }.accessibilityIdentifier("player.holdSpeed")
    }
  }

  @ViewBuilder private var videoSettings: some View {
    let choices = [AppLanguage.text("Fit"), AppLanguage.text("Fill"), AppLanguage.text("Stretch"), "16:9", "4:3"]
    Menu {
      Picker("Aspect ratio", selection: $options.fit) {
        ForEach(choices.indices, id: \.self) { index in Text(choices[index]).tag(index) }
      }
    } label: {
      row("Aspect ratio", value: choices[options.fit])
    }.accessibilityIdentifier("player.ratio")
    HStack {
      Text("Zoom")
      Spacer()
      Button { options.zoom = 1 } label: {
        Image(systemName: "arrow.counterclockwise").frame(width: 44, height: 44)
      }.accessibilityLabel("Reset zoom").accessibilityIdentifier("player.resetZoom")
      Text(options.zoom.formatted(.percent.precision(.fractionLength(0)))).monospacedDigit()
    }
    Slider(value: $options.zoom, in: 0.5...2.5, step: 0.05)
      .accessibilityLabel("Zoom").accessibilityIdentifier("player.zoom")
  }

  @ViewBuilder private var subtitleSettings: some View {
    LabeledContent("Subtitle display") {
      SubtitleModePicker(mode: $options.mode).labelsHidden()
        .accessibilityIdentifier("player.subtitleMode")
    }.frame(minHeight: 44)
    Stepper(String(format: AppLanguage.text("Text size · %@"), String(Int(options.fontSize))),
            value: $options.fontSize, in: 14...30, step: 2)
      .frame(minHeight: 44).accessibilityIdentifier("player.fontSize")
    Button {
      options.drawer = false
      if options.mode == "hidden" { options.mode = options.lastMode }
      options.adjustingBox = true
    } label: {
      Label("Adjust subtitle box", systemImage: "rectangle.dashed")
        .frame(maxWidth: .infinity, minHeight: 44)
    }.buttonStyle(.bordered).accessibilityIdentifier("player.adjustBox")
  }

  private func row(_ title: LocalizedStringKey, value: String) -> some View {
    HStack(spacing: 6) {
      Text(title).multilineTextAlignment(.leading)
      Spacer(minLength: 0)
      Text(value).monospacedDigit().foregroundStyle(.secondary)
      Image(systemName: "chevron.up.chevron.down").font(.caption)
    }
    .frame(minHeight: 44).contentShape(Rectangle())
  }
}

private extension View {
  @ViewBuilder func drawerBackground(opaque: Bool) -> some View {
    let shape = RoundedRectangle(cornerRadius: 26, style: .continuous)
    if opaque {
      background(Color(uiColor: .secondarySystemBackground), in: shape)
    } else if #available(iOS 26, *) {
      glassEffect(.regular, in: shape)
    } else {
      background(.thickMaterial, in: shape)
    }
  }
}
