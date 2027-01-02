import Foundation
import Observation
import ShroviaCore

public enum DownloadState: Equatable, Sendable {
    case idle
    case inProgress(progress: Double, currentTrack: Int, totalTracks: Int)
    case completed
    case failed(reason: String)
}

@MainActor
@Observable
public final class BookDownloadManager {
    public private(set) var downloadStates: [String: DownloadState] = [:]

    private let client: KestrelClient
    private let persistence: PlaybackPersistence
    private let fileManager = FileManager.default
    private var activeTasks: [String: Task<Void, Never>] = [:]

    public init(client: KestrelClient, persistence: PlaybackPersistence) {
        self.client = client
        self.persistence = persistence
    }

    private var downloadsRoot: URL {
        let docs = fileManager.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? fileManager.temporaryDirectory
        return docs.appendingPathComponent("downloads/kestrel", isDirectory: true)
    }

    public func downloadDir(for bookId: String) -> URL {
        let realId = KestrelURLBuilder.stripPrefix(bookId)
        return downloadsRoot.appendingPathComponent(realId, isDirectory: true)
    }

    public func isBookDownloaded(_ bookId: String) -> Bool {
        let marker = downloadDir(for: bookId).appendingPathComponent("complete.marker")
        return fileManager.fileExists(atPath: marker.path)
    }

