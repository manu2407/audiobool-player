import Foundation
import SwiftUI
import UIKit

public enum ShroviaHaptics {
    @MainActor
    public static func light() {
        #if os(iOS)
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        #endif
    }

    @MainActor
    public static func medium() {
        #if os(iOS)
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        #endif
    }

    @MainActor
    public static func success() {
        #if os(iOS)
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        #endif
    }
}

public actor CoverImageStore {
    public static let shared = CoverImageStore()

    private let memoryCache = NSCache<NSString, UIImage>()
    private let colorCache = NSCache<NSString, UIColor>()
    private let diskDirectory: URL
    private let session: URLSession

    public init(session: URLSession = .shared) {
        self.session = session
        let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        self.diskDirectory = caches.appendingPathComponent("ShroviaCovers", isDirectory: true)
        try? FileManager.default.createDirectory(at: diskDirectory, withIntermediateDirectories: true)
        memoryCache.countLimit = 250
    }

    public func image(for urlString: String) async -> (image: UIImage, accent: Color)? {
        let key = NSString(string: urlString)
        if let cached = memoryCache.object(forKey: key) {
            let color = cachedAccent(for: key, image: cached)
            return (cached, color)
        }

        let fileURL = diskURL(for: urlString)
        if let data = try? Data(contentsOf: fileURL), let img = UIImage(data: data) {
            memoryCache.setObject(img, forKey: key)
            let color = cachedAccent(for: key, image: img)
            return (img, color)
        }

        guard let url = URL(string: urlString) else { return nil }
        do {
            var req = URLRequest(url: url)
            req.timeoutInterval = 8.0
            let (data, resp) = try await session.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
                  let img = UIImage(data: data) else {
                return nil
            }
            memoryCache.setObject(img, forKey: key)
            try? data.write(to: fileURL, options: .atomic)
            let color = cachedAccent(for: key, image: img)
            return (img, color)
        } catch {
            return nil
        }
    }

    private func cachedAccent(for key: NSString, image: UIImage) -> Color {
        if let existing = colorCache.object(forKey: key) {
            return Color(uiColor: existing)
        }
        let uiColor = extractDominantColor(from: image) ?? UIColor(red: 0.15, green: 0.18, blue: 0.27, alpha: 1.0)
        colorCache.setObject(uiColor, forKey: key)
        return Color(uiColor: uiColor)
    }

    private func diskURL(for key: String) -> URL {
        let hex = key.utf8.reduce(into: UInt64(5381)) { hash, byte in
            hash = ((hash << 5) &+ hash) &+ UInt64(byte)
        }
        return diskDirectory.appendingPathComponent(String(format: "%016llx.img", hex))
    }

    private func extractDominantColor(from image: UIImage) -> UIColor? {
        guard let cgImage = image.cgImage else { return nil }
        let width = 8
        let height = 8
        var bitmap = [UInt8](repeating: 0, count: width * height * 4)
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        guard let context = CGContext(
            data: &bitmap,
            width: width,
            height: height,
            bitsPerComponent: 8,
            bytesPerRow: width * 4,
            space: colorSpace,
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        ) else {
            return nil
        }
        context.interpolationQuality = .low
        context.draw(cgImage, in: CGRect(x: 0, y: 0, width: width, height: height))

        var rSum: Double = 0
        var gSum: Double = 0
        var bSum: Double = 0
        var weightSum: Double = 0

        for i in stride(from: 0, to: bitmap.count, by: 4) {
            let r = Double(bitmap[i]) / 255.0
            let g = Double(bitmap[i + 1]) / 255.0
            let b = Double(bitmap[i + 2]) / 255.0
            let maxC = max(r, g, b)
            let minC = min(r, g, b)
            let sat = maxC > 0 ? (maxC - minC) / maxC : 0
            // Favor saturated pixels so dark/white borders don't wash out the cover hue
            let weight = 0.25 + sat * 1.5
            rSum += r * weight
            gSum += g * weight
            bSum += b * weight
            weightSum += weight
        }

        guard weightSum > 0 else { return nil }
        return UIColor(
            red: CGFloat(min(1.0, (rSum / weightSum) * 1.15)),
            green: CGFloat(min(1.0, (gSum / weightSum) * 1.15)),
            blue: CGFloat(min(1.0, (bSum / weightSum) * 1.15)),
            alpha: 1.0
        )
    }
}
