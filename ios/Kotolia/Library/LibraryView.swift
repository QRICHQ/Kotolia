import SwiftUI
import UniformTypeIdentifiers

struct LibraryView: View {
  @Binding var folder: String
  @State private var selected: String?
  @State private var creatingSeries = false
  @State private var adding: Record?
  @State private var searching = false
  @State private var pinned = false
  @State private var inspecting: RemoteTitle?
  @Environment(\.horizontalSizeClass) private var widthClass
  let openBrowser: () -> Void
  @EnvironmentObject private var store: LibraryStore
  @EnvironmentObject private var remote: RemoteShelves
  @State private var picking = false
  @State private var network = false
  @State private var removing: Record?
  @State private var editingFolder = false
  @State private var folderID = ""
  @State private var name = ""
  @State private var filingID: String?
  @State private var deletingFolder = false
  @State private var moving: Record?

  private var folders: [Record] { store.state.list("folders") }
  private var series: [Record] { store.state.list("series") }
  private var trimmedName: String { name.trimmingCharacters(in: .whitespacesAndNewlines) }

  var body: some View {
    NavigationStack {
      libraryPage
        .navigationDestination(isPresented: Binding(
          get: { selected != nil }, set: { if !$0 { selected = nil } }
        )) {
          if let selected { SeriesDetail(seriesID: selected) }
        }
        .onChange(of: series.map(\.identifier)) { available in
          if let selected, !available.contains(selected) { self.selected = nil }
        }
    }
    .onAppear { remote.refresh() }
    .onReceive(remote.$shelves) { shelves in
      // A removed server cannot stay selected. Wait for the first listing before deciding.
      if folder.hasPrefix(LibraryScope.server), remote.listed, !shelves.contains(where: { $0.server.scope == folder }) {
        folder = "all"
      }
    }
    .sheet(item: $inspecting) { MovieInformation(title: $0) }
    .newSeriesDialog(isPresented: $creatingSeries, folder: folder) { id in
      if !folders.contains(where: { $0.identifier == folder }) { folder = "all" }
      selected = id
    }
    .seriesPicker(video: $adding)
    .alert(folderID.isEmpty ? AppLanguage.text("New folder") : AppLanguage.text("Rename"), isPresented: $editingFolder) {
      TextField("Folder name", text: $name)
      Button("Save") {
        store.saveFolder(id: folderID, title: trimmedName, filing: filingID)
      }.disabled(trimmedName.isEmpty || trimmedName.count > 40)
      Button("Cancel", role: .cancel) {}
    }
    .alert("Delete folder?", isPresented: $deletingFolder) {
      Button("Delete", role: .destructive) {
        store.change("removeFolder", ["id": folder])
        folder = "all"
      }
      Button("Cancel", role: .cancel) {}
    } message: { Text("Videos move to Unfiled. Subtitles and playback positions are kept.") }
    .confirmationDialog("Move to folder", isPresented: Binding(
      get: { moving != nil }, set: { if !$0 { moving = nil } }), presenting: moving
    ) { item in
      Button("New folder") { editFolder(filing: item.identifier) }
      if !item.s("folder").isEmpty {
        Button("Unfiled") { store.change("moveMedia", ["id":item.identifier, "folder":""]) }
      }
      ForEach(folders, id: \.identifier) { target in
        Button(target.s("title")) { store.change("moveMedia", ["id":item.identifier, "folder":target.identifier]) }
          .disabled(item.s("folder") == target.identifier)
      }
    }
    .modifier(LibrarySearchPresentation(isPresented: $searching, wide: widthClass == .regular))
    .sheet(isPresented: $network) { AddServer { folder = $0 } }
    .fileImporter(isPresented: $picking, allowedContentTypes: [.movie, .video]) { result in
      do { store.importVideo(try result.get()) } catch { store.note = AppLanguage.text("Unable to open the selected file") }
    }
    .alert("Copy video to library?", isPresented: Binding(
      get: { store.copyOffer != nil && store.busy.isEmpty }, set: { if !$0 { store.copyOffer = nil } }),
      presenting: store.copyOffer
    ) { picked in
      Button("Copy") { store.copyVideo(picked) }
      Button("Cancel", role: .cancel) {}
    } message: { _ in
      Text("This video can’t be reopened or read at arbitrary positions. A copy will use extra storage.")
    }
    .alert(
      AppLanguage.text("Remove video and subtitles?"),
      isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
      presenting: removing
    ) { item in
      Button("Remove", role: .destructive) { store.change("delete", ["id": item.identifier]) }
      Button("Cancel", role: .cancel) {}
    } message: { item in
      if !item.s("reference").isEmpty {
        Text("The link and subtitles will be removed. The original file stays where it is.")
      } else if item.s("kind") == "online_stream" {
        Text("The link and its subtitles will be removed from this library.")
      } else {
        Text(String(format: AppLanguage.text("The copy of %@ in Kotolia will be deleted."), item.s("title")))
      }
    }
  }

  private var choices: [ScopeChoice] {
    var rows = [ScopeChoice(id: "all", title: AppLanguage.text("All videos"))]
    if !remote.shelves.isEmpty { rows.append(ScopeChoice(id: LibraryScope.device, title: AppLanguage.text("source_device"), icon: "iphone")) }
    rows += remote.shelves.map { ScopeChoice(id: $0.server.scope, title: $0.server.name, icon: $0.server.symbol) }
    rows.append(ScopeChoice(id: "favorites", title: AppLanguage.text("Favorites"), icon: "star.fill"))
    rows += folders.map { ScopeChoice(id: $0.identifier, title: $0.s("title"), icon: "folder.fill") }
    if !folders.isEmpty { rows.append(ScopeChoice(id: "", title: AppLanguage.text("Unfiled"), icon: "tray.fill")) }
    return rows
  }

