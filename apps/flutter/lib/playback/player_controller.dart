import 'dart:async';

import 'package:flutter/foundation.dart';

import '../features/library/models/chapter.dart';
import '../features/player/models/bookmark.dart';
import '../features/player/repository/playback_store.dart';
import 'playback_backend.dart';
import 'playback_state.dart';

enum SleepTimerMode { off, countdown, endOfChapter }

enum ProgressMode { total, chapter }

/// Coordinates player UI actions without exposing a native backend to widgets.
class PlayerController extends ChangeNotifier {
  PlayerController(this._backend, {PlaybackStore? playbackStore})
      : _playbackStore = playbackStore {
    _stateSubscription = _backend.states.listen((state) {
      _state = state;
      _schedulePersistence();
      _updateSleepTimerForPosition();
      notifyListeners();
    });
  }

  final PlaybackBackend _backend;
  final PlaybackStore? _playbackStore;
  late final StreamSubscription<PlaybackState> _stateSubscription;

  PlaybackState _state = const PlaybackState();
  List<Chapter> _chapters = const [];
  List<Bookmark> _bookmarks = const [];
  String? _sourcePath;
  String? _bookId;
  String? _coverArtPath;
  String? _narrator;
  String? _series;
  String _title = 'Nothing playing';
  String _author = 'Choose an audiobook from your library';
  Timer? _persistTimer;
  Timer? _sleepTimer;
  SleepTimerMode _sleepTimerMode = SleepTimerMode.off;
  Duration? _sleepTimerRemaining;
  ProgressMode _progressMode = ProgressMode.total;
  bool _closed = false;
  List<double>? _waveformPeaks;

  /// Current backend state.
  PlaybackState get state => _state;

  /// Whether a source has been loaded.
  bool get hasSource => _sourcePath != null;

  /// Path of the loaded source, if any.
  String? get sourcePath => _sourcePath;

  /// Asset path for the loaded book cover, if available.
  String? get coverArtPath => _coverArtPath;

  /// Title rendered by the player screen.
  String get title => _title;

  /// Author rendered by the player screen.
  String get author => _author;

  /// Narrator of the active audiobook, when known.
  String? get narrator => _narrator;

  /// Series of the active audiobook, when known.
  String? get series => _series;

  /// Stable identifier for the active audiobook.
  String? get bookId => _bookId;

  /// Chapters loaded for the active audiobook.
  List<Chapter> get chapters => _chapters;

  /// The chapter containing the current playback position.
  Chapter? get currentChapter {
    final positionMs = _state.position.inMilliseconds;
    for (var index = 0; index < _chapters.length; index++) {
      final chapter = _chapters[index];
      final isLast = index == _chapters.length - 1;
      final endMs = chapter.endMs > chapter.startMs
          ? chapter.endMs
          : _state.duration.inMilliseconds;
      if (positionMs >= chapter.startMs && (positionMs < endMs || isLast)) {
        return chapter;
      }
    }
    return null;
  }

  /// Progress display mode: total book or current chapter.
  ProgressMode get progressMode => _progressMode;

  /// Sets progress display mode.
  void setProgressMode(ProgressMode mode) {
    _progressMode = mode;
    notifyListeners();
  }

  /// Bookmarks loaded for the active audiobook.
  List<Bookmark> get bookmarks => _bookmarks;

  SleepTimerMode get sleepTimerMode => _sleepTimerMode;

  Duration? get sleepTimerRemaining => _sleepTimerRemaining;

  /// Real audio waveform peaks (0.0–1.0) for the loaded book, or `null`
  /// while they are missing or still being extracted.
  List<double>? get waveformPeaks => _waveformPeaks;

  /// Sets the decoded waveform peaks for the loaded book.
  void setWaveformPeaks(List<double>? peaks) {
    if (_closed) return;
    _waveformPeaks = peaks;
    notifyListeners();
  }

  /// Loads a local audiobook and gives the UI its display metadata.
  Future<void> loadFile({
    required String path,
    required String title,
    String author = 'Unknown author',
    String? coverArtPath,
    String? bookId,
    String? narrator,
    String? series,
    List<Chapter> chapters = const [],
    Duration smartRewind = const Duration(seconds: 15),
    double defaultSpeed = 1.0,
  }) async {
    await _backend.loadFile(
      path: path,
      title: title,
      author: author,
      coverArtPath: coverArtPath,
      bookId: bookId,
      chapters: chapters
          .map((c) => {'startMs': c.startMs, 'endMs': c.endMs})
          .toList(),
    );
    _sourcePath = path;
    _bookId = bookId;
    _chapters = chapters;
    _coverArtPath = coverArtPath;
    _narrator = narrator;
    _series = series;
    _title = title;
    _author = author;
    _waveformPeaks = null;
    _bookmarks = bookId == null || _playbackStore == null
        ? const []
        : await _playbackStore.fetchBookmarks(bookId);

    if (bookId != null && _playbackStore != null) {
      final resume =
          await _playbackStore.resumePlayback(bookId, smartRewind: smartRewind);
      if (resume != null && resume.resumePositionMs > 0) {
        await _backend.seek(Duration(milliseconds: resume.resumePositionMs));
      }
      final savedSpeed = await _playbackStore.playbackSpeed(bookId);
      await _backend.setSpeed(savedSpeed == 1.0 ? defaultSpeed : savedSpeed);
    }
    _schedulePersistence();
    notifyListeners();
  }

  /// Toggles playback when a source is loaded.
  Future<void> togglePlayPause() async {
    if (!hasSource) return;
    if (_state.isPlaying) {
      await _backend.pause();
    } else {
      await _backend.play();
    }
  }

