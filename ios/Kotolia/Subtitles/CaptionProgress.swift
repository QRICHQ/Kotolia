import Foundation

/// Measure decoded windows by duration, independent of the user's seek position.
struct WindowCoverage: Equatable {
  let duration: Int
  let intervals: [Range<Int>]
  var covered: Int { intervals.reduce(0) { $0 + $1.count } }

  init(windows: [Record], completed: Set<Int> = []) {
    let ranges = windows.compactMap { window -> Range<Int>? in
      let start = window.n("anchor"), end = window.n("end")
      return start >= 0 && end > start ? start..<end : nil
    }.sorted { $0.lowerBound < $1.lowerBound }
    duration = ranges.map(\.upperBound).max() ?? 0
    var combined = [Range<Int>]()
    for range in ranges where completed.contains(range.lowerBound) {
      if let last = combined.last, last.upperBound >= range.lowerBound {
        combined[combined.count - 1] = last.lowerBound..<max(last.upperBound, range.upperBound)
      } else {
        combined.append(range)
      }
    }
    intervals = combined
  }

  func contiguousEnd(at time: Int) -> Int? {
    intervals.first { $0.contains(time) }?.upperBound
  }
}

struct CaptionProgress: Equatable {
  var phase = ""
  var processed = 0
  var duration = 0
  var required = 0
  var translated = 0
  var coverage: WindowCoverage?
  var streaming = false

  mutating func observe(_ status: Record) {
    guard status.n("running") == 1 else { return }
    if !status.s("phase").isEmpty { phase = status.s("phase") }
    processed = status.n("processedMs")
    duration = status.n("totalMs")
    if status.n("required") > 0 {
      required = status.n("required")
      translated = status.n("translated")
    }
  }

  mutating func finishSource() {
    // Remaining cloud work has its own denominator, independent of ASR coverage.
    phase = "translate"
    streaming = false
    coverage = nil
    processed = 0
    duration = 0
  }

  var fraction: Double? {
    if let coverage, coverage.duration > 0 { return min(1, Double(coverage.covered) / Double(coverage.duration)) }
    if !streaming && required > 0 { return min(1, Double(translated) / Double(required)) }
    if !streaming && duration > 0 { return min(1, Double(processed) / Double(duration)) }
    return nil
  }

  func summary(studio: Record, fallback: String) -> String {
    let label: String
    switch phase {
    case "speakers": label = AppLanguage.text("Detecting overlapping speech…")
    case "separate": label = AppLanguage.text("Separating voices")
    case "translate": label = AppLanguage.text("Translating…")
    case "recognize": label = AppLanguage.text("Transcribing…")
    default: label = fallback
    }
    let count = required > 0 ? required : studio.n("required")
    let done = required > 0 ? translated : studio.n("translated")
    if !streaming && count > 0 && phase == "translate" {
      return label + " " + Self.lineCount(done, count)
    }
    if let coverage, coverage.duration > 0 {
      return label + " " + timeLabel(coverage.covered) + " / " + timeLabel(coverage.duration)
    }
    if !streaming && duration > 0 {
      return label + " " + timeLabel(processed) + " / " + timeLabel(duration)
    }
    if streaming && !studio.list("rows").isEmpty {
      return label + " " + String(format: AppLanguage.text("%@ lines"), String(studio.list("rows").count))
    }
    return label
  }

  static func lineCount(_ done: Int, _ count: Int) -> String {
    String(format: AppLanguage.text("%@ of %@ lines"), String(done), String(count))
  }
}
