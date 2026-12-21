import SwiftUI

/// A small, centered decision with controls that a system alert cannot host.
extension View {
  func actionDialog<Options: View>(
    isPresented: Binding<Bool>, title: String, confirm: String, enabled: Bool = true,
    action: @escaping () -> Void, @ViewBuilder options: @escaping () -> Options
  ) -> some View {
    background {
      Color.clear.frame(width: 0, height: 0)
        .fullScreenCover(isPresented: isPresented) {
          ZStack {
            Color.black.opacity(0.32).ignoresSafeArea()
              .onTapGesture { isPresented.wrappedValue = false }
              .accessibilityHidden(true)
            ViewThatFits(in: .vertical) {
              dialogBody(title, confirm, enabled, isPresented, action, options)
                .fixedSize(horizontal: false, vertical: true)
              ScrollView { dialogBody(title, confirm, enabled, isPresented, action, options) }
            }
            .frame(maxWidth: 340)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 28, style: .continuous))
            .shadow(color: .black.opacity(0.14), radius: 22, y: 6)
            .padding(20)
            .accessibilityAction(.escape) { isPresented.wrappedValue = false }
          }
          .modifier(OutsideScheme()).presentationBackground(.clear)
        }
        .transaction { $0.disablesAnimations = true }
    }
  }

  private func dialogBody<Options: View>(
    _ title: String, _ confirm: String, _ enabled: Bool, _ presented: Binding<Bool>,
    _ action: @escaping () -> Void, _ options: () -> Options
  ) -> some View {
    VStack(spacing: 16) {
      Text(title).font(.headline).multilineTextAlignment(.center).accessibilityAddTraits(.isHeader)
      options()
      ViewThatFits(in: .horizontal) {
        HStack(spacing: 12) { dialogActions(confirm, enabled, presented, action).fixedSize(horizontal: true, vertical: false) }
        VStack(spacing: 8) { dialogActions(confirm, enabled, presented, action) }
      }
    }
    .padding(20)
  }

  @ViewBuilder private func dialogActions(
    _ confirm: String, _ enabled: Bool, _ presented: Binding<Bool>, _ action: @escaping () -> Void
  ) -> some View {
    Button { presented.wrappedValue = false } label: {
      Text("Cancel").frame(minWidth: 84, maxWidth: .infinity, minHeight: 30)
    }
    .buttonStyle(.bordered).buttonBorderShape(.capsule).keyboardShortcut(.cancelAction)
    Button {
      presented.wrappedValue = false
      action()
    } label: {
      Text(confirm).frame(minWidth: 84, maxWidth: .infinity, minHeight: 30)
    }
    .buttonStyle(.borderedProminent).buttonBorderShape(.capsule)
    .disabled(!enabled).keyboardShortcut(.defaultAction)
  }
}
