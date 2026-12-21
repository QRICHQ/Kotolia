import SwiftUI

struct ActiveTasks: View {
  @EnvironmentObject private var store: LibraryStore

  var body: some View {
    if !store.busy.isEmpty || store.transfers.contains(where: { !$0.completed }) {
      Section("Task progress") {
        if !store.busy.isEmpty {
          if let pack = store.packDownload, !pack.paused {
            SubtitleDownloadStatus(download: pack)
          } else {
            HStack {
              VStack(alignment: .leading, spacing: 6) {
                Text(store.stopping ? AppLanguage.text("Stopping…") : store.busy).font(.subheadline)
                if store.progress > 0 { ProgressView(value: min(1, store.progress)) }
                else { ProgressView().controlSize(.small) }
              }
              Spacer()
              StopCaptions().buttonStyle(.borderless).disabled(store.stopping)
            }
          }
        }
        ForEach(store.transfers.filter { !$0.completed }, id: \.key) { video in
          VideoTask(video: video)
        }
      }
    }
  }
}

private struct VideoTask: View {
  @ObservedObject var video: PlaybackDownload
  var percent: Int { video.percent }

  var body: some View {
    HStack {
      VStack(alignment: .leading, spacing: 6) {
        Text(String(format: AppLanguage.text("Video download · %@%%"), String(percent)))
          .font(.subheadline).monospacedDigit()
        ProgressView(value: Double(percent), total: 100)
      }
      Button("Pause") { video.worker?.cancel() }
        .buttonStyle(.borderless).disabled(video.finalizing)
    }
  }
}
