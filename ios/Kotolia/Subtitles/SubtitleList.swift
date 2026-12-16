import SwiftUI

/// Retained by the player across full-screen and folded layout transitions.
struct SubtitleCursor: Equatable {
  var query = ""
  var previousQuery = ""
  var position: Int?
  var browsing = false

  mutating func locate() {
    if !query.isEmpty {
      previousQuery = query
      query = ""
    }
    browsing = false
  }

  mutating func restore() {
    query = previousQuery
    previousQuery = ""
    browsing = true
  }
}

struct SubtitleList: View {
  let timeline: SubtitleTimeline
  let selection: CueSelection
  let offset: Int
  let mode: String
  @Binding var cursor: SubtitleCursor
  let play: (Int) -> Void
  let edit: (Record) -> Void
  @EnvironmentObject private var store: LibraryStore
  @AppStorage("follow") private var follow = true
  @AppStorage("style") private var style = "natural"
  @State private var regenerate: EditItem?
  @State private var retranslate: EditItem?
  @State private var clearCue: EditItem?
  @State private var instructions = ""
  @FocusState private var searching: Bool

  private var current: Int? { selection.location.map { timeline.rows[$0].cueID } }
  private var following: Bool { follow && !cursor.browsing && cursor.query.isEmpty && !searching }

  var body: some View {
    ScrollViewReader { reader in
      VStack(spacing: 0) {
        searchBar(reader)
        let active = selection.active.map { timeline.rows[$0].cueID }
        let filtered = timeline.filtered(by: cursor.query)
        ScrollView {
          if filtered.isEmpty {
            Text("No matching subtitles").foregroundStyle(.secondary).padding()
          }
          LazyVStack(spacing: 0) {
            ForEach(filtered, id: \.cueID) { row in
              line(row, active: active.contains(row.cueID)).id(row.cueID)
            }
          }.trackCues()
        }
        .trackCursor($cursor.position)
        .scrollDismissesKeyboard(.interactively)
        .simultaneousGesture(DragGesture(minimumDistance: 12).onChanged { gesture in
          if abs(gesture.translation.height) > abs(gesture.translation.width) { cursor.browsing = true }
        })
        .onChange(of: current) { cue in
          if following, let cue { reader.scrollTo(cue, anchor: .center) }
        }
        .onAppear {
          if following, let current { reader.scrollTo(current, anchor: .center) }
        }
      }
    }
    .modifier(CueRegeneration(item: $regenerate))
    .alert("Retranslate this line", isPresented: Binding(
      get: { retranslate != nil }, set: { if !$0 { retranslate = nil } }
    ), presenting: retranslate) { item in
      TextField("Optional instructions", text: $instructions)
      Button(store.requirements(true, false).isEmpty ? AppLanguage.text("Retranslate") : AppLanguage.text("Download and start")) {
        store.infer(true, "auto", style, intent: .line(item.row.cueID, instructions: instructions))
      }.disabled(instructions.utf8.count > 1024 || store.hasActiveTask)
      Button("Cancel", role: .cancel) {}
    } message: { item in
      let missing = store.requirements(true, false)
      if !missing.isEmpty {
        Text(String(format: AppLanguage.text("Download %@ of models to continue."), sizeLabel(missing.reduce(0) { $0 + $1.n("size") })))
      } else if instructions.utf8.count > 1024 {
        Text(String(format: AppLanguage.text("%@ / 1024 bytes"), String(instructions.utf8.count)))
      } else {
        Text(item.row.s("text"))
      }
    }
    .alert("Clear this translation?", isPresented: Binding(
      get: { clearCue != nil }, set: { if !$0 { clearCue = nil } }
    ), presenting: clearCue) { item in
      Button("Clear", role: .destructive) {
        store.update("clearCueTranslation", ["cue": item.row.cueID])
      }.disabled(store.hasActiveTask)
      Button("Cancel", role: .cancel) {}
    } message: { item in Text(item.row.s("translation")) }
  }

