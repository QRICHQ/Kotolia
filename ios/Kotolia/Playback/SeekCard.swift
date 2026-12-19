import AVFoundation
import SwiftUI

/// Use a small generated image for files. For HLS without a trick-play track,
/// seek a muted, paused item against the existing loopback cache only.
struct SeekCard: View {
  let preview: SeekPreview
  let item: AVPlayerItem?
  @State private var image: CGImage?
  @State private var still: AVPlayer?
  @State private var ready = false

  var body: some View {
    VStack(spacing: 4) {
      if let image {
        Image(decorative: image, scale: 1).resizable().scaledToFit()
          .frame(width: 132, height: 74).clipShape(RoundedRectangle(cornerRadius: 9))
      } else if let still {
        Picture(player: still, gravity: .resizeAspect)
          .frame(width: ready ? 132 : 0, height: ready ? 74 : 0)
          .clipShape(RoundedRectangle(cornerRadius: 9))
      }
      Text(preview.label).font(.subheadline.bold().monospacedDigit())
    }
    .padding(.horizontal, 10).padding(.vertical, 7)
    .background(.black.opacity(0.8), in: RoundedRectangle(cornerRadius: 14))
    .task(id: preview.target / 500) {
      guard let asset = item?.asset as? AVURLAsset else { return }
      let time = CMTime(value: Int64(preview.target), timescale: 1000)
      let tolerance = CMTime(seconds: 0.5, preferredTimescale: 600)
      if asset.url.isFileURL {
        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.maximumSize = CGSize(width: 264, height: 148)
        generator.requestedTimeToleranceBefore = tolerance
        generator.requestedTimeToleranceAfter = tolerance
        let frame = try? await generator.image(at: time).image
        if !Task.isCancelled { image = frame }
      } else if asset.url.host == "127.0.0.1" {
        if still == nil {
          let copy = AVPlayerItem(asset: asset)
          copy.preferredForwardBufferDuration = 1
          copy.preferredMaximumResolution = CGSize(width: 264, height: 148)
          let player = AVPlayer(playerItem: copy)
          player.isMuted = true
          still = player
        }
        let ok = await still?.seek(to: time, toleranceBefore: tolerance, toleranceAfter: tolerance)
        if !Task.isCancelled { ready = ok == true }
      }
    }
    .onDisappear {
      still?.currentItem?.cancelPendingSeeks()
      still?.replaceCurrentItem(with: nil)
      still = nil
    }
  }
}
