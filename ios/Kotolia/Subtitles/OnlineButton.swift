import SwiftUI

struct OnlineButton: View {
  let time: Int
  @EnvironmentObject var store: LibraryStore
  @State private var prompt = false
  var body: some View {
    if store.listening {
      StopCaptions(title: "Stop generating")
        .disabled(store.stopping)
    } else {
      let bilingual = store.canAutoTranslate
      let missing = store.playbackRequirements(translate: bilingual)
      let start = { store.listen(time, bilingual, missing, foreignOnly: true) }
      Button("Online subtitles") {
        if missing.isEmpty { start() } else { prompt = true }
      }.buttonStyle(.borderedProminent)
        .disabled(store.hasActiveTask)
        .generationDialog(isPresented: $prompt, title: AppLanguage.text("Online subtitles"),
                          online: true, missing: missing, enabled: !store.hasActiveTask, start: start)
    }
  }
}

extension View {
  func generationDialog(isPresented: Binding<Bool>, title: String, online: Bool, missing: [Record],
                        enabled: Bool, start: @escaping () -> Void) -> some View {
    let bytes = SubtitleResources(models: missing).downloadBytes
    return actionDialog(isPresented: isPresented, title: title,
                        confirm: bytes == 0 ? AppLanguage.text("Start") : AppLanguage.text("Download and start"),
                        enabled: enabled, action: start) {
      VStack(alignment: .leading, spacing: 10) {
        if online {
          Text("Uses extra data. On-demand videos start at the playhead. Live streams are processed in order.")
            .font(.footnote).foregroundStyle(.secondary)
        }
        if bytes > 0 {
          Text(String(format: AppLanguage.text("Download %@ of models to continue."), sizeLabel(bytes)))
            .font(.subheadline).monospacedDigit()
        }
      }.frame(maxWidth: .infinity, alignment: .leading)
    }
  }
}
