import Foundation
import KotoliaAudio

enum AudioCore {
  static func peaks(for url: URL) async -> [Float]? {
    let work = Task.detached(priority: .utility) { () -> [Float]? in
      let authorized = url.startAccessingSecurityScopedResource()
      defer { if authorized { url.stopAccessingSecurityScopedResource() } }
      guard let file = try? FileHandle(forReadingFrom: url) else { return nil }
      defer { try? file.close() }
      guard let length = try? file.seekToEnd(), length <= Int64.max else { return nil }
      let format: kt_audio_format
      switch url.pathExtension.lowercased() {
      case "webm", "mkv": format = KT_AUDIO_WEBM
      case "ts", "mts": format = KT_AUDIO_MPEG_TS
      case "flv": format = KT_AUDIO_FLV
      default: format = KT_AUDIO_MP4
      }
      var peaks = [Float](repeating: 0, count: 512)
      let result = kt_audio_waveform(
        file.fileDescriptor, 0, Int64(length),
        Int32(format.rawValue), &peaks, 512, { _ in Task.isCancelled ? 1 : 0 }, nil)
      return result == KT_AUDIO_EOF.rawValue ? peaks : nil
    }
    return await withTaskCancellationHandler {
      await work.value
    } onCancel: {
      work.cancel()
    }
  }
}
