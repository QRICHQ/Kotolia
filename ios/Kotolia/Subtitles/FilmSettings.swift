import SwiftUI

struct FilmSettings: View {
  @EnvironmentObject private var store: LibraryStore
  var body: some View {
    Menu("Subtitle settings for this video") {
      Picker("Generate subtitles automatically for this video", selection: Binding(
        get: { store.captionPolicy },
        set: { store.change("captionPolicy", ["id": store.id, "mode": $0]) }
      )) {
        Text(store.autoPlayback ? AppLanguage.text("Use global setting (currently on)")
             : AppLanguage.text("Use global setting (currently off)")).tag("inherit")
        Text("Always on").tag("on")
        Text("Always off").tag("off")
      }.pickerStyle(.inline)
    }
  }
}

struct StopCaptions: View {
  @EnvironmentObject private var store: LibraryStore
  @State private var prompt = false
  var title: LocalizedStringKey = "Stop"

  var body: some View {
    Button(title) {
      if store.generating && store.captionActive { prompt = true }
      else { store.cancel() }
    }
    .alert("Stop generating subtitles?", isPresented: $prompt) {
      Button("Stop this time only") { store.cancel() }
      Button("Stop and disable automatic generation for this video") {
        store.cancel()
        store.change("captionPolicy", ["id": store.id, "mode": "off"])
      }
      Button("Cancel", role: .cancel) {}
    }
    .onChange(of: store.id) { _ in prompt = false }
    .onChange(of: store.generating) { _ in prompt = false }
  }
}
