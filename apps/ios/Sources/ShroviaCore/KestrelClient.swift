import Foundation

public enum KestrelDefaults {
    public static let defaultEndpoint = "http://kestrel-server.tailedf685.ts.net:8484"
    public static let fallbackTailscaleEndpoint = "http://100.96.216.112:8484"
    public static let vmEndpoint = "http://192.168.122.100:8484"
    public static let lanMdnsEndpoint = "http://MX.local:8484"
    public static let loopbackEndpoint = "http://127.0.0.1:8484"
}

public struct KestrelHealth: Codable, Sendable {
    public let status: String
    public let engine: String
    public let bookCount: Int
    public let rssMb: Double?
    public let mode: String?
    public let authEnabled: Bool
    public let serverId: String?
    public let libraryVersion: Int64?
}

public struct KestrelPing: Codable, Sendable {
    public let status: String
    public let serverId: String?
    public let libraryVersion: Int64?
    public let tsMs: Int64?
}

public struct KestrelBook: Codable, Sendable {
    public let id: String
    public let title: String
    public let author: String?
    public let narrator: String?
    public let series: String?
    public let seriesPosition: Double?
    public let releaseYear: Int?
    public let asin: String?
    public let format: String?
    public let durationSec: Int64?
    public let bitrateKbps: Int64?
    public let sampleRateHz: Int64?
    public let fileSizeBytes: Int64?
    public let filePath: String?
    public let coverUrl: String?
    public let description: String?
    public let addedAt: String?
    public let trackCount: Int?
    public let contentEtag: String?
}

public struct KestrelBooksResponse: Codable, Sendable {
    public let libraryVersion: Int64?
    public let books: [KestrelBook]
}

public struct KestrelTracksResponse: Codable, Sendable {
    public let bookId: String
    public let tracks: [KestrelTrack]
}

public struct KestrelChapter: Codable, Sendable {
    public let index: Int
    public let title: String
    public let startSec: Int64
    public let endSec: Int64
}

public struct KestrelChaptersResponse: Codable, Sendable {
    public let bookId: String
    public let chapters: [KestrelChapter]
}

public enum KestrelConnectionStatus: Equatable, Sendable {
    case idle
    case checking
    case connected(engine: String, bookCount: Int, rttMs: Int)
    case authRequired
    case error(String)
}

public enum KestrelBooksFetchResult: Sendable {
    case success(books: [BookSummary], libraryVersion: Int64?)
    case notModified
    case error(String)
}

public enum KestrelURLBuilder {
    public static func cleanEndpoint(_ endpoint: String) -> String {
        var trimmed = endpoint.trimmingCharacters(in: .whitespacesAndNewlines)
        while trimmed.hasSuffix("/") {
            trimmed.removeLast()
        }
        return trimmed
    }

    public static func stripPrefix(_ bookId: String) -> String {
        if bookId.hasPrefix("kestrel-") {
            return String(bookId.dropFirst("kestrel-".count))
        }
        return bookId
    }

    public static func streamURL(
        endpoint: String,
        bookId: String,
        track: Int = 0,
        token: String? = nil
    ) -> URL? {
        let base = cleanEndpoint(endpoint)
        guard !base.isEmpty else { return nil }
        let realId = stripPrefix(bookId)
        var raw = "\(base)/api/v1/books/\(realId)/stream?track=\(track)"
        if let token, !token.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            let encoded = token.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? token
            raw += "&token=\(encoded)"
        }
        return URL(string: raw)
    }

    public static func coverURL(
        endpoint: String,
        bookId: String,
        token: String? = nil
    ) -> URL? {
        let base = cleanEndpoint(endpoint)
        guard !base.isEmpty else { return nil }
        let realId = stripPrefix(bookId)
        var raw = "\(base)/api/v1/books/\(realId)/cover"
        if let token, !token.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            let encoded = token.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? token
            raw += "?token=\(encoded)"
        }
        return URL(string: raw)
    }
}

public enum KestrelPlayheadMath {
    public static func resolveGlobalPosition(
        tracks: [KestrelTrack],
        targetGlobalMs: Int64
    ) -> (trackIndex: Int, trackOffsetMs: Int64) {
        guard !tracks.isEmpty else { return (0, max(0, targetGlobalMs)) }
        var accumulatedMs: Int64 = 0
        for (idx, track) in tracks.enumerated() {
            let trackDurationMs = max(0, track.durationSec * 1000)
            if targetGlobalMs < accumulatedMs + trackDurationMs || idx == tracks.count - 1 {
                let offset = max(0, targetGlobalMs - accumulatedMs)
                return (idx, offset)
            }
            accumulatedMs += trackDurationMs
        }
        return (0, 0)
    }

    public static func accumulatedMs(tracks: [KestrelTrack], beforeTrack trackIndex: Int) -> Int64 {
        let limit = min(max(0, trackIndex), tracks.count)
        var total: Int64 = 0
        for idx in 0..<limit {
            total += max(0, tracks[idx].durationSec * 1000)
        }
        return total
    }

