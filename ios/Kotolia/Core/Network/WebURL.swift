import Foundation

func webURL(_ text: String, relativeTo base: URL? = nil) throws -> URL {
  guard let url = URL(string: text, relativeTo: base)?.absoluteURL,
    let scheme = url.scheme, scheme == "https" || (scheme == "http" && base?.scheme != "https"),
    url.host != nil, url.user == nil, url.password == nil
  else { throw Problem(AppLanguage.text("Invalid URL")) }
  return url
}
