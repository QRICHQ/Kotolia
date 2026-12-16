import SwiftUI

struct BrowserSettings: View {
  @EnvironmentObject var store: LibraryStore
  @AppStorage("exploreTabs") private var exploreTabs = true
  @State private var confirming = false
  var body: some View {
    Form {
      EngineSetting()
      Toggle("Show tabs in Explore", isOn: $exploreTabs)
      NavigationLink("Userscripts") { UserScripts() }
      NavigationLink("Web video scripts") { WebAdapters() }
      Button("Clear browsing history", role: .destructive) { confirming = true }
        .disabled(store.state.list("history").isEmpty)
    }.navigationTitle("Browser").navigationBarTitleDisplayMode(.inline)
      .alert("Clear browsing history?", isPresented: $confirming) {
        Button("Clear", role: .destructive) { store.change("clearHistory") }
        Button("Cancel", role: .cancel) {}
      }
  }
}
