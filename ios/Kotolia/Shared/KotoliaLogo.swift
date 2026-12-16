import SwiftUI

struct KotoliaLogo: View {
  let height: CGFloat

  var body: some View {
    Image(.kotoliaLogo).resizable().scaledToFit()
      .frame(height: height).accessibilityHidden(true)
  }
}
