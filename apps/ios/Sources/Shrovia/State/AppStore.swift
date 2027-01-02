import AVFoundation
import Foundation
import Observation
import ShroviaCore

public enum LibrarySortOrder: String, CaseIterable, Identifiable, Sendable {
    case recent = "Recent"
    case title = "Title"
    case author = "Author"
    case duration = "Duration"

    public var id: String { rawValue }
}

@MainActor
@Observable
public final class AppStore {
    public var selectedTab: AppTab = .home
    public var books: [BookSummary] = []
    public var localBooks: [BookSummary] = []
    public var resumes: [String: PlaybackResume] = [:]
    public var favoriteSeries: Set<String> = []
    public var searchQuery: String = ""
    public var sortOrder: LibrarySortOrder = .recent
    public var isSyncing: Bool = false
    public var syncMessage: String?

    public var kestrelEndpoint: String
    public var kestrelToken: String
    public var connectionStatus: KestrelConnectionStatus = .idle

    public var themePreset: ShroviaThemePreset {
        didSet {
            persistence.themePresetRaw = themePreset.rawValue
            ShroviaColors.activePreset = themePreset
        }
    }
    public var skipForwardSec: Int {
        didSet { persistence.skipForwardSec = skipForwardSec }
    }
    public var skipBackwardSec: Int {
        didSet { persistence.skipBackwardSec = skipBackwardSec }
    }
    public var smartRewindEnabled: Bool {
        didSet { persistence.smartRewindEnabled = smartRewindEnabled }
    }

    public let client: KestrelClient
    public let persistence: PlaybackPersistence
    public let downloads: BookDownloadManager
    public let audio: AudioEngine

    public init(
        client: KestrelClient = KestrelClient(),
        persistence: PlaybackPersistence = PlaybackPersistence()
    ) {
        self.client = client
        self.persistence = persistence
        let downloads = BookDownloadManager(client: client, persistence: persistence)
        self.downloads = downloads
        self.audio = AudioEngine(client: client, persistence: persistence, downloads: downloads)
        self.kestrelEndpoint = persistence.kestrelEndpoint
        self.kestrelToken = persistence.kestrelToken
        let initialPreset = ShroviaThemePreset(rawValue: persistence.themePresetRaw) ?? .moonlitKingdom
        self.themePreset = initialPreset
        ShroviaColors.activePreset = initialPreset
        self.skipForwardSec = persistence.skipForwardSec
        self.skipBackwardSec = persistence.skipBackwardSec
        self.smartRewindEnabled = persistence.smartRewindEnabled
        self.favoriteSeries = persistence.loadFavoriteSeries()
        self.localBooks = persistence.loadLocalBooks()
        self.books = persistence.loadCachedBooks() + self.localBooks
        self.resumes = persistence.loadResumes()
    }

