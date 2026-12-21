import SwiftUI

private func amount(_ bytes: Int) -> String { bytes == 0 ? "0 B" : sizeLabel(bytes) }

/// What is on its way first, then the saved films as covers, like everywhere else in the library.
struct DownloadsView: View {
  @EnvironmentObject var store: LibraryStore
  @State private var adding: Record?
  @State private var removing: Record?

  var body: some View {
    let tasks = store.state.list("tasks")
    let finished = store.media.filter { $0.s("kind") == "downloaded" }
    ScrollView {
      VStack(alignment: .leading, spacing: 18) {
        if tasks.isEmpty && finished.isEmpty {
          EmptyState(icon: "arrow.down.circle", title: "No downloads yet",
                     hint: "Tap Download in the player or the browser’s video list.")
        }
        if !tasks.isEmpty {
          LazyVStack(spacing: 10) {
            ForEach(tasks, id: \.identifier) { task in
              DownloadRow(task: task).padding(.vertical, 8).padding(.leading, 12).padding(.trailing, 8)
                .background(Palette.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            }
          }
        }
        if !finished.isEmpty {
          SavedSpace(films: finished)
          LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 12, alignment: .top)], spacing: 14) {
            ForEach(finished, id: \.identifier) { film in
              SavedFilm(item: film, add: { adding = film }, remove: { removing = film })
            }
          }
        }
      }.padding(.horizontal, 20).padding(.vertical, 10)
    }
    .background(Palette.background.ignoresSafeArea())
    .navigationTitle(AppLanguage.text("Downloads")).navigationBarTitleDisplayMode(.inline)
    .toolbar {
      NavigationLink { DownloadSettings() } label: { Label("Download settings", systemImage: "slider.horizontal.3") }
        .accessibilityIdentifier("downloads.settings")
    }
    .seriesPicker(video: $adding)
    .alert("Remove video and subtitles?", isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
           presenting: removing) { film in
      Button("Remove", role: .destructive) { store.change("delete", ["id": film.identifier]) }
      Button("Cancel", role: .cancel) {}
    } message: { Text(String(format: AppLanguage.text("The copy of %@ in Kotolia will be deleted."), $0.s("title"))) }
  }
}

/// How much the saved films take up beside what is still free.
private struct SavedSpace: View {
  let films: [Record]
  @State private var space: (used: Int, free: Int)?

  var body: some View {
    VStack(alignment: .leading, spacing: 10) {
      HStack(alignment: .lastTextBaseline) {
        Text(verbatim: space.map { sizeLabel($0.used) } ?? " ").font(.title.bold())
        Spacer(minLength: 12)
        if let space { Text(String(format: AppLanguage.text("%@ free"), sizeLabel(space.free))).font(.subheadline).foregroundStyle(.secondary) }
      }
      ProgressView(value: space.map { max(0.02, Double($0.used) / Double(max(1, $0.used + $0.free))) } ?? 0)
      Text(String(format: AppLanguage.text("Downloaded · %@"), String(films.count))).font(.footnote).foregroundStyle(.secondary)
    }
    .accessibilityElement(children: .combine)
    .task(id: films.map(\.identifier)) {
      let files = films.map { Core.root.appending(path: $0.s("path")) }
      space = await Task.detached(priority: .utility) {
        let used = files.reduce(0) { $0 + ((try? $1.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) }
        let volume = try? URL.homeDirectory.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey])
        return (used, Int(volume?.volumeAvailableCapacityForImportantUsage ?? 0))
      }.value
    }
  }
}

private struct SavedFilm: View {
  @EnvironmentObject private var store: LibraryStore
  let item: Record
  let add: () -> Void
  let remove: () -> Void

  var body: some View {
    let detail = [item.isEpisode ? String(format: AppLanguage.text("Episode %d"), item.n("episode")) : nil,
                  item.n("duration") > 0 ? timeLabel(item.n("duration")) : nil].compactMap { $0 }.joined(separator: "  ")
    VStack(alignment: .leading, spacing: 2) {
      Button { store.openMedia(item) } label: {
        VideoCover(item: item, expanded: true, aspectRatio: 1.6)
          .overlay(alignment: .bottom) { if item.watched > 0 { WatchedBar(amount: item.watched).padding(9) } }
      }.buttonStyle(PressStyle()).accessibilityLabel(item.displayTitle).accessibilityHint("Play")
      HStack(spacing: 0) {
        VStack(alignment: .leading, spacing: 2) {
          Text(item.displayTitle).font(.subheadline.weight(.semibold)).lineLimit(1)
          if !detail.isEmpty { Text(detail).font(.caption.monospacedDigit()).foregroundStyle(.secondary) }
        }
        Spacer(minLength: 0)
        Menu {
          Button(action: add) {
            if item.isEpisode { Label("Edit episode", systemImage: "pencil") }
            else { Label("Add to series", systemImage: "rectangle.stack.badge.plus") }
          }
          Button(role: .destructive, action: remove) { Label("Remove", systemImage: "trash") }
        } label: {
          Label("Video options", systemImage: "ellipsis").labelStyle(.iconOnly).frame(width: 44, height: 44).contentShape(Rectangle())
        }.accessibilityIdentifier("downloads.videoOptions")
      }
    }
  }
}

