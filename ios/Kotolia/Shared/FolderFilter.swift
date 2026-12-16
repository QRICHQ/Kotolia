import SwiftUI

/// Keep shortcuts visible together and scroll long folder lists independently of the grid.
struct FolderFilter: View {
  @Binding var selection: String
  let folders: [Record]
  let rename: (Record) -> Void
  let remove: () -> Void
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

  var body: some View {
    HStack(spacing: 4) {
      ScrollViewReader { reader in
        ScrollView(.horizontal, showsIndicators: false) {
          HStack(spacing: 8) {
            chip("all", AppLanguage.text("All videos"), "play.rectangle.fill")
            chip("favorites", AppLanguage.text("Favorites"), "star.fill")
            chip("", AppLanguage.text("Unfiled"), "tray.fill")
            ForEach(folders, id: \.identifier) { item in
              chip(item.identifier, item.s("title"), "folder.fill")
            }
          }.padding(.horizontal, 16)
        }
        .onAppear { reader.scrollTo(selection) }
        .onChange(of: selection) { value in
          withAnimation(reduceMotion ? nil : .easeOut(duration: 0.2)) { reader.scrollTo(value) }
        }
      }
      if let current = folders.first(where: { $0.identifier == selection }) {
        FolderOptions(rename: { rename(current) }, remove: remove)
          .padding(.trailing, 8)
      }
    }
  }

  private func chip(_ id: String, _ title: String, _ icon: String) -> some View {
    let selected = selection == id
    let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)
    return Button { selection = id } label: {
      HStack(spacing: 6) {
        Image(systemName: icon).font(.subheadline)
          .foregroundStyle(selected ? Color.accentColor : Color.secondary)
        Text(title).font(.subheadline.weight(.medium)).lineLimit(1)
          .foregroundStyle(selected ? Color.accentColor : Color.primary)
      }
      .padding(.horizontal, 12).padding(.vertical, 7)
      .background(selected ? Color.accentColor.opacity(0.14) : Color.clear, in: shape)
      .overlay { shape.strokeBorder(selected ? Color.clear : Color(uiColor: .separator), lineWidth: 0.75) }
      .frame(minHeight: 44).contentShape(Rectangle())
    }
    .buttonStyle(.plain)
    .accessibilityAddTraits(selected ? .isSelected : [])
    .accessibilityIdentifier("library.filter." + (id.isEmpty ? "unfiled" : id))
    .id(id)
  }
}

struct FolderOptions: View {
  let rename: () -> Void
  let remove: () -> Void

  var body: some View {
    Menu {
      Button(action: rename) { Label("Rename", systemImage: "pencil") }
      Button(role: .destructive, action: remove) { Label("Delete folder", systemImage: "trash") }
    } label: {
      Label("Folder options", systemImage: "ellipsis.circle").labelStyle(.iconOnly)
        .frame(width: 44, height: 44)
    }.buttonStyle(.borderless)
  }
}
