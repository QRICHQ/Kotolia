import Foundation

private struct ReleaseVersion: Comparable {
  let value: String
  let core: [Substring]
  let suffix: [Substring]

  init?(_ value: String) {
    let number = #"(?:0|[1-9][0-9]*)"#
    let identifier = "(?:\(number)|[0-9]*[A-Za-z-][A-Za-z0-9-]*)"
    let pattern = #"^\#(number)\.\#(number)\.\#(number)(?:-\#(identifier)(?:\.\#(identifier))*)?\z"#
    guard value.range(of: pattern, options: .regularExpression) != nil else { return nil }
    self.value = value
    let parts = value.split(separator: "-", maxSplits: 1)
    core = parts[0].split(separator: ".")
    suffix = parts.count == 2 ? parts[1].split(separator: ".") : []
  }

  static func < (lhs: Self, rhs: Self) -> Bool {
    for (a, b) in zip(lhs.core, rhs.core) where a != b {
      return a.count == b.count ? a < b : a.count < b.count
    }
    if lhs.suffix.isEmpty != rhs.suffix.isEmpty { return rhs.suffix.isEmpty }
    for (a, b) in zip(lhs.suffix, rhs.suffix) where a != b {
      let numeric = a.allSatisfy(\.isNumber)
      if numeric != b.allSatisfy(\.isNumber) { return numeric }
      if numeric && a.count != b.count { return a.count < b.count }
      return a < b
    }
    return lhs.suffix.count < rhs.suffix.count
  }
}

struct IOSRelease: Decodable {
  private struct Asset: Decodable {
    let name: String
    let state: String
  }

  private let tagName: String
  private let draft: Bool
  private let prerelease: Bool
  private let assets: [Asset]

  struct Update: Identifiable {
    let version: String
    let page: URL
    var id: String { version }
  }

  static func select(_ items: [IOSRelease], installed: String, includePrereleases: Bool) throws -> Update? {
    guard var best = ReleaseVersion(installed) else { throw URLError(.cannotParseResponse) }
    for item in items {
      let tag = item.tagName
      guard !item.draft, tag.hasPrefix("v"),
            includePrereleases || (!item.prerelease && !tag.contains("-")),
            let candidate = ReleaseVersion(String(tag.dropFirst())), candidate > best,
            item.assets.contains(where: { $0.state == "uploaded" && $0.name == "Kotolia-\(tag)-unsigned.ipa" })
      else { continue }
      best = candidate
    }
    guard best.value != installed,
          let page = URL(string: "https://github.com/QRICHQ/Kotolia/releases/tag/v" + best.value)
    else { return nil }
    return Update(version: best.value, page: page)
  }

  static func parse(_ data: Data) throws -> [IOSRelease] {
    let decoder = JSONDecoder()
    decoder.keyDecodingStrategy = .convertFromSnakeCase
    return try decoder.decode([IOSRelease].self, from: data)
  }

  static func check(installed: String, includePrereleases: Bool) async throws -> Update? {
    var page = 1
    var latest: Update?
    while true {
      try Task.checkCancellation()
      let url = URL(string: "https://api.github.com/repos/QRICHQ/Kotolia/releases?per_page=100&page=\(page)")!
      var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 12)
      request.setValue("Kotolia-iOS", forHTTPHeaderField: "User-Agent")
      request.httpShouldHandleCookies = false
      let (data, response) = try await URLSession.shared.data(for: request)
      guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
      let items = try parse(data)
      latest = try select(items, installed: latest?.version ?? installed, includePrereleases: includePrereleases) ?? latest
      if items.count < 100 { return latest }
      page += 1
    }
  }
}
