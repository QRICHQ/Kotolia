import SwiftUI

enum ServerKind: String, Identifiable, CaseIterable {
  case smb, webdav, sftp, nfs, jellyfin, emby, plex, dlna
  var id: String { rawValue }
  var title: String {
    switch self {
    case .smb: return "SMB 2/3"
    case .webdav: return "WebDAV"
    case .sftp: return "SFTP"
    case .nfs: return "NFS"
    case .jellyfin: return "Jellyfin"
    case .emby: return "Emby"
    case .plex: return "Plex"
    case .dlna: return "DLNA / UPnP"
    }
  }
  var symbol: String {
    switch self {
    case .smb: return "externaldrive.connected.to.line.below"
    case .webdav: return "cloud"
    case .sftp: return "lock.shield"
    case .nfs: return "server.rack"
    case .jellyfin: return "play.circle"
    case .emby: return "play.square.stack"
    case .plex: return "chevron.right.circle"
    case .dlna: return "tv"
    }
  }
  var example: String {
    switch self {
    case .smb: return "smb://192.168.1.10/Movies"
    case .webdav: return "https://nas.example.org/dav/"
    case .sftp: return "sftp://nas.local:22/Movies"
    case .nfs: return "nfs://192.168.1.10/volume1/video"
    case .dlna: return "http://192.168.1.10:8200/rootDesc.xml"
    case .jellyfin: return "http://192.168.1.10:8096"
    case .emby: return "http://192.168.1.10:8096/emby"
    case .plex: return "http://192.168.1.10:32400"
    }
  }
}

struct NetworkLibrary: View {
  @EnvironmentObject private var store: LibraryStore
  @Environment(\.dismiss) private var dismiss
  @State private var servers = [MediaServer]()
  @State private var edit: MediaServer?
  @State private var removing: MediaServer?
  @State private var provider = false
  @State private var finding = false
  @State private var devices = [Record]()
  @State private var status = ""

  var body: some View {
    NavigationStack {
      ScrollView {
        VStack(alignment: .leading, spacing: 20) {
          if servers.isEmpty {
            HStack(spacing: 18) {
              VStack(alignment: .leading, spacing: 8) {
                Text("Your home cinema").font(.title2.bold())
                Text("Connect a server to browse movies and shows on your network.").font(.subheadline)
              }
              Spacer(minLength: 0)
              Image(systemName: "tv.and.hifispeaker.fill").font(.system(size: 43))
            }
            .foregroundStyle(.white).padding(22)
            .background(LinearGradient(colors: [Color(red: 0.08, green: 0.18, blue: 0.29),
              Color(red: 0.09, green: 0.40, blue: 0.46)], startPoint: .topLeading, endPoint: .bottomTrailing),
              in: RoundedRectangle(cornerRadius: 22))
          } else {
            Text("My servers").font(.title2.bold())
            ForEach(servers) { server in
              HStack {
                NavigationLink {
                  ServerShelf(server: server, title: server.name, folder: "", close: { dismiss() })
                } label: {
                  Label {
                    VStack(alignment: .leading, spacing: 4) {
                      Text(server.name).font(.headline).foregroundStyle(.primary)
                      Text(ServerKind(rawValue: server.kind)?.title ?? server.kind).font(.caption).foregroundStyle(.secondary)
                    }
                  } icon: { Image(systemName: "server.rack").font(.title2).foregroundStyle(.tint) }
                  Spacer()
                }.buttonStyle(.plain)
                Menu {
                  Button("Edit server") { edit = server }
                  Button("Remove server", role: .destructive) { removing = server }
                } label: { Image(systemName: "ellipsis.circle").font(.title2).frame(width: 44,height: 44) }
              }.padding(.horizontal, 16).padding(.vertical, 12).background(Color(uiColor: .secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 16))
            }
          }
          section("File shares", [.smb, .webdav, .sftp, .nfs])
          section("Media libraries", [.jellyfin, .emby, .plex, .dlna])
          VStack(alignment: .leading, spacing: 14) {
            Button { discover() } label: {
              HStack { Label("Find DLNA devices", systemImage: "dot.radiowaves.left.and.right"); if finding { ProgressView() } }
            }.disabled(finding)
            ForEach(devices.indices, id: \.self) { n in
              let device = devices[n]
              Button(device.s("Title")) { edit = MediaServer(kind: "dlna", name: device.s("Title"), address: device.s("ID")) }
            }
            if !status.isEmpty { Text(status).font(.footnote).foregroundStyle(.secondary) }
            Divider()
            Button { provider = true } label: { Label("Choose network folder", systemImage: "folder") }
          }.padding().frame(maxWidth: .infinity, alignment: .leading).background(Color(uiColor: .secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 16))
        }.padding()
      }
      .background(Color(uiColor: .systemGroupedBackground))
      .navigationTitle("Media servers & NAS").navigationBarTitleDisplayMode(.inline)
      .toolbar { Button("Close") { dismiss() } }
      .task {
        do { servers = try await MediaAccounts.shared.all() }
        catch { status = ServerFailure().label }
      }
      .sheet(item: $edit) { server in
        ServerEditor(server: server, existing: servers.contains { $0.id == server.id }) { servers = $0 }
      }
      .sheet(isPresented: $provider) { ProviderFolder() }
      .onChange(of: store.id) { if !$0.isEmpty { dismiss() } }
      .alert("Remove server", isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }), presenting: removing) { server in
        Button("Remove server", role: .destructive) {
          Task {
            do { servers = try await MediaAccounts.shared.update(server, remove: true) }
            catch { status = ServerFailure().label }
          }
        }
        Button("Cancel", role: .cancel) {}
      } message: { _ in Text("Files on the server will stay intact. Local progress and subtitles are kept.") }
    }
  }

  private func section(_ title: LocalizedStringKey, _ kinds: [ServerKind]) -> some View {
    VStack(alignment: .leading, spacing: 12) {
      Text(title).font(.headline)
      LazyVGrid(columns: [GridItem(.adaptive(minimum: 145), spacing: 12)], spacing: 12) {
        ForEach(kinds) { kind in
          Button { edit = MediaServer(kind: kind.rawValue) } label: {
            HStack {
              Image(systemName: kind.symbol).frame(width: 25).foregroundStyle(.tint)
              Text(kind.title).font(.subheadline.weight(.medium)).foregroundStyle(.primary)
              Spacer(minLength: 0)
            }.padding(14).frame(minHeight: 56).background(Color(uiColor: .secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 16))
            .overlay { RoundedRectangle(cornerRadius: 16).stroke(.secondary.opacity(0.2)) }
          }.buttonStyle(.plain).accessibilityIdentifier("server.\(kind.rawValue)")
        }
      }
    }
  }

  private func discover() {
    finding = true
    status = ""
    Task {
      defer { finding = false }
      do { devices = try await RemoteMedia.call(["Op":"discover"]).0.list("items") }
      catch { devices = [] }
      if devices.isEmpty { status = AppLanguage.text("No servers found. You can enter a DLNA device description URL manually.") }
    }
  }
}

