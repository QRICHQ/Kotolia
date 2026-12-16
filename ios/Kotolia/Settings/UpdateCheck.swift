import SwiftUI

struct UpdateCheck: View {
  @EnvironmentObject private var store: LibraryStore
  @Environment(\.openURL) private var openURL
  @State private var checking = false
  @State private var update: IOSRelease.Update?
  @AppStorage("includePrereleases") private var prereleases = false
  private static let installed = Bundle.main.url(forResource: "VERSION", withExtension: "txt")
    .flatMap { try? String(contentsOf: $0, encoding: .utf8) }?.trimmingCharacters(in: .whitespacesAndNewlines)
    ?? (Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")

  var body: some View {
    Group {
      checkButton
      Toggle(isOn: $prereleases) {
        SettingsRowLabel(title: "Include prereleases", detail: AppLanguage.text("Includes Alpha, Beta and RC builds."),
                         icon: "testtube.2")
      }
      .disabled(checking)
      .accessibilityIdentifier("settings.prereleases")
    }
  }

  private var checkButton: some View {
    Button { checking = true } label: {
      HStack {
        SettingsRowLabel(
          title: checking ? "Checking for updates…" : "Check for updates",
          detail: String(format: AppLanguage.text("Current version %@ · GitHub"), Self.installed),
          icon: "arrow.triangle.2.circlepath"
        )
        Spacer()
        if checking { ProgressView() }
      }
      .contentShape(Rectangle())
    }
    .accessibilityIdentifier("settings.update")
    .disabled(checking)
    .task(id: checking) {
      guard checking else { return }
      defer { checking = false }
      do {
        let result = try await IOSRelease.check(installed: Self.installed, includePrereleases: prereleases)
        guard !Task.isCancelled else { return }
        if let result { update = result }
        else { store.note = AppLanguage.text("No newer iOS release is available") }
      } catch {
        if !Task.isCancelled { store.note = AppLanguage.text("Could not check for updates. Try again later.") }
      }
    }
    .alert(item: $update) { release in
      Alert(
        title: Text(String(format: AppLanguage.text("Kotolia %@ is available"), release.version)),
        message: Text("The IPA on GitHub is unsigned. You need to sign it before installing."),
        primaryButton: .default(Text("View on GitHub")) {
          openURL(release.page) { opened in
            if !opened { store.note = AppLanguage.text("Could not open GitHub.") }
          }
        },
        secondaryButton: .cancel(Text("Cancel"))
      )
    }
  }
}