    public func localTrackURL(bookId: String, trackIndex: Int, format: String = "m4b") -> URL? {
        let dir = downloadDir(for: bookId)
        let marker = dir.appendingPathComponent("complete.marker")
        guard fileManager.fileExists(atPath: marker.path) else { return nil }

        let preferred = dir.appendingPathComponent("track_\(trackIndex).\(format)")
        if fileManager.fileExists(atPath: preferred.path),
           let attrs = try? fileManager.attributesOfItem(atPath: preferred.path),
           let size = attrs[.size] as? NSNumber, size.int64Value > 0 {
            return preferred
        }

        if let contents = try? fileManager.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.fileSizeKey]) {
            return contents.first { url in
                url.lastPathComponent.hasPrefix("track_\(trackIndex).") &&
                !url.lastPathComponent.hasSuffix(".part")
            }
        }
        return nil
    }

    public func state(for bookId: String) -> DownloadState {
        if isBookDownloaded(bookId) {
            return .completed
        }
        return downloadStates[bookId] ?? .idle
    }

    public func downloadBook(_ book: BookSummary) {
        let bookId = book.id
        if isBookDownloaded(bookId) {
            downloadStates[bookId] = .completed
            return
        }
        if case .inProgress = downloadStates[bookId] {
            return
        }

        downloadStates[bookId] = .inProgress(progress: 0, currentTrack: 0, totalTracks: max(1, book.trackCount))
        let endpoint = persistence.kestrelEndpoint
        let token = persistence.kestrelToken

        activeTasks[bookId]?.cancel()
        activeTasks[bookId] = Task { [weak self] in
            guard let self else { return }
            await self.performDownload(book: book, endpoint: endpoint, token: token)
        }
    }

    public func downloadSeries(_ books: [BookSummary]) {
        for book in books where !isBookDownloaded(book.id) {
            downloadBook(book)
        }
    }

    public func cancelDownload(_ bookId: String) {
        activeTasks[bookId]?.cancel()
        activeTasks[bookId] = nil
        // Keep .part files so resuming picks up via HTTP Range
        downloadStates[bookId] = .idle
    }

    public func removeDownload(_ bookId: String) {
        activeTasks[bookId]?.cancel()
        activeTasks[bookId] = nil
        let dir = downloadDir(for: bookId)
        try? fileManager.removeItem(at: dir)
        downloadStates[bookId] = .idle
    }

    public func totalDownloadedBytes() -> Int64 {
        guard let enumerator = fileManager.enumerator(at: downloadsRoot, includingPropertiesForKeys: [.fileSizeKey]) else {
            return 0
        }
        var total: Int64 = 0
        for case let url as URL in enumerator {
            if let values = try? url.resourceValues(forKeys: [.fileSizeKey]),
               let size = values.fileSize {
                total += Int64(size)
            }
        }
        return total
    }

    private func performDownload(book: BookSummary, endpoint: String, token: String) async {
        let bookId = book.id
        let dir = downloadDir(for: bookId)

        do {
            try fileManager.createDirectory(at: dir, withIntermediateDirectories: true)

            let fetchedTracks = await client.fetchTracks(endpoint: endpoint, token: token, bookId: bookId)
            let tracks: [KestrelTrack] = fetchedTracks.isEmpty
                ? [KestrelTrack(index: 0, format: book.format, sizeBytes: book.fileSizeBytes, durationSec: book.durationMs / 1000)]
                : fetchedTracks

            let totalTracks = max(1, tracks.count)

            for (idx, track) in tracks.enumerated() {
                if Task.isCancelled { return }

                let ext = track.format.isEmpty ? book.format : track.format
                let finalFile = dir.appendingPathComponent("track_\(track.index).\(ext)")
                let partFile = dir.appendingPathComponent("track_\(track.index).\(ext).part")

                if fileManager.fileExists(atPath: finalFile.path),
                   let attrs = try? fileManager.attributesOfItem(atPath: finalFile.path),
                   let existingSize = (attrs[.size] as? NSNumber)?.int64Value,
                   existingSize > 0,
                   (track.sizeBytes <= 0 || existingSize >= track.sizeBytes) {
                    let overall = Double(idx + 1) / Double(totalTracks)
                    downloadStates[bookId] = .inProgress(progress: overall, currentTrack: idx + 1, totalTracks: totalTracks)
                    continue
                }

                guard let url = KestrelURLBuilder.streamURL(endpoint: endpoint, bookId: bookId, track: track.index, token: token) else {
                    downloadStates[bookId] = .failed(reason: "Invalid stream URL")
                    return
                }

                var resumeOffset: Int64 = 0
                if fileManager.fileExists(atPath: partFile.path),
                   let attrs = try? fileManager.attributesOfItem(atPath: partFile.path),
                   let size = (attrs[.size] as? NSNumber)?.int64Value {
                    resumeOffset = size
                }

                var req = URLRequest(url: url)
                req.timeoutInterval = 60
                if !token.isEmpty {
                    req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
                }
                if resumeOffset > 0 {
                    req.setValue("bytes=\(resumeOffset)-", forHTTPHeaderField: "Range")
                }

                let (bytes, resp) = try await URLSession.shared.bytes(for: req)
                guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                    let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
                    downloadStates[bookId] = .failed(reason: "HTTP \(code)")
                    return
                }

                let isPartial = http.statusCode == 206 && resumeOffset > 0
                if !isPartial {
                    resumeOffset = 0
                    fileManager.createFile(atPath: partFile.path, contents: nil)
                }

                let handle = try FileHandle(forWritingTo: partFile)
                defer { try? handle.close() }
                if isPartial {
                    try handle.seekToEnd()
                }

                let expectedTotal = track.sizeBytes > 0
                    ? track.sizeBytes
                    : (http.expectedContentLength > 0 ? resumeOffset + http.expectedContentLength : 0)

                var downloaded = resumeOffset
                var chunk = Data()
                chunk.reserveCapacity(65_536)

                for try await byte in bytes {
                    if Task.isCancelled { return }
                    chunk.append(byte)
                    if chunk.count >= 65_536 {
                        try handle.write(contentsOf: chunk)
                        downloaded += Int64(chunk.count)
                        chunk.removeAll(keepingCapacity: true)

                        let trackFraction = expectedTotal > 0 ? min(1.0, Double(downloaded) / Double(expectedTotal)) : 0.0
                        let overall = (Double(idx) + trackFraction) / Double(totalTracks)
                        downloadStates[bookId] = .inProgress(progress: overall, currentTrack: idx + 1, totalTracks: totalTracks)
                    }
                }

                if !chunk.isEmpty {
                    try handle.write(contentsOf: chunk)
                    downloaded += Int64(chunk.count)
                }

                if fileManager.fileExists(atPath: finalFile.path) {
                    try? fileManager.removeItem(at: finalFile)
                }
                try fileManager.moveItem(at: partFile, to: finalFile)

                let overall = Double(idx + 1) / Double(totalTracks)
                downloadStates[bookId] = .inProgress(progress: overall, currentTrack: idx + 1, totalTracks: totalTracks)
            }

            let marker = dir.appendingPathComponent("complete.marker")
            try Data("ok".utf8).write(to: marker, options: .atomic)
            downloadStates[bookId] = .completed
        } catch {
            if !Task.isCancelled {
                downloadStates[bookId] = .failed(reason: error.localizedDescription)
            }
        }
    }
}
