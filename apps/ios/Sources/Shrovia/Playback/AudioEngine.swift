import AVFoundation
import Foundation
import MediaPlayer
import Observation
import ShroviaCore

@MainActor
@Observable
public final class AudioEngine {
    public private(set) var currentBook: BookSummary?
    public private(set) var chapters: [Chapter] = []
    public private(set) var tracks: [KestrelTrack] = []
    public private(set) var bookmarks: [Bookmark] = []

    public private(set) var isPlaying: Bool = false
    public private(set) var isBuffering: Bool = false
    public private(set) var positionMs: Int64 = 0
    public private(set) var durationMs: Int64 = 0
    public private(set) var currentTrackIndex: Int = 0
    public private(set) var playbackSpeed: Double = 1.0
    public private(set) var bufferedAheadSec: Int = 0
    public private(set) var isPlayingOfflineCopy: Bool = false
    public private(set) var rollingSegments: [RollingSegment] = []
    public private(set) var segmentSummary: String?
    public private(set) var errorMessage: String?

    public private(set) var sleepTimer: SleepTimerOption = .off
    public private(set) var sleepRemainingSec: Int?

    private let client: KestrelClient
    private let persistence: PlaybackPersistence
    private let downloads: BookDownloadManager

    private var player: AVPlayer?
    private var timeObserver: Any?
    private var endObserver: NSObjectProtocol?
    private var sleepTask: Task<Void, Never>?
    private var segmentFetchTask: Task<Void, Never>?
    private var lastPausedAt: Date?
    private var lastSavedAt: Date = .distantPast

    public init(
        client: KestrelClient,
        persistence: PlaybackPersistence,
        downloads: BookDownloadManager? = nil
    ) {
        self.client = client
        self.persistence = persistence
        self.downloads = downloads ?? BookDownloadManager(client: client, persistence: persistence)
        self.playbackSpeed = persistence.defaultSpeed
        configureAudioSession()
        configureRemoteCommands()
    }

    public var currentChapter: Chapter? {
        chapters.first { positionMs >= $0.startMs && positionMs < $0.endMs } ?? chapters.last(where: { positionMs >= $0.startMs })
    }

    public var progress: Double {
        guard durationMs > 0 else { return 0 }
        return min(1.0, max(0.0, Double(positionMs) / Double(durationMs)))
    }

    public func loadAndPlay(
        book: BookSummary,
        endpoint: String,
        token: String,
        resumeMs: Int64? = nil,
        autoPlay: Bool = true
    ) async {
        errorMessage = nil
        isBuffering = true
        currentBook = book
        durationMs = max(0, book.durationMs)
        bookmarks = persistence.loadBookmarks(for: book.id)

        async let fetchedTracks = client.fetchTracks(endpoint: endpoint, token: token, bookId: book.id)
        async let fetchedChapters = client.fetchChapters(endpoint: endpoint, token: token, bookId: book.id)

        let loadedTracks = await fetchedTracks
        let loadedChapters = await fetchedChapters

        self.tracks = loadedTracks
        self.chapters = loadedChapters

        if !loadedTracks.isEmpty {
            let total = KestrelPlayheadMath.totalDurationMs(tracks: loadedTracks)
            if total > 0 {
                self.durationMs = total
            }
        }

        let targetMs = resumeMs ?? persistence.loadResumes()[book.id]?.positionMs ?? 0
        await playTrack(
            atGlobalMs: targetMs,
            book: book,
            endpoint: endpoint,
            token: token,
            autoPlay: autoPlay
        )
    }

    public func togglePlayPause() {
        guard let player else { return }
        if isPlaying {
            player.pause()
            isPlaying = false
            lastPausedAt = Date()
            saveResume(force: true)
            updateNowPlaying()
        } else {
            if persistence.smartRewindEnabled, let pausedAt = lastPausedAt, Date().timeIntervalSince(pausedAt) >= 15 {
                let rewound = max(0, positionMs - 4_000)
                seek(toGlobalMs: rewound)
            }
            lastPausedAt = nil
            player.rate = Float(playbackSpeed)
            isPlaying = true
            updateNowPlaying()
        }
    }

