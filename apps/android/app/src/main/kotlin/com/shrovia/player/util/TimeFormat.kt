package com.shrovia.player.util

/** Formats a duration in milliseconds as `"3h 5m"` or `"42m"`. */
internal fun formatDurationHm(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

/** Formats a timestamp in milliseconds as `"H:MM:SS"` or `"MM:SS"`. */
internal fun formatClockTime(ms: Long): String {
    val seconds = (ms / 1000) % 60
    val minutes = (ms / (1000 * 60)) % 60
    val hours = ms / (1000 * 60 * 60)
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%02d:%02d".format(minutes, seconds)
}

/** Canonical "finished listening" test: within the last 2 seconds (or at end). */
internal fun isBookFinished(positionMs: Long, durationMs: Long): Boolean =
    durationMs > 0L && positionMs >= durationMs - 2_000L
