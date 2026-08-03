import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:audiobool_player/app_shell.dart';
import 'package:audiobool_player/features/library/models/book_summary.dart';
import 'package:audiobool_player/features/library/repository/mock_library_repository.dart';
import 'package:audiobool_player/playback/playback_backend.dart';
import 'package:audiobool_player/playback/playback_state.dart';

class FakePlaybackBackend implements PlaybackBackend {
  final StreamController<PlaybackState> _states =
      StreamController<PlaybackState>.broadcast();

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
  Future<void> seek(Duration position) async {}

  @override
  Future<void> setSpeed(double speed) async {}

  @override
  Future<void> dispose() => _states.close();
}

void main() {
  testWidgets(
      'AppShell loads book into player and switches tab when book is selected',
      (tester) async {
    final sampleBooks = [
      BookSummary(
        bookId: 'b1',
        filePath: '/test/audiobook.m4b',
        fingerprint: 'fp1',
        title: 'Project Hail Mary',
        author: 'Andy Weir',
        durationMs: 3600000,
        format: 'm4b',
        addedAt: DateTime.now(),
      ),
    ];
    final repository = MockLibraryRepository(initialBooks: sampleBooks);
    final fakeBackend = FakePlaybackBackend();

    await tester.pumpWidget(
      MaterialApp(
        home: AppShell(
          repository: repository,
          playbackBackend: fakeBackend,
        ),
      ),
    );
    await tester.pumpAndSettle();

    // Verify Library page is visible initially
    expect(find.text('Project Hail Mary'), findsOneWidget);

    // Tap quick play button on the book card
    final playButton = find.byTooltip('Play Project Hail Mary');
    await tester.tap(playButton);
    await tester.pumpAndSettle();

    // Verify view navigated to Player tab showing loaded book title & author
    expect(find.text('Now Playing'), findsOneWidget);
    expect(find.text('Andy Weir'), findsOneWidget);
    expect(find.byIcon(Icons.replay_30_rounded), findsOneWidget);
    expect(find.byIcon(Icons.forward_30_rounded), findsOneWidget);
  });
}
