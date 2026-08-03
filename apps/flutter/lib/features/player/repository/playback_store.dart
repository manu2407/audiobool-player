import '../models/bookmark.dart';
import '../models/playback_resume.dart';

/// Persistence contract used by the player independently of its audio backend.
abstract interface class PlaybackStore {
  Future<PlaybackResume?> resumePlayback(
    String bookId, {
    Duration smartRewind,
  });

  Future<void> savePlaybackState({
    required String bookId,
    required Duration position,
    required Duration duration,
  });

  Future<List<Bookmark>> fetchBookmarks(String bookId);

  Future<int> addBookmark({
    required String bookId,
    required Duration position,
    String? note,
  });

  Future<void> updateBookmarkNote(int id, String? note);

  Future<void> deleteBookmark(int id);

  Future<double> playbackSpeed(String bookId);

  Future<void> savePlaybackSpeed(String bookId, double speed);

  Future<String?> setting(String key);

  Future<void> setSetting(String key, String value);
}
