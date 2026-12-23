import Foundation

/// Loading and selecting share a wire operation. Only selection sends a run to persist.
enum SubtitleCommand {
  case load
  case select(run: String, translation: String? = nil)
  case save(rows: [Record], offset: Int)
  case importText(String)
  case offset(run: String, milliseconds: Int)
  case clearCue(Int)
  case undoCue(Int)
  case clearTranslation
  case deleteTranslation(String)
  case deleteRun(String)

  enum Intent { case load, select, importText, edit }

  var intent: Intent {
    switch self {
    case .load: return .load
    case .select: return .select
    case .importText: return .importText
    default: return .edit
    }
  }

  var request: (op: String, args: Record) {
    switch self {
    case .load: return ("studio", [:])
    case let .select(run, translation):
      var args: Record = ["run": run]
      if let translation { args["translation"] = translation }
      return ("studio", args)
    case let .save(rows, offset): return ("save", ["rows": rows, "offset": offset])
    case let .importText(content): return ("import", ["content": content])
    case let .offset(run, ms): return ("offset", ["run": run, "offset": ms])
    case let .clearCue(id): return ("clearCueTranslation", ["cue": id])
    case let .undoCue(id): return ("undoCueTranslation", ["cue": id])
    case .clearTranslation: return ("clearTranslation", [:])
    case let .deleteTranslation(id): return ("deleteTranslation", ["translation": id])
    case let .deleteRun(id): return ("deleteRun", ["run": id])
    }
  }
}
