/// Typed representation of an audiobook summary conforming to the shared contract.
class BookSummary {
  final String bookId;
  final String filePath;
  final String fingerprint;
  final String title;
  final String? author;
  final String? album;
  final String? narrator;
  final String? series;
  final String? publisher;
  final String? genre;
  final String? year;
  final String? description;
  final int durationMs;
  final String format;
  final int? bitrateKbps;
  final int? sampleRateHz;
  final String? coverArtPath;
  final DateTime addedAt;
  final DateTime? lastPlayedAt;

  const BookSummary({
    required this.bookId,
    required this.filePath,
    required this.fingerprint,
    required this.title,
    this.author,
    this.album,
    this.narrator,
    this.series,
    this.publisher,
    this.genre,
    this.year,
    this.description,
    required this.durationMs,
    required this.format,
    this.bitrateKbps,
    this.sampleRateHz,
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
    String? album,
    String? narrator,
    String? series,
    String? publisher,
    String? genre,
    String? year,
    String? description,
    int? durationMs,
    String? format,
    int? bitrateKbps,
    int? sampleRateHz,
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
      album: album ?? this.album,
      narrator: narrator ?? this.narrator,
      series: series ?? this.series,
      publisher: publisher ?? this.publisher,
      genre: genre ?? this.genre,
      year: year ?? this.year,
      description: description ?? this.description,
      durationMs: durationMs ?? this.durationMs,
      format: format ?? this.format,
      bitrateKbps: bitrateKbps ?? this.bitrateKbps,
      sampleRateHz: sampleRateHz ?? this.sampleRateHz,
      coverArtPath: coverArtPath ?? this.coverArtPath,
      addedAt: addedAt ?? this.addedAt,
      lastPlayedAt: lastPlayedAt ?? this.lastPlayedAt,
    );
  }
}
