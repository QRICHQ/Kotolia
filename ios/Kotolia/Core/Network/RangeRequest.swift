import Foundation

func rangeRequest(_ url: URL, start: Int, count: Int) -> URLRequest {
  var request = URLRequest(url: url, timeoutInterval: 20)
  request.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
  request.setValue("bytes=\(start)-\(start + count - 1)", forHTTPHeaderField: "Range")
  return request
}