  /// Seeks to [position], clamped to the loaded source duration.
  Future<void> seek(Duration position) async {
    if (!hasSource) return;
    final target = _clampPosition(position);
    _state = PlaybackState(
      isPlaying: _state.isPlaying,
      position: target,
      duration: _state.duration,
      speed: _state.speed,
    );
    notifyListeners();
    await _backend.seek(target);
  }

  /// Moves relative to the current position, clamped to valid bounds.
  Future<void> skipBy(Duration offset) async {
    if (!hasSource) return;
    await seek(_state.position + offset);
  }

  /// Changes the playback speed for the loaded source.
  Future<void> setSpeed(double speed) async {
    if (!hasSource) return;
    await _backend.setSpeed(speed);
    if (_bookId != null && _playbackStore != null) {
      await _playbackStore.savePlaybackSpeed(_bookId!, speed);
    }
  }

  /// Creates a bookmark at the current position.
  Future<void> addBookmark({String? note}) async {
    if (_bookId == null || _playbackStore == null) return;
    await _playbackStore.addBookmark(
      bookId: _bookId!,
      position: _state.position,
      note: note,
    );
    _bookmarks = await _playbackStore.fetchBookmarks(_bookId!);
    notifyListeners();
  }

  /// Deletes a bookmark and refreshes the visible bookmark list.
  Future<void> deleteBookmark(int id) async {
    if (_playbackStore == null || _bookId == null) return;
    await _playbackStore.deleteBookmark(id);
    _bookmarks = await _playbackStore.fetchBookmarks(_bookId!);
    notifyListeners();
  }

  /// Starts a countdown timer that pauses playback at zero.
  void setCountdownSleepTimer(Duration duration) {
    _startSleepTimer(duration, SleepTimerMode.countdown);
  }

  /// Pauses at the end of the active chapter.
  void setEndOfChapterSleepTimer() {
    final chapter = _chapters.cast<Chapter?>().firstWhere(
          (chapter) =>
              chapter!.startMs <= _state.position.inMilliseconds &&
              chapter.endMs > _state.position.inMilliseconds,
          orElse: () => null,
        );
    final end = chapter?.endMs ?? _state.duration.inMilliseconds;
    final remaining = Duration(milliseconds: end) - _state.position;
    if (remaining > Duration.zero) {
      _startSleepTimer(remaining, SleepTimerMode.endOfChapter);
    }
  }

  /// Cancels the active sleep timer.
  void cancelSleepTimer() {
    _sleepTimer?.cancel();
    _sleepTimer = null;
    _sleepTimerMode = SleepTimerMode.off;
    _sleepTimerRemaining = null;
    unawaited(_backend.setVolume(1.0));
    notifyListeners();
  }

  void _startSleepTimer(Duration duration, SleepTimerMode mode) {
    _sleepTimer?.cancel();
    _sleepTimerMode = mode;
    _sleepTimerRemaining = duration;
    _applySleepFade(duration);
    _sleepTimer = Timer.periodic(const Duration(seconds: 1), (_) async {
      final remaining = _sleepTimerRemaining ?? Duration.zero;
      if (remaining <= const Duration(seconds: 1)) {
        await _sleepTimerExpired();
        return;
      }
      _sleepTimerRemaining = remaining - const Duration(seconds: 1);
      _applySleepFade(_sleepTimerRemaining!);
      notifyListeners();
    });
    notifyListeners();
  }

  Future<void> _sleepTimerExpired() async {
    _sleepTimer?.cancel();
    _sleepTimer = null;
    _sleepTimerMode = SleepTimerMode.off;
    _sleepTimerRemaining = Duration.zero;
    await _backend.pause();
    unawaited(_backend.playChime());
    unawaited(_backend.setVolume(1.0));
    notifyListeners();
  }

  /// Dims the voice as the sleep timer nears zero: full volume until the last
  /// 30 seconds, then a smooth fade down to a quiet level at expiry.
  void _applySleepFade(Duration remaining) {
    const fadeMs = 30 * 1000;
    final remainingMs = remaining.inMilliseconds;
    final volume = remainingMs >= fadeMs
        ? 1.0
        : 0.15 + 0.85 * (remainingMs / fadeMs).clamp(0.0, 1.0);
    unawaited(_backend.setVolume(volume));
  }

  void _updateSleepTimerForPosition() {
    if (_sleepTimerMode != SleepTimerMode.endOfChapter ||
        _sleepTimerRemaining == null) {
      return;
    }
    final chapter = _chapters.cast<Chapter?>().firstWhere(
          (chapter) =>
              chapter!.startMs <= _state.position.inMilliseconds &&
              chapter.endMs > _state.position.inMilliseconds,
          orElse: () => null,
        );
    if (chapter != null) {
      final remaining =
          Duration(milliseconds: chapter.endMs) - _state.position;
      _sleepTimerRemaining = remaining;
      _applySleepFade(remaining);
    }
  }

  void _schedulePersistence() {
    if (_bookId == null || _playbackStore == null) return;
    _persistTimer?.cancel();
    _persistTimer = Timer(const Duration(seconds: 1), _persistNow);
  }

  Future<void> _persistNow() async {
    _persistTimer?.cancel();
    if (_bookId == null || _playbackStore == null || !hasSource) return;
    await _playbackStore.savePlaybackState(
      bookId: _bookId!,
      position: _state.position,
      duration: _state.duration,
    );
  }

  Duration _clampPosition(Duration position) {
    if (position < Duration.zero) return Duration.zero;
    if (position > _state.duration) return _state.duration;
    return position;
  }

  @override
  void dispose() {
    if (!_closed) {
      _closed = true;
      unawaited(_persistNow());
      _sleepTimer?.cancel();
      _persistTimer?.cancel();
      unawaited(_stateSubscription.cancel());
      unawaited(_backend.dispose());
    }
    super.dispose();
  }
}