    public func seek(toGlobalMs targetMs: Int64) {
        let clamped = min(max(0, targetMs), max(0, durationMs))
        positionMs = clamped

        if tracks.isEmpty {
            let cmTime = CMTime(value: clamped, timescale: 1000)
            player?.seek(to: cmTime, toleranceBefore: .zero, toleranceAfter: .zero)
            saveResume(force: true)
            updateNowPlaying()
            return
        }

        let (trackIdx, offsetMs) = KestrelPlayheadMath.resolveGlobalPosition(tracks: tracks, targetGlobalMs: clamped)
        if trackIdx == currentTrackIndex {
            let cmTime = CMTime(value: offsetMs, timescale: 1000)
            player?.seek(to: cmTime, toleranceBefore: .zero, toleranceAfter: .zero)
            saveResume(force: true)
            updateNowPlaying()
        } else if let book = currentBook {
            let endpoint = persistence.kestrelEndpoint
            let token = persistence.kestrelToken
            let wasPlaying = isPlaying
            Task {
                await playTrack(atGlobalMs: clamped, book: book, endpoint: endpoint, token: token, autoPlay: wasPlaying)
            }
        }
    }

    public func skipForward() {
        seek(toGlobalMs: positionMs + Int64(persistence.skipForwardSec) * 1000)
    }

    public func skipBackward() {
        seek(toGlobalMs: positionMs - Int64(persistence.skipBackwardSec) * 1000)
    }

    public func setSpeed(_ speed: Double) {
        let clamped = min(3.0, max(0.5, speed))
        playbackSpeed = clamped
        persistence.defaultSpeed = clamped
        if isPlaying {
            player?.rate = Float(clamped)
        }
        saveResume(force: true)
        updateNowPlaying()
    }

    public func jumpToChapter(_ chapter: Chapter) {
        seek(toGlobalMs: chapter.startMs)
    }

    public func previousChapter() {
        guard !chapters.isEmpty else {
            seek(toGlobalMs: 0)
            return
        }
        if let current = currentChapter {
            // If more than 3s into current chapter, restart it; else go to previous
            if positionMs - current.startMs > 3_000 {
                seek(toGlobalMs: current.startMs)
                return
            }
            if let idx = chapters.firstIndex(where: { $0.id == current.id }), idx > 0 {
                seek(toGlobalMs: chapters[idx - 1].startMs)
                return
            }
        }
        seek(toGlobalMs: 0)
    }

    public func nextChapter() {
        guard !chapters.isEmpty else { return }
        if let current = currentChapter,
           let idx = chapters.firstIndex(where: { $0.id == current.id }),
           idx + 1 < chapters.count {
            seek(toGlobalMs: chapters[idx + 1].startMs)
        }
    }

    public func addBookmarkAtCurrentPosition(note: String? = nil) {
        guard let book = currentBook else { return }
        let title = currentChapter?.title ?? "Bookmark at \(TimeFormat.clock(ms: positionMs))"
        let bookmark = Bookmark(bookId: book.id, positionMs: positionMs, title: title, note: note)
        persistence.addBookmark(bookmark)
        bookmarks = persistence.loadBookmarks(for: book.id)
    }

    public func removeBookmark(_ bookmark: Bookmark) {
        guard let book = currentBook else { return }
        persistence.removeBookmark(id: bookmark.id, bookId: book.id)
        bookmarks = persistence.loadBookmarks(for: book.id)
    }

    public func setSleepTimer(_ option: SleepTimerOption) {
        sleepTask?.cancel()
        sleepTask = nil
        sleepTimer = option

        switch option {
        case .off:
            sleepRemainingSec = nil
        case .minutes(let mins):
            sleepRemainingSec = mins * 60
            sleepTask = Task { [weak self] in
                while let self, let remaining = self.sleepRemainingSec, remaining > 0 {
                    try? await Task.sleep(for: .seconds(1))
                    if Task.isCancelled { return }
                    if self.isPlaying {
                        let next = remaining - 1
                        self.sleepRemainingSec = next
                        if next <= 0 {
                            self.pauseForSleepTimer()
                            return
                        }
                    }
                }
            }
        case .endOfChapter:
            sleepRemainingSec = nil
        }
    }

