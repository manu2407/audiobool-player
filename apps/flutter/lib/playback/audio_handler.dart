import 'dart:io';

import 'package:audio_service/audio_service.dart';
import 'package:audio_session/audio_session.dart';
import 'package:flutter/services.dart';
import 'package:just_audio/just_audio.dart';
import 'package:path_provider/path_provider.dart';

/// Background audio handler: owns the `just_audio` player and bridges it to
/// the system media session so playback keeps running in the background with
/// notification / lock screen controls.
class AudiobookAudioHandler extends BaseAudioHandler {
  AudiobookAudioHandler() {
    _setup();
  }

  final AudioPlayer _player = AudioPlayer();
  List<Map<String, int>> _chapters = const [];

  Future<void> _setup() async {
    final session = await AudioSession.instance;
    await session.configure(const AudioSessionConfiguration.speech());
    _player.positionStream.listen((_) => _broadcastState());
    _player.durationStream.listen((_) => _broadcastState());
    _player.playerStateStream.listen((_) => _broadcastState());
    _player.speedStream.listen((_) => _broadcastState());
    _broadcastState();
  }

  void _broadcastState() {
    playbackState.add(
      playbackState.value.copyWith(
        controls: [
          MediaControl.rewind,
          MediaControl.skipToPrevious,
          _player.playing ? MediaControl.pause : MediaControl.play,
          MediaControl.skipToNext,
          MediaControl.fastForward,
        ],
        systemActions: const {
          MediaAction.seek,
          MediaAction.seekForward,
          MediaAction.seekBackward,
        },
        androidCompactActionIndices: const [1, 2, 3],
        processingState: _processingState(),
        playing: _player.playing,
        updatePosition: _player.position,
        bufferedPosition: _player.bufferedPosition,
        speed: _player.speed,
      ),
    );
  }

  AudioProcessingState _processingState() {
    switch (_player.processingState) {
      case ProcessingState.idle:
        return AudioProcessingState.idle;
      case ProcessingState.loading:
      case ProcessingState.buffering:
        return AudioProcessingState.loading;
      case ProcessingState.ready:
        return AudioProcessingState.ready;
      case ProcessingState.completed:
        return AudioProcessingState.completed;
    }
  }

  @override
  Future<void> play() => _player.play();

  @override
  Future<void> pause() => _player.pause();

  @override
  Future<void> seek(Duration position) => _player.seek(position);

  @override
  Future<void> rewind() => _player.seek(
        _player.position - const Duration(seconds: 30),
      );

  @override
  Future<void> fastForward() => _player.seek(
        _player.position + const Duration(seconds: 30),
      );

  @override
  Future<void> skipToNext() async {
    final index = _currentChapterIndex();
    if (index == -1) return;
    if (index < _chapters.length - 1) {
      await _player.seek(
        Duration(milliseconds: _chapters[index + 1]['startMs']!),
      );
    } else if (_player.position < (_player.duration ?? Duration.zero)) {
      await _player.seek(_player.duration ?? Duration.zero);
    }
  }

  @override
  Future<void> skipToPrevious() async {
    final index = _currentChapterIndex();
    if (index == -1) return;
    final startMs = _chapters[index]['startMs']!;
    if (_player.position.inMilliseconds - startMs > 5000) {
      await _player.seek(Duration(milliseconds: startMs));
    } else if (index > 0) {
      await _player.seek(
        Duration(milliseconds: _chapters[index - 1]['startMs']!),
      );
    } else {
      await _player.seek(Duration.zero);
    }
  }

  @override
  Future<void> stop() async {
    await _player.stop();
    await super.stop();
  }

  @override
  Future<dynamic> customAction(String name, [dynamic arguments]) async {
    switch (name) {
      case 'load':
        await _handleLoad(
          Map<String, dynamic>.from(arguments as Map),
        );
        return null;
      case 'setSpeed':
        await _player.setSpeed((arguments as num).toDouble());
        _broadcastState();
        return null;
      case 'setVolume':
        await _player.setVolume((arguments as num).toDouble());
        return null;
    }
    return null;
  }

  Future<void> _handleLoad(Map<String, dynamic> args) async {
    final path = args['path'] as String;
    final bookId = (args['bookId'] as String?) ?? path;
    _chapters = ((args['chapters'] as List?) ?? const [])
        .map((c) => Map<String, int>.from(c as Map))
        .toList();
    if (path.startsWith('asset:')) {
      await _player.setAsset(path.substring('asset:'.length));
    } else {
      await _player.setFilePath(path);
    }
    final artPath =
        await _materializeArt(args['coverArtPath'] as String?, bookId);
    mediaItem.add(
      MediaItem(
        id: bookId,
        title: (args['title'] as String?) ?? 'Audiobook',
        album: (args['author'] as String?) ?? 'Unknown author',
        duration: _player.duration,
        artUri: artPath != null ? Uri.file(artPath) : null,
      ),
    );
    _broadcastState();
  }

  /// Returns an absolute file path for the cover art. Flutter asset covers
  /// (`assets/...` or `asset:...`) are copied into the app cache so the
  /// Android notification loader can read them.
  Future<String?> _materializeArt(String? coverArtPath, String bookId) async {
    if (coverArtPath == null) return null;
    if (coverArtPath.startsWith('/')) return coverArtPath;
    final assetName = coverArtPath.startsWith('asset:')
        ? coverArtPath.substring('asset:'.length)
        : coverArtPath;
    try {
      final bytes = await rootBundle.load(assetName);
      final dir = await getTemporaryDirectory();
      final file = File('${dir.path}/$bookId-cover.jpg');
      if (!await file.exists()) {
        await file.writeAsBytes(bytes.buffer.asUint8List(), flush: true);
      }
      return file.path;
    } catch (_) {
      return null;
    }
  }

  int _currentChapterIndex() {
    final positionMs = _player.position.inMilliseconds;
    for (var index = 0; index < _chapters.length; index++) {
      final chapter = _chapters[index];
      final endMs = index < _chapters.length - 1
          ? chapter['endMs']!
          : _player.duration?.inMilliseconds ?? chapter['endMs']!;
      if (positionMs >= chapter['startMs']! && positionMs < endMs) {
        return index;
      }
    }
    return -1;
  }
}

/// The app-wide background handler, initialized in `main()` on mobile
/// platforms. Consumed by [AudioServiceBackend].
AudiobookAudioHandler? audioServiceHandler;
