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

  String? loadedPath;
  Duration? seekPosition;

  @override
  Future<void> loadFile({
    required String path,
    String title = '',
    String author = '',
    String? coverArtPath,
    String? bookId,
    List<Map<String, int>> chapters = const [],
  }) async {
    loadedPath = path;
  }

  @override
  Future<void> play() async {}

  @override
  Future<void> pause() async {}

  @override
  Future<void> seek(Duration position) async {
    seekPosition = position;
  }

  @override
  Future<void> setSpeed(double speed) async {}

  @override
  Future<void> setVolume(double volume) async {}

  @override
  Future<void> playChime() async {}

  @override
  Future<void> dispose() => _states.close();
}

void main() {
  testWidgets('AppShell restores the most recently played book, not the newest',
      (tester) async {
    final now = DateTime.now();
    final newestBook = BookSummary(
      bookId: 'newest',
      filePath: '/test/newest.m4b',
      fingerprint: 'newest-fp',
      title: 'Newest Addition',
      durationMs: 3600000,
      format: 'm4b',
      addedAt: now,
    );
    final lastPlayedBook = BookSummary(
      bookId: 'last-played',
      filePath: '/test/last-played.m4b',
      fingerprint: 'last-played-fp',
      title: 'Continue This Book',
      author: 'Last Listener',
      durationMs: 3600000,
      format: 'm4b',
      addedAt: now.subtract(const Duration(days: 30)),
      lastPlayedAt: now.subtract(const Duration(minutes: 2)),
    );
    final olderPlayedBook = BookSummary(
      bookId: 'older-played',
      filePath: '/test/older-played.m4b',
      fingerprint: 'older-played-fp',
      title: 'Previously Played',
      durationMs: 3600000,
      format: 'm4b',
      addedAt: now.subtract(const Duration(days: 1)),
      lastPlayedAt: now.subtract(const Duration(days: 1)),
    );
    final repository = MockLibraryRepository(
      initialBooks: [newestBook, olderPlayedBook, lastPlayedBook],
    );
    await repository.savePlaybackState(
      bookId: lastPlayedBook.bookId,
      position: const Duration(minutes: 10),
      duration: const Duration(hours: 1),
    );
    final fakeBackend = FakePlaybackBackend();

    await tester.pumpWidget(
      MaterialApp(
        home: AppShell(
          repository: repository,
          playbackBackend: fakeBackend,
          initialIndex: 2,
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(fakeBackend.loadedPath, lastPlayedBook.filePath);
    expect(fakeBackend.seekPosition, const Duration(minutes: 9, seconds: 45));
    expect(find.text('Continue This Book'), findsOneWidget);
  });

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
