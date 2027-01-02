import Foundation

public enum TimeFormat {
    public static func clock(ms: Int64) -> String {
        let totalSeconds = max(0, ms / 1000)
        let hours = totalSeconds / 3600
        let minutes = (totalSeconds % 3600) / 60
        let seconds = totalSeconds % 60
        if hours > 0 {
            return String(format: "%d:%02d:%02d", hours, minutes, seconds)
        }
        return String(format: "%d:%02d", minutes, seconds)
    }

    public static func durationShort(ms: Int64) -> String {
        let totalMinutes = max(0, ms / 60_000)
        let hours = totalMinutes / 60
        let minutes = totalMinutes % 60
        if hours > 0 && minutes > 0 {
            return "\(hours)h \(minutes)m"
        } else if hours > 0 {
            return "\(hours)h"
        } else if minutes > 0 {
            return "\(minutes)m"
        }
        let secs = max(0, ms / 1000)
        return "\(secs)s"
    }

    public static func remaining(positionMs: Int64, durationMs: Int64) -> String {
        let rem = max(0, durationMs - positionMs)
        return "\(durationShort(ms: rem)) left"
    }

    public static func fileSize(bytes: Int64) -> String {
        guard bytes > 0 else { return "0 MB" }
        let gb = Double(bytes) / 1_073_741_824.0
        if gb >= 1.0 {
            return String(format: "%.1f GB", gb)
        }
        let mb = Double(bytes) / 1_048_576.0
        return String(format: "%.0f MB", max(1, mb))
    }
}
