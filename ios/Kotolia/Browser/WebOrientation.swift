import SwiftUI

struct WebOrientation: View {
  @ObservedObject var page: BrowserPage
  @StateObject private var orientation = PlaybackOrientation()
  @EnvironmentObject private var store: LibraryStore
  @State private var choosing = false
  @AppStorage("autoRotateFullscreen") private var automatic = false

  private var size: CGSize {
    CGSize(width: page.info.n("videoWidth"), height: page.info.n("videoHeight"))
  }

  private func rejected() { store.note = AppLanguage.text("Rotation is managed by the system in this window.") }

  var body: some View {
    GeometryReader { geometry in
      if geometry.activeDivision == nil && (page.info.n("visibleControls") == 1 || choosing) {
        HStack(spacing: 0) {
          Button { choosing = true } label: {
            Label("Screen orientation", systemImage: "rotate.right").frame(width: 44, height: 44)
          }.disabled(orientation.locked)
            .confirmationDialog("Screen orientation", isPresented: $choosing, titleVisibility: .visible) {
              ForEach(ScreenDirection.allCases, id: \.self) { direction in
                Button(direction.title) {
                  orientation.select(direction, video: size, rejected: rejected)
                }
              }
            }
          Button {
            if !orientation.toggleLock() { rejected() }
          } label: {
            Label(orientation.locked ? AppLanguage.text("Unlock rotation") : AppLanguage.text("Lock rotation"),
                  systemImage: orientation.locked ? "lock.rotation" : "lock.open").frame(width: 44, height: 44)
          }
        }.foregroundStyle(.white).labelStyle(.iconOnly).padding(.leading, 50)
      }
    }
    .background(PlaybackWindow(orientation: orientation))
    .task {
      if automatic, let window = page.web.window {
        orientation.attach(window)
        orientation.choose(.video, video: size)
      }
    }
    .onChange(of: size) { value in
      if orientation.direction == .video && !orientation.locked { orientation.choose(.video, video: value) }
    }
    .onDisappear { orientation.leave(restore: true) }
  }
}
