import SwiftUI

@MainActor
final class RemoteCatalog: ObservableObject {
  @Published var items = [Record]()
  @Published var loading = false
  @Published var more = false
  @Published var error = ""
  private var start = 0

  func load(_ server: MediaServer, _ folder: String, reset: Bool = false) async {
    guard !loading else { return }
    loading = true
    error = ""
    defer { loading = false }
    do {
      let result = try await RemoteMedia.list(server, folder, start: reset ? 0 : start)
      try Task.checkCancellation()
      let records = result.list("items")
      items = reset ? records : items + records
      more = result.n("more") == 1
      start = result.n("next")
    } catch is CancellationError {
    } catch { self.error = ((error as? ServerFailure) ?? ServerFailure()).label }
  }
}

struct ServerShelf: View {
  @EnvironmentObject private var store: LibraryStore
  @StateObject private var catalog = RemoteCatalog()
  @State private var query = ""
  let server: MediaServer
  let title: String
  let folder: String
  let close: () -> Void

  var body: some View {
    let filtered = catalog.items.filter { query.isEmpty || $0.s("Title").localizedCaseInsensitiveContains(query) }
    let history = store.playbackHistory.filter { $0.s("url").hasPrefix("nas://\(server.id)/") && $0.n("position") > 0 }
    ScrollView {
      VStack(alignment: .leading, spacing: 18) {
        if folder.isEmpty && query.isEmpty && !history.isEmpty {
          Text("Continue watching").font(.title2.bold())
          ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 14) {
              ForEach(history.prefix(10), id: \.identifier) { video in
                Button { close(); store.openMedia(video) } label: {
                  VStack(alignment: .leading, spacing: 7) {
                    VideoCover(item: video).frame(width: 180, height: 102).clipped()
                      .overlay { Image(systemName: "play.circle.fill").font(.title).foregroundStyle(.white).shadow(radius: 5) }
                      .overlay(alignment: .bottom) {
                        ProgressView(value: min(1.0, Double(video.n("position")) / Double(max(1, video.n("duration")))))
                      }.clipShape(RoundedRectangle(cornerRadius: 12))
                    Text(video.s("title")).font(.subheadline).lineLimit(1)
                  }.frame(width: 180)
                }.buttonStyle(.plain)
              }
            }
          }
        }
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 142), spacing: 14, alignment: .top)], spacing: 18) {
          ForEach(filtered.indices, id: \.self) { index in
            let item = filtered[index]
            if item.n("Folder") == 1 {
              NavigationLink {
                ServerShelf(server: server, title: item.s("Title"), folder: item.s("ID"), close: close)
              } label: { ServerPoster(server: server, item: item, root: folder.isEmpty) }
            } else if ["jellyfin", "emby", "plex"].contains(server.kind) {
              NavigationLink {
                MovieInformation(server: server, item: item, close: close)
              } label: { ServerPoster(server: server, item: item, root: folder.isEmpty) }
            } else {
              Button { close(); store.openRemote(item) } label: { ServerPoster(server: server, item: item, root: folder.isEmpty) }
            }
          }
        }.buttonStyle(.plain)
        if catalog.loading { ProgressView().frame(maxWidth: .infinity) }
        else if !catalog.error.isEmpty {
          Text(catalog.error).foregroundStyle(.secondary)
          Button("Try again") { Task { await catalog.load(server, folder) } }
        } else if catalog.more {
          Button("Load more") { Task { await catalog.load(server, folder) } }.frame(maxWidth: .infinity)
        } else if filtered.isEmpty { Text("No videos in this folder").foregroundStyle(.secondary) }
      }.padding()
    }
    .navigationTitle(title).navigationBarTitleDisplayMode(.inline)
    .searchable(text: $query, prompt: "Search this folder")
    .task { if catalog.items.isEmpty { await catalog.load(server, folder, reset: true) } }
    .refreshable { await catalog.load(server, folder, reset: true) }
  }
}

private struct ServerPoster: View {
  let server: MediaServer
  let item: Record
  let root: Bool
  @State private var artwork: UIImage?
  var body: some View {
    let folder = item.n("Folder") == 1
    let poster = item.s("Poster")
    let ratio: CGFloat = poster.isEmpty ? 1.6 : (folder && root ? 16.0/9 : 2.0/3)
    VStack(alignment: .leading, spacing: 6) {
      Rectangle().fill(.clear).aspectRatio(ratio, contentMode: .fit)
        .overlay {
          if let artwork { Image(uiImage: artwork).resizable().scaledToFill() }
          else {
            LinearGradient(colors: [.teal.opacity(0.23), .indigo.opacity(0.12)], startPoint: .topLeading, endPoint: .bottomTrailing)
              .overlay { Image(systemName: folder ? "folder.fill" : "film").font(.largeTitle).foregroundStyle(.tint) }
          }
        }.clipShape(RoundedRectangle(cornerRadius: 14))
      Text(item.s("Title")).font(.subheadline.weight(.semibold)).lineLimit(2).multilineTextAlignment(.leading)
      if !item.s("Detail").isEmpty { Text(item.s("Detail")).font(.caption).foregroundStyle(.secondary).lineLimit(2) }
    }
    .contentShape(Rectangle())
    .accessibilityElement(children: .combine)
    .task(id: poster) {
      artwork = nil
      if !poster.isEmpty { artwork = try? await RemoteMedia.poster(server, poster) }
    }
  }
}
