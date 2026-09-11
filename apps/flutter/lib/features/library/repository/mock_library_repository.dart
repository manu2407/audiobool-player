import 'dart:async';
import 'dart:typed_data';

import '../models/book_summary.dart';
import '../models/chapter.dart';
import '../models/scan_status.dart';
import '../models/sort_option.dart';
import '../../player/models/bookmark.dart';
import '../../player/models/playback_resume.dart';
import '../../player/repository/playback_store.dart';
import 'library_repository.dart';

/// In-memory mock repository for UI development and unit testing.
class MockLibraryRepository implements LibraryRepository, PlaybackStore {
  final StreamController<ScanStatus> _scanStatusController =
      StreamController<ScanStatus>.broadcast();

  String? _selectedFolder;
  final List<BookSummary> _books = [];
  final Map<String, PlaybackResume> _resumeByBook = {};
  final Map<String, List<Bookmark>> _bookmarksByBook = {};
  final Map<String, double> _speedByBook = {};
  final Map<String, String> _settings = {};
  int _nextBookmarkId = 1;

  MockLibraryRepository(
      {List<BookSummary>? initialBooks, String? selectedFolder})
      : _selectedFolder = selectedFolder {
    if (initialBooks != null) {
      _books.addAll(initialBooks);
    } else {
      // Seed default sample books for demonstration and UI verification
      _books.addAll([
        BookSummary(
          bookId: 'book-001',
          filePath: '/audiobooks/Project_Hail_Mary.m4b',
          fingerprint: 'b3_hash_001',
          title: 'Project Hail Mary',
          author: 'Andy Weir',
          narrator: 'Ray Porter',
          series: 'Standalone',
          durationMs: 57900000, // ~16h 05m
          format: 'm4b',
          coverArtPath: null,
          addedAt: DateTime.now().subtract(const Duration(days: 2)),
          lastPlayedAt: DateTime.now().subtract(const Duration(hours: 3)),
        ),
        BookSummary(
          bookId: 'book-002',
          filePath: '/audiobooks/Dune.m4b',
          fingerprint: 'b3_hash_002',
          title: 'Dune',
          author: 'Frank Herbert',
          narrator: 'Scott Brick, Orson Scott Card',
          series: 'Dune Saga #1',
          durationMs: 75600000, // ~21h 00m
          format: 'm4b',
          coverArtPath: null,
          addedAt: DateTime.now().subtract(const Duration(days: 5)),
        ),
        BookSummary(
          bookId: 'book-003',
          filePath: '/audiobooks/The_Way_of_Kings.mp3',
          fingerprint: 'b3_hash_003',
          title: 'The Way of Kings',
          author: 'Brandon Sanderson',
          narrator: 'Michael Kramer, Kate Reading',
          series: 'The Stormlight Archive #1',
          durationMs: 163440000, // ~45h 24m
          format: 'mp3',
          coverArtPath: null,
          addedAt: DateTime.now().subtract(const Duration(days: 10)),
        ),
      ]);
    }
  }

  @override
  Stream<ScanStatus> get scanStatus => _scanStatusController.stream;

  @override
  Future<Float32List?> waveformFor(String bookId) async => null;

  @override
  Future<Float32List?> generateWaveform(String bookId) async => null;

  @override
  Future<List<Chapter>> fetchChapters(String bookId) async {
    await Future<void>.delayed(const Duration(milliseconds: 20));
    return [
      Chapter(
        chapterId: '$bookId-ch-0',
        bookId: bookId,
        title: 'Prologue: The Storm',
        startMs: 0,
        endMs: 300000,
        chapterIndex: 0,
      ),
      Chapter(
        chapterId: '$bookId-ch-1',
        bookId: bookId,
        title: 'Chapter 1: The Journey Begins',
        startMs: 300000,
        endMs: 1200000,
        chapterIndex: 1,
      ),
      Chapter(
        chapterId: '$bookId-ch-2',
        bookId: bookId,
        title: 'Chapter 2: Unexpected Allies',
        startMs: 1200000,
        endMs: 2700000,
        chapterIndex: 2,
      ),
    ];
  }

  @override
  Future<List<BookSummary>> fetchBooks({
    String? searchQuery,
    SortOption sort = SortOption.recentlyAdded,
  }) async {
    await Future<void>.delayed(const Duration(milliseconds: 50));
    var results = List<BookSummary>.from(_books);

    if (searchQuery != null && searchQuery.trim().isNotEmpty) {
      final q = searchQuery.trim().toLowerCase();
      results = results.where((book) {
        final titleMatch = book.title.toLowerCase().contains(q);
        final authorMatch = book.author?.toLowerCase().contains(q) ?? false;
        final narratorMatch = book.narrator?.toLowerCase().contains(q) ?? false;
        final seriesMatch = book.series?.toLowerCase().contains(q) ?? false;
        return titleMatch || authorMatch || narratorMatch || seriesMatch;
      }).toList();
    }

    switch (sort) {
      case SortOption.recentlyAdded:
        results.sort((a, b) => b.addedAt.compareTo(a.addedAt));
        break;
      case SortOption.title:
        results.sort((a, b) => a.title.compareTo(b.title));
        break;
      case SortOption.author:
        results.sort((a, b) => (a.author ?? '').compareTo(b.author ?? ''));
        break;
      case SortOption.duration:
        results.sort((a, b) => b.durationMs.compareTo(a.durationMs));
        break;
    }

    return results;
  }

