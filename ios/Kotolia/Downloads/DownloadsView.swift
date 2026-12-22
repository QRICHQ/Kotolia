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
      VStack(alignment: .leading, spacing: 28) {
        if tasks.isEmpty && finished.isEmpty {
          EmptyState(icon: "arrow.down.circle", title: "No downloads yet",
                     hint: "Tap Download in the player or the browser’s video list.")
        }
        if !tasks.isEmpty {
          VStack(alignment: .leading, spacing: 12) {
            ShelfTitle(title: "In progress", count: tasks.count)
            ForEach(tasks, id: \.identifier) { DownloadRow(task: $0) }
          }
        }
        if !finished.isEmpty {
          VStack(alignment: .leading, spacing: 14) {
            ShelfTitle(title: "Downloaded", count: finished.count)
            SavedSpace(films: finished)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 14, alignment: .top)], spacing: 18) {
              ForEach(finished, id: \.identifier) { film in
                SavedFilm(item: film, add: { adding = film }, remove: { removing = film })
              }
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

private struct ShelfTitle: View {
  let title: LocalizedStringKey
  let count: Int
  var body: some View {
    HStack(alignment: .firstTextBaseline, spacing: 8) {
      Text(title).font(.title3.bold())
      Text(String(count)).font(.subheadline.weight(.semibold).monospacedDigit()).foregroundStyle(.secondary)
    }.accessibilityElement(children: .combine).accessibilityAddTraits(.isHeader)
  }
}

/// How much the saved films take up beside what is still free.
private struct SavedSpace: View {
  let films: [Record]
  @State private var space: (used: Int, free: Int)?

  var body: some View {
    let share = space.map { max(0.02, Double($0.used) / Double(max(1, $0.used + $0.free))) } ?? 0
    HStack(spacing: 12) {
      Label { Text(verbatim: space.map { sizeLabel($0.used) } ?? " ").foregroundStyle(.primary) } icon: {
        Image(systemName: "internaldrive").foregroundStyle(Palette.accent)
      }.font(.subheadline.weight(.semibold).monospacedDigit())
      ProgressLine(amount: share)
      if let space {
        Text(String(format: AppLanguage.text("%@ free"), sizeLabel(space.free))).font(.footnote.monospacedDigit()).foregroundStyle(.secondary)
      }
    }
    .padding(.horizontal, 16).frame(minHeight: 48)
    .background(Palette.surface, in: Capsule())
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
      ActiveDownload(session: session, film: film)
    } else {
      let source = try? PlaybackDownload.mediaURL(task.s("url"))
      let failed = task.s("status") == "failed"
      let ready = source != nil && store.canDownload
      DownloadCard(film: film, status: failed ? AppLanguage.text("Download failed") : AppLanguage.text("Paused"), failed: failed,
        bytes: task.n("downloaded_bytes"), total: task.n("total_bytes"),
        segments: task.n("completed_segments"), count: task.n("total_segments"),
        play: ready ? { if let source { store.downloadVideo(source, title: task.s("title"), key: task.identifier, play: true) } } : nil) {
          Menu {
            Button(role: .destructive) { removing = true } label: { Label("Remove download", systemImage: "trash") }
          } label: { RoundIcon(name: "ellipsis") }.accessibilityLabel("Download options")
          Button {
            if let source { store.downloadVideo(source, title: task.s("title"), key: task.identifier) }
          } label: { RoundIcon(name: failed ? "arrow.clockwise" : "arrow.down", strong: true) }
            .disabled(!ready).accessibilityLabel(failed ? AppLanguage.text("Retry") : AppLanguage.text("Resume"))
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

  /// The title being saved, so its artwork can stand for the download.
  private var film: Record {
    var item = store.playableMedia.first { !$0.s("url").isEmpty && $0.s("url") == task.s("url") } ?? ["id": task.identifier]
    if !task.s("title").isEmpty { item["title"] = task.s("title") }
    return item
  }
}

private struct ActiveDownload: View {
  @EnvironmentObject var store: LibraryStore
  @ObservedObject var session: PlaybackDownload
  let film: Record

  var body: some View {
    DownloadCard(film: film,
      status: session.finalizing ? AppLanguage.text("Saving…") : String(format: AppLanguage.text("Downloading · %@/s"), amount(session.speed)),
      failed: false, bytes: session.bytes, total: session.total, segments: session.segments, count: session.count,
      // Opening is possible before the first bytes arrive. The player then waits for them.
      play: session.finalizing || session.plainTransfer ? nil
        : { store.downloadVideo(session.source, title: session.title, play: true) }) {
        if !session.finalizing {
          Button { session.worker?.cancel() } label: { RoundIcon(name: "pause.fill", strong: true) }.accessibilityLabel("Pause")
        }
      }
  }
}

private struct RoundIcon: View {
  let name: String
  var strong = false
  @Environment(\.isEnabled) private var enabled
  var body: some View {
    Image(systemName: name).font(.system(size: 14, weight: .bold))
      .foregroundStyle(strong ? Palette.accent : Color.secondary)
      .frame(width: 36, height: 36)
      .background(strong ? Palette.accent.opacity(0.13) : Color.primary.opacity(0.06), in: Circle())
      .frame(width: 44, height: 44).contentShape(Circle()).opacity(enabled ? 1 : 0.4)
  }
}

private struct ProgressLine: View {
  let amount: Double
  var color = Palette.accent
  var body: some View {
    Capsule().fill(.primary.opacity(0.1)).frame(height: 5)
      .overlay { GeometryReader { bar in Capsule().fill(color).frame(width: bar.size.width * min(1, max(0, amount))) } }
      .clipShape(Capsule()).animation(.smooth(duration: 0.4), value: amount).accessibilityHidden(true)
  }
}

/// The picture opens the film, the line below shows how far it is, and one round button moves it on or stops it.
private struct DownloadCard<Actions: View>: View {
  let film: Record
  let status: String
  let failed: Bool
  let bytes, total, segments, count: Int
  let play: (() -> Void)?
  @ViewBuilder let actions: () -> Actions

  private var detail: String {
    if total > 0 { return "\(amount(bytes)) / \(amount(total))" }
    if count > 0 { return String(format: AppLanguage.text("%@/%@ segments"), String(segments), String(count)) }
    return bytes > 0 ? amount(bytes) : ""
  }

  var body: some View {
    let progress = count > 0 ? Double(segments) / Double(count) : total > 0 ? Double(bytes) / Double(total) : nil
    HStack(spacing: 14) {
      Button { play?() } label: {
        VideoCover(item: film, fills: true).frame(width: 112, height: 70)
          .overlay {
            if play != nil {
              Image(systemName: "play.fill").font(.system(size: 13, weight: .bold)).foregroundStyle(.white)
                .frame(width: 32, height: 32).background(.black.opacity(0.5), in: Circle())
            }
          }
      }.buttonStyle(PressStyle()).disabled(play == nil).accessibilityLabel("Play").accessibilityIdentifier("downloads.play")
      VStack(alignment: .leading, spacing: 5) {
        Text(film.displayTitle).font(.subheadline.weight(.semibold)).lineLimit(1)
        Text(status).font(.caption.monospacedDigit()).foregroundStyle(failed ? Color.red : Color.secondary).lineLimit(1)
        ProgressLine(amount: progress ?? 0, color: failed ? .red : Palette.accent).padding(.top, 2)
        HStack(spacing: 6) {
          if let progress { Text(verbatim: "\(min(100, Int(progress * 100)))%").fontWeight(.semibold) }
          Text(detail).foregroundStyle(.secondary)
        }.font(.caption2.monospacedDigit()).lineLimit(1).minimumScaleFactor(0.8)
      }.frame(maxWidth: .infinity, alignment: .leading)
      HStack(spacing: -4) { actions() }.buttonStyle(.plain)
    }
    .padding(.leading, 10).padding(.vertical, 10).padding(.trailing, 8)
    .background(Palette.surface, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
  }
}
