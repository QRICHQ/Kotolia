import Foundation

typealias Record = [String: Any]
extension Dictionary where Key == String, Value == Any {
  func s(_ key: String) -> String { self[key] as? String ?? "" }
  func n(_ key: String) -> Int { (self[key] as? NSNumber)?.intValue ?? 0 }
  func list(_ key: String) -> [Record] { self[key] as? [Record] ?? [] }
  var identifier: String { s("id") }
}