    private func pauseForSleepTimer() {
        if isPlaying {
            togglePlayPause()
        }
        sleepTimer = .off
        sleepRemainingSec = nil
    }

    private func playTrack(
        atGlobalMs globalMs: Int64,
        book: BookSummary,
        endpoint: String,
        token: String,
        autoPlay: Bool
    ) async {
        let resolved = KestrelPlayheadMath.resolveGlobalPosition(tracks: tracks, targetGlobalMs: globalMs)
        currentTrackIndex = resolved.trackIndex
        positionMs = globalMs
        segmentFetchTask?.cancel()
        rollingSegments = []
        segmentSummary = nil

        let localURL: URL? = {
            if book.isLocal, let path = book.streamUrl {
                return path.hasPrefix("file://") ? URL(string: path) : URL(fileURLWithPath: path)
            }
            return downloads.localTrackURL(bookId: book.id, trackIndex: resolved.trackIndex, format: book.format)
        }()
        isPlayingOfflineCopy = localURL != nil

        let playbackURL: URL
        if let localURL {
            playbackURL = localURL
            segmentSummary = "Offline"
        } else if let streamURL = KestrelURLBuilder.streamURL(
            endpoint: endpoint,
            bookId: book.id,
            track: resolved.trackIndex,
            token: token
        ) {
            playbackURL = streamURL
        } else {
            errorMessage = "Invalid Kestrel stream URL"
            isBuffering = false
            return
        }

        cleanupObservers()

        let item = AVPlayerItem(url: playbackURL)
        item.preferredForwardBufferDuration = localURL != nil ? 10 : 120
        let avPlayer = AVPlayer(playerItem: item)
        avPlayer.automaticallyWaitsToMinimizeStalling = true
        self.player = avPlayer

        if resolved.trackOffsetMs > 0 {
            let seekTime = CMTime(value: resolved.trackOffsetMs, timescale: 1000)
            await avPlayer.seek(to: seekTime, toleranceBefore: .zero, toleranceAfter: .zero)
        }

        attachObservers(to: avPlayer, item: item)

        if autoPlay {
            avPlayer.rate = Float(playbackSpeed)
            isPlaying = true
        } else {
            avPlayer.pause()
            isPlaying = false
        }

        isBuffering = false
        persistence.lastBookId = book.id
        saveResume(force: true)
        updateNowPlaying()

        if localURL == nil {
            await prepareRollingSegments(
                book: book,
                trackIndex: resolved.trackIndex,
                intraTrackMs: resolved.trackOffsetMs,
                endpoint: endpoint,
                token: token
            )
        }
    }

