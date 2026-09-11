import 'dart:async';

import 'playback_backend.dart';
import 'playback_state.dart';

/// Temporary fake playback backend for the web screenshot harness:
/// simulates a loaded audiobook with a ticking position.
class FakePlaybackBackend implements PlaybackBackend {
  final StreamController<PlaybackState> _states =
      StreamController<PlaybackState>.broadcast();

  Duration _position = const Duration(minutes: 42, seconds: 17);
  Duration _duration = const Duration(hours: 16, minutes: 5);
  bool _playing = false;
  double _speed = 1.0;
  Timer? _ticker;

  @override
  Stream<PlaybackState> get states => _states.stream;

  @override
  Future<void> loadFile({
    required String path,
    String title = '',
    String author = '',
    String? coverArtPath,
    String? bookId,
    List<Map<String, int>> chapters = const [],
  }) async {
    _position = const Duration(minutes: 42, seconds: 17);
    _duration = const Duration(hours: 16, minutes: 5);
    _playing = false;
    _emit();
  }

  @override
  Future<void> play() async {
    _playing = true;
    _ticker ??= Timer.periodic(const Duration(seconds: 1), (_) {
      _position += const Duration(seconds: 1);
      _emit();
    });
    _emit();
  }

  @override
  Future<void> pause() async {
    _playing = false;
    _emit();
  }

  @override
  Future<void> seek(Duration position) async {
    _position = position;
    _emit();
  }

  @override
  Future<void> setSpeed(double speed) async {
    _speed = speed;
    _emit();
  }

  @override
  Future<void> setVolume(double volume) async {}

  @override
  Future<void> playChime() async {}

  @override
  Future<void> dispose() async {
    _ticker?.cancel();
    await _states.close();
  }

  void _emit() => _states.add(PlaybackState(
        isPlaying: _playing,
        position: _position,
        duration: _duration,
        speed: _speed,
      ));
}
