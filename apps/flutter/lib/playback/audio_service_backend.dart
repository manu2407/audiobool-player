import 'dart:async';

import 'package:audio_service/audio_service.dart' as audio;
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:rxdart/rxdart.dart';

import 'audio_handler.dart';
import 'chime.dart';
import 'playback_backend.dart';
import 'playback_state.dart';

/// Mobile and Apple backend that forwards playback to the audio_service
/// background handler so the system notification and lock screen stay in sync.
class AudioServiceBackend implements PlaybackBackend {
  AudioServiceBackend({AudiobookAudioHandler? handler})
      : _handler = handler ?? audioServiceHandler! {
    _subscription = Rx.combineLatest3<
        audio.PlaybackState,
        audio.MediaItem?,
        double?,
        PlaybackState>(
      _handler.playbackState,
      _handler.mediaItem,
      _speed,
      (state, item, speed) => PlaybackState(
        isPlaying: state.playing,
        position: state.position,
        duration: item?.duration ?? Duration.zero,
        speed: speed ?? state.speed,
      ),
    ).listen(_states.add);
  }

  final AudiobookAudioHandler _handler;
  final BehaviorSubject<double?> _speed = BehaviorSubject.seeded(null);
  final StreamController<PlaybackState> _states =
      StreamController<PlaybackState>.broadcast();
  late final StreamSubscription<PlaybackState> _subscription;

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
    await _handler.customAction(
      'load',
      {
        'path': path,
        'title': title,
        'author': author,
        'coverArtPath': coverArtPath,
        'bookId': bookId,
        'chapters': chapters,
      },
    );
  }

  @override
  Future<void> play() => _handler.play();

  @override
  Future<void> pause() => _handler.pause();

  @override
  Future<void> seek(Duration position) => _handler.seek(position);

  @override
  Future<void> setSpeed(double speed) async {
    _speed.add(speed);
    await _handler.customAction('setSpeed', speed);
  }

  @override
  Future<void> setVolume(double volume) async {
    await _handler.customAction('setVolume', volume.clamp(0.0, 1.0));
  }

  @override
  Future<void> playChime() => playChimeWithJustAudio();

  @override
  Future<void> dispose() async {
    await _subscription.cancel();
    await _states.close();
  }
}

const MethodChannel _notificationChannel =
    MethodChannel('audiobool/notifications');

bool _notificationPermissionRequested = false;

/// Requests Android 13+ notification permission once so the media controls
/// notification can be shown. No-op on other platforms.
Future<void> requestNotificationPermission() async {
  if (_notificationPermissionRequested) return;
  _notificationPermissionRequested = true;
  if (defaultTargetPlatform != TargetPlatform.android) return;
  try {
    await _notificationChannel.invokeMethod('requestNotificationPermission');
  } catch (_) {
    // Channel unavailable (e.g. Android < 13); permission not required.
  }
}
