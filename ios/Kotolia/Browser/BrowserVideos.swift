import SwiftUI
import WebKit

struct BrowserVideos: View {
  @ObservedObject var page: BrowserPage
  @EnvironmentObject private var store: LibraryStore
  @Environment(\.dismiss) private var dismiss

  private var activeSource: URL? { page.activeVideo }
  private var sources: [URL] {
    guard let activeSource else { return page.videos }
    return [activeSource] + page.videos.filter { $0 != activeSource }
  }

  var body: some View {
    NavigationStack {
      List {
        if page.info.n("player") == 1 { controls }
        if page.info.n("error") == 1 { Text("The script failed. Using built-in detection.") }
        let subtitles = page.info.list("subtitles")
        if !subtitles.isEmpty && page.info.n("blocked") == 0 {
          Section("Web subtitles") {
            ForEach(subtitles, id: \.urlKey) { track in
              if let url = try? webURL(track.s("url")) {
                HStack {
                  Text([track.s("language"), track.s("format").uppercased(), track.s("title"),
                        url.host ?? "", url.lastPathComponent].filter { !$0.isEmpty }.joined(separator: " · "))
                    .lineLimit(2).font(.subheadline)
                  Spacer()
                  Button("Copy link") { UIPasteboard.general.url = url }.buttonStyle(.borderless)
                }
              }
            }
          }
        }
        if sources.isEmpty {
          Text(page.info.n("blocked") == 1
            ? AppLanguage.text("Protected video can only play on this page.")
            : AppLanguage.text("No video link found. Start playback and try again."))
            .foregroundStyle(.secondary)
        } else {
          Section {
            ForEach(sources, id: \.self) { video in sourceRow(video) }
          } footer: {
            Text("Web video")
          }
        }
      }
      .navigationTitle("Web video")
      .navigationBarTitleDisplayMode(.inline)
      .toolbar {
        ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
      }
      .task { await page.scan() }
    }.presentationDetents([.medium, .large])
  }

  private var controls: some View {
    Section {
      HStack(spacing: 0) {
        icon(AppLanguage.text("Back 10 seconds"), "gobackward.10") { page.control("back") }
        icon(AppLanguage.text("Play or pause"), page.info.n("playing") == 1 ? "pause.fill" : "play.fill") {
          page.control("play")
        }
        icon(AppLanguage.text("Forward 10 seconds"), "goforward.10") { page.control("forward") }
        icon(AppLanguage.text("Web subtitles"),
             page.info.n("captions") == 1 ? "captions.bubble.fill" : "captions.bubble") {
          page.control("cc")
        }.disabled(page.info.n("tracks") == 0)
        icon(AppLanguage.text("Full screen"), "arrow.up.left.and.arrow.down.right") {
          page.control("fullscreen")
          dismiss()
        }
      }.buttonStyle(.borderless)
      ViewThatFits(in: .horizontal) {
        HStack { playOptions }
        VStack(alignment: .leading) { playOptions }
      }.buttonStyle(.bordered)
    }
  }

  @ViewBuilder private var playOptions: some View {
    let rate = (page.info["rate"] as? NSNumber)?.doubleValue ?? 1
    SpeedMenu(rate: rate, select: { page.control("speed", rate: $0) }) {
      Text(String(format: AppLanguage.text("Speed %@×"), rate.formatted()))
    }
    let fit = page.info.s("fit")
    Button(fit == "cover" ? AppLanguage.text("Fill") : fit == "fill" ? AppLanguage.text("Stretch")
           : AppLanguage.text("Fit to screen")) {
      page.control("fit")
    }
  }

  private func sourceRow(_ video: URL) -> some View {
    VStack(alignment: .leading, spacing: 12) {
      let prefix = video == activeSource ? AppLanguage.text("Current · ") : ""
      let meta = page.info.list("videos").first { $0.s("url") == video.absoluteString }
      let parts = [meta?.s("quality") ?? "", meta?.s("title") ?? "", video.host ?? "", video.lastPathComponent]
      Text(prefix + parts.filter { !$0.isEmpty }.joined(separator: " · "))
        .lineLimit(2).font(.subheadline).truncationMode(.middle)
      HStack(spacing: 12) {
        Button { play(video) } label: { Label("Play", systemImage: "play.fill") }
          .buttonStyle(.borderedProminent)
        if video.pathExtension.lowercased() != "flv" {
          Button {
            dismiss()
            page.openVideo(video, play: false)
          } label: {
            Label("Download", systemImage: "arrow.down")
          }.buttonStyle(.bordered).disabled(store.saving?.source == video)
        }
      }
    }.padding(.vertical, 4)
  }

  private func play(_ video: URL) {
    dismiss()
    page.openVideo(video, play: true)
  }

  private func icon(_ label: String, _ image: String, action: @escaping () -> Void) -> some View {
    Button(action: action) { Image(systemName: image).frame(minWidth: 44, maxWidth: .infinity, minHeight: 44) }
      .accessibilityLabel(label)
  }
}
