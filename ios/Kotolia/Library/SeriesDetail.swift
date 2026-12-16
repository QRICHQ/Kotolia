import SwiftUI

struct SeriesDetail: View {
  private var hasArtwork: Bool { store.seriesArtwork.contains(seriesID) }
  @State private var pickingCover: String?
  @State private var renameVideo: DisplayNameEdit?
  let seriesID: String
  @EnvironmentObject private var store: LibraryStore
  @StateObject private var write = SeriesWrite()
  @State private var sheet: Sheet?
  @State private var detaching: Record?
  @State private var removing: Record?
  @State private var dissolving = false

  private enum Sheet: Identifiable {
    case edit(Record), episode(Record), batch, order([Record])
    var id: String {
      switch self {
      case .edit: return "edit"
      case .episode(let item): return "episode-" + item.identifier
      case .batch: return "batch"
      case .order: return "order"
      }
    }
  }

  private var series: Record? {
    store.state.list("series").first { $0.identifier == seriesID }
  }

  var body: some View {
    let items = store.media.filter { $0.collectionID == seriesID }
      .sorted { $0.n("episode") < $1.n("episode") }
    List {
      if items.isEmpty {
        VStack(spacing: 14) {
          Image(systemName: "rectangle.stack").font(.largeTitle).foregroundStyle(.secondary)
          Text("No episodes yet").font(.headline)
          Button { sheet = .batch } label: {
            HStack(spacing: 6) {
              Image(systemName: "plus").accessibilityHidden(true)
              Text("Add videos")
            }
          }
          .buttonStyle(.borderedProminent)
          .controlSize(.large)
          .accessibilityIdentifier("series.emptyAddVideos")
        }
        .frame(maxWidth: .infinity).padding(.vertical, 36).listRowBackground(Color.clear)
      } else {
        ForEach(items, id: \.identifier) { item in
          episodeRow(item)
        }
      }
    }
    .navigationTitle(series?.s("title") ?? AppLanguage.text("Series"))
    .navigationBarTitleDisplayMode(.inline)
    .toolbar {
      if let series {
        ToolbarItemGroup(placement: .topBarTrailing) {
          favorite(series)
          Button { sheet = .batch } label: { Label("Add videos", systemImage: "plus") }
            .accessibilityIdentifier("series.addVideos")
          Menu { options(series, items: items) } label: {
            Label("Series options", systemImage: "ellipsis")
          }.accessibilityIdentifier("series.options")
        }
      }
    }
    .sheet(item: $sheet) { sheet in
      switch sheet {
      case .edit(let series): SeriesEditor(editing: series)
      case .episode(let video): SeriesPicker(video: video)
      case .batch: SeriesBatch(seriesID: seriesID)
      case .order(let items): SeriesOrder(seriesID: seriesID, items: items)
      }
    }
    .coverPicker($pickingCover)
    .renameDisplay($renameVideo, store: store)
    .alert("Dissolve this series?", isPresented: $dissolving) {
      Button("Dissolve series", role: .destructive) {
        write.run(store, "seriesDissolve", ["id": seriesID])
      }
      Button("Cancel", role: .cancel) {}
    } message: {
      Text("Videos will be listed individually. Subtitles and playback positions are kept.")
    }
    .alert("Remove this episode from the series?", isPresented: Binding(
      get: { detaching != nil }, set: { if !$0 { detaching = nil } }
    ), presenting: detaching) { item in
      Button("Remove from series", role: .destructive) {
        write.run(store, "seriesDetach", ["id": item.identifier])
      }
      Button("Cancel", role: .cancel) {}
    } message: { _ in
      Text("The video will stay in your library with its subtitles and playback position.")
    }
    .alert("Remove video and subtitles?", isPresented: Binding(
      get: { removing != nil }, set: { if !$0 { removing = nil } }
    ), presenting: removing) { item in
      Button("Remove", role: .destructive) { write.run(store, "delete", ["id": item.identifier]) }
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
    .seriesWriteStatus(write)
  }

  private func favorite(_ series: Record) -> some View {
    let saved = series.n("favorite") == 1
    let title = saved ? AppLanguage.text("Remove series from favorites") : AppLanguage.text("Add series to favorites")
    return Button {
      write.run(store, "seriesFavorite", ["id": seriesID])
    } label: {
      Label(title, systemImage: saved ? "star.fill" : "star")
    }.accessibilityIdentifier("series.favorite")
  }

  @ViewBuilder private func options(_ series: Record, items: [Record]) -> some View {
    Button { sheet = .edit(series) } label: { Label("Edit series", systemImage: "pencil") }
    Button { pickingCover = seriesID } label: { Label("Choose series cover from photos", systemImage: "photo") }
    if hasArtwork {
      Button { Task { await store.updateCover(seriesID, data: nil, reset: true) } } label: {
        Label("Restore previous series cover", systemImage: "arrow.counterclockwise")
      }
    }
    if items.count > 1 {
      Button { sheet = .order(items) } label: {
        Label("Reorder episodes", systemImage: "arrow.up.arrow.down")
      }
    }
    if !hasArtwork && !series.s("coverId").isEmpty {
      Button {
        write.run(store, "series", ["id": seriesID, "coverId": ""])
      } label: { Label("Use the first episode as cover", systemImage: "photo") }
    }
    Divider()
    Button(role: .destructive) { dissolving = true } label: {
      Label("Dissolve series", systemImage: "rectangle.stack.badge.minus")
    }
  }

  private func episodeRow(_ item: Record) -> some View {
    let cover = !hasArtwork && series?.s("coverId") == item.identifier
    return HStack(spacing: 4) {
      Button { store.openMedia(item) } label: {
        SeriesVideoLabel(item: item, episode: item.n("episode"), cover: cover)
      }.buttonStyle(.plain).accessibilityHint("Play")
      Menu {
        Button { renameVideo = DisplayNameEdit(item) } label: { Label("Rename", systemImage: "pencil") }
        CoverActions(id: item.identifier, picking: $pickingCover)
        Button { sheet = .episode(item) } label: { Label("Edit episode", systemImage: "pencil") }
        if !cover {
          Button {
            write.run(store, "series", ["id": seriesID, "coverId": item.identifier]) { _ in
              if hasArtwork { Task { await store.updateCover(seriesID, data: nil, reset: true) } }
            }
          } label: { Label("Set as series cover", systemImage: "photo") }
        }
        Button { detaching = item } label: { Label("Remove from series", systemImage: "rectangle.stack.badge.minus") }
        Divider()
        Button(role: .destructive) { removing = item } label: { Label("Remove", systemImage: "trash") }
      } label: {
        Label("Video options", systemImage: "ellipsis")
          .labelStyle(.iconOnly).frame(width: 44, height: 44).contentShape(Rectangle())
      }.buttonStyle(.borderless).accessibilityIdentifier("series.episodeOptions")
    }.listRowInsets(EdgeInsets(top: 8, leading: 12, bottom: 8, trailing: 6))
  }
}
