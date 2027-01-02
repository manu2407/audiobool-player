import Foundation

public enum AppTab: String, CaseIterable, Identifiable, Sendable {
    case home = "Home"
    case library = "Library"
    case player = "Player"
    case settings = "Settings"

    public var id: String { rawValue }

    public var systemImage: String {
        switch self {
        case .home: return "house"
        case .library: return "books.vertical"
        case .player: return "headphones"
        case .settings: return "gearshape"
        }
    }

    public var selectedSystemImage: String {
        switch self {
        case .home: return "house.fill"
        case .library: return "books.vertical.fill"
        case .player: return "headphones"
        case .settings: return "gearshape.fill"
        }
    }
}

public struct BookSummary: Identifiable, Codable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let author: String?
    public let narrator: String?
    public let series: String?
    public let seriesPosition: Double?
    public let durationMs: Int64
    public let format: String
    public let bitrateKbps: Int64?
    public let sampleRateHz: Int64?
    public let coverUrl: String?
    public let streamUrl: String?
    public let fileSizeBytes: Int64
    public let description: String?
    public let year: String?
    public let trackCount: Int
    public let addedAtMs: Int64
    public let isLocal: Bool

    public init(
        id: String,
        title: String,
        author: String? = nil,
        narrator: String? = nil,
        series: String? = nil,
        seriesPosition: Double? = nil,
        durationMs: Int64 = 0,
        format: String = "m4b",
        bitrateKbps: Int64? = nil,
        sampleRateHz: Int64? = nil,
        coverUrl: String? = nil,
        streamUrl: String? = nil,
        fileSizeBytes: Int64 = 0,
        description: String? = nil,
        year: String? = nil,
        trackCount: Int = 1,
        addedAtMs: Int64 = 0,
        isLocal: Bool = false
    ) {
        self.id = id
        self.title = title
        self.author = author
        self.narrator = narrator
        self.series = series
        self.seriesPosition = seriesPosition
        self.durationMs = durationMs
        self.format = format
        self.bitrateKbps = bitrateKbps
        self.sampleRateHz = sampleRateHz
        self.coverUrl = coverUrl
        self.streamUrl = streamUrl
        self.fileSizeBytes = fileSizeBytes
        self.description = description
        self.year = year
        self.trackCount = trackCount
        self.addedAtMs = addedAtMs
        self.isLocal = isLocal
    }

    public var displayAuthor: String {
        if let author, !author.isEmpty { return author }
        return "Unknown Author"
    }

    public var monogram: String {
        let words = title.split(separator: " ").prefix(2)
        let chars = words.compactMap { $0.first }
        return chars.isEmpty ? "S" : String(chars).uppercased()
    }
}

public struct Chapter: Identifiable, Codable, Hashable, Sendable {
    public let id: String
    public let bookId: String
    public let title: String
    public let startMs: Int64
    public let endMs: Int64
    public let index: Int

    public init(
        id: String,
        bookId: String,
        title: String,
        startMs: Int64,
        endMs: Int64,
        index: Int
    ) {
        self.id = id
        self.bookId = bookId
        self.title = title
        self.startMs = startMs
        self.endMs = endMs
        self.index = index
    }

    public var durationMs: Int64 {
        max(0, endMs - startMs)
    }
}

public struct KestrelTrack: Codable, Hashable, Sendable {
    public let index: Int
    public let path: String
    public let format: String
    public let sizeBytes: Int64
    public let durationSec: Int64
    public let mtimeSec: Int64
    public let contentEtag: String?

    public init(
        index: Int = 0,
        path: String = "",
        format: String = "",
        sizeBytes: Int64 = 0,
        durationSec: Int64 = 0,
        mtimeSec: Int64 = 0,
        contentEtag: String? = nil
    ) {
        self.index = index
        self.path = path
        self.format = format
        self.sizeBytes = sizeBytes
        self.durationSec = durationSec
        self.mtimeSec = mtimeSec
        self.contentEtag = contentEtag
    }
}

public struct Bookmark: Identifiable, Codable, Hashable, Sendable {
    public let id: String
    public let bookId: String
    public let positionMs: Int64
    public let title: String
    public let note: String?
    public let createdAtMs: Int64

    public init(
        id: String = UUID().uuidString,
        bookId: String,
        positionMs: Int64,
        title: String,
        note: String? = nil,
        createdAtMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        self.id = id
        self.bookId = bookId
        self.positionMs = positionMs
        self.title = title
        self.note = note
        self.createdAtMs = createdAtMs
    }
}

public struct PlaybackResume: Codable, Hashable, Sendable {
    public let bookId: String
    public let positionMs: Int64
    public let durationMs: Int64
    public let speed: Double
    public let updatedAtMs: Int64
    public let title: String
    public let author: String?
    public let coverUrl: String?

    public init(
        bookId: String,
        positionMs: Int64,
        durationMs: Int64,
        speed: Double = 1.0,
        updatedAtMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        title: String,
        author: String? = nil,
        coverUrl: String? = nil
    ) {
        self.bookId = bookId
        self.positionMs = positionMs
        self.durationMs = durationMs
        self.speed = speed
        self.updatedAtMs = updatedAtMs
        self.title = title
        self.author = author
        self.coverUrl = coverUrl
    }

    public var progress: Double {
        guard durationMs > 0 else { return 0 }
        return min(1.0, max(0.0, Double(positionMs) / Double(durationMs)))
    }
}

public enum SleepTimerOption: Hashable, Sendable {
    case off
    case minutes(Int)
    case endOfChapter

    public var label: String {
        switch self {
        case .off: return "Off"
        case .minutes(let m): return "\(m)m"
        case .endOfChapter: return "End of Chapter"
        }
    }
}
