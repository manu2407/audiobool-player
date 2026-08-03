/// A timestamped bookmark with an optional note.
class Bookmark {
  final int id;
  final String bookId;
  final int positionMs;
  final String? note;
  final int createdAt;
  final int updatedAt;

  const Bookmark({
    required this.id,
    required this.bookId,
    required this.positionMs,
    this.note,
    required this.createdAt,
    required this.updatedAt,
  });

  String get formattedPosition {
    final duration = Duration(milliseconds: positionMs);
    final hours = duration.inHours;
    final minutes = duration.inMinutes.remainder(60).toString().padLeft(2, '0');
    final seconds = duration.inSeconds.remainder(60).toString().padLeft(2, '0');
    return hours > 0 ? '$hours:$minutes:$seconds' : '$minutes:$seconds';
  }
}
