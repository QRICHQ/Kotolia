import SwiftUI

struct CueRequest {
  let start: Int
  let end: Int
  let selection: Record

  init(view: Record, row: Record) {
    start = max(0, row.n("start") + view.n("offset"))
    end = row.n("end") + view.n("offset")
    selection = ["cue": row.cueID, "run": view.s("run"), "translation": view.s("translation"),
                 "selectionGeneration": view.n("selectionGeneration")]
  }

  func window(in windows: [Record]) -> Record? {
    let group = windows.filter { $0.n("anchor") < end && $0.n("end") > start }
    guard end > start, let first = group.first, let last = group.last else { return nil }
    var parts = first.list("parts")
    for extra in group.dropFirst() {
      parts += extra.list("parts").filter { $0["sequence"] != nil }
    }
    return ["anchor": first.n("anchor"), "end": last.n("end"), "parts": parts]
  }
}

struct CueRegeneration: ViewModifier {
  @EnvironmentObject private var store: LibraryStore
  @Binding var item: EditItem?
  func body(content: Content) -> some View {
    let split = SubtitlePreferences().splitOverlap
    let translate = store.canAutoTranslate
    let selection = item
    let shown = Binding(get: { item != nil }, set: { if !$0 { item = nil } })
    let missing = store.playbackRequirements(translate: translate, split: split)
    let bytes = SubtitleResources(models: missing).downloadBytes
    content
      .actionDialog(isPresented: shown, title: AppLanguage.text("Regenerate this line"),
                    confirm: bytes > 0 ? AppLanguage.text("Download and start") : AppLanguage.text("Start"),
                    enabled: !store.hasActiveTask, action: {
        guard let selection else { return }
        let cue = CueRequest(view: store.studio, row: selection.row)
        let start = CaptionStart(position: cue.start, bilingual: translate,
                                 local: store.selectedMedia?.stream != true, cue: cue)
        store.listen(start, missing: missing, options: RecognitionOptions(split: split))
      }) {
        VStack(alignment: .leading, spacing: 10) {
          Text(selection?.row.s("text") ?? "").lineLimit(3)
          Text("Recheck the audio for this line and save a new subtitle version. Other lines stay unchanged.")
            .font(.footnote).foregroundStyle(.secondary)
          if translate && store.cloudEnabled {
            Text("Speech recognition stays on your device. Cloud translation sends subtitle text to your selected service and may cost money.")
              .font(.footnote).foregroundStyle(.secondary)
          }
          if bytes > 0 {
            Text(String(format: AppLanguage.text("Download %@ of models to continue."), sizeLabel(bytes)))
              .font(.subheadline).monospacedDigit()
          }
        }
      }
  }
}
