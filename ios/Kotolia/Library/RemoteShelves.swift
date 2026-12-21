import Foundation

enum LibraryScope {
  static let device = "device"
  static let server = "server:"
}

extension MediaServer {
  var scope: String { LibraryScope.server + id }
  var isCatalog: Bool { ["jellyfin", "emby", "plex"].contains(kind) }
}

extension Dictionary where Key == String, Value == Any {
  var serverID: String? {
    let url = s("url")
    guard url.hasPrefix("nas://") else { return nil }
    return url.dropFirst(6).split(separator: "/").first.map(String.init)
  }
  var remoteID: String { s("ID") + s("Source") }
  var isFolder: Bool { n("Folder") == 1 }
}

private func label(_ error: Error) -> String { ((error as? ServerFailure) ?? ServerFailure()).label }

/// Titles from one server, ready to stand beside local films.
struct RemoteShelf: Identifiable {
  let server: MediaServer
  var items = [Record]()
  var loading = true
  var error = ""
  var id: String { server.id }
}

@MainActor
final class RemoteShelves: ObservableObject {
  @Published private(set) var shelves = [RemoteShelf]()
  /// False until the saved accounts have been read once.
  private(set) var listed = false
  private var folders = [MediaServer: RemoteFolder]()
  private var work: Task<Void, Never>?

  func named(_ id: String?) -> MediaServer? { shelves.first { $0.id == id }?.server }
  func server(scope: String) -> MediaServer? { shelves.first { $0.server.scope == scope }?.server }

  /// Browsing keeps its place while a film plays or another tab is open.
  func folder(_ server: MediaServer) -> RemoteFolder {
    if let folder = folders[server] { return folder }
    let folder = RemoteFolder(server)
    folders[server] = folder
    return folder
  }

  /// Keep shelves that already have titles. A changed account or an explicit retry reads the server again.
  func refresh(retry: String? = nil) {
    let previous = work
    work = Task {
      previous?.cancel()
      await previous?.value
      guard let servers = try? await MediaAccounts.shared.all() else { return }
      listed = true
      shelves = servers.map { server in shelves.first { $0.server == server } ?? RemoteShelf(server: server) }
      await withTaskGroup(of: Void.self) { group in
        for shelf in shelves where shelf.items.isEmpty || shelf.id == retry {
          group.addTask { await self.load(shelf.server) }
        }
      }
    }
  }

  private func change(_ server: MediaServer, _ edit: (inout RemoteShelf) -> Void) {
    guard let index = shelves.firstIndex(where: { $0.server == server }) else { return }
    edit(&shelves[index])
  }

  private func load(_ server: MediaServer) async {
    change(server) { $0.loading = true; $0.error = "" }
    do {
      let root = try await RemoteMedia.list(server).list("items")
      var titles = root.filter { !$0.isFolder }
      // Libraries and share folders only group titles, so look one level down for something to watch.
      for folder in root.filter(\.isFolder).prefix(4) {
        titles += (try? await RemoteMedia.list(server, folder.s("ID")).list("items")) ?? []
      }
      try Task.checkCancellation()
      var seen = Set<String>()
      let items = titles.filter { (!$0.isFolder || server.isCatalog) && seen.insert($0.remoteID).inserted }.prefix(18)
      change(server) { $0.items = Array(items); $0.loading = false }
    } catch {
      change(server) { $0.loading = false; $0.error = error is CancellationError ? "" : label(error) }
    }
  }
}

/// The folder being browsed inside a server scope.
@MainActor
final class RemoteFolder: ObservableObject {
  let server: MediaServer
  @Published private(set) var path = [Record]()
  @Published private(set) var rows = [Record]()
  @Published private(set) var more = false
  @Published private(set) var loading = true
  @Published private(set) var error = ""
  @Published var query = ""
  @Published private(set) var attempt = 0
  private var next = 0
  private var loaded = -1

  init(_ server: MediaServer) { self.server = server }

  var title: String { path.last?.s("Title") ?? server.name }
  var visible: [Record] { rows.filter { query.isEmpty || $0.s("Title").localizedCaseInsensitiveContains(query) } }

  private func show(_ target: [Record]) {
    path = target
    rows = []
    query = ""
    next = 0
    attempt += 1
  }
  func enter(_ folder: Record) { show(path + [folder]) }
  func open(_ folder: Record) { show([folder]) }
  func up() { show(path.dropLast()) }
  func reload() { show(path) }
  func loadMore() { attempt += 1 }

  func load() async {
    let turn = attempt
    guard turn != loaded else { return }
    loading = true
    error = ""
    do {
      let result = try await RemoteMedia.list(server, path.last?.s("ID") ?? "", start: next)
      guard turn == attempt else { return }
      rows = (next == 0 ? [] : rows) + result.list("items")
      next = result.n("next")
      more = result.n("more") == 1
      loaded = turn
    } catch {
      guard turn == attempt else { return }
      self.error = error is CancellationError ? "" : label(error)
    }
    loading = false
  }
}
