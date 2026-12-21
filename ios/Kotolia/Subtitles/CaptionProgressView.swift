import SwiftUI

struct CaptionProgressView: View {
  let time: Int
  var compact = false
  @EnvironmentObject private var store: LibraryStore

  var body: some View {
    let status = store.captionProgress
    let summary = store.stopping ? AppLanguage.text("Stopping…") :
      status.summary(studio: store.studio, fallback: store.busy)
    let value = status.fraction ?? (!status.streaming && store.progress > 0 ? min(1, store.progress) : nil)
    VStack(alignment: .leading, spacing: 4) {
      HStack(spacing: 5) {
        if value == nil { ProgressView().controlSize(.small) }
        Text(summary)
          .font(.subheadline.weight(.medium)).monospacedDigit().lineLimit(compact ? 1 : 2)
          .minimumScaleFactor(0.8)
      }
      if !compact {
        if let value { ProgressView(value: value).tint(Palette.coral) }
        if status.streaming && store.cloudSession != nil && status.required > 0 {
          Text(AppLanguage.text("Cloud") + " · " + CaptionProgress.lineCount(status.translated, status.required))
            .font(.caption.monospacedDigit()).foregroundStyle(.secondary)
        }
        if let until = status.coverage?.contiguousEnd(at: time) {
          Text(String(format: AppLanguage.text("Ready through %@"), timeLabel(until)))
            .font(.caption.monospacedDigit()).foregroundStyle(.secondary)
        }
      }
    }
    .accessibilityElement(children: .combine)
    .accessibilityIdentifier("subtitles.progress")
  }
}
