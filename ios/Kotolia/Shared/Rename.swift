import SwiftUI

struct DisplayNameEdit {
  let id: String
  var name: String
  init(_ item: Record) {
    id = item.identifier
    name = item.s("title")
  }
}

extension View {
  func renameDisplay(_ draft: Binding<DisplayNameEdit?>, store: LibraryStore, bookmark: Bool = false) -> some View {
    let name = Binding(get: { draft.wrappedValue?.name ?? "" }, set: { draft.wrappedValue?.name = $0 })
    return alert("Rename", isPresented: Binding(get: { draft.wrappedValue != nil }, set: { _ in })) {
      TextField("Rename", text: name)
      Button("Save") {
        if let item = draft.wrappedValue {
          store.change(bookmark ? "renameBookmark" : "renameMedia",
                       ["id": item.id, "name": item.name.trimmingCharacters(in: .whitespacesAndNewlines)])
        }
        draft.wrappedValue = nil
      }.disabled(name.wrappedValue.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || name.wrappedValue.utf8.count > 4096)
      Button("Cancel", role: .cancel) { draft.wrappedValue = nil }
    }
  }
}