  private func searchBar(_ reader: ScrollViewProxy) -> some View {
    HStack(spacing: 4) {
      Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
      TextField("Find subtitles", text: $cursor.query)
        .accessibilityIdentifier("subtitles.search")
        .focused($searching).submitLabel(.search)
      if !cursor.query.isEmpty {
        Button {
          cursor.query = ""
        } label: {
          Image(systemName: "xmark.circle.fill").frame(width: 44, height: 44)
        }.accessibilityLabel("Clear").foregroundStyle(.secondary)
      } else if !cursor.previousQuery.isEmpty {
        Button { cursor.restore() } label: {
          Image(systemName: "clock.arrow.circlepath").frame(width: 44, height: 44)
        }.accessibilityLabel("Restore search").accessibilityIdentifier("subtitles.restoreSearch")
      }
      Button {
        searching = false
        cursor.locate()
        if let current {
          Task { @MainActor in
            // Wait for the unfiltered collection before addressing its stable cue ID.
            await Task.yield()
            reader.scrollTo(current, anchor: .center)
          }
        }
      } label: {
        ViewThatFits(in: .horizontal) {
          Label("Current line", systemImage: "scope").font(.subheadline).fixedSize()
          Image(systemName: "scope")
        }.frame(minWidth: 44, minHeight: 44)
      }
      .accessibilityLabel("Current line").accessibilityIdentifier("subtitles.current")
      .layoutPriority(1)
    }.padding(.horizontal, 16)
  }

  private func line(_ row: Record, active: Bool) -> some View {
    HStack(alignment: .top, spacing: 4) {
      let start = max(0, row.n("start") + offset)
      Button { play(start) } label: {
        VStack(alignment: .leading, spacing: 5) {
          Text(timeLabel(start) + "  " + CoreFailure.label(row.s("speaker"))
            + (row.n("overlap") == 1 ? AppLanguage.text(" · Overlap") : ""))
            .monospacedDigit().font(.caption).foregroundStyle(.secondary)
          Text(SubtitleTimeline.text(row, mode: mode))
            .lineSpacing(3).multilineTextAlignment(.leading)
        }
        .padding(.vertical, 10).frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
      }
      .buttonStyle(.plain)
      .accessibilityIdentifier("subtitles.row.\(row.cueID)")
      .accessibilityAddTraits(active ? .isSelected : [])
      menu(row)
    }
    .padding(.leading, 16).padding(.trailing, 6)
    .background(active ? Color.accentColor.opacity(0.14) : Color.clear)
    .overlay(alignment: .bottom) { Divider().padding(.leading, 16) }
  }

  private func menu(_ row: Record) -> some View {
    Menu {
      Section {
        Button { edit(row) } label: { Label("Edit subtitle", systemImage: "pencil") }
          .accessibilityIdentifier("subtitles.edit")
        if store.playbackDuration > 0 {
          Button { regenerate = EditItem(row: row) } label: {
            Label("Regenerate this line", systemImage: "waveform")
          }.accessibilityIdentifier("subtitles.regenerateLine")
        }
        Button {
          instructions = ""
          retranslate = EditItem(row: row)
        } label: { Label("Retranslate this line", systemImage: "arrow.triangle.2.circlepath") }
          .accessibilityIdentifier("subtitles.retranslateLine")
        if row.n("canUndo") == 1 {
          Button {
            store.update("undoCueTranslation", ["cue": row.cueID])
          } label: { Label("Undo translation change", systemImage: "arrow.uturn.backward") }
            .accessibilityIdentifier("subtitles.undoCue")
        }
      }.disabled(store.hasActiveTask)
      Section {
        Button("Copy original") { UIPasteboard.general.string = row.s("text") }
        if !row.s("translation").isEmpty {
          Button("Copy translation") { UIPasteboard.general.string = row.s("translation") }
          Button("Clear this translation", role: .destructive) { clearCue = EditItem(row: row) }
            .accessibilityIdentifier("subtitles.clearCue").disabled(store.hasActiveTask)
        }
      }
      if store.hasActiveTask { Text("Stop the current task to edit subtitles.") }
    } label: {
      Image(systemName: "ellipsis").frame(width: 44, height: 44).contentShape(Rectangle())
    }
    .accessibilityLabel("Line options").accessibilityValue(timeLabel(max(0, row.n("start") + offset)))
    .accessibilityIdentifier("subtitles.rowMenu.\(row.cueID)")
  }
}

private extension View {
  @ViewBuilder func trackCues() -> some View {
    if #available(iOS 17, *) { scrollTargetLayout() } else { self }
  }

  @ViewBuilder func trackCursor(_ position: Binding<Int?>) -> some View {
    if #available(iOS 17, *) { scrollPosition(id: position) } else { self }
  }
}
