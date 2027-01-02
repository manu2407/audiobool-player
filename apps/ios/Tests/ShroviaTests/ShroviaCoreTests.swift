import XCTest
@testable import ShroviaCore

final class ShroviaCoreTests: XCTestCase {
    func testTimeFormatClock() {
        XCTAssertEqual(TimeFormat.clock(ms: 0), "0:00")
        XCTAssertEqual(TimeFormat.clock(ms: 65_000), "1:05")
        XCTAssertEqual(TimeFormat.clock(ms: 3_661_000), "1:01:01")
    }

    func testTimeFormatDurationShort() {
        XCTAssertEqual(TimeFormat.durationShort(ms: 45_000), "45s")
        XCTAssertEqual(TimeFormat.durationShort(ms: 1_500_000), "25m")
        XCTAssertEqual(TimeFormat.durationShort(ms: 5_400_000), "1h 30m")
    }

    func testKestrelPlayheadMathMultiTrack() {
        let tracks = [
            KestrelTrack(index: 0, durationSec: 600),
            KestrelTrack(index: 1, durationSec: 600),
            KestrelTrack(index: 2, durationSec: 300),
        ]

        XCTAssertEqual(KestrelPlayheadMath.totalDurationMs(tracks: tracks), 1_500_000)
        XCTAssertEqual(KestrelPlayheadMath.accumulatedMs(tracks: tracks, beforeTrack: 2), 1_200_000)

        let first = KestrelPlayheadMath.resolveGlobalPosition(tracks: tracks, targetGlobalMs: 120_000)
        XCTAssertEqual(first.trackIndex, 0)
        XCTAssertEqual(first.trackOffsetMs, 120_000)

        let second = KestrelPlayheadMath.resolveGlobalPosition(tracks: tracks, targetGlobalMs: 750_000)
        XCTAssertEqual(second.trackIndex, 1)
        XCTAssertEqual(second.trackOffsetMs, 150_000)

        let third = KestrelPlayheadMath.resolveGlobalPosition(tracks: tracks, targetGlobalMs: 1_300_000)
        XCTAssertEqual(third.trackIndex, 2)
        XCTAssertEqual(third.trackOffsetMs, 100_000)
    }

    func testKestrelURLBuilder() {
        let stream = KestrelURLBuilder.streamURL(
            endpoint: "http://127.0.0.1:8484/",
            bookId: "kestrel-abc123",
            track: 2,
            token: "secret"
        )
        XCTAssertEqual(stream?.absoluteString, "http://127.0.0.1:8484/api/v1/books/abc123/stream?track=2&token=secret")

        let cover = KestrelURLBuilder.coverURL(
            endpoint: "http://127.0.0.1:8484",
            bookId: "abc123",
            token: nil
        )
        XCTAssertEqual(cover?.absoluteString, "http://127.0.0.1:8484/api/v1/books/abc123/cover")
    }

    func testBookMonogramAndResumeProgress() {
        let book = BookSummary(id: "b1", title: "Project Hail Mary", durationMs: 1000)
        XCTAssertEqual(book.monogram, "PH")

        let resume = PlaybackResume(bookId: "b1", positionMs: 250, durationMs: 1000, title: "Project Hail Mary")
        XCTAssertEqual(resume.progress, 0.25, accuracy: 0.0001)
        XCTAssertEqual(TimeFormat.fileSize(bytes: 540 * 1_048_576), "540 MB")
        XCTAssertEqual(TimeFormat.fileSize(bytes: 2 * 1_073_741_824), "2.0 GB")
    }

    func testRollingSegmentPlanner30MinHorizonAnd50PercentTrigger() {
        var segments = RollingSegmentPlanner.buildSegments(
            manifest: nil,
            durationMs: 90 * 60 * 1000,
            fileSizeBytes: 90_000_000,
            isSegmentCached: { _ in false }
        )
        XCTAssertEqual(segments.count, 3)

        // At 0m: segment 0 must be fetched immediately
        let evalStart = RollingSegmentPlanner.evaluateHorizon(segments: segments, currentPosMs: 0)
        XCTAssertEqual(evalStart.currentSegmentIndex, 0)
        XCTAssertEqual(evalStart.nextSegmentToFetch?.index, 0)

        // Mark segment 0 READY; at 10m (<50% of 30m), segment 1 should NOT trigger yet
        segments[0].state = .ready
        let evalEarly = RollingSegmentPlanner.evaluateHorizon(segments: segments, currentPosMs: 10 * 60 * 1000)
        XCTAssertNil(evalEarly.nextSegmentToFetch)

        // At 15m (50% of 30m), segment 1 MUST trigger
        let evalHalf = RollingSegmentPlanner.evaluateHorizon(segments: segments, currentPosMs: 15 * 60 * 1000)
        XCTAssertEqual(evalHalf.nextSegmentToFetch?.index, 1)
    }
}
