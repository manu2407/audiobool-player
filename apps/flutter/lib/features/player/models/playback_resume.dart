/// A saved playback position prepared for resuming.
class PlaybackResume {
  final String bookId;
  final int savedPositionMs;
  final int resumePositionMs;
  final int durationMs;
  final double progress;
  final int updatedAt;

  const PlaybackResume({
    required this.bookId,
    required this.savedPositionMs,
    required this.resumePositionMs,
    required this.durationMs,
    required this.progress,
    required this.updatedAt,
  });
}
