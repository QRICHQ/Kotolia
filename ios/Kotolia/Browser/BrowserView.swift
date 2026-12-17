import SwiftUI
import WebKit

private struct WebSurface: UIViewRepresentable {
  let web: WKWebView
  let toolbarHeight: CGFloat
  let expanded: Bool
  func makeUIView(context: Context) -> WKWebView { web }
  func updateUIView(_ uiView: WKWebView, context: Context) {
    // Scroll insets expose the last row. WebKit's viewport insets separately
    // move fixed and sticky page controls out from behind the floating bar.
    if uiView.scrollView.contentInset.bottom != toolbarHeight {
      uiView.scrollView.contentInset.bottom = toolbarHeight
      uiView.scrollView.verticalScrollIndicatorInsets.bottom = toolbarHeight
    }
    if #available(iOS 26, *) {
      var insets = expanded ? UIEdgeInsets.zero : uiView.safeAreaInsets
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
    case videos, address, downloads, tabs, settings, history
    var id: String { rawValue }
  }

  private var webPanel: some View {
    ZStack(alignment: .bottom) {
      let expanded = page.info.n("expanded") == 1
      WebSurface(web: page.web, toolbarHeight: expanded ? 0 : toolbarHeight, expanded: expanded)
        .overlay { WebCaptions(page: page) }
        .ignoresSafeArea(.container)
      if expanded { WebOrientation(page: page) }
      if page.failed {
        VStack(spacing: 12) {
          Text("Unable to load page")
          Button("Retry") { page.visit(page.current) }.buttonStyle(.bordered)
        }.padding().background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
          .frame(maxHeight: .infinity)
      }
      if !expanded { BrowserToolbar(page: page, openTab: openTab, editAddress: { sheet = .address }, videos: { sheet = .videos },
                     settings: { sheet = .settings }, history: { sheet = .history },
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
      webPanel
        .frame(height: max(0, webHeight))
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
        try? await Task.sleep(for: .seconds(1.2))
        if !Task.isCancelled { await page.scan() }
      }
    }
    .sheet(item: $sheet) { selection in
      switch selection {
      case .settings, .history:
        NavigationStack {
          Group {
            if selection == .settings { BrowserSettings() }
            else {
              ExploreCollection(route: .history, currentPage: page.current) { link in
                sheet = nil
                page.visit(link)
              }
            }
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