    public var filteredBooks: [BookSummary] {
        let query = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let base = query.isEmpty ? books : books.filter { book in
            book.title.lowercased().contains(query) ||
            (book.author?.lowercased().contains(query) ?? false) ||
            (book.series?.lowercased().contains(query) ?? false)
        }

        switch sortOrder {
        case .recent:
            return base.sorted { $0.addedAtMs > $1.addedAtMs }
        case .title:
            return base.sorted { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
        case .author:
            return base.sorted { $0.displayAuthor.localizedCaseInsensitiveCompare($1.displayAuthor) == .orderedAscending }
        case .duration:
            return base.sorted { $0.durationMs > $1.durationMs }
        }
    }

    public var continueListeningBooks: [BookSummary] {
        let sortedResumes = resumes.values
            .filter { $0.positionMs > 0 }
            .sorted { $0.updatedAtMs > $1.updatedAtMs }
        var result: [BookSummary] = []
        for resume in sortedResumes {
            if let book = books.first(where: { $0.id == resume.bookId }) {
                result.append(book)
            }
        }
        return result
    }

    public var recentlyAddedBooks: [BookSummary] {
        Array(books.sorted { $0.addedAtMs > $1.addedAtMs }.prefix(10))
    }

    public func refreshResumes() {
        resumes = persistence.loadResumes()
    }

    public func saveKestrelSettings() {
        persistence.kestrelEndpoint = KestrelURLBuilder.cleanEndpoint(kestrelEndpoint)
        persistence.kestrelToken = kestrelToken.trimmingCharacters(in: .whitespacesAndNewlines)
        kestrelEndpoint = persistence.kestrelEndpoint
        kestrelToken = persistence.kestrelToken
    }

    public func testAndSyncKestrel() async {
        saveKestrelSettings()
        connectionStatus = .checking
        let status = await client.testConnection(endpoint: kestrelEndpoint, token: kestrelToken)
        connectionStatus = status
        if case .connected = status {
            await syncLibrary(force: true)
        }
    }

    public func syncLibrary(force: Bool = false) async {
        guard !isSyncing else { return }
        isSyncing = true
        defer { isSyncing = false }

        let knownVersion = force ? nil : persistence.libraryVersion
        let result = await client.fetchBooks(
            endpoint: kestrelEndpoint,
            token: kestrelToken,
            knownLibraryVersion: knownVersion
        )

        switch result {
        case .success(let fetched, let version):
            self.books = fetched + localBooks
            persistence.saveCachedBooks(fetched)
            if let version {
                persistence.libraryVersion = version
            }
            syncMessage = "Synced \(fetched.count) books"
            if case .idle = connectionStatus {
                connectionStatus = .connected(engine: "kestrel", bookCount: fetched.count, rttMs: 0)
            }
        case .notModified:
            syncMessage = "Library up to date"
        case .error(let err):
            // Auto-failover across Tailscale / LAN / Local VM endpoints
            if let best = await client.resolveBestEndpoint(preferred: kestrelEndpoint), best != kestrelEndpoint {
                kestrelEndpoint = best
                persistence.kestrelEndpoint = best
                let retry = await client.fetchBooks(endpoint: best, token: kestrelToken, knownLibraryVersion: nil)
                if case .success(let fetched, let version) = retry {
                    self.books = fetched + localBooks
                    persistence.saveCachedBooks(fetched)
                    if let version { persistence.libraryVersion = version }
                    syncMessage = "Synced \(fetched.count) books (auto-routed)"
                    connectionStatus = .connected(engine: "kestrel", bookCount: fetched.count, rttMs: 0)
                    refreshResumes()
                    return
                }
            }
            syncMessage = err
        }
        refreshResumes()
    }

    public func toggleFavoriteSeries(_ name: String) {
        if favoriteSeries.contains(name) {
            favoriteSeries.remove(name)
        } else {
            favoriteSeries.insert(name)
        }
        persistence.saveFavoriteSeries(favoriteSeries)
    }

    public func importLocalAudioFiles(_ urls: [URL]) async {
        let fm = FileManager.default
        let docs = fm.urls(for: .documentDirectory, in: .userDomainMask).first ?? fm.temporaryDirectory
        let localDir = docs.appendingPathComponent("local_books", isDirectory: true)
        try? fm.createDirectory(at: localDir, withIntermediateDirectories: true)

        var added: [BookSummary] = []
        for sourceURL in urls {
            let scoped = sourceURL.startAccessingSecurityScopedResource()
            defer { if scoped { sourceURL.stopAccessingSecurityScopedResource() } }

            let destURL = localDir.appendingPathComponent(sourceURL.lastPathComponent)
            if fm.fileExists(atPath: destURL.path) {
                try? fm.removeItem(at: destURL)
            }
            do {
                try fm.copyItem(at: sourceURL, to: destURL)
                let asset = AVURLAsset(url: destURL)
                let dur = (try? await asset.load(.duration)) ?? .zero
                let durMs = Int64(max(0, CMTimeGetSeconds(dur) * 1000))
                let attrs = try? fm.attributesOfItem(atPath: destURL.path)
                let sizeBytes = (attrs?[.size] as? NSNumber)?.int64Value ?? 0
                let title = destURL.deletingPathExtension().lastPathComponent
                let ext = destURL.pathExtension.lowercased()

                let book = BookSummary(
                    id: "local-\(destURL.lastPathComponent)",
                    title: title,
                    author: "Local File",
                    durationMs: durMs,
                    format: ext.isEmpty ? "m4b" : ext,
                    streamUrl: destURL.absoluteString,
                    fileSizeBytes: sizeBytes,
                    addedAtMs: Int64(Date().timeIntervalSince1970 * 1000),
                    isLocal: true
                )
                added.append(book)
            } catch {
                continue
            }
        }

        if !added.isEmpty {
            let existingIds = Set(added.map(\.id))
            localBooks.removeAll { existingIds.contains($0.id) }
            localBooks.append(contentsOf: added)
            persistence.saveLocalBooks(localBooks)
            let remoteBooks = books.filter { !$0.isLocal }
            books = remoteBooks + localBooks
        }
    }

    public func removeLocalBook(_ bookId: String) {
        if let book = localBooks.first(where: { $0.id == bookId }),
           let path = book.streamUrl,
           let url = URL(string: path) {
            try? FileManager.default.removeItem(at: url)
        }
        localBooks.removeAll { $0.id == bookId }
        persistence.saveLocalBooks(localBooks)
        books.removeAll { $0.id == bookId }
    }

    public func playBook(_ book: BookSummary, resumeMs: Int64? = nil) async {
        selectedTab = .player
        await audio.loadAndPlay(
            book: book,
            endpoint: kestrelEndpoint,
            token: kestrelToken,
            resumeMs: resumeMs,
            autoPlay: true
        )
        refreshResumes()
    }
}
