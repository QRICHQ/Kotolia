import Foundation
import Metal

enum TranslationBackend: String {
  case cpu, metal

  static let preferenceKey = "translationBackend"
  static let idleKey = "translationIdleMinutes"
  static let cacheKey = "prefixCacheMiB"
  #if targetEnvironment(simulator)
  // The simulated Metal device traps on llama.cpp buffer transfers during decode.
  static let metalAvailable = false
  #else
  static let metalAvailable = MTLCreateSystemDefaultDevice() != nil
  #endif

  static var current: Self {
    let saved = UserDefaults.standard.string(forKey: preferenceKey)
    return saved != Self.cpu.rawValue && metalAvailable ? .metal : .cpu
  }
}
