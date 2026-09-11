import 'dart:async';

import 'package:just_audio/just_audio.dart';

import 'chime.dart';
import 'playback_backend.dart';
import 'playback_state.dart';

/// Mobile and Apple playback backend backed by `just_audio`.
class JustAudioBackend implements PlaybackBackend {
  JustAudioBackend({AudioPlayer? player}) : _player = player ?? AudioPlayer() {
    _subscriptions = [
      _player.positionStream.listen((_) => _emit()),
      _player.durationStream.listen((_) => _emit()),
      _player.speedStream.listen((_) => _emit()),
      _player.playerStateStream.listen((_) => _emit()),
    ];
  }

  final AudioPlayer _player;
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
    try {
      if (path.startsWith('asset:')) {
        await _player.setAsset(path.substring('asset:'.length));
      } else {
        await _player.setFilePath(path);
      }
      _emit();
    } catch (e) {
      print('JustAudioBackend.loadFile error: $e');
      rethrow;
    }
  }

  @override
  Future<void> play() async {
    try {
      print('JustAudioBackend.play() called');
      await _player.play();
      print('JustAudioBackend.play() completed');
    } catch (e) {
      print('JustAudioBackend.play() error: $e');
      rethrow;
    }
  }

  @override
  Future<void> pause() async {
    try {
      await _player.pause();
    } catch (e) {
      print('JustAudioBackend.pause() error: $e');
      rethrow;
    }
  }

  @override
  Future<void> seek(Duration position) async {
    try {
      await _player.seek(position);
    } catch (e) {
      print('JustAudioBackend.seek() error: $e');
      rethrow;
    }
  }

  @override
  Future<void> setSpeed(double speed) async {
    try {
      await _player.setSpeed(speed);
    } catch (e) {
      print('JustAudioBackend.setSpeed() error: $e');
      rethrow;
    }
  }

  @override
  Future<void> setVolume(double volume) async {
    await _player.setVolume(volume.clamp(0.0, 1.0));
  }

  @override
  Future<void> playChime() => playChimeWithJustAudio();

  void _emit() {
    if (_states.isClosed) return;
    _states.add(
      PlaybackState(
        isPlaying: _player.playing,
        position: _player.position,
        duration: _player.duration ?? Duration.zero,
        speed: _player.speed,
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