    private func attachObservers(to avPlayer: AVPlayer, item: AVPlayerItem) {
        let interval = CMTime(seconds: 0.25, preferredTimescale: 1000)
        timeObserver = avPlayer.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] time in
            Task { @MainActor [weak self] in
                self?.handleTick(intraTrackTime: time, item: item)
            }
        }

        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                await self?.handleTrackEnded()
            }
        }
    }

    private func cleanupObservers() {
        if let timeObserver, let player {
            player.removeTimeObserver(timeObserver)
        }
        timeObserver = nil
        if let endObserver {
            NotificationCenter.default.removeObserver(endObserver)
        }
        endObserver = nil
    }

    private func handleTick(intraTrackTime: CMTime, item: AVPlayerItem) {
        let intraMs = Int64(max(0, CMTimeGetSeconds(intraTrackTime) * 1000))
        let baseMs = KestrelPlayheadMath.accumulatedMs(tracks: tracks, beforeTrack: currentTrackIndex)
        let prevChapterId = currentChapter?.id
        positionMs = baseMs + intraMs

        if tracks.isEmpty && durationMs == 0 {
            let itemDur = CMTimeGetSeconds(item.duration)
            if itemDur.isFinite && itemDur > 0 {
                durationMs = Int64(itemDur * 1000)
            }
        }

        isBuffering = item.isPlaybackBufferEmpty && isPlaying

        if let range = item.loadedTimeRanges.first?.timeRangeValue {
            let bufferedEnd = CMTimeGetSeconds(CMTimeAdd(range.start, range.duration))
            let currentSec = CMTimeGetSeconds(intraTrackTime)
            if bufferedEnd.isFinite && currentSec.isFinite {
                bufferedAheadSec = Int(max(0, bufferedEnd - currentSec))
            }
        }

        if !isPlayingOfflineCopy && !rollingSegments.isEmpty {
            evaluateSegmentHorizon(intraTrackMs: intraMs)
        }

        if sleepTimer == .endOfChapter,
           let prevId = prevChapterId,
           let nowId = currentChapter?.id,
           prevId != nowId {
            pauseForSleepTimer()
        }

        saveResume(force: false)
    }

    private func handleTrackEnded() async {
        let nextTrack = currentTrackIndex + 1
        if nextTrack < tracks.count, let book = currentBook {
            let nextGlobalMs = KestrelPlayheadMath.accumulatedMs(tracks: tracks, beforeTrack: nextTrack)
            await playTrack(
                atGlobalMs: nextGlobalMs,
                book: book,
                endpoint: persistence.kestrelEndpoint,
                token: persistence.kestrelToken,
                autoPlay: true
            )
        } else {
            isPlaying = false
            saveResume(force: true)
            updateNowPlaying()
        }
    }

    private func saveResume(force: Bool) {
        guard let book = currentBook else { return }
        if !force && Date().timeIntervalSince(lastSavedAt) < 5.0 {
            return
        }
        lastSavedAt = Date()
        let resume = PlaybackResume(
            bookId: book.id,
            positionMs: positionMs,
            durationMs: durationMs,
            speed: playbackSpeed,
            title: book.title,
            author: book.author,
            coverUrl: book.coverUrl
        )
        persistence.saveResume(resume)
    }

    private func configureAudioSession() {
        #if os(iOS)
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .spokenAudio, options: [.allowAirPlay, .allowBluetoothA2DP])
            try session.setActive(true)
        } catch {
            // Audio session may fail in headless simulator environments; ignore gracefully
        }
        #endif
    }

    private func configureRemoteCommands() {
        let center = MPRemoteCommandCenter.shared()
        center.playCommand.addTarget { [weak self] _ in
            Task { @MainActor in
                if self?.isPlaying == false { self?.togglePlayPause() }
            }
            return .success
        }
        center.pauseCommand.addTarget { [weak self] _ in
            Task { @MainActor in
                if self?.isPlaying == true { self?.togglePlayPause() }
            }
            return .success
        }
        center.skipForwardCommand.preferredIntervals = [NSNumber(value: persistence.skipForwardSec)]
        center.skipForwardCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.skipForward() }
            return .success
        }
        center.skipBackwardCommand.preferredIntervals = [NSNumber(value: persistence.skipBackwardSec)]
        center.skipBackwardCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.skipBackward() }
            return .success
        }
    }

    private func updateNowPlaying() {
        guard let book = currentBook else { return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: book.title,
            MPMediaItemPropertyArtist: book.displayAuthor,
            MPMediaItemPropertyPlaybackDuration: Double(durationMs) / 1000.0,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: Double(positionMs) / 1000.0,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? playbackSpeed : 0.0,
        ]
        if let chapter = currentChapter {
            info[MPMediaItemPropertyAlbumTitle] = chapter.title
        }
        if let cachedArt = currentArtwork {
            info[MPMediaItemPropertyArtwork] = cachedArt
        } else if let coverUrl = book.coverUrl {
            let bookId = book.id
            Task { [weak self] in
                if let res = await CoverImageStore.shared.image(for: coverUrl) {
                    let artwork = MPMediaItemArtwork(boundsSize: res.image.size) { _ in res.image }
                    self?.setArtwork(artwork, forBookId: bookId)
                }
            }
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    private var currentArtwork: MPMediaItemArtwork?
    private var currentArtworkBookId: String?

    private func setArtwork(_ artwork: MPMediaItemArtwork, forBookId bookId: String) {
        guard currentBook?.id == bookId else { return }
        currentArtwork = artwork
        currentArtworkBookId = bookId
        if var info = MPNowPlayingInfoCenter.default().nowPlayingInfo {
            info[MPMediaItemPropertyArtwork] = artwork
            MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        }
    }

    private func prepareRollingSegments(
        book: BookSummary,
        trackIndex: Int,
        intraTrackMs: Int64,
        endpoint: String,
        token: String
    ) async {
        let manifest = await client.fetchStreamIndex(
            endpoint: endpoint,
            token: token,
            bookId: book.id,
            trackIndex: trackIndex
        )
        let trackDurMs: Int64 = {
            if trackIndex < tracks.count, tracks[trackIndex].durationSec > 0 {
                return tracks[trackIndex].durationSec * 1000
            }
            return max(durationMs, book.durationMs)
        }()
        let trackSize: Int64 = {
            if trackIndex < tracks.count, tracks[trackIndex].sizeBytes > 0 {
                return tracks[trackIndex].sizeBytes
            }
            return book.fileSizeBytes
        }()

        var built = RollingSegmentPlanner.buildSegments(
            manifest: manifest,
            durationMs: trackDurMs,
            fileSizeBytes: trackSize,
            isSegmentCached: { _ in false }
        )

        for idx in built.indices {
            if await SegmentStreamCache.shared.isSegmentCached(bookId: book.id, trackIndex: trackIndex, segmentIndex: idx) {
                built[idx].state = .ready
            }
        }

        rollingSegments = built
        evaluateSegmentHorizon(intraTrackMs: intraTrackMs)
    }

    private func evaluateSegmentHorizon(intraTrackMs: Int64) {
        guard let book = currentBook, !rollingSegments.isEmpty else { return }
        let eval = RollingSegmentPlanner.evaluateHorizon(segments: rollingSegments, currentPosMs: intraTrackMs)
        let segNum = eval.currentSegmentIndex + 1
        segmentSummary = "30m Seg \(segNum)/\(eval.totalSegmentCount) (\(eval.readySegmentCount) ready)"

        guard let nextSeg = eval.nextSegmentToFetch else { return }
        if rollingSegments.contains(where: { $0.state == .downloading }) { return }

        rollingSegments[nextSeg.index].state = .downloading
        let endpoint = persistence.kestrelEndpoint
        let token = persistence.kestrelToken
        let trackIdx = currentTrackIndex
        let bookId = book.id

        segmentFetchTask = Task { [weak self] in
            let ok = await SegmentStreamCache.shared.fetchSegment(
                bookId: bookId,
                trackIndex: trackIdx,
                segment: nextSeg,
                endpoint: endpoint,
                token: token
            )
            guard let self, self.currentBook?.id == bookId, self.currentTrackIndex == trackIdx else { return }
            if nextSeg.index < self.rollingSegments.count {
                if ok {
                    self.rollingSegments[nextSeg.index].state = .ready
                    self.rollingSegments[nextSeg.index].retryCount = 0
                } else {
                    let nextRetry = self.rollingSegments[nextSeg.index].retryCount + 1
                    let backoff = RollingSegmentPlanner.retryBackoffMs(retryCount: nextRetry)
                    self.rollingSegments[nextSeg.index].retryCount = nextRetry
                    self.rollingSegments[nextSeg.index].nextRetryAtMs = Int64(Date().timeIntervalSince1970 * 1000) + backoff
                    self.rollingSegments[nextSeg.index].state = .failedRetrying
                }
                let updatedEval = RollingSegmentPlanner.evaluateHorizon(
                    segments: self.rollingSegments,
                    currentPosMs: intraTrackMs
                )
                self.segmentSummary = "30m Seg \(updatedEval.currentSegmentIndex + 1)/\(updatedEval.totalSegmentCount) (\(updatedEval.readySegmentCount) ready)"
            }
        }
    }
}
