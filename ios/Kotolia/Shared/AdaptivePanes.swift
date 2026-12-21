import SwiftUI

extension GeometryProxy {
  var activeDivision: CGRect? {
    if #available(iOS 27.1, *) {
      return reservedRegions(kind: .division).first?.frame
    }
    return nil
  }
}

/// The parent keeps its navigation stack, search and selection when the display changes.
struct AdaptivePanes<Compact: View, Primary: View, Secondary: View>: View {
  @Environment(\.horizontalSizeClass) private var widthClass
  /// A page led by a full-width picture stays whole on a wide screen and splits only around a fold.
  var sidebar = true
  @ViewBuilder let compact: () -> Compact
  @ViewBuilder let primary: () -> Primary
  @ViewBuilder let secondary: () -> Secondary

  var body: some View {
    GeometryReader { geometry in
      if #available(iOS 27.1, *), let division = geometry.activeDivision {
        let sideBySide = division.height > division.width
        ArrangementView {
          primary().padding(sideBySide ? .trailing : .bottom, 8)
        } secondary: {
          secondary().padding(sideBySide ? .leading : .top, 8)
        }
        .arrangementViewStyle(.split)
      } else if sidebar && widthClass == .regular && geometry.size.width > geometry.size.height {
        HStack(spacing: 16) {
          primary().frame(width: geometry.size.width * 0.42)
          secondary().frame(maxWidth: .infinity)
        }
      } else {
        compact()
      }
    }
    // Paint the entire surface behind both panes, including the space that
    // the system reserves for the fold. Only foreground content is split.
    .background(Palette.background.ignoresSafeArea())
  }
}
