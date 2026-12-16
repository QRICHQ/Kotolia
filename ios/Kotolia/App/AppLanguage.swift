import Foundation

enum AppLanguage: String, CaseIterable {
  case system, chinese = "zh-Hans", english = "en", japanese = "ja"

  static let key = "appLanguage"
  var locale: Locale {
    self == .system ? .autoupdatingCurrent : Locale(identifier: rawValue)
  }

  // SwiftUI reads the environment. Messages produced by the store, UIKit
  // and the shared core need the same localization outside the view tree.
  static var bundle: Bundle {
    guard let code = UserDefaults.standard.string(forKey: key),
          let language = Self(rawValue: code), language != .system,
          let url = Bundle.main.url(forResource: code, withExtension: "lproj"),
          let localized = Bundle(url: url) else { return .main }
    return localized
  }

  static func text(_ key: String.LocalizationValue) -> String {
    String(localized: key, bundle: bundle)
  }
}
