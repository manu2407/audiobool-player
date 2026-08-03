import 'dart:async';

import 'package:media_kit/media_kit.dart';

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
