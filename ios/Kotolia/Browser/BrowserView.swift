import SwiftUI
import WebKit

private struct WebSurface: UIViewRepresentable {
  let web: WKWebView
  let toolbarHeight: CGFloat
  let viewportInsets: UIEdgeInsets
  func makeUIView(context: Context) -> WKWebView { web }
  func updateUIView(_ uiView: WKWebView, context: Context) {
    // Scroll insets expose the last row. WebKit's viewport insets separately
    // move fixed and sticky page controls out from behind the floating bar.
    if uiView.scrollView.contentInset.bottom != toolbarHeight {
      uiView.scrollView.contentInset.bottom = toolbarHeight
      uiView.scrollView.verticalScrollIndicatorInsets.bottom = toolbarHeight
    }
    if #available(iOS 26, *) {
      var insets = viewportInsets
      insets.bottom += toolbarHeight
      if uiView.obscuredContentInsets != insets { uiView.obscuredContentInsets = insets }
    }
  }
}

struct BrowserView: View {
  @ObservedObject var page: BrowserPage
  let openTab: (Int) -> Void
  @Binding var path: [ExploreRoute]
  @EnvironmentObject private var store: LibraryStore
  @AppStorage("blockAds") private var blockAds = false
  @State private var sheet: Sheet?
  @State private var toolbarHeight: CGFloat = 0

  private enum Sheet: String, Identifiable {
    case videos, address, downloads, tabs, history
    var id: String { rawValue }
  }

  private func webPanel(_ safeArea: EdgeInsets) -> some View {
    ZStack(alignment: .bottom) {
      let expanded = page.info.n("expanded") == 1
      // The web view can still report landscape insets during the first portrait layout.
      let insets = UIEdgeInsets(top: safeArea.top, left: safeArea.leading,
                                bottom: safeArea.bottom, right: safeArea.trailing)
      WebSurface(web: page.web, toolbarHeight: expanded ? 0 : toolbarHeight, viewportInsets: expanded ? .zero : insets)
        .overlay {
          if page.info.n("inlineControls") == 1 && page.info.n("layerID") > 0 {
            WebPlayerControls(page: page, id: page.info.n("layerID"), insets: safeArea).id(page.info.n("layerID"))
          }
        }
        .overlay { WebCaptions(page: page, insets: safeArea) }
        .ignoresSafeArea(.container)
      if expanded { WebOrientation(page: page) }
      if let capture = page.capture {
        VStack {
          Button {
            if capture.recording { capture.end(save: true) }
            else { sheet = .videos }
          } label: {
            Text(capture.recording ? AppLanguage.text("Stop and save") : AppLanguage.text("Saving video…"))
          }.buttonStyle(.borderedProminent)
          Spacer()
        }
      }
      if page.failed {
        VStack(spacing: 12) {
          Text("Unable to load page")
          Button("Retry") { page.visit(page.current) }.buttonStyle(.bordered)
        }.padding().background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
          .frame(maxHeight: .infinity)
      }
      if !expanded { BrowserToolbar(page: page, openTab: openTab, editAddress: { sheet = .address }, videos: { sheet = .videos },
                     history: { sheet = .history },
                     tabs: { store.previewTab(page); sheet = .tabs }, downloads: { sheet = .downloads })
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { toolbarHeight = $0 + 8 } }
    }
  }

  var body: some View {
    GeometryReader { geometry in
      // Keep the same live web view and history across posture changes.
      let division = geometry.activeDivision
      let vertical = division.map { $0.height > $0.width } ?? false
      let webStart = vertical ? division?.maxX ?? 0 : 0
      let webHeight = vertical ? geometry.size.height : division?.minY ?? geometry.size.height
      webPanel(geometry.safeAreaInsets)
        .frame(width: max(0, geometry.size.width - webStart), height: max(0, webHeight))
        .padding(.leading, max(0, webStart))
      if let division {
        ExploreView(path: $path, currentPage: page.current, openInBrowser: page.visit)
          .frame(width: vertical ? max(0, division.minX) : geometry.size.width)
          .padding(.top, vertical ? 0 : max(0, division.maxY))
      }
    }
    .background(Color(uiColor: .systemGroupedBackground).ignoresSafeArea())
    .statusBarHidden(page.info.n("expanded") == 1)
    .persistentSystemOverlays(page.info.n("expanded") == 1 ? .hidden : .automatic)
    .onAppear { page.start(store) }
    .onChange(of: blockAds) { _ in Task { await page.updateAdRules(); await page.scan() } }
    .task {
      while !Task.isCancelled {
        try? await Task.sleep(for: page.scanDelay)
        if !Task.isCancelled { await page.scan() }
      }
    }
    .overlay {
      PlaybackSettingsPanel(presented: page.playbackMenu != nil, close: {
        if let menu = page.playbackMenu { page.inlineCommand("configure", id: menu.id, action: "close") }
      }) { EmptyView() } content: {
        if let menu = page.playbackMenu {
          WebPlaybackSettings(menu: menu) { action, value in
            page.inlineCommand("configure", id: menu.id, action: action, value: value)
          }.id(menu.id)
        }
      }
    }
    .sheet(item: $sheet) { selection in
      switch selection {
      case .history:
        NavigationStack {
          ExploreCollection(route: .history, currentPage: page.current) { link in
            sheet = nil
            page.visit(link)
          }.toolbar {
            ToolbarItem(placement: .confirmationAction) { Button("Done") { sheet = nil } }
          }
        }
      case .tabs: TabSwitcher()
      case .downloads:
        NavigationStack {
          DownloadsView().toolbar {
            ToolbarItem(placement: .confirmationAction) { Button("Done") { sheet = nil } }
          }
        }
      case .videos: BrowserVideos(page: page)
      case .address:
        EditAddressSheet(address: page.current.absoluteString) { link in
          if link.isVideo { store.watch(link, link.lastPathComponent) }
          else { page.visit(link) }
        }
      }
    }
  }
}

// WebKit measures vertical fractions against the unobscured visual viewport.
// Resolve both axes at the same CSS scale, independent of the floating toolbar.
struct WebVideoLayout {
  let rect: CGRect
  let bar: CGFloat

  init(_ frame: Record, size: CGSize, insets: EdgeInsets) {
    func value(_ key: String) -> CGFloat {
      let number = (frame[key] as? NSNumber)?.doubleValue ?? 0
      return number.isFinite ? CGFloat(min(10, max(-10, number))) : 0
    }
    if frame.n("expanded") == 1 {
      rect = CGRect(origin: .zero, size: size)
      bar = size.height * value("bar") + insets.bottom
      return
    }
    let width = max(0, size.width - insets.leading - insets.trailing)
    let height = width * value("viewportAspect")
    let w = width * value("width"), h = height * value("height")
    rect = CGRect(x: insets.leading + width * value("x"), y: insets.top + height * value("y"),
                  width: max(0, w), height: max(0, h))
    bar = height * value("bar")
  }
}
