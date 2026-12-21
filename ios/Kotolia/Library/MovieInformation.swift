import SwiftUI

struct MovieInformation: View {
  @EnvironmentObject private var store: LibraryStore
  @State private var poster: UIImage?
  let server: MediaServer
  let item: Record
  let close: () -> Void

  var body: some View {
    let existing = store.media.first { $0.s("url") == item.s("Source") }
    let position = existing?.n("position") ?? 0
    let duration = existing?.n("duration") ?? 0
    ScrollView {
      VStack(alignment: .leading, spacing: 18) {
        ZStack {
          Color(uiColor: .secondarySystemBackground)
          if let poster {
            GeometryReader { proxy in
              Image(uiImage: poster).resizable().scaledToFill()
                .frame(width: proxy.size.width, height: proxy.size.height).clipped().blur(radius: 32)
                .overlay(Color.black.opacity(0.28))
            }
            Image(uiImage: poster).resizable().scaledToFit().frame(height: 258)
              .accessibilityLabel(Text(item.s("Title"))).accessibilityIdentifier("server.poster")
              .clipShape(RoundedRectangle(cornerRadius: 12)).shadow(color: .black.opacity(0.32), radius: 15, y: 8)
          } else { Image(systemName: "film").font(.largeTitle).foregroundStyle(.secondary) }
        }.frame(height: poster == nil ? 120 : 310).clipShape(RoundedRectangle(cornerRadius: 22))
        VStack(alignment: .leading, spacing: 6) {
          Text(item.s("Title")).font(.title.bold())
          if !item.s("Detail").isEmpty { Text(item.s("Detail")).font(.subheadline).foregroundStyle(.secondary) }
        }
        if position > 0 && duration > position {
          ProgressView(value: Double(position), total: Double(duration))
          Text(timeLabel(position) + " / " + timeLabel(duration)).font(.caption.monospacedDigit()).foregroundStyle(.secondary)
        }
        HStack {
          Button { close(); store.openRemote(item, poster: poster) } label: {
            Label(position > 0 && position < duration ? "Continue watching" : "Play", systemImage: "play.fill")
              .frame(maxWidth: .infinity)
          }.buttonStyle(.borderedProminent)
          if existing?.s("kind") != "downloaded" {
            Button { close(); store.openRemote(item, poster: poster, download: true) } label: {
              Label("Download", systemImage: "arrow.down.circle").labelStyle(.iconOnly)
            }.buttonStyle(.bordered)
          }
        }.controlSize(.large)
        if !item.s("Overview").isEmpty { Text(item.s("Overview")).font(.body).lineSpacing(4) }
      }.padding().frame(maxWidth: 650)
    }
    .navigationTitle(server.name).navigationBarTitleDisplayMode(.inline)
    .task(id: item.s("Poster")) {
      if !item.s("Poster").isEmpty { poster = try? await RemoteMedia.poster(server, item.s("Poster")) }
    }
  }
}
