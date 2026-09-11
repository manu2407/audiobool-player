import 'dart:async';
import 'dart:typed_data';

import 'package:path_provider/path_provider.dart';

import '../../../src/rust/api.dart' as rust_api;
import '../../../src/rust/lib.dart' as rust_lib;
import '../../../src/rust/models.dart' as rust_models;
import '../../player/models/bookmark.dart';
import '../../player/models/playback_resume.dart';
import '../../player/repository/playback_store.dart';
import '../models/book_summary.dart';
import '../models/chapter.dart';
import '../models/scan_status.dart';
import '../models/sort_option.dart';
import 'library_repository.dart';

/// Production repository backed by the Rust SQLite engine.
class RustLibraryRepository implements LibraryRepository, PlaybackStore {
  RustLibraryRepository._(this._store);

  final rust_lib.LibraryStore _store;
  final StreamController<ScanStatus> _scanStatusController =
      StreamController<ScanStatus>.broadcast();
  StreamSubscription<rust_models.LibraryWatchEvent>? _watchSubscription;
  Completer<void>? _watchStartup;
  var _watchGeneration = 0;
  var _disposed = false;

  /// Opens the app-support SQLite database.
  static Future<RustLibraryRepository> create() async {
    final supportDirectory = await getApplicationSupportDirectory();
    final repository = RustLibraryRepository._(
      rust_api.openLibraryStore(
        path: '${supportDirectory.path}/audiobool.sqlite',
      ),
    );
    final selectedFolder = rust_api.libraryFolder(store: repository._store);
    if (selectedFolder != null) {
      unawaited(
        repository._startWatcher(
          selectedFolder.path,
          '${supportDirectory.path}/scan-cache',
        ),
      );
    }
    return repository;
  }

  @override
  Stream<ScanStatus> get scanStatus => _scanStatusController.stream;

  @override
  Future<List<BookSummary>> fetchBooks({
    String? searchQuery,
    SortOption sort = SortOption.recentlyAdded,
  }) async {
    var books = rust_api.listBooks(store: _store).map(_toBookSummary).toList();
    final query = searchQuery?.trim().toLowerCase();
    if (query != null && query.isNotEmpty) {
      books = books.where((book) {
        return book.title.toLowerCase().contains(query) ||
            (book.author?.toLowerCase().contains(query) ?? false) ||
            (book.narrator?.toLowerCase().contains(query) ?? false) ||
            (book.series?.toLowerCase().contains(query) ?? false);
      }).toList();
    }

    switch (sort) {
      case SortOption.recentlyAdded:
        books.sort((a, b) => b.addedAt.compareTo(a.addedAt));
        break;
      case SortOption.title:
        books.sort((a, b) => a.title.compareTo(b.title));
        break;
      case SortOption.author:
        books.sort((a, b) => (a.author ?? '').compareTo(b.author ?? ''));
        break;
      case SortOption.duration:
        books.sort((a, b) => b.durationMs.compareTo(a.durationMs));
        break;
    }
    return books;
  }

  @override
  Future<List<Chapter>> fetchChapters(String bookId) async {
    return rust_api
        .listChapters(store: _store, bookId: bookId)
        .map(_toChapter)
        .toList();
  }

  final Map<String, Future<Float32List?>> _waveformJobs = {};

  @override
  Future<Float32List?> waveformFor(String bookId) async {
    return rust_api.waveformForBook(store: _store, bookId: bookId);
  }

  @override
  Future<Float32List?> generateWaveform(String bookId) {
    return _waveformJobs.putIfAbsent(
      bookId,
      () async {
        try {
          return await rust_api.generateWaveform(
            store: _store,
            bookId: bookId,
          );
        } finally {
          _waveformJobs.remove(bookId);
        }
      },
    );
  }

  @override
  Future<void> scanFolder(String folderPath) async {
    _scanStatusController.add(
      ScanStatus(
        isScanning: true,
        progress: 0,
        currentPath: folderPath,
      ),
    );

    final supportDirectory = await getApplicationSupportDirectory();
    final cacheDirectory = '${supportDirectory.path}/scan-cache';
    await _startWatcher(folderPath, cacheDirectory);
  }

  Future<void> _startWatcher(String folderPath, String cacheDirectory) async {
    if (_disposed) return;
    _completePendingWatcherStartup();
    final generation = ++_watchGeneration;
    rust_api.stopLibraryWatch(store: _store);
    await _watchSubscription?.cancel();
    if (_disposed || generation != _watchGeneration) return;
    final firstUpdate = Completer<void>();
    _watchStartup = firstUpdate;
    void completeStartup() {
      if (!firstUpdate.isCompleted) firstUpdate.complete();
      if (identical(_watchStartup, firstUpdate)) _watchStartup = null;
    }

    _watchSubscription = rust_api
        .watchLibrary(
      store: _store,
      folderPath: folderPath,
      cacheDir: cacheDirectory,
    )
        .listen(
      (event) {
        if (_disposed || generation != _watchGeneration) {
          completeStartup();
          return;
        }
        final changed = (event.addedCount +
                event.removedCount +
                event.duplicateCount +
                event.failureCount)
            .toInt();
        final scanError = event.error ??
            (event.failureCount > BigInt.zero
                ? '${event.failureCount} audiobook file(s) could not be read'
                : null);
        _scanStatusController.add(
          ScanStatus(
            isScanning: false,
            progress: 1,
            scannedCount: changed,
            totalCount: changed,
            errorMessage: scanError,
          ),
        );
        completeStartup();
      },
      onError: (Object error) {
        if (_disposed || generation != _watchGeneration) {
          completeStartup();
          return;
        }
        _scanStatusController.add(
          ScanStatus(isScanning: false, errorMessage: error.toString()),
        );
        completeStartup();
      },
      onDone: () {
        completeStartup();
      },
    );
    await firstUpdate.future;
  }

