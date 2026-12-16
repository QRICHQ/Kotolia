import AVFoundation
import XCTest

enum TestMovie {
  /// A tiny seekable color clip. Avoid fixture downloads or private library access.
  static func make() async throws -> String {
    let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".mp4")
    defer { try? FileManager.default.removeItem(at: url) }
    let writer = try AVAssetWriter(outputURL: url, fileType: .mp4)
    let input = AVAssetWriterInput(mediaType: .video, outputSettings: [
      AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: 320, AVVideoHeightKey: 180,
      AVVideoCompressionPropertiesKey: [AVVideoAverageBitRateKey: 8000]
    ])
    let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: input,
      sourcePixelBufferAttributes: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
                                  kCVPixelBufferWidthKey as String: 320, kCVPixelBufferHeightKey as String: 180])
    writer.add(input)
    guard writer.startWriting() else { throw writer.error ?? CocoaError(.fileWriteUnknown) }
    writer.startSession(atSourceTime: .zero)
    let pool = try XCTUnwrap(adaptor.pixelBufferPool)
    for second in stride(from: 0, through: 60, by: 5) {
      let timeout = Date().addingTimeInterval(5)
      while !input.isReadyForMoreMediaData && writer.status == .writing && Date() < timeout {
        try await Task.sleep(nanoseconds: 5_000_000)
      }
      var buffer: CVPixelBuffer?
      CVPixelBufferPoolCreatePixelBuffer(nil, pool, &buffer)
      let pixel = try XCTUnwrap(buffer)
      CVPixelBufferLockBaseAddress(pixel, [])
      let base = try XCTUnwrap(CVPixelBufferGetBaseAddress(pixel))
      for y in 0 ..< 180 {
        let row = base.advanced(by: y * CVPixelBufferGetBytesPerRow(pixel))
          .assumingMemoryBound(to: UInt32.self)
        let shade: UInt32 = y < 96 ? 0xFF345674 : 0xFF183957
        for x in 0 ..< 320 { row[x] = x < second * 5 && y == 96 ? 0xFFFFFFFF : shade }
      }
      CVPixelBufferUnlockBaseAddress(pixel, [])
      let time = CMTime(seconds: Double(second), preferredTimescale: 600)
      guard input.isReadyForMoreMediaData && adaptor.append(pixel, withPresentationTime: time)
      else { throw writer.error ?? CocoaError(.fileWriteUnknown) }
    }
    writer.endSession(atSourceTime: CMTime(seconds: 60, preferredTimescale: 600))
    input.markAsFinished()
    await writer.finishWriting()
    guard writer.status == .completed else { throw writer.error ?? CocoaError(.fileWriteUnknown) }
    let movie = try Data(contentsOf: url)
    XCTAssertLessThanOrEqual(movie.count, 65_536)
    return movie.base64EncodedString()
  }
}