    public static func totalDurationMs(tracks: [KestrelTrack]) -> Int64 {
        tracks.reduce(0) { $0 + max(0, $1.durationSec * 1000) }
    }
}

public final class KestrelClient: Sendable {
    private let session: URLSession
    private let decoder: JSONDecoder

    public init(session: URLSession = .shared) {
        self.session = session
        self.decoder = JSONDecoder()
    }

    public func testConnection(endpoint: String, token: String = "") async -> KestrelConnectionStatus {
        let base = KestrelURLBuilder.cleanEndpoint(endpoint)
        guard !base.isEmpty, let healthURL = URL(string: "\(base)/api/v1/health") else {
            return .error("Invalid endpoint URL")
        }

        let t0 = DispatchTime.now().uptimeNanoseconds
        let health: KestrelHealth
        do {
            var req = URLRequest(url: healthURL)
            req.timeoutInterval = 4.0
            let (data, resp) = try await session.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
                return .error("Health check failed (HTTP \(code))")
            }
            health = try decoder.decode(KestrelHealth.self, from: data)
        } catch {
            return .error(error.localizedDescription)
        }

        let rttMs = Int(max(1, (DispatchTime.now().uptimeNanoseconds - t0) / 1_000_000))

        guard let booksURL = URL(string: "\(base)/api/v1/books") else {
            return .connected(engine: health.engine, bookCount: health.bookCount, rttMs: rttMs)
        }

