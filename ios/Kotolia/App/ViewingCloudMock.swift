#if DEBUG && targetEnvironment(simulator)
  import Foundation

  /// -viewingTest isolates provider credentials and consent for the launch.
  /// Add -mockCloud for a 400 ms synthetic reply, or also -mockCloudSlow
  /// for a five-second cancellation window. The test path never opens a socket.
  struct ViewingCloudMock: CloudTransport {
    static var isolated: Bool { ProcessInfo.processInfo.arguments.contains("-viewingTest") }

    func send(_ request: URLRequest) async throws -> Data {
      let arguments = ProcessInfo.processInfo.arguments
      guard Self.isolated, arguments.contains("-mockCloud") else { throw CloudIssue.offline }
      guard request.value(forHTTPHeaderField: "Authorization") == "Bearer fixture" else { throw CloudIssue.permission }
      try await Task.sleep(for: .milliseconds(arguments.contains("-mockCloudSlow") ? 5000 : 400))
      if request.httpMethod == "GET" {
        guard request.url?.path.hasSuffix("/models") == true, request.httpBody == nil else {
          throw CloudIssue.unsupported
        }
        return Data(#"{"data":[{"id":"fixture-fast"},{"id":"fixture-chat"}]}"#.utf8)
      }
      return Data(#"{"choices":[{"finish_reason":"stop","message":{"content":"Mock translation"}}]}"#.utf8)
    }
  }
#endif
