import Foundation

func timeLabel(_ ms: Int) -> String {
  let s = max(0, ms / 1000)
  return (s >= 3600 ? "\(s/3600):" : "") + String(format: "%02d:%02d", s / 60 % 60, s % 60)
}
func sizeLabel(_ bytes: Int) -> String {
  ByteCountFormatter.string(fromByteCount: Int64(bytes), countStyle: .file)
}