        do {
            var req = URLRequest(url: booksURL)
            req.timeoutInterval = 5.0
            if !token.isEmpty {
                req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
            }
            let (data, resp) = try await session.data(for: req)
            guard let http = resp as? HTTPURLResponse else {
                return .error("Invalid server response")
            }
            if http.statusCode == 401 || http.statusCode == 403 {
                return .authRequired
            }
            guard (200...299).contains(http.statusCode) else {
                return .error("API returned HTTP \(http.statusCode)")
            }
            let parsed = try? decoder.decode(KestrelBooksResponse.self, from: data)
            let count = parsed?.books.count ?? health.bookCount
            return .connected(engine: health.engine, bookCount: count, rttMs: rttMs)
        } catch {
            return .error(error.localizedDescription)
        }
    }

    public func fetchBooks(
        endpoint: String,
        token: String = "",
        knownLibraryVersion: Int64? = nil
    ) async -> KestrelBooksFetchResult {
        let base = KestrelURLBuilder.cleanEndpoint(endpoint)
        guard !base.isEmpty, let url = URL(string: "\(base)/api/v1/books") else {
            return .error("Invalid endpoint URL")
        }

        var req = URLRequest(url: url)
        req.timeoutInterval = 10.0
        if !token.isEmpty {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        if let knownLibraryVersion, knownLibraryVersion > 0 {
            req.setValue("\"v\(knownLibraryVersion)\"", forHTTPHeaderField: "If-None-Match")
        }

        do {
            let (data, resp) = try await session.data(for: req)
            guard let http = resp as? HTTPURLResponse else {
                return .error("Invalid response")
            }
            if http.statusCode == 304 {
                return .notModified
            }
            guard (200...299).contains(http.statusCode) else {
                return .error("HTTP \(http.statusCode)")
            }
            let parsed = try decoder.decode(KestrelBooksResponse.self, from: data)
            let books = parsed.books.map { mapBook($0, endpoint: base, token: token) }
            return .success(books: books, libraryVersion: parsed.libraryVersion)
        } catch {
            return .error(error.localizedDescription)
        }
    }

    public func fetchTracks(endpoint: String, token: String = "", bookId: String) async -> [KestrelTrack] {
        let base = KestrelURLBuilder.cleanEndpoint(endpoint)
        let realId = KestrelURLBuilder.stripPrefix(bookId)
        guard !base.isEmpty, let url = URL(string: "\(base)/api/v1/books/\(realId)/tracks") else {
            return []
        }
        var req = URLRequest(url: url)
        req.timeoutInterval = 8.0
        if !token.isEmpty {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        do {
            let (data, resp) = try await session.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                return []
            }
            return try decoder.decode(KestrelTracksResponse.self, from: data).tracks
        } catch {
            return []
        }
    }

    public func fetchChapters(endpoint: String, token: String = "", bookId: String) async -> [Chapter] {
        let base = KestrelURLBuilder.cleanEndpoint(endpoint)
        let realId = KestrelURLBuilder.stripPrefix(bookId)
        guard !base.isEmpty, let url = URL(string: "\(base)/api/v1/books/\(realId)/chapters") else {
            return []
        }
        var req = URLRequest(url: url)
        req.timeoutInterval = 8.0
        if !token.isEmpty {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        do {
            let (data, resp) = try await session.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                return []
            }
            let parsed = try decoder.decode(KestrelChaptersResponse.self, from: data)
            return parsed.chapters.map { ch in
                Chapter(
                    id: "kestrel-chap-\(realId)-\(ch.index)",
                    bookId: bookId,
                    title: ch.title.isEmpty ? "Chapter \(ch.index + 1)" : ch.title,
                    startMs: ch.startSec * 1000,
                    endMs: ch.endSec * 1000,
                    index: ch.index
                )
            }
        } catch {
            return []
        }
    }

    public func fetchStreamIndex(
        endpoint: String,
        token: String = "",
        bookId: String,
        trackIndex: Int
    ) async -> ServerStreamIndexManifest? {
        let base = KestrelURLBuilder.cleanEndpoint(endpoint)
        let realId = KestrelURLBuilder.stripPrefix(bookId)
        guard !base.isEmpty else { return nil }
        var raw = "\(base)/api/v1/books/\(realId)/stream-index?track=\(trackIndex)"
        if !token.isEmpty {
            let encoded = token.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? token
            raw += "&token=\(encoded)"
        }
        guard let url = URL(string: raw) else { return nil }
        var req = URLRequest(url: url)
        req.timeoutInterval = 8.0
        if !token.isEmpty {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        do {
            let (data, resp) = try await session.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                return nil
            }
            return try decoder.decode(ServerStreamIndexManifest.self, from: data)
        } catch {
            return nil
        }
    }

    /// Probes candidate Kestrel endpoints in parallel and returns the fastest reachable URL.
    public func resolveBestEndpoint(preferred: String) async -> String? {
        let rawCandidates = [
            KestrelURLBuilder.cleanEndpoint(preferred),
            KestrelDefaults.defaultEndpoint,
            KestrelDefaults.fallbackTailscaleEndpoint,
            KestrelDefaults.lanMdnsEndpoint,
            KestrelDefaults.vmEndpoint,
            KestrelDefaults.loopbackEndpoint,
        ]
        var seen = Set<String>()
        let candidates = rawCandidates.filter { !$0.isEmpty && seen.insert($0).inserted }

        return await withTaskGroup(of: (String, Int)?.self) { group in
            for endpoint in candidates {
                group.addTask {
                    guard let url = URL(string: "\(endpoint)/api/v1/ping") else { return nil }
                    var req = URLRequest(url: url)
                    req.timeoutInterval = 1.8
                    let t0 = DispatchTime.now().uptimeNanoseconds
                    do {
                        let (_, resp) = try await self.session.data(for: req)
                        if let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) {
                            let rtt = Int((DispatchTime.now().uptimeNanoseconds - t0) / 1_000_000)
                            return (endpoint, rtt)
                        }
                    } catch {
                        // Fallback to /health for older Kestrel servers
                        if let hUrl = URL(string: "\(endpoint)/api/v1/health") {
                            var hReq = URLRequest(url: hUrl)
                            hReq.timeoutInterval = 1.8
                            if let (_, hResp) = try? await self.session.data(for: hReq),
                               let hHttp = hResp as? HTTPURLResponse,
                               (200...299).contains(hHttp.statusCode) {
                                let rtt = Int((DispatchTime.now().uptimeNanoseconds - t0) / 1_000_000)
                                return (endpoint, rtt)
                            }
                        }
                    }
                    return nil
                }
            }

            var best: (String, Int)?
            for await result in group {
                guard let hit = result else { continue }
                if hit.0 == KestrelURLBuilder.cleanEndpoint(preferred) {
                    return hit.0
                }
                if best == nil || hit.1 < best!.1 {
                    best = hit
                }
            }
            return best?.0
        }
    }

    public func mapBook(_ book: KestrelBook, endpoint: String, token: String?) -> BookSummary {
        let bookId = "kestrel-\(book.id)"
        let streamUrl = KestrelURLBuilder.streamURL(endpoint: endpoint, bookId: book.id, track: 0, token: token)?.absoluteString
        let coverUrl = KestrelURLBuilder.coverURL(endpoint: endpoint, bookId: book.id, token: token)?.absoluteString
        return BookSummary(
            id: bookId,
            title: book.title,
            author: (book.author?.isEmpty == false) ? book.author : nil,
            narrator: (book.narrator?.isEmpty == false) ? book.narrator : nil,
            series: book.series,
            seriesPosition: book.seriesPosition,
            durationMs: (book.durationSec ?? 0) * 1000,
            format: book.format ?? "m4b",
            bitrateKbps: book.bitrateKbps,
            sampleRateHz: book.sampleRateHz,
            coverUrl: coverUrl,
            streamUrl: streamUrl,
            fileSizeBytes: book.fileSizeBytes ?? 0,
            description: book.description,
            year: book.releaseYear.map { String($0) },
            trackCount: book.trackCount ?? 1,
            addedAtMs: parseISO8601Ms(book.addedAt),
            isLocal: false
        )
    }

    private func parseISO8601Ms(_ raw: String?) -> Int64 {
        guard let raw, !raw.isEmpty else {
            return Int64(Date().timeIntervalSince1970 * 1000)
        }
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = formatter.date(from: raw) {
            return Int64(date.timeIntervalSince1970 * 1000)
        }
        formatter.formatOptions = [.withInternetDateTime]
        if let date = formatter.date(from: raw) {
            return Int64(date.timeIntervalSince1970 * 1000)
        }
        return Int64(Date().timeIntervalSince1970 * 1000)
    }
}
