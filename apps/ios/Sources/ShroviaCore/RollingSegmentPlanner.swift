import Foundation

public struct ServerByteSpan: Codable, Hashable, Sendable {
    public let start: Int64
    public let length: Int64

    public init(start: Int64 = 0, length: Int64 = 0) {
        self.start = start
        self.length = length
    }
}

public struct ServerStreamIndexSegment: Codable, Hashable, Sendable {
    public let index: Int
    public let startUs: Int64
    public let endUs: Int64
    public let ranges: [ServerByteSpan]

    public init(index: Int = 0, startUs: Int64 = 0, endUs: Int64 = 0, ranges: [ServerByteSpan] = []) {
        self.index = index
        self.startUs = startUs
        self.endUs = endUs
        self.ranges = ranges
    }
}

public struct ServerStreamIndexManifest: Codable, Hashable, Sendable {
    public let version: Int
    public let bookId: String
    public let trackIndex: Int
    public let format: String
    public let durationUs: Int64
    public let fileSize: Int64
    public let etag: String
    public let codec: String
    public let sampleRate: Int64
    public let channels: Int
    public let segmentDurationUs: Int64
    public let initRanges: [ServerByteSpan]
    public let segments: [ServerStreamIndexSegment]
}

public enum SegmentCacheState: String, Sendable {
    case notCached
    case queued
    case downloading
    case verifying
    case ready
    case failedRetrying
}

public struct RollingSegment: Identifiable, Hashable, Sendable {
    public var id: Int { index }
    public let index: Int
    public let startMs: Int64
    public let endMs: Int64
    public let ranges: [ServerByteSpan]
    public var state: SegmentCacheState
    public var retryCount: Int
    public var nextRetryAtMs: Int64
    public var lastError: String?

    public init(
        index: Int,
        startMs: Int64,
        endMs: Int64,
        ranges: [ServerByteSpan],
        state: SegmentCacheState = .notCached,
        retryCount: Int = 0,
        nextRetryAtMs: Int64 = 0,
        lastError: String? = nil
    ) {
        self.index = index
        self.startMs = startMs
        self.endMs = endMs
        self.ranges = ranges
        self.state = state
        self.retryCount = retryCount
        self.nextRetryAtMs = nextRetryAtMs
        self.lastError = lastError
    }
}

public struct HorizonEvaluation: Sendable {
    public let currentSegmentIndex: Int
    public let contiguousEndMs: Int64
    public let contiguousAheadMs: Int64
    public let isUrgent: Bool
    public let nextSegmentToFetch: RollingSegment?
    public let readySegmentCount: Int
    public let totalSegmentCount: Int
}

/// 1:1 port of Android's RollingSegmentPlanner:
/// - 30-minute logical segments
/// - Installs full current segment N immediately
/// - Once playback reaches 50% of segment N, pre-fetches segment N+1
public enum RollingSegmentPlanner {
    public static let segmentDurationMs: Int64 = 30 * 60 * 1000
    public static let minFutureCacheMs: Int64 = 20 * 60 * 1000
    public static let targetFutureCacheMs: Int64 = 40 * 60 * 1000
    public static let maxSegmentRetries: Int = 18

    public static func buildSegments(
        manifest: ServerStreamIndexManifest?,
        durationMs: Int64,
        fileSizeBytes: Int64,
        segmentDurationMs: Int64 = RollingSegmentPlanner.segmentDurationMs,
        isSegmentCached: (Int) -> Bool
    ) -> [RollingSegment] {
        if let manifest, !manifest.segments.isEmpty {
            return manifest.segments.enumerated().map { idx, seg in
                RollingSegment(
                    index: idx,
                    startMs: max(0, seg.startUs / 1000),
                    endMs: max(0, seg.endUs / 1000),
                    ranges: seg.ranges,
                    state: isSegmentCached(idx) ? .ready : .notCached
                )
            }
        }

        guard durationMs > 0 else { return [] }
        let step = max(15_000, segmentDurationMs)
        var segments: [RollingSegment] = []
        var idx = 0
        var startMs: Int64 = 0

        while startMs < durationMs {
            let endMs = min(startMs + step, durationMs)
            var ranges: [ServerByteSpan] = []
            if fileSizeBytes > 0 {
                let byteStart = Int64((Double(startMs) / Double(durationMs)) * Double(fileSizeBytes))
                let byteEnd = Int64((Double(endMs) / Double(durationMs)) * Double(fileSizeBytes))
                let len = max(1, byteEnd - byteStart)
                ranges = [ServerByteSpan(start: byteStart, length: len)]
            }
            segments.append(
                RollingSegment(
                    index: idx,
                    startMs: startMs,
                    endMs: endMs,
                    ranges: ranges,
                    state: isSegmentCached(idx) ? .ready : .notCached
                )
            )
            idx += 1
            startMs = endMs
        }
        return segments
    }

