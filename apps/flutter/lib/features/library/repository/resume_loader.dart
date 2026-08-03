import '../../player/models/playback_resume.dart';
import '../../player/repository/playback_store.dart';
import '../models/book_summary.dart';

/// Fetches live playback progress for the given books, keyed by book id.
Future<Map<String, PlaybackResume>> loadPlaybackResumes(
  Object? store,
  List<BookSummary> books,
) async {
  final resumes = <String, PlaybackResume>{};
  if (store is! PlaybackStore) return resumes;
  final played = books.where((book) => book.lastPlayedAt != null).toList();
  final results = await Future.wait(
    played.map((book) async {
      final resume = await store.resumePlayback(book.bookId);
      return MapEntry(book.bookId, resume);
    }),
  );
  for (final entry in results) {
    if (entry.value != null) {
      resumes[entry.key] = entry.value!;
    }
  }
  return resumes;
}

/// A book counts as finished when its saved position reaches the end
/// (within a one-minute tolerance).
bool isBookFinished(int positionMs, int durationMs) {
  return durationMs > 0 && positionMs >= durationMs - 60000;
}

/// Playback progress fraction in the 0.0..1.0 range.
double bookProgress(PlaybackResume resume) {
  if (resume.durationMs <= 0) return 0.0;
  return (resume.savedPositionMs / resume.durationMs).clamp(0.0, 1.0);
}
