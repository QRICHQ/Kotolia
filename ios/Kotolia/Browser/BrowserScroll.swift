import CoreGraphics

/// A drag, its inertial scroll and deliberate direction changes drive the compact bar.
/// Clamp rubber-band travel and rebase after changes to the page or viewport.
struct BrowserScroll {
  private var last: CGFloat?
  private var distance: CGFloat = 0
  private var viewport: CGSize?

  mutating func reset() {
    last = nil
    distance = 0
    viewport = nil
  }

  mutating func update(position: CGFloat, limit: CGFloat, size: CGSize, compact: Bool) -> Bool {
    let y = min(max(0, position), max(0, limit))
    defer { last = y; viewport = size }
    guard let last, viewport == size else {
      distance = 0
      return compact
    }
    let delta = y - last
    if y < 10 {
      distance = 0
      return false
    }
    guard delta != 0 else { return compact }
    if (delta > 0) != (distance > 0) { distance = 0 }
    distance += delta
    if compact && distance <= -16 {
      distance = 0
      return false
    }
    if !compact && y >= 80 && distance >= 24 {
      distance = 0
      return true
    }
    return compact
  }
}
