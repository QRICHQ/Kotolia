import Foundation

enum AdapterScripts {
  static let prefix = "webAdapter."
  static let enabled = "webEnabled."
  static let prefs = UserDefaults.standard

  static func installed() -> [String] {
    prefs.dictionaryRepresentation().keys.filter { $0.hasPrefix(prefix) }
      .map { String($0.dropFirst(prefix.count)) }.sorted()
  }

  static func script(for host: String) -> String {
    guard prefs.bool(forKey: enabled + host) else { return "" }
    return prefs.string(forKey: prefix + host) ?? ""
  }

}
