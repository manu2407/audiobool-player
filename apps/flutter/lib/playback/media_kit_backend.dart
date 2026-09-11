import 'dart:async';

import 'package:media_kit/media_kit.dart';

import 'chime.dart';
import 'playback_backend.dart';
import 'playback_state.dart';

/// Desktop playback backend backed by `media_kit`.
class MediaKitBackend implements PlaybackBackend {
  MediaKitBackend({Player? player}) : _player = player ?? Player() {
    _subscriptions = [
      _player.stream.playing.listen((_) => _emit()),
      _player.stream.position.listen((_) => _emit()),
      _player.stream.duration.listen((_) => _emit()),
      _player.stream.rate.listen((_) => _emit()),
    ];
  }

  final Player _player;
  final StreamController<PlaybackState> _states =
      StreamController<PlaybackState>.broadcast();
  late final List<StreamSubscription<Object?>> _subscriptions;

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
    final mediaUri = path.startsWith('asset:')
        ? 'asset:///${path.substring('asset:'.length)}'
        : path;
    await _player.open(Media(mediaUri), play: false);
    _emit();
  }

  @override
  Future<void> play() => _player.play();

  @override
  Future<void> pause() => _player.pause();

  @override
  Future<void> seek(Duration position) => _player.seek(position);

  @override
  Future<void> setSpeed(double speed) => _player.setRate(speed);

  @override
  Future<void> setVolume(double volume) =>
      _player.setVolume(volume.clamp(0.0, 1.0));

  @override
  Future<void> playChime() async {
    try {
      final path = await chimeWavPath();
      final chimePlayer = Player();
      await chimePlayer.open(Media(path), play: true);
      Timer(const Duration(milliseconds: 1500), () async {
        try {
          await chimePlayer.dispose();
        } catch (_) {}
      });
    } catch (_) {
      // The chime is best-effort; never interrupt playback for it.
    }
  }

  void _emit() {
    if (_states.isClosed) return;
    _states.add(
      PlaybackState(
        isPlaying: _player.state.playing,
        position: _player.state.position,
        duration: _player.state.duration,
        speed: _player.state.rate,
      ),
    );
  }

  @override
  Future<void> dispose() async {
    for (final subscription in _subscriptions) {
      await subscription.cancel();
    }
    await _player.dispose();
    await _states.close();
  }
}