  void _completePendingWatcherStartup() {
    final startup = _watchStartup;
    _watchStartup = null;
    if (startup != null && !startup.isCompleted) startup.complete();
  }

  @override
  Future<String?> getSelectedFolder() async {
    return rust_api.libraryFolder(store: _store)?.path;
  }

  @override
  Future<void> setSelectedFolder(String path) async {
    rust_api.setLibraryFolder(
      store: _store,
      folder: rust_models.LibraryFolder(
        path: path,
        lastScanAt: DateTime.now().millisecondsSinceEpoch,
      ),
    );
  }

  @override
  Future<PlaybackResume?> resumePlayback(
    String bookId, {
    Duration smartRewind = const Duration(seconds: 15),
  }) async {
    final resume = rust_api.resumePlayback(
      store: _store,
      bookId: bookId,
      smartRewindMs: smartRewind.inMilliseconds,
    );
    return resume == null
        ? null
        : PlaybackResume(
            bookId: resume.bookId,
            savedPositionMs: resume.savedPositionMs,
            resumePositionMs: resume.resumePositionMs,
            durationMs: resume.durationMs,
            progress: resume.progress,
            updatedAt: resume.updatedAt,
          );
  }

  @override
  Future<void> savePlaybackState({
    required String bookId,
    required Duration position,
    required Duration duration,
  }) async {
    rust_api.savePlaybackState(
      store: _store,
      state: rust_models.PlaybackState(
        bookId: bookId,
        positionMs: position.inMilliseconds,
        durationMs: duration.inMilliseconds,
        updatedAt: DateTime.now().millisecondsSinceEpoch,
      ),
    );
  }

  @override
  Future<List<Bookmark>> fetchBookmarks(String bookId) async {
    return rust_api
        .listBookmarks(store: _store, bookId: bookId)
        .map(_toBookmark)
        .toList();
  }

  @override
  Future<int> addBookmark({
    required String bookId,
    required Duration position,
    String? note,
  }) async {
    return rust_api.addBookmark(
      store: _store,
      bookId: bookId,
      positionMs: position.inMilliseconds,
      note: note,
    );
  }

  @override
  Future<void> updateBookmarkNote(int id, String? note) async {
    rust_api.updateBookmarkNote(store: _store, id: id, note: note);
  }

  @override
  Future<void> deleteBookmark(int id) async {
    rust_api.deleteBookmark(store: _store, id: id);
  }

  @override
  Future<double> playbackSpeed(String bookId) async {
    return rust_api.playbackSpeed(store: _store, bookId: bookId);
  }

  @override
  Future<void> savePlaybackSpeed(String bookId, double speed) async {
    rust_api.savePlaybackSpeed(store: _store, bookId: bookId, speed: speed);
  }

  @override
  Future<String?> setting(String key) async {
    return rust_api.setting(store: _store, key: key);
  }

  @override
  Future<void> setSetting(String key, String value) async {
    rust_api.setSetting(store: _store, key: key, value: value);
  }

  /// Releases the stream; the opaque Rust store is released with the app.
  void dispose() {
    if (_disposed) return;
    _disposed = true;
    _watchGeneration++;
    _completePendingWatcherStartup();
    rust_api.stopLibraryWatch(store: _store);
    unawaited(_watchSubscription?.cancel());
    _scanStatusController.close();
  }

  static BookSummary _toBookSummary(rust_models.BookSummary book) {
    return BookSummary(
      bookId: book.bookId,
      filePath: book.filePath,
      fingerprint: book.fingerprint,
      title: book.title,
      author: book.author,
      album: book.album,
      narrator: book.narrator,
      series: book.series,
      publisher: book.publisher,
      genre: book.genre,
      year: book.year,
      description: book.description,
      durationMs: book.durationMs,
      format: book.format,
      bitrateKbps: book.bitrateKbps,
      sampleRateHz: book.sampleRateHz,
      coverArtPath: book.coverArtPath,
      addedAt: DateTime.fromMillisecondsSinceEpoch(book.addedAt),
      lastPlayedAt: book.lastPlayedAt == null
          ? null
          : DateTime.fromMillisecondsSinceEpoch(book.lastPlayedAt!),
    );
  }

  static Chapter _toChapter(rust_models.Chapter chapter) {
    return Chapter(
      chapterId: chapter.chapterId,
      bookId: chapter.bookId,
      title: chapter.title,
      startMs: chapter.startMs,
      endMs: chapter.endMs,
      chapterIndex: chapter.chapterIndex.toInt(),
    );
  }

  static Bookmark _toBookmark(rust_models.Bookmark bookmark) {
    return Bookmark(
      id: bookmark.id,
      bookId: bookmark.bookId,
      positionMs: bookmark.positionMs,
      note: bookmark.note,
      createdAt: bookmark.createdAt,
      updatedAt: bookmark.updatedAt,
    );
  }
}
