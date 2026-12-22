import Foundation

/// A single writer publishes the job flags and both progress layers to the library.
struct CaptionTask {
  enum Input { case idle, preparing, listening, inference }
  var input = Input.idle
  var media = ""
  var generating = false
  var following = false
  var progress = CaptionProgress()
  var cloud: CloudSession?
  var attempt: WindowAttempt?
}

/// A new identity for every reader, including retries of the same window.
@MainActor
final class WindowAttempt {
  let token = UUID().uuidString
  let window: CaptionWindow
  var client: URLSession?
  private(set) var interrupted = false
  private var ready: (() -> Void)?

  init(_ window: CaptionWindow, ready: (() -> Void)? = nil) {
    self.window = window
    self.ready = ready
  }

  func interrupt(at position: Int) -> Bool {
    guard !interrupted, !window.contains(position) else { return false }
    interrupted = true
    ready = nil
    client?.invalidateAndCancel()
    return true
  }

  func confirm(_ end: Int) {
    guard end == window.end, !interrupted else { return }
    let publish = ready
    ready = nil
    publish?()
  }
}
