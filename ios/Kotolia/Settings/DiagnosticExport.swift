import SwiftUI
import UniformTypeIdentifiers

struct DiagnosticDocument: FileDocument {
  static let readableContentTypes: [UTType] = [.plainText]
  let data: Data

  init(_ text: String) { data = Data(text.utf8) }
  init(configuration: ReadConfiguration) throws {
    guard let bytes = configuration.file.regularFileContents else {
      throw CocoaError(.fileReadCorruptFile)
    }
    data = bytes
  }
  func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
    FileWrapper(regularFileWithContents: data)
  }
}

struct DiagnosticExport: View {
  @EnvironmentObject private var store: LibraryStore
  @State private var document: DiagnosticDocument?
  @State private var exporting = false
  @State private var preparing = false

  var body: some View {
    Button {
      preparing = true
      Task {
        defer { preparing = false }
        Diagnostics.event("diagnostics.export")
        guard let text = await Diagnostics.snapshot() else {
          reportFailure()
          return
        }
        document = DiagnosticDocument(text)
        exporting = true
      }
    } label: {
      SettingsRowLabel(
        title: "Export diagnostic log",
        detail: AppLanguage.text("Includes device details and recent events. Review the file before sharing."),
        icon: "doc.text.fill"
      )
      .frame(maxWidth: .infinity, alignment: .leading)
      .contentShape(Rectangle())
    }
    .accessibilityIdentifier("settings.diagnostics")
    .disabled(preparing)
    .fileExporter(isPresented: $exporting, document: document, contentType: .plainText,
                  defaultFilename: "Kotolia-diagnostics.txt") { result in
      document = nil
      switch result {
      case .success: store.note = AppLanguage.text("Diagnostic log saved")
      case .failure: reportFailure()
      }
    }
  }

  private func reportFailure() {
    Diagnostics.event("diagnostics.failed")
    store.note = AppLanguage.text("Could not export diagnostic log")
  }
}
