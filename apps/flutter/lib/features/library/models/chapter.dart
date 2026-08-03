/// Typed chapter model matching the Rust core DTO.
class Chapter {
  final String chapterId;
  final String bookId;
  final String title;
  final int startMs;
  final int endMs;
  final int chapterIndex;

  const Chapter({
    required this.chapterId,
    required this.bookId,
    required this.title,
    required this.startMs,
    required this.endMs,
    required this.chapterIndex,
  });

  /// Duration formatted as MM:SS or HH:MM:SS.
  String get formattedStart {
    final duration = Duration(milliseconds: startMs);
    final hours = duration.inHours;
    final minutes = duration.inMinutes.remainder(60).toString().padLeft(2, '0');
    final seconds = duration.inSeconds.remainder(60).toString().padLeft(2, '0');
    return hours > 0 ? '$hours:$minutes:$seconds' : '$minutes:$seconds';
  }

  /// Human-readable label for numeric markers such as the M4B title `001`.
  String get displayTitle {
    final value = title.trim();
    final number = int.tryParse(value);
    if (number != null) return 'Chapter $number';
    return value.isEmpty ? 'Chapter ${chapterIndex + 1}' : value;
  }
}