private struct ServerEditor: View {
  @Environment(\.dismiss) private var dismiss
  @State var server: MediaServer
  let existing: Bool
  let saved: ([MediaServer]) -> Void
  @State private var busy = false
  @State private var errorText = ""
  @State private var fingerprint = ""

  private var kind: ServerKind { ServerKind(rawValue: server.kind) ?? .smb }

  var body: some View {
    NavigationStack {
      Form {
        Section {
          TextField("Display name", text: $server.name)
          TextField("Server address", text: $server.address, prompt: Text(kind.example))
            .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled().disabled(existing)
            .accessibilityIdentifier("server.address")
        } footer: {
          if existing { Text("To change the server address, add a new connection.") }
          else if kind == .nfs { Text("Enter an NFSv3 export path with read access for this device.") }
          else if kind == .smb { Text("Enter a host or a share path. Leave the account blank for guest access.") }
        }
        if ![.nfs, .dlna].contains(kind) {
          Section {
            if kind != .plex {
              TextField("Username", text: $server.user).textContentType(.username)
                .autocorrectionDisabled().textInputAutocapitalization(.never)
            }
            SecureField(kind == .plex ? "Plex token" : "Password", text: $server.secret)
          } footer: {
            if server.address.lowercased().hasPrefix("http://") {
              Text("Use HTTPS. HTTP sends account details in plain text. Only use it on a trusted local network.")
            }
          }
        }
        if !errorText.isEmpty { Text(errorText).foregroundStyle(.red) }
        Button { connect() } label: {
          HStack { Text("Connect and save"); Spacer(); if busy { ProgressView() } }
        }.disabled(busy || server.address.isEmpty).accessibilityIdentifier("server.connect")
      }
      .disabled(busy).navigationTitle(kind.title).navigationBarTitleDisplayMode(.inline)
      .toolbar { Button("Cancel") { dismiss() }.disabled(busy) }
      .interactiveDismissDisabled(busy)
      .alert("SFTP", isPresented: Binding(get: { !fingerprint.isEmpty }, set: { if !$0 { fingerprint = "" } }),
             presenting: fingerprint) { pin in
        Button("Trust and connect") { server.pin = pin; connect() }
        Button("Cancel", role: .cancel) {}
      } message: { pin in Text(AppLanguage.text("Verify the SFTP server fingerprint with its administrator before trusting it.") + "\n" + pin) }
    }
  }

  private func connect() {
    server.address = server.address.trimmingCharacters(in: .whitespacesAndNewlines)
    if server.name.trimmingCharacters(in: .whitespaces).isEmpty { server.name = kind.title }
    busy = true
    errorText = ""
    Task {
      defer { busy = false }
      do {
        _ = try await RemoteMedia.list(server)
        saved(try await MediaAccounts.shared.update(server))
        dismiss()
      } catch let e as ServerFailure {
        if e.code == "hostKey" { fingerprint = e.pin } else { errorText = e.label }
      } catch { errorText = ServerFailure().label }
    }
  }
}
