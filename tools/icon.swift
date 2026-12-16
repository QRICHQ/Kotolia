// Run from the repository root on macOS with swift tools/icon.swift.
import CoreGraphics
import Foundation
import ImageIO

let android = "android/app/src/main/res/drawable-nodpi"
let ios = "ios/Kotolia/Assets.xcassets"
let space = CGColorSpace(name: CGColorSpace.sRGB)!

func canvas(_ width: Int, _ height: Int, opaque: Bool = false) -> CGContext {
    let alpha: CGImageAlphaInfo = opaque ? .noneSkipLast : .premultipliedLast
    let context = CGContext(data: nil, width: width, height: height, bitsPerComponent: 8,
                            bytesPerRow: width * 4, space: space, bitmapInfo: alpha.rawValue)!
    context.interpolationQuality = .high
    return context
}

func write(_ image: CGImage, to path: String) {
    let url = URL(fileURLWithPath: path)
    try! FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
    let destination = CGImageDestinationCreateWithURL(url as CFURL, "public.png" as CFString, 1, nil)!
    CGImageDestinationAddImage(destination, image, nil)
    precondition(CGImageDestinationFinalize(destination))
}

func artwork() -> CGImage {
    let url = URL(fileURLWithPath: "assets/brand/kotolia.png")
    let source = CGImageSourceCreateWithURL(url as CFURL, nil)!
    let image = CGImageSourceCreateImageAtIndex(source, 0, nil)!
    let bitmap = canvas(image.width, image.height)
    bitmap.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
    let pixels = bitmap.data!.assumingMemoryBound(to: UInt8.self)
    var left = image.width, right = 0, top = image.height, bottom = 0
    for y in 0..<image.height {
        for x in 0..<image.width where pixels[4 * (y * image.width + x) + 3] > 8 {
            left = min(left, x)
            right = max(right, x)
            top = min(top, y)
            bottom = max(bottom, y)
        }
    }
    precondition(right > left && bottom > top, "Empty brand artwork")
    let bounds = CGRect(x: left, y: top, width: right - left + 1, height: bottom - top + 1)
        .insetBy(dx: -3, dy: -3)
    print("Visible artwork", bounds)
    return image.cropping(to: bounds)!
}

let mark = artwork()
let aspect = CGFloat(mark.width) / CGFloat(mark.height)

func drawMark(_ image: CGImage = mark, in ctx: CGContext, fraction: CGFloat) {
    let height = min(CGFloat(ctx.height), CGFloat(ctx.width) / aspect) * fraction
    let width = height * aspect
    let rect = CGRect(x: (CGFloat(ctx.width) - width) / 2, y: (CGFloat(ctx.height) - height) / 2,
                      width: width, height: height)
    ctx.draw(image, in: rect)
}

func appIcon(_ size: Int, dark: Bool = false, legacy: Bool = false) -> CGImage {
    let ctx = canvas(size, size, opaque: !legacy)
    let frame = CGRect(x: 0, y: 0, width: size, height: size)
    if legacy {
        let radius = frame.width * 0.22
        ctx.addPath(CGPath(roundedRect: frame, cornerWidth: radius, cornerHeight: radius, transform: nil))
        ctx.clip()
    }
    if dark {
        let colors: [CGFloat] = [0.15, 0.26, 0.41, 1, 0.045, 0.086, 0.16, 1]
        let gradient = CGGradient(colorSpace: space, colorComponents: colors, locations: [0, 1], count: 2)!
        ctx.drawLinearGradient(gradient, start: CGPoint(x: 0, y: size), end: .zero, options: [])
    } else {
        ctx.setFillColor(CGColor(gray: 1, alpha: 1))
        ctx.fill(frame)
    }
    drawMark(in: ctx, fraction: 0.87)
    return ctx.makeImage()!
}

// The themed Android launcher tints the alpha channel. Keep the navy lines
// and the blue speech bubble, leaving the hair, face and play triangle open.
func themedMark() -> CGImage {
    let ctx = canvas(mark.width, mark.height)
    drawMark(in: ctx, fraction: 1)
    let pixels = ctx.data!.assumingMemoryBound(to: UInt8.self)
    for i in stride(from: 0, to: ctx.width * ctx.height * 4, by: 4) where pixels[i + 3] != 0 {
        let opacity = Int(pixels[i + 3])
        let red = Int(pixels[i]) * 255 / opacity
        let ink = max(0, min(255, (151 - red) * 5))
        let alpha = opacity < 12 ? 0 : UInt8(ink * opacity / 255)
        for c in 0...3 { pixels[i + c] = alpha }
    }
    return ctx.makeImage()!
}

write(appIcon(1024), to: "\(ios)/AppIcon.appiconset/Icon.png")
write(appIcon(1024, dark: true), to: "\(ios)/AppIcon.appiconset/IconDark.png")
write(appIcon(192, legacy: true), to: "\(android)/kotolia_legacy.png")

// Both adaptive layers use the same 108 dp canvas. The visible mascot
// fits inside the central 66 dp safe circle, including the bubble tail.
let foreground = canvas(432, 432)
drawMark(in: foreground, fraction: 0.55)
write(foreground.makeImage()!, to: "\(android)/kotolia.png")
let monochrome = canvas(432, 432)
drawMark(themedMark(), in: monochrome, fraction: 0.55)
write(monochrome.makeImage()!, to: "\(android)/kotolia_mono.png")

let inline = canvas(Int((aspect * 512).rounded()), 512)
drawMark(in: inline, fraction: 1)
let logo = inline.makeImage()!
write(logo, to: "\(android)/kotolia_logo.png")
write(logo, to: "\(ios)/KotoliaLogo.imageset/KotoliaLogo.png")
