import Foundation
import ShroviaCore

/// Manages 30-minute rolling segment disk caching for Kestrel streams
/// using `RollingSegmentPlanner` and HTTP 206 byte-range requests.
public actor SegmentStreamCache {
    public static let shared = SegmentStreamCache()

    private let fileManager = FileManager.default
    private let cacheRoot: URL
    private let session: URLSession

    public init(session: URLSession = .shared) {
        self.session = session
        let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        self.cacheRoot = caches.appendingPathComponent("ShroviaSegments", isDirectory: true)
        try? FileManager.default.createDirectory(at: cacheRoot, withIntermediateDirectories: true)
    }

    public func segmentFileURL(bookId: String, trackIndex: Int, segmentIndex: Int) -> URL {
        let realId = KestrelURLBuilder.stripPrefix(bookId)
        return cacheRoot
            .appendingPathComponent(realId, isDirectory: true)
            .appendingPathComponent("track_\(trackIndex)", isDirectory: true)
            .appendingPathComponent("seg_\(segmentIndex).bin")
    }

    public func isSegmentCached(bookId: String, trackIndex: Int, segmentIndex: Int) -> Bool {
        let url = segmentFileURL(bookId: bookId, trackIndex: trackIndex, segmentIndex: segmentIndex)
        guard fileManager.fileExists(atPath: url.path),
              let attrs = try? fileManager.attributesOfItem(atPath: url.path),
              let size = (attrs[.size] as? NSNumber)?.int64Value else {
            return false
        }
        return size > 0
    }

    public func fetchSegment(
        bookId: String,
        trackIndex: Int,
        segment: RollingSegment,
        endpoint: String,
        token: String
    ) async -> Bool {
        if isSegmentCached(bookId: bookId, trackIndex: trackIndex, segmentIndex: segment.index) {
            return true
        }
        guard !segment.ranges.isEmpty,
              let streamURL = KestrelURLBuilder.streamURL(endpoint: endpoint, bookId: bookId, track: trackIndex, token: token) else {
            return false
        }

        let targetURL = segmentFileURL(bookId: bookId, trackIndex: trackIndex, segmentIndex: segment.index)
        let dir = targetURL.deletingLastPathComponent()
        try? fileManager.createDirectory(at: dir, withIntermediateDirectories: true)

        var combined = Data()
        for span in segment.ranges where span.length > 0 {
            if Task.isCancelled { return false }
            var req = URLRequest(url: streamURL)
            req.timeoutInterval = 30
            let endByte = span.start + span.length - 1
            req.setValue("bytes=\(span.start)-\(endByte)", forHTTPHeaderField: "Range")
            if !token.isEmpty {
                req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
            }

            do {
                let (data, resp) = try await session.data(for: req)
                guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                    return false
                }
                combined.append(data)
            } catch {
                return false
            }
        }

        guard !combined.isEmpty else { return false }
        do {
            try combined.write(to: targetURL, options: .atomic)
            return true
        } catch {
            return false
        }
    }
}