private struct DownloadRow: View {
  @EnvironmentObject var store: LibraryStore
  let task: Record
  @State private var removing = false

  var body: some View {
    if let session = store.transfers.first(where: { $0.key == task.identifier }) {
      ActiveDownload(session: session)
    } else {
      let source = try? PlaybackDownload.mediaURL(task.s("url"))
      DownloadLine(title: task.s("title"), status: task.s("status") == "failed" ? AppLanguage.text("Download failed") : AppLanguage.text("Paused"),
        bytes: task.n("downloaded_bytes"), total: task.n("total_bytes"),
        segments: task.n("completed_segments"), count: task.n("total_segments"),
        playable: source != nil && store.canDownload, play: {
          if let source { store.downloadVideo(source, title: task.s("title"), key: task.identifier, play: true) }
        }) {
          Button("Resume") {
            if let source { store.downloadVideo(source, title: task.s("title"), key: task.identifier) }
          }.disabled(!store.canDownload || source == nil).frame(minWidth: 44, minHeight: 44)
          Menu {
            Button("Remove download", role: .destructive) { removing = true }
          } label: {
            Image(systemName: "ellipsis").frame(width: 44, height: 44)
          }.accessibilityLabel("Download options")
        }
        .alert("Remove download?", isPresented: $removing) {
          Button("Remove", role: .destructive) {
            guard !store.transfers.contains(where: { $0.key == task.identifier }) else { return }
            store.cleanDownload(task.identifier)
            store.change("task", ["id":task.identifier, "url":task.s("url"), "status":"canceled"])
          }
          Button("Cancel", role: .cancel) {}
        } message: { Text("This clears the cached data.") }
    }
  }
}

private struct ActiveDownload: View {
  @EnvironmentObject var store: LibraryStore
  @ObservedObject var session: PlaybackDownload

  var body: some View {
    DownloadLine(title: session.title,
      status: session.finalizing ? AppLanguage.text("Saving…") : String(format: AppLanguage.text("Downloading · %@/s"), amount(session.speed)),
      bytes: session.bytes, total: session.total, segments: session.segments, count: session.count,
      playable: !session.finalizing && !session.endpoint.isEmpty,
      play: { store.downloadVideo(session.source, title: session.title, play: true) }) {
        if !session.finalizing {
          Button("Pause") { session.worker?.cancel() }.frame(minWidth: 44, minHeight: 44)
        }
      }
  }
}

private struct DownloadLine<Actions: View>: View {
  let title, status: String
  let bytes, total, segments, count: Int
  let playable: Bool
  let play: () -> Void
  @ViewBuilder let actions: () -> Actions

  private var detail: String {
    if count > 0 { return String(format: AppLanguage.text("%@/%@ segments"), String(segments), String(count)) }
    if total > 0 { return "\(amount(bytes)) / \(amount(total))" }
    return bytes > 0 ? amount(bytes) : ""
  }

  var body: some View {
    let progress = count > 0 ? Double(segments) / Double(count) : total > 0 ? Double(bytes) / Double(total) : nil
    let percent = progress.map { " · \(min(100, Int($0 * 100)))%" } ?? ""
    HStack(spacing: 0) {
      Button(action: play) {
        Image(systemName: playable ? "play.fill" : "arrow.down")
          .font(.system(size: 15, weight: .semibold))
          .frame(width: 36, height: 36).background(Color.accentColor.opacity(0.1), in: Circle())
          .frame(width: 44, height: 44)
      }.disabled(!playable).accessibilityLabel(playable ? AppLanguage.text("Play") : AppLanguage.text("Download"))
      VStack(alignment: .leading, spacing: 4) {
        Text(title).font(.subheadline.weight(.semibold)).lineLimit(1)
        ViewThatFits(in: .horizontal) {
          if !detail.isEmpty {
            Text(status + percent + " · " + detail).fixedSize(horizontal: true, vertical: false)
          }
          Text(status + percent)
        }.font(.caption.monospacedDigit()).foregroundStyle(.secondary)
        if let progress { ProgressView(value: min(1, progress)) }
      }.frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 8)
      actions()
    }.font(.subheadline).buttonStyle(.borderless)
  }
}