    public static func evaluateHorizon(
        segments: [RollingSegment],
        currentPosMs: Int64,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        minFutureMs: Int64 = minFutureCacheMs,
        targetFutureMs: Int64 = targetFutureCacheMs
    ) -> HorizonEvaluation {
        guard let lastSeg = segments.last else {
            return HorizonEvaluation(
                currentSegmentIndex: 0,
                contiguousEndMs: max(0, currentPosMs),
                contiguousAheadMs: 0,
                isUrgent: true,
                nextSegmentToFetch: nil,
                readySegmentCount: 0,
                totalSegmentCount: 0
            )
        }

        let safePos = min(max(0, currentPosMs), lastSeg.endMs)
        let curIdx = segments.firstIndex(where: { safePos < $0.endMs }) ?? (segments.count - 1)

        var contiguousEndMs = safePos
        var firstGapIdx: Int?
        for i in curIdx..<segments.count {
            let seg = segments[i]
            if seg.state == .ready {
                contiguousEndMs = max(contiguousEndMs, seg.endMs)
            } else {
                firstGapIdx = i
                break
            }
        }

        let contiguousAheadMs = max(0, contiguousEndMs - safePos)
        let readyCount = segments.filter { $0.state == .ready }.count
        let currentSeg = segments[curIdx]
        let currentSegDurationMs = max(1, currentSeg.endMs - currentSeg.startMs)
        let isLargeServerSegment = currentSegDurationMs >= 10 * 60_000

        let candidate: RollingSegment?
        if isLargeServerSegment {
            if currentSeg.state != .ready && isEligibleToFetch(currentSeg, nowMs: nowMs) {
                candidate = currentSeg
            } else if safePos >= currentSeg.startMs + (currentSegDurationMs / 2), curIdx + 1 < segments.count {
                let nextSeg = segments[curIdx + 1]
                candidate = (nextSeg.state != .ready && isEligibleToFetch(nextSeg, nowMs: nowMs)) ? nextSeg : nil
            } else {
                candidate = nil
            }
        } else {
            let targetEndMs = min(lastSeg.endMs, safePos + targetFutureMs)
            if let gapIdx = firstGapIdx {
                let firstGap = segments[gapIdx]
                candidate = (firstGap.startMs < targetEndMs && isEligibleToFetch(firstGap, nowMs: nowMs)) ? firstGap : nil
            } else {
                candidate = nil
            }
        }

        return HorizonEvaluation(
            currentSegmentIndex: curIdx,
            contiguousEndMs: contiguousEndMs,
            contiguousAheadMs: contiguousAheadMs,
            isUrgent: contiguousAheadMs < minFutureMs,
            nextSegmentToFetch: candidate,
            readySegmentCount: readyCount,
            totalSegmentCount: segments.count
        )
    }

    private static func isEligibleToFetch(_ seg: RollingSegment, nowMs: Int64) -> Bool {
        switch seg.state {
        case .notCached, .queued:
            return true
        case .failedRetrying:
            return seg.retryCount < maxSegmentRetries && nowMs >= seg.nextRetryAtMs
        case .downloading, .verifying, .ready:
            return false
        }
    }

    public static func retryBackoffMs(retryCount: Int) -> Int64 {
        switch retryCount {
        case 1: return 2_000
        case 2: return 5_000
        case 3: return 12_000
        case 4: return 25_000
        case 5: return 45_000
        default: return 60_000
        }
    }
}
