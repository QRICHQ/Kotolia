import Foundation

struct CueSelection: Equatable {
  let active: [Int]
  let location: Int?
}

/// Rows arrive in start-time order. Prefix maxima bound the search even for long
/// subtitles spanning many later cues. All row indices are local to this snapshot.
struct CueTiming: Sendable {
  let count: Int
  private let starts: [Int]
  private let ends: [Int]
  private let furthestEnd: [Int]

  init(_ rows: [Record]) {
    count = rows.count
    starts = rows.map { $0.n("start") }
    ends = rows.map { $0.n("end") }
    var latest = 0
    furthestEnd = ends.map {
      latest = max(latest, $0)
      return latest
    }
  }

  func selection(at time: Int) -> CueSelection {
    var low = 0
    var high = count
    while low < high {
      let mid = (low + high) / 2
      if starts[mid] <= time { low = mid + 1 } else { high = mid }
    }
    var playing: [Int] = []
    var i = low
    while i > 0 && furthestEnd[i - 1] > time {
      i -= 1
      if ends[i] > time { playing.append(i) }
    }
    let active = Array(playing.reversed())
    let next = low < count ? low : (0..<count).last
    return CueSelection(active: active, location: active.first ?? next)
  }
}

final class SubtitleTimeline {
  let rows: [Record]
  let timing: CueTiming
  private var search: (String, [Record])?

  init(_ rows: [Record], reusing timing: CueTiming? = nil) {
    self.rows = rows
    self.timing = timing ?? CueTiming(rows)
  }

  func selection(at time: Int) -> CueSelection { timing.selection(at: time) }

  func filtered(by query: String) -> [Record] {
    if query.isEmpty { return rows }
    if let (last, filtered) = search, last == query { return filtered }
    let filtered = rows.filter {
      $0.s("text").localizedCaseInsensitiveContains(query)
        || $0.s("translation").localizedCaseInsensitiveContains(query)
    }
    search = (query, filtered)
    return filtered
  }

  static func text(_ row: Record, mode: String) -> String {
    let source = row.s("text")
    let translation = row.s("translation")
    if translation.isEmpty || translation == source || mode == "original" { return source }
    return mode == "translation" ? translation : translation + "\n" + source
  }
}

extension Dictionary where Key == String, Value == Any {
  var cueID: Int { n("id") }
}
