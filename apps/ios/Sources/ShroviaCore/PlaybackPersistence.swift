import Foundation

public final class PlaybackPersistence: @unchecked Sendable {
    private let defaults: UserDefaults
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    private enum Keys {
        static let kestrelEndpoint = "shrovia.kestrel.endpoint"
        static let kestrelToken = "shrovia.kestrel.token"
        static let libraryVersion = "shrovia.kestrel.libraryVersion"
        static let cachedBooks = "shrovia.catalog.books"
        static let resumes = "shrovia.playback.resumes"
        static let bookmarks = "shrovia.playback.bookmarks"
        static let lastBookId = "shrovia.playback.lastBookId"
        static let skipForwardSec = "shrovia.settings.skipForwardSec"
        static let skipBackwardSec = "shrovia.settings.skipBackwardSec"
        static let defaultSpeed = "shrovia.settings.defaultSpeed"
        static let smartRewind = "shrovia.settings.smartRewind"
        static let themePreset = "shrovia.settings.themePreset"
        static let favoriteSeries = "shrovia.library.favoriteSeries"
        static let localBooks = "shrovia.library.localBooks"
    }

    public init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    public var kestrelEndpoint: String {
        get { defaults.string(forKey: Keys.kestrelEndpoint) ?? KestrelDefaults.defaultEndpoint }
        set { defaults.set(newValue, forKey: Keys.kestrelEndpoint) }
    }

    public var kestrelToken: String {
        get { defaults.string(forKey: Keys.kestrelToken) ?? "" }
        set { defaults.set(newValue, forKey: Keys.kestrelToken) }
    }

    public var libraryVersion: Int64? {
        get {
            let val = defaults.integer(forKey: Keys.libraryVersion)
            return val > 0 ? Int64(val) : nil
        }
        set {
            defaults.set(Int(newValue ?? 0), forKey: Keys.libraryVersion)
        }
    }

    public var lastBookId: String? {
        get { defaults.string(forKey: Keys.lastBookId) }
        set { defaults.set(newValue, forKey: Keys.lastBookId) }
    }

    public var skipForwardSec: Int {
        get {
            let v = defaults.integer(forKey: Keys.skipForwardSec)
            return v > 0 ? v : 30
        }
        set { defaults.set(newValue, forKey: Keys.skipForwardSec) }
    }

    public var skipBackwardSec: Int {
        get {
            let v = defaults.integer(forKey: Keys.skipBackwardSec)
            return v > 0 ? v : 15
        }
        set { defaults.set(newValue, forKey: Keys.skipBackwardSec) }
    }

    public var defaultSpeed: Double {
        get {
            let v = defaults.double(forKey: Keys.defaultSpeed)
            return v > 0 ? v : 1.0
        }
        set { defaults.set(newValue, forKey: Keys.defaultSpeed) }
    }

    public var smartRewindEnabled: Bool {
        get {
            if defaults.object(forKey: Keys.smartRewind) == nil { return true }
            return defaults.bool(forKey: Keys.smartRewind)
        }
        set { defaults.set(newValue, forKey: Keys.smartRewind) }
    }

    public var themePresetRaw: String {
        get { defaults.string(forKey: Keys.themePreset) ?? "moonlitKingdom" }
        set { defaults.set(newValue, forKey: Keys.themePreset) }
    }

    public func loadFavoriteSeries() -> Set<String> {
        let arr = defaults.stringArray(forKey: Keys.favoriteSeries) ?? []
        return Set(arr)
    }

    public func saveFavoriteSeries(_ set: Set<String>) {
        defaults.set(Array(set).sorted(), forKey: Keys.favoriteSeries)
    }

    public func loadLocalBooks() -> [BookSummary] {
        guard let data = defaults.data(forKey: Keys.localBooks),
              let books = try? decoder.decode([BookSummary].self, from: data) else {
            return []
        }
        return books
    }

    public func saveLocalBooks(_ books: [BookSummary]) {
        if let data = try? encoder.encode(books) {
            defaults.set(data, forKey: Keys.localBooks)
        }
    }

    public func loadCachedBooks() -> [BookSummary] {
        guard let data = defaults.data(forKey: Keys.cachedBooks),
              let books = try? decoder.decode([BookSummary].self, from: data) else {
            return []
        }
        return books
    }

    public func saveCachedBooks(_ books: [BookSummary]) {
        if let data = try? encoder.encode(books) {
            defaults.set(data, forKey: Keys.cachedBooks)
        }
    }

    public func loadResumes() -> [String: PlaybackResume] {
        guard let data = defaults.data(forKey: Keys.resumes),
              let map = try? decoder.decode([String: PlaybackResume].self, from: data) else {
            return [:]
        }
        return map
    }

    public func saveResume(_ resume: PlaybackResume) {
        var map = loadResumes()
        map[resume.bookId] = resume
        if let data = try? encoder.encode(map) {
            defaults.set(data, forKey: Keys.resumes)
        }
    }

    public func loadBookmarks(for bookId: String) -> [Bookmark] {
        guard let data = defaults.data(forKey: Keys.bookmarks),
              let all = try? decoder.decode([String: [Bookmark]].self, from: data) else {
            return []
        }
        return all[bookId] ?? []
    }

    public func addBookmark(_ bookmark: Bookmark) {
        var all: [String: [Bookmark]] = [:]
        if let data = defaults.data(forKey: Keys.bookmarks),
           let decoded = try? decoder.decode([String: [Bookmark]].self, from: data) {
            all = decoded
        }
        var list = all[bookmark.bookId] ?? []
        list.insert(bookmark, at: 0)
        all[bookmark.bookId] = list
        if let data = try? encoder.encode(all) {
            defaults.set(data, forKey: Keys.bookmarks)
        }
    }

    public func removeBookmark(id: String, bookId: String) {
        guard let data = defaults.data(forKey: Keys.bookmarks),
              var all = try? decoder.decode([String: [Bookmark]].self, from: data) else {
            return
        }
        all[bookId]?.removeAll { $0.id == id }
        if let updated = try? encoder.encode(all) {
            defaults.set(updated, forKey: Keys.bookmarks)
        }
    }
}
