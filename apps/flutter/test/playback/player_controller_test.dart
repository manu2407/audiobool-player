import 'dart:async';

import 'package:flutter_test/flutter_test.dart';

import 'package:audiobool_player/features/library/models/chapter.dart';
import 'package:audiobool_player/playback/playback_backend.dart';
import 'package:audiobool_player/playback/playback_state.dart';
import 'package:audiobool_player/playback/player_controller.dart';

void main() {
  test('skip is clamped to the loaded duration', () async {
    final backend = FakePlaybackBackend();
    final controller = PlayerController(backend);

    await controller.loadFile(path: '/book.m4b', title: 'Book');
    backend.emit(
      const PlaybackState(
        duration: Duration(minutes: 10),
        position: Duration(seconds: 5),
      ),
    );
    await Future<void>.delayed(Duration.zero);

    await controller.skipBy(const Duration(seconds: -30));
    expect(backend.lastSeek, Duration.zero);

    backend.emit(
      const PlaybackState(
        duration: Duration(minutes: 10),
        position: Duration(minutes: 9, seconds: 50),
      ),
    );
    await Future<void>.delayed(Duration.zero);
    await controller.skipBy(const Duration(seconds: 30));
    expect(backend.lastSeek, const Duration(minutes: 10));

    controller.dispose();
  });

  test('resolves the active chapter from playback position', () async {
    final backend = FakePlaybackBackend();
    final controller = PlayerController(backend);

    await controller.loadFile(
      path: '/book.m4b',
      title: 'Book',
      chapters: const [
        Chapter(
          chapterId: 'ch1',
          bookId: 'b1',
          title: 'First',
          startMs: 0,
          endMs: 1000,
          chapterIndex: 0,
        ),
        Chapter(
          chapterId: 'ch2',
          bookId: 'b1',
          title: 'Second',
          startMs: 1000,
          endMs: 2000,
          chapterIndex: 1,
        ),
      ],
    );
    backend.emit(
      const PlaybackState(
        duration: Duration(seconds: 2),
        position: Duration(milliseconds: 1500),
      ),
    );
    await Future<void>.delayed(Duration.zero);

    expect(controller.currentChapter?.chapterId, 'ch2');
    controller.dispose();
  });
}

class FakePlaybackBackend implements PlaybackBackend {
  final StreamController<PlaybackState> _states =
      StreamController<PlaybackState>.broadcast();
  Duration? lastSeek;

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
  }) async {}

  @override
  Future<void> play() async {}

  @override
  Future<void> pause() async {}

  @override
  Future<void> seek(Duration position) async => lastSeek = position;

  @override
  Future<void> setSpeed(double speed) async {}

  @override
  Future<void> setVolume(double volume) async {}

  @override
  Future<void> playChime() async {}

  void emit(PlaybackState state) => _states.add(state);

  @override
  Future<void> dispose() => _states.close();
}
