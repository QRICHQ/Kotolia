import SwiftUI

/// One server's titles on the library's front page.
struct RemoteRail: View {
  @EnvironmentObject private var remote: RemoteShelves
  let shelf: RemoteShelf
  let all: () -> Void
  let open: (Record) -> Void

  var body: some View {
    let catalog = shelf.server.isCatalog
    VStack(alignment: .leading, spacing: 10) {
      Button(action: all) {
        HStack(spacing: 6) {
          Text(shelf.server.name).font(.title2.bold()).lineLimit(1)
          Image(systemName: "chevron.forward").font(.subheadline.bold()).foregroundStyle(.secondary)
        }.frame(minHeight: 44).contentShape(Rectangle())
      }.buttonStyle(.plain).padding(.horizontal, 20).accessibilityAddTraits(.isHeader)
      if !shelf.error.isEmpty {
        HStack {
          Text(shelf.error).font(.subheadline).foregroundStyle(.secondary)
          Spacer(minLength: 8)
          Button("Try again") { remote.refresh(retry: shelf.id) }
        }.padding(16).background(Palette.surface.opacity(0.8), in: RoundedRectangle(cornerRadius: 16)).padding(.horizontal, 20)
      } else if shelf.items.isEmpty && !shelf.loading {
        Text("No videos in this folder").foregroundStyle(.secondary).padding(.horizontal, 20)
      } else {
        ScrollView(.horizontal, showsIndicators: false) {
          LazyHStack(alignment: .top, spacing: 10) {
            if shelf.items.isEmpty {
              ForEach(0 ..< 4, id: \.self) { _ in
                RoundedRectangle(cornerRadius: 14).fill(Palette.surface.opacity(0.6))
                  .frame(width: catalog ? 118 : 172, height: catalog ? 177 : 108)
              }
            } else {
              ForEach(shelf.items, id: \.remoteID) { item in
                Button { open(item) } label: { ServerPoster(server: shelf.server, item: item, wide: item.s("Poster").isEmpty) }
                  .buttonStyle(PressStyle()).frame(width: item.s("Poster").isEmpty ? 172 : 118)
              }
            }
          }.padding(.horizontal, 20)
        }
      }
    }.padding(.bottom, 18)
  }
}

/// A server scope browses in place, below the same row of chips.
struct RemoteBrowser: View {
  @ObservedObject var folder: RemoteFolder
  let open: (Record) -> Void

  var body: some View {
    let rows = folder.visible
    // Posters stand three abreast. Folders and plain files are wide, so names stay readable.
    let portrait = !rows.isEmpty && rows.allSatisfy { !$0.s("Poster").isEmpty }
      && !(folder.path.isEmpty && rows.allSatisfy(\.isFolder))
    VStack(alignment: .leading, spacing: 14) {
      HStack(spacing: 4) {
        if !folder.path.isEmpty {
          Button { folder.up() } label: {
            Label("Back", systemImage: "chevron.backward").labelStyle(.iconOnly).font(.title3.weight(.semibold))
              .frame(width: 36, height: 44, alignment: .leading).contentShape(Rectangle())
          }.accessibilityIdentifier("server.parent")
        }
        Text(folder.title).font(.title2.bold()).lineLimit(1).accessibilityAddTraits(.isHeader)
        Spacer(minLength: 0)
        Button { folder.reload() } label: {
          Label("Reload", systemImage: "arrow.clockwise").labelStyle(.iconOnly).frame(width: 44, height: 44)
        }.disabled(folder.loading)
      }.buttonStyle(.plain)
      if folder.rows.count > 8 || !folder.query.isEmpty {
        HStack(spacing: 10) {
          Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
          TextField("Search this folder", text: $folder.query).autocorrectionDisabled()
            .textInputAutocapitalization(.never).submitLabel(.search)
        }.padding(.horizontal, 16).frame(minHeight: 46).background(Palette.surface, in: Capsule())
      }
      LazyVGrid(columns: [GridItem(.adaptive(minimum: portrait ? 102 : 150), spacing: portrait ? 10 : 12, alignment: .top)],
                spacing: 18) {
        ForEach(Array(rows.enumerated()), id: \.offset) { _, item in
          Button { if item.isFolder { folder.enter(item) } else { open(item) } } label: {
            ServerPoster(server: folder.server, item: item, wide: !portrait)
          }.buttonStyle(PressStyle())
        }
      }
      Group {
        if folder.loading { ProgressView() }
        else if !folder.error.isEmpty {
          VStack {
            Text(folder.error).foregroundStyle(.secondary).multilineTextAlignment(.center)
            Button("Try again") { folder.loadMore() }.frame(minHeight: 44)
          }
        } else if folder.more { Button("Load more") { folder.loadMore() }.frame(minHeight: 44) }
        else if rows.isEmpty { Text("No videos in this folder").foregroundStyle(.secondary) }
      }.frame(maxWidth: .infinity).padding(.vertical, 12)
    }
    .padding(.horizontal, 20)
    .task(id: folder.attempt) { await folder.load() }
  }
}

struct ServerPoster: View {
  let server: MediaServer
  let item: Record
  let wide: Bool
  @State private var artwork: UIImage?

  var body: some View {
    VStack(alignment: .leading, spacing: 3) {
      Color.clear.aspectRatio(wide ? 1.6 : 2 / 3, contentMode: .fit)
        .overlay {
          if let artwork { Image(uiImage: artwork).resizable().scaledToFill().transition(.opacity) }
          else { TitleCover(title: item.s("Title"), folder: item.isFolder) }
        }
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous)).padding(.bottom, 5)
      Text(item.s("Title")).font(.subheadline.weight(.semibold)).lineLimit(1)
      if !item.s("Detail").isEmpty { Text(item.s("Detail")).font(.caption).foregroundStyle(.secondary).lineLimit(1) }
    }
    .frame(maxWidth: .infinity, alignment: .leading)
    .contentShape(Rectangle()).accessibilityElement(children: .combine)
    .task(id: item.s("Poster")) {
      guard !item.s("Poster").isEmpty, let image = await PosterCache.image(server, item.s("Poster")) else { return }
      withAnimation(.easeOut(duration: 0.25)) { artwork = image }
    }
  }
}

/// Posters are kept in memory only, so scrolling back never reads the server again.
@MainActor
enum PosterCache {
  private static let cache: NSCache<NSString, UIImage> = {
    let cache = NSCache<NSString, UIImage>()
    cache.countLimit = 120
    return cache
  }()

  static func image(_ server: MediaServer, _ id: String) async -> UIImage? {
    guard !id.isEmpty else { return nil }
    let key = (server.id + id) as NSString
    if let saved = cache.object(forKey: key) { return saved }
    guard let image = try? await RemoteMedia.poster(server, id) else { return nil }
    cache.setObject(image, forKey: key)
    return image
  }
}
