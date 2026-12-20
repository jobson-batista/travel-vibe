// Renders an SVG to a square or proportional PNG using AppKit (macOS 13+).
// Usage: swift render_png.swift <input.svg> <output.png> <width> [height]
import AppKit

let args = CommandLine.arguments
guard args.count >= 4, let w = Int(args[3]) else {
    FileHandle.standardError.write("usage: render_png.swift in.svg out.png width [height]\n".data(using: .utf8)!)
    exit(1)
}
guard let image = NSImage(contentsOf: URL(fileURLWithPath: args[1])) else {
    FileHandle.standardError.write("could not read \(args[1])\n".data(using: .utf8)!)
    exit(1)
}
let ratio = image.size.height / image.size.width
let h = args.count >= 5 ? Int(args[4])! : Int((Double(w) * ratio).rounded())
let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: w, pixelsHigh: h,
                           bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
                           colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
rep.size = NSSize(width: w, height: h)
NSGraphicsContext.saveGraphicsState()
NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
NSGraphicsContext.current?.imageInterpolation = .high
image.draw(in: NSRect(x: 0, y: 0, width: w, height: h))
NSGraphicsContext.restoreGraphicsState()
try! rep.representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: args[2]))
