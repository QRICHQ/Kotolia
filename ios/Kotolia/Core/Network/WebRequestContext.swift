import Foundation

/// Use the page origin and WebKit's own agent without copying page URLs or cookies.
final class WebRequestContext: NSObject, URLSessionTaskDelegate {
  let origin: String
  let agent: String

  init?(page: URL, agent: String) {
    guard page.scheme == "https", page.user == nil, page.password == nil,
          let host = page.host(), !host.isEmpty else { return nil }
    let port = page.port.flatMap { $0 == 443 ? nil : ":\($0)" } ?? ""
    origin = "https://\(host)\(port)"
    self.agent = agent
  }

  // The range probe uses the same redirect policy as the subsequent download.
  func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                  newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
    let link = try? webURL(request.url?.absoluteString ?? "", relativeTo: response.url)
    completionHandler(link == nil ? nil : applying(to: request))
  }

  func check(_ response: HTTPURLResponse) throws {
    if response.statusCode == 403 {
      throw Problem(AppLanguage.text("Site denied the download (403). Reopen the video page and try again."))
    }
  }

  func applying(to request: URLRequest) -> URLRequest {
    guard request.url?.scheme == "https" else { return request }
    var request = request
    request.setValue(origin + "/", forHTTPHeaderField: "Referer")
    request.setValue(origin, forHTTPHeaderField: "Origin")
    if !agent.isEmpty { request.setValue(agent, forHTTPHeaderField: "User-Agent") }
    return request
  }
}
