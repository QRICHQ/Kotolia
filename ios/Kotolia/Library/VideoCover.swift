import AVFoundation
import SwiftUI

struct CoverOpening {
  let source: CoverPosition
  let image: UIImage
  let frame: CGRect
  let featured: Bool
}

// Scrolling updates only the recorded coordinates, never the library's view state.
final class CoverPosition {
  var frame = CGRect.zero
}

struct VideoCover: View {
  let item: Record
  var expanded = false
  var aspectRatio: CGFloat = 16 / 9
  var featured = false
  /// Take whatever size the parent gives instead of a fixed or proportional one.
  var fills = false
  @EnvironmentObject private var store: LibraryStore
  @State private var frame: UIImage?
  private static let cache: NSCache<NSString, UIImage> = {
    let cache = NSCache<NSString, UIImage>()
    cache.countLimit = 48
    return cache
  }()
  private static func cacheKey(_ item: Record, revision: Int, featured: Bool) -> String {
    item.identifier + item.s("path") + item.s("reference") + ":" + String(revision) + (featured ? ":featured" : "")
  }

  static func opening(_ item: Record, revision: Int, position: CoverPosition, featured: Bool = false) -> CoverOpening? {
    guard !position.frame.isEmpty,
          let image = cache.object(forKey: cacheKey(item, revision: revision, featured: featured) as NSString)
    else { return nil }
    return CoverOpening(source: position, image: image, frame: position.frame, featured: featured)
  }

  var body: some View {
    let key = Self.cacheKey(item, revision: store.coverRevision, featured: featured)
    Group {
      if featured || fills {
        Color.clear
      } else {
        Color.clear.aspectRatio(aspectRatio, contentMode: .fit)
          .frame(width: expanded ? nil : 96, height: expanded ? nil : 60)
      }
    }
    .overlay {
      if let frame {
        Image(uiImage: frame).resizable().scaledToFill().accessibilityLabel("Video thumbnail")
      } else {
        TitleCover(title: item.displayTitle)
      }
    }
    .clipShape(RoundedRectangle(cornerRadius: featured ? 0 : expanded ? 14 : 10, style: .continuous))
    .task(id: key) { frame = await Self.load(item, revision: store.coverRevision, featured: featured) }
  }

  private static var tones = [String: Ambient]()

  /// Colour sampled from the small cover, so every page of the stage can be tinted before it is shown.
  static func tone(_ item: Record, revision: Int) async -> Ambient? {
    let key = item.identifier + String(revision)
    if let saved = tones[key] { return saved }
    guard let image = await load(item, revision: revision, featured: false),
          let tone = await Task.detached(priority: .utility, operation: { Ambient(image) }).value else { return nil }
    tones[key] = tone
    return tone
  }

  /// Read the saved artwork or a frame of the film. Featured covers are sharp enough to fill the stage.
  private static func load(_ item: Record, revision: Int, featured: Bool) async -> UIImage? {
    let key = cacheKey(item, revision: revision, featured: featured) as NSString
    if let saved = cache.object(forKey: key) { return saved }
    let id = item.identifier
    let (saved, timestamp) = await Task.detached(priority: .utility) {
      let image = UIImage(contentsOfFile: CoverFiles.file(id, "jpg").path)
      let stamp = try? String(contentsOf: CoverFiles.file(id, "time"), encoding: .utf8)
      return (image, stamp.flatMap(Double.init))
    }.value
    guard !Task.isCancelled else { return nil }
    if let saved {
      cache.setObject(saved, forKey: key)
      return saved
    }
    guard item.s("kind") != "online_stream" else { return nil }
    let handle = item.s("reference")
    let original: OriginalVideo?
    if handle.isEmpty { original = nil }
    else {
      guard let video = try? await Task.detached(priority: .utility, operation: {
        try OriginalVideo.resolve(handle).video
      }).value else { return nil }
      original = video
    }
    defer { withExtendedLifetime(original) {} }
    let url = original?.url ?? Core.root.appending(path: item.s("path"))
    let asset = AVURLAsset(url: url)
    let generator = AVAssetImageGenerator(asset: asset)
    generator.appliesPreferredTrackTransform = true
    generator.maximumSize = featured ? CGSize(width: 1440, height: 1440) : CGSize(width: 480, height: 270)
    let duration = (try? await asset.load(.duration).seconds) ?? 0
    let preferred = timestamp.map { $0 / 1000 } ?? min(30, duration * 0.1)
    let seconds = duration.isFinite ? max(0, min(duration, preferred)) : 0
    for offset in [seconds, 0] {
      guard !Task.isCancelled else { return nil }
      let time = CMTime(seconds: offset, preferredTimescale: 600)
      if let result = try? await generator.image(at: time), !Task.isCancelled {
        let image = UIImage(cgImage: result.image)
        cache.setObject(image, forKey: key)
        return image
      }
    }
    return nil
  }
}

struct SeriesArtwork: View {
  let id: String
  var featured = false
  @EnvironmentObject private var store: LibraryStore
  @State private var image: UIImage?

  var body: some View {
    Color.clear.overlay {
      if let image, store.seriesArtwork.contains(id) {
        Image(uiImage: image).resizable().scaledToFill()
      }
    }.clipShape(RoundedRectangle(cornerRadius: featured ? 0 : 14))
      .allowsHitTesting(false)
      .task(id: id + String(store.coverRevision)) {
        guard store.seriesArtwork.contains(id) else { image = nil; return }
        let loaded = await Task.detached(priority: .utility) {
          UIImage(contentsOfFile: CoverFiles.file(id, "jpg").path)
        }.value
        if !Task.isCancelled { image = loaded }
      }
  }
}
