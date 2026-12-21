import SwiftUI

/// A page that opens under a picture. The bar stays clear until the picture has scrolled away.
struct PicturePage<Words: View, Content: View, Actions: View>: View {
  let title: String
  var subtitle = ""
  /// The film whose scene and colours the page takes.
  let picture: Record?
  let share: CGFloat
  @ViewBuilder let words: () -> Words
  @ViewBuilder let content: () -> Content
  @ViewBuilder let actions: () -> Actions
  @Environment(\.colorScheme) private var scheme
  @EnvironmentObject private var store: LibraryStore
  @Environment(\.accessibilityReduceMotion) private var still
  @State private var tone = Ambient()
  @State private var covered = false

  var body: some View {
    GeometryReader { proxy in
      let top = proxy.safeAreaInsets.top
      let wide: CGFloat = proxy.size.width + proxy.safeAreaInsets.leading + proxy.safeAreaInsets.trailing
      let whole: CGFloat = proxy.size.height + top + proxy.safeAreaInsets.bottom
      let size = CGSize(width: wide, height: min(max(whole * share, 240), max(280, min(wide * 1.3, 620))))
      ScrollView {
        VStack(spacing: 0) {
          hero(size)
            .padding(.top, -top).padding(.leading, -proxy.safeAreaInsets.leading).padding(.trailing, -proxy.safeAreaInsets.trailing)
            .onGeometryChange(for: Bool.self) { $0.frame(in: .global).maxY < top + 24 } action: { next in
              withAnimation(.easeOut(duration: 0.2)) { covered = next }
            }
          content().padding(.top, 6).padding(.bottom, 24)
        }
      }
    }
    .background(AmbientPage(tone: tone).ignoresSafeArea())
    .task(id: (picture?.identifier ?? "") + (picture?.s("poster") ?? "") + String(store.coverRevision)) {
      guard let picture, let next = await VideoCover.tone(picture, revision: store.coverRevision) else { return }
      withAnimation(.easeInOut(duration: 0.4)) { tone = next }
    }
    .toolbar {
      ToolbarItem(placement: .principal) {
        VStack(spacing: 1) {
          Text(title).font(.headline).lineLimit(1)
          if !subtitle.isEmpty { Text(subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1) }
        }.opacity(covered ? 1 : 0).accessibilityHidden(!covered)
      }
      // Bar buttons keep the colour they were made with, so they are made again when the ground behind them changes.
      ToolbarItem(placement: .topBarTrailing) { actions().tint(!covered || scheme == .dark ? .white : Palette.night).id(covered) }
    }
    .navigationTitle("").navigationBarTitleDisplayMode(.inline)
    .toolbarBackground(covered ? .automatic : .hidden, for: .navigationBar)
    .tint(covered ? Palette.accent : .white)
    .toolbarColorScheme(covered ? scheme : .dark, for: .navigationBar)
  }

  private func hero(_ size: CGSize) -> some View {
    ZStack(alignment: .bottomLeading) {
      GeometryReader { page in
        let above = still ? 0 : max(0, -page.frame(in: .global).minY)
        ZStack {
          if let picture {
            VideoCover(item: picture, expanded: true, featured: true).id(picture.s("poster") + picture.identifier).transition(.opacity)
          } else { LinearGradient(colors: Palette.inks(for: title), startPoint: .topLeading, endPoint: .bottomTrailing) }
        }
        .animation(.easeInOut(duration: 0.5), value: (picture?.identifier ?? "") + (picture?.s("poster") ?? ""))
        .frame(width: size.width, height: size.height).offset(y: above * 0.4)
      }
      LinearGradient(stops: [
        .init(color: tone.shade.opacity(0.54), location: 0), .init(color: tone.shade.opacity(0.02), location: 0.28),
        .init(color: tone.shade.opacity(0.74), location: 0.68), .init(color: tone.shade, location: 0.94),
      ], startPoint: .top, endPoint: .bottom).allowsHitTesting(false)
      words().foregroundStyle(.white).padding(.bottom, 38)
    }
    .frame(width: size.width, height: size.height).clipped()
    .overlay(alignment: .bottom) {
      AmbientPage(tone: tone).frame(height: 22)
        .clipShape(UnevenRoundedRectangle(topLeadingRadius: 22, topTrailingRadius: 22, style: .continuous))
        .allowsHitTesting(false)
    }
  }
}
