import SwiftUI

/// Shared URL entry for Explore, the folded sidebar and the floating browser bar.
struct AddressField: View {
  @Binding var input: String
  var focusOnAppear = false
  var allowsSearch = false
  let open: (URL) -> Void
  @FocusState private var editing: Bool
  @State private var invalid = false

  private var query: String { input.trimmingCharacters(in: .whitespacesAndNewlines) }
  @AppStorage("searchEngine") private var engine = SearchEngine.Bing
  @State private var temporary: SearchEngine?

  private func submit() {
    do {
      let address = try (temporary ?? engine).destination(query)
      temporary = nil
      editing = false
      invalid = false
      open(address)
    } catch {
      invalid = true
      editing = true
    }
  }

  var body: some View {
    VStack(alignment: .leading, spacing: 6) {
      HStack(spacing: 6) {
        Menu {
          EngineList(selected: Binding(get: { temporary ?? engine }, set: { temporary = $0 }))
        } label: { (temporary ?? engine).logo.frame(width: 36, height: 44) }
        .accessibilityLabel((temporary ?? engine).name)
        TextField(allowsSearch ? AppLanguage.text("Search or enter a URL") : AppLanguage.text("Enter a URL or video link"), text: $input)
          .accessibilityIdentifier("browser.address")
          .focused($editing).keyboardType(allowsSearch ? .default : .URL).autocorrectionDisabled()
          .textInputAutocapitalization(.never)
          .submitLabel(.go).onSubmit(submit)
          .frame(minHeight: 44)
          .onChange(of: input) { _ in invalid = false }
        if editing && !input.isEmpty {
          Button { input = "" } label: {
            Label("Clear", systemImage: "xmark.circle.fill")
              .foregroundStyle(.secondary).frame(width: 44, height: 44)
          }
        }
        Button(action: submit) {
          Label("Go", systemImage: "arrow.right.circle.fill")
            .font(.title2).frame(width: 44, height: 44)
        }
        .accessibilityIdentifier("browser.go")
        .disabled(input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
      }
      .labelStyle(.iconOnly).buttonStyle(.borderless)
      if invalid {
        Text("Enter a valid URL").font(.footnote).foregroundStyle(.red)
      }
    }
    .onAppear { if focusOnAppear { editing = true } }
  }
}

struct EditAddressSheet: View {
  @State var address: String
  let open: (URL) -> Void
  @Environment(\.dismiss) private var dismiss

  var body: some View {
    NavigationStack {
      Form {
        AddressField(input: $address, focusOnAppear: true, allowsSearch: true) { link in
          dismiss()
          open(link)
        }
      }
      .navigationTitle("Edit address")
      .navigationBarTitleDisplayMode(.inline)
      .toolbar {
        ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
      }
    }
    .presentationDetents([.medium, .large])
  }
}