  @override
  Future<void> scanFolder(String folderPath) async {
    _selectedFolder = folderPath;
    _scanStatusController.add(
      ScanStatus(
        isScanning: true,
        progress: 0.1,
        scannedCount: 1,
        totalCount: 5,
        currentPath: '$folderPath/scanning...',
      ),
    );

    await Future<void>.delayed(const Duration(milliseconds: 300));
    _scanStatusController.add(
      ScanStatus(
        isScanning: true,
        progress: 0.6,
        scannedCount: 3,
        totalCount: 5,
        currentPath: '$folderPath/Project_Hail_Mary.m4b',
      ),
    );

    await Future<void>.delayed(const Duration(milliseconds: 300));
    _scanStatusController.add(
      const ScanStatus(
        isScanning: false,
        progress: 1.0,
        scannedCount: 5,
        totalCount: 5,
      ),
    );
  }

  @override
  Future<String?> getSelectedFolder() async {
    return _selectedFolder;
  }

  @override
  Future<void> setSelectedFolder(String path) async {
    _selectedFolder = path;
  }

  @override
  Future<PlaybackResume?> resumePlayback(
    String bookId, {
    Duration smartRewind = const Duration(seconds: 15),
  }) async {
    final saved = _resumeByBook[bookId];
    if (saved == null) return null;
    final rewindMs = smartRewind.inMilliseconds.clamp(0, 30000);
    final resumePositionMs =
        (saved.savedPositionMs - rewindMs).clamp(0, saved.durationMs);
    return PlaybackResume(
      bookId: saved.bookId,
      savedPositionMs: saved.savedPositionMs,
      resumePositionMs: resumePositionMs,
      durationMs: saved.durationMs,
      progress: saved.durationMs == 0 ? 0 : resumePositionMs / saved.durationMs,
      updatedAt: saved.updatedAt,
    );
  }

  @override
  Future<void> savePlaybackState({
    required String bookId,
    required Duration position,
    required Duration duration,
  }) async {
    final positionMs =
        position.inMilliseconds.clamp(0, duration.inMilliseconds);
    final durationMs = duration.inMilliseconds;
    final rewind = const Duration(seconds: 15).inMilliseconds;
    final resumePositionMs = (positionMs - rewind).clamp(0, durationMs);
    _resumeByBook[bookId] = PlaybackResume(
      bookId: bookId,
      savedPositionMs: positionMs,
      resumePositionMs: resumePositionMs,
      durationMs: durationMs,
      progress: durationMs == 0 ? 0 : resumePositionMs / durationMs,
      updatedAt: DateTime.now().millisecondsSinceEpoch,
    );
  }

  @override
  Future<List<Bookmark>> fetchBookmarks(String bookId) async {
    return List<Bookmark>.unmodifiable(_bookmarksByBook[bookId] ?? const []);
  }

  @override
  Future<int> addBookmark({
    required String bookId,
    required Duration position,
    String? note,
  }) async {
    final now = DateTime.now().millisecondsSinceEpoch;
    final bookmark = Bookmark(
      id: _nextBookmarkId++,
      bookId: bookId,
      positionMs: position.inMilliseconds,
      note: note,
      createdAt: now,
      updatedAt: now,
    );
    (_bookmarksByBook[bookId] ??= []).add(bookmark);
    return bookmark.id;
  }

  @override
  Future<void> updateBookmarkNote(int id, String? note) async {
    for (final bookmarks in _bookmarksByBook.values) {
      final index = bookmarks.indexWhere((bookmark) => bookmark.id == id);
      if (index == -1) continue;
      final bookmark = bookmarks[index];
      bookmarks[index] = Bookmark(
        id: bookmark.id,
        bookId: bookmark.bookId,
        positionMs: bookmark.positionMs,
        note: note,
        createdAt: bookmark.createdAt,
        updatedAt: DateTime.now().millisecondsSinceEpoch,
      );
      return;
    }
  }

  @override
  Future<void> deleteBookmark(int id) async {
    for (final bookmarks in _bookmarksByBook.values) {
      bookmarks.removeWhere((bookmark) => bookmark.id == id);
    }
  }

  @override
  Future<double> playbackSpeed(String bookId) async =>
      _speedByBook[bookId] ?? 1.0;

  @override
  Future<void> savePlaybackSpeed(String bookId, double speed) async {
    _speedByBook[bookId] = speed;
  }

  @override
  Future<String?> setting(String key) async => _settings[key];

  @override
  Future<void> setSetting(String key, String value) async {
    _settings[key] = value;
  }

  /// Simulates an event-driven library reconciliation in widget tests.
  void simulateLibraryChange(List<BookSummary> books) {
    _books
      ..clear()
      ..addAll(books);
    _scanStatusController.add(
      ScanStatus(
        isScanning: false,
        progress: 1,
        scannedCount: books.length,
        totalCount: books.length,
      ),
    );
  }

  void dispose() {
    _scanStatusController.close();
  }
}