  private var actions: LibraryActions {
    LibraryActions(choose: { folder = $0 }, connect: { network = true }, episodes: { selected = $0 },
                   add: { adding = $0 }, move: { moving = $0 }, remove: { removing = $0 }) { server, item in
      if server.isCatalog { inspecting = RemoteTitle(server: server, item: item) } else { store.openRemote(item) }
    }
  }

  private var libraryPage: some View {
    let all = LibraryContents(store.media, folder: "all", search: "", series: series)
    let onStage = !all.featured.isEmpty && !pinned
    return AdaptivePanes(sidebar: false) {
      home(all)
    } primary: {
      folderList(all.counts).tint(Palette.accent)
    } secondary: {
      home(all)
    }
    .navigationTitle("").navigationBarTitleDisplayMode(.inline)
    .toolbarBackground(.hidden, for: .navigationBar)
    .toolbar {
      if #available(iOS 26, *) {
        ToolbarItem(placement: .navigationBarLeading) { title(onStage) }.sharedBackgroundVisibility(.hidden)
      } else {
        ToolbarItem(placement: .navigationBarLeading) { title(onStage) }
      }
      ToolbarItemGroup(placement: .navigationBarTrailing) {
        if !store.media.isEmpty {
          Button { searching = true } label: { Label("Search videos", systemImage: "magnifyingglass") }
            .accessibilityIdentifier("library.search")
        }
        Menu {
          Button { picking = true } label: { Label("Import video", systemImage: "film") }
            .accessibilityIdentifier("library.import")
          Button { network = true } label: { Label("Connect a server", systemImage: "server.rack") }
            .accessibilityIdentifier("library.servers")
          Button { creatingSeries = true } label: { Label("New series", systemImage: "rectangle.stack.badge.plus") }
            .accessibilityIdentifier("library.newSeries")
          Button { editFolder() } label: { Label("New folder", systemImage: "folder.badge.plus") }
        } label: {
          Label("Add to library", systemImage: "plus")
        }.accessibilityIdentifier("library.add")
      }
    }
    // White status and bar icons sit on the picture until the shelf covers it.
    .tint(onStage ? .white : Palette.accent)
    .toolbarColorScheme(onStage ? .dark : nil, for: .navigationBar)
  }

  @ViewBuilder private func title(_ onStage: Bool) -> some View {
    if onStage {
      HStack(spacing: 5) {
        KotoliaLogo(height: 38)
        Text(verbatim: "Kotolia").font(.title3.bold()).foregroundStyle(.white).shadow(color: .black.opacity(0.25), radius: 6)
      }.dynamicTypeSize(...DynamicTypeSize.xLarge).fixedSize().accessibilityElement(children: .ignore)
        .accessibilityLabel("Library").accessibilityIdentifier("library.heading")
    } else {
      Text("Library").font(.title.bold()).dynamicTypeSize(...DynamicTypeSize.xxLarge)
        .lineLimit(1).fixedSize().accessibilityAddTraits(.isHeader).accessibilityIdentifier("library.heading")
    }
  }

  private func home(_ all: LibraryContents) -> some View {
    LibraryHome(contents: all,
                grid: folder == "all" ? all : LibraryContents(store.media, folder: folder, search: "", series: series),
                folder: folder, choices: choices, actions: actions, pinned: $pinned) {
      if let current = folders.first(where: { $0.identifier == folder }) {
        FolderOptions(rename: { editFolder(current) }, remove: { deletingFolder = true })
      }
    } welcome: {
      if remote.shelves.isEmpty && all.isEmpty {
        LibraryWelcome(open: { picking = true }, connect: { network = true }, browse: openBrowser)
      }
    }.tint(Palette.accent)
  }

  private func editFolder(_ item: Record? = nil, filing: String? = nil) {
    folderID = item?.identifier ?? ""
    name = item?.s("title") ?? ""
    filingID = filing
    editingFolder = true
  }

  private func folderList(_ counts: [String: Int]) -> some View {
    PageList {
      Section {
        folderRow("all", AppLanguage.text("All videos"), "play.rectangle", counts)
        ForEach(remote.shelves) { folderRow($0.server.scope, $0.server.name, $0.server.symbol, counts) }
        folderRow("favorites", AppLanguage.text("Favorites"), "star", counts)
        folderRow("", AppLanguage.text("Unfiled"), "tray", counts)
      }
      if !folders.isEmpty {
        Section("Folders") {
          ForEach(folders, id: \.identifier) { item in
            folderRow(item.identifier, item.s("title"), "folder", counts, item)
          }
        }
      }
    }
  }

  private func folderRow(_ id: String, _ title: String, _ icon: String, _ counts: [String: Int],
                         _ item: Record? = nil) -> some View {
    HStack {
      Button { folder = id } label: {
        HStack {
          Label(title, systemImage: icon).foregroundStyle(.primary, Color.accentColor)
            .lineLimit(2)
          Spacer()
          if let count = counts[id] { Text(String(count)).monospacedDigit().foregroundStyle(.secondary) }
          if folder == id { Image(systemName: "checkmark").foregroundStyle(.tint) }
        }
        .frame(minHeight: 44).contentShape(Rectangle())
      }
      .buttonStyle(.plain).accessibilityAddTraits(folder == id ? .isSelected : [])
      if let item, folder == id {
        FolderOptions(rename: { editFolder(item) }, remove: { deletingFolder = true })
      }
    }
  }
}
