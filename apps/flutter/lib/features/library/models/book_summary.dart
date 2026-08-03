/// Typed representation of an audiobook summary conforming to the shared contract.
class BookSummary {
  final String bookId;
  final String filePath;
  final String fingerprint;
  final String title;
  final String? author;
  final String? narrator;
  final String? series;
  final int durationMs;
  final String format;
  final String? coverArtPath;
  final DateTime addedAt;
  final DateTime? lastPlayedAt;

  const BookSummary({
    required this.bookId,
    required this.filePath,
    required this.fingerprint,
    required this.title,
    this.author,
    this.narrator,
    this.series,
    required this.durationMs,
    required this.format,
    this.coverArtPath,
    required this.addedAt,
    this.lastPlayedAt,
  });

  /// Formatted duration in human-readable format (e.g., "4h 12m" or "45m").
  String get formattedDuration {
    final duration = Duration(milliseconds: durationMs);
    final hours = duration.inHours;
    final minutes = duration.inMinutes.remainder(60);
    final seconds = duration.inSeconds.remainder(60);

    if (hours > 0) {
      return '${hours}h ${minutes}m';
    } else if (minutes > 0) {
      return '${minutes}m ${seconds}s';
    } else {
      return '${seconds}s';
    }
  }

  BookSummary copyWith({
    String? bookId,
    String? filePath,
    String? fingerprint,
    String? title,
    String? author,
    String? narrator,
    String? series,
    int? durationMs,
    String? format,
    String? coverArtPath,
    DateTime? addedAt,
    DateTime? lastPlayedAt,
  }) {
    return BookSummary(
      bookId: bookId ?? this.bookId,
      filePath: filePath ?? this.filePath,
      fingerprint: fingerprint ?? this.fingerprint,
      title: title ?? this.title,
      author: author ?? this.author,
      narrator: narrator ?? this.narrator,
      series: series ?? this.series,
      durationMs: durationMs ?? this.durationMs,
      format: format ?? this.format,
      coverArtPath: coverArtPath ?? this.coverArtPath,
      addedAt: addedAt ?? this.addedAt,
      lastPlayedAt: lastPlayedAt ?? this.lastPlayedAt,
    );
  }
}
