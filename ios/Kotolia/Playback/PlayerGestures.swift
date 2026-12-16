import SwiftUI

/// Use the playhead at touch-down, even when video or the user keeps moving.
struct SeekPreview: Equatable {
  let origin: Int
  let target: Int

  static func allowsPan(start: CGFloat, width: CGFloat, velocity: CGPoint) -> Bool {
    start > 22 && start < width - 22 && abs(velocity.x) > abs(velocity.y) * 1.35
  }

  init?(origin: Int, duration: Int, delta: CGFloat, width: CGFloat) {
    guard duration > 0, width.isFinite, width > 0, delta.isFinite else { return nil }
    self.origin = min(duration, max(0, origin))
    let span = min(120_000, min(duration, max(10_000, duration / 10)))
    let step = Double(span) * min(1, max(-1, delta / width))
    target = min(duration, max(0, self.origin + Int(step.rounded())))
  }

  var label: String {
    let sign = target < origin ? "−" : "+"
    return timeLabel(target) + "   " + sign + timeLabel(abs(target - origin))
  }
}

/// UIKit arbitrates the discrete and continuous gestures on the unobstructed
/// picture only. A cancelled pan drops its preview without issuing a seek.
struct PlayerGestures: UIViewRepresentable {
  let time: Int
  let duration: Int
  let swipe: Bool
  let voiceOver: Bool
  @Binding var preview: SeekPreview?
  @Binding var held: Bool
  let tap: () -> Void
  let doubleTap: (CGFloat) -> Void
  let seek: (Int) -> Void

  func makeCoordinator() -> Coordinator { Coordinator(self) }

  func makeUIView(context: Context) -> UIView {
    let gestures = context.coordinator
    let view = UIView()
    view.isAccessibilityElement = true
    view.accessibilityIdentifier = "player.surface"
    view.accessibilityLabel = AppLanguage.text("Video")
    view.accessibilityTraits = [.image]
    let single = UITapGestureRecognizer(target: gestures, action: #selector(Coordinator.tap))
    let double = UITapGestureRecognizer(target: gestures, action: #selector(Coordinator.doubleTap))
    double.numberOfTapsRequired = 2
    single.require(toFail: double)
    let long = UILongPressGestureRecognizer(target: gestures, action: #selector(Coordinator.hold))
    long.minimumPressDuration = 0.4
    long.allowableMovement = 12
    let pan = UIPanGestureRecognizer(target: gestures, action: #selector(Coordinator.pan))
    pan.maximumNumberOfTouches = 1
    for gesture in [single, double, long, pan] {
      gesture.delegate = gestures
      view.addGestureRecognizer(gesture)
    }
    return view
  }

  func updateUIView(_ uiView: UIView, context: Context) { context.coordinator.owner = self }

  @MainActor final class Coordinator: NSObject, UIGestureRecognizerDelegate {
    var owner: PlayerGestures
    private var origin = 0
    private var start: CGFloat = 0

    init(_ owner: PlayerGestures) { self.owner = owner }

    func gestureRecognizer(_ gesture: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
      if gesture is UIPanGestureRecognizer {
        guard owner.swipe, owner.duration > 0 else { return false }
        start = touch.location(in: gesture.view).x
        origin = owner.time
      }
      return !owner.voiceOver
    }

    func gestureRecognizerShouldBegin(_ gesture: UIGestureRecognizer) -> Bool {
      guard let pan = gesture as? UIPanGestureRecognizer, let view = pan.view else { return true }
      return !owner.held && SeekPreview.allowsPan(start: start, width: view.bounds.width, velocity: pan.velocity(in: view))
    }

    @objc func tap() { owner.tap() }

    @objc func doubleTap(_ sender: UITapGestureRecognizer) {
      guard let view = sender.view else { return }
      owner.doubleTap(sender.location(in: view).x / max(1, view.bounds.width))
    }

    @objc func hold(_ sender: UILongPressGestureRecognizer) {
      owner.held = sender.state == .began || sender.state == .changed
    }

    @objc func pan(_ sender: UIPanGestureRecognizer) {
      guard let view = sender.view else { return }
      let preview = SeekPreview(origin: origin, duration: owner.duration,
                                delta: sender.translation(in: view).x, width: view.bounds.width)
      switch sender.state {
      case .began, .changed:
        owner.preview = preview
      case .ended:
        owner.preview = nil
        if let preview, preview.target != origin { owner.seek(preview.target) }
      default:
        owner.preview = nil
      }
    }
  }
}
