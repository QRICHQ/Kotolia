import Foundation
import KotoliaAudio

func rangePlan(_ url: URL, duration: Int) async throws -> Record? {
  guard (1...86_400_000).contains(duration) else { return nil }
  let client = URLSession(configuration: .ephemeral)
  defer { client.invalidateAndCancel() }
  guard let (_, response) = try? await client.bytes(for: rangeRequest(url, start: 0, count: 1)),
    let http = response as? HTTPURLResponse, http.statusCode == 206,
    let header = http.value(forHTTPHeaderField: "Content-Range"), header.hasPrefix("bytes 0-0/"),
    let length = Int(header.dropFirst("bytes 0-0/".count)), length > 0
  else { return nil }
  let validator = http.value(forHTTPHeaderField: "ETag") ?? http.value(forHTTPHeaderField: "Last-Modified") ?? ""
  return try await Core.call("rangePlan", ["duration": duration, "length": length, "validator": validator])
}

func feedRanges(_ url: URL, _ session: String, length: Int) async throws {
  let client = URLSession(configuration: .ephemeral)
  defer { client.invalidateAndCancel() }
  while true {
    try Task.checkCancellation()
    let range = try await Core.call("streamRange", ["session": session])
    if range.n("done") == 1 { return }
    let start = range.n("start"), count = range.n("count")
    if start < 0 { continue }
    let (stream, response) = try await client.bytes(for: rangeRequest(url, start: start, count: count))
    guard let http = response as? HTTPURLResponse, http.statusCode == 206,
      http.value(forHTTPHeaderField: "Content-Range") == "bytes \(start)-\(start + count - 1)/\(length)"
    else { throw Problem(AppLanguage.text("Seeking is no longer supported. Download to create subtitles.")) }
    var data = [UInt8]()
    data.reserveCapacity(count)
    for try await byte in stream {
      data.append(byte)
      if data.count == count { break }
    }
    guard data.count == count,
      data.withUnsafeBufferPointer({ kt_stream_push(session, $0.baseAddress, Int32($0.count)) }) == 1
    else { throw Problem(AppLanguage.text("Incomplete audio range")) }
  }
}
