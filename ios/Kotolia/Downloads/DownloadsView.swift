import SwiftUI

private func amount(_ bytes: Int) -> String { bytes == 0 ? "0 B" : sizeLabel(bytes) }

struct DownloadsView: View {
  @EnvironmentObject var store: LibraryStore
  @State private var adding: Record?
  @AppStorage("videoLimit") private var videoLimit = 1
  @AppStorage("segmentLimit") private var segmentLimit = 3

  private var limits: some View {
    Section {
      Picker("Simultaneous downloads", selection: $videoLimit) {
        ForEach(1...3, id: \.self) { Text(String($0)) }
      }
      Picker("HLS segments per video", selection: $segmentLimit) {
        ForEach(1...6, id: \.self) { Text(String($0)) }
      }
    }
  }

  var body: some View {
    let tasks = store.state.list("tasks")
    let finished = store.media.filter { $0.s("kind") == "downloaded" }
    AdaptivePanes {
      List {
        limits
        if tasks.isEmpty && finished.isEmpty { emptyDownloads }
        if !tasks.isEmpty { downloadTasks(tasks) }
        if !finished.isEmpty { downloadedVideos(finished) }
      }
    } primary: {
      List {
        limits
        if tasks.isEmpty { emptyDownloads }
        else { downloadTasks(tasks) }
      }
    } secondary: {
      List { downloadedVideos(finished) }
    }.navigationTitle(AppLanguage.text("Downloads")).navigationBarTitleDisplayMode(.inline)
    .seriesPicker(video: $adding)
  }

  private var emptyDownloads: some View {
    Text("Tap Download in the player or the browser’s video list.")
      .font(.subheadline).foregroundStyle(.secondary)
  }

  private func downloadTasks(_ tasks: [Record]) -> some View {
    Section {
      ForEach(tasks, id: \.identifier) { task in
        DownloadRow(task: task)
          .listRowInsets(EdgeInsets(top: 8, leading: 12, bottom: 8, trailing: 8))
      }
    }
  }

  private func downloadedVideos(_ finished: [Record]) -> some View {
    Section(String(format: AppLanguage.text("Downloaded · %@"), String(finished.count))) {
      if finished.isEmpty { Text("No videos yet").foregroundStyle(.secondary) }
      ForEach(finished, id: \.identifier) { item in
        HStack(spacing: 8) {
          Button { store.openMedia(item) } label: {
            HStack(spacing: 12) {
              VideoCover(item: item).accessibilityHidden(true)
              VStack(alignment: .leading, spacing: 4) {
                Text(item.s("title")).lineLimit(2)
                if item.isEpisode {
                  Text(item.displayTitle + " · " + String(format: AppLanguage.text("Episode %d"), item.n("episode")))
                    .lineLimit(1).font(.footnote).foregroundStyle(.secondary)
                }
              }
              Spacer(minLength: 0)
            }.contentShape(Rectangle())
          }.buttonStyle(.plain).accessibilityHint("Play")
          Menu {
            Button { adding = item } label: {
              if item.isEpisode { Label("Edit episode", systemImage: "pencil") }
              else { Label("Add to series", systemImage: "rectangle.stack.badge.plus") }
            }
          } label: {
            Label("Video options", systemImage: "ellipsis").labelStyle(.iconOnly)
              .frame(width: 44, height: 44).contentShape(Rectangle())
          }.buttonStyle(.borderless).accessibilityIdentifier("downloads.videoOptions")
        }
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
