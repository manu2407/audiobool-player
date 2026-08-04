import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:audiobool_player/features/library/library_page.dart';
import 'package:audiobool_player/features/library/models/book_summary.dart';
import 'package:audiobool_player/features/library/repository/mock_library_repository.dart';

void main() {
  group('LibraryPage', () {
    test('returns default sample books from the mock repository', () async {
      final repository = MockLibraryRepository();

      final books = await repository.fetchBooks();

      expect(books.first.title, 'Project Hail Mary');
      expect(books.first.author, 'Andy Weir');

      repository.dispose();
    });

    testWidgets('renders empty state when repository has no books',
        (tester) async {
      final repository = MockLibraryRepository(initialBooks: []);

      await tester.pumpWidget(
        MaterialApp(
          home: LibraryPage(
            repository: repository,
            onBookSelected: (_) {},
          ),
        ),
      );
      await tester.pumpAndSettle();

      expect(find.text('No Audiobooks Found'), findsOneWidget);
      expect(find.text('Choose Audiobook Folder'), findsOneWidget);

      repository.dispose();
    });

    testWidgets('renders book cards when repository contains books',
        (tester) async {
      final sampleBooks = [
        BookSummary(
          bookId: 'b1',
          filePath: '/path/test.m4b',
          fingerprint: 'fp1',
          title: 'Test Audiobook Title',
          author: 'Test Author',
          durationMs: 3600000,
          format: 'm4b',
          addedAt: DateTime.now(),
        ),
      ];
      final repository = MockLibraryRepository(initialBooks: sampleBooks);

      await tester.pumpWidget(
        MaterialApp(
          home: LibraryPage(
            repository: repository,
            onBookSelected: (_) {},
          ),
        ),
      );
      await tester.pumpAndSettle();

      expect(find.text('Test Audiobook Title'), findsOneWidget);
      expect(find.text('Test Author'), findsOneWidget);
      expect(find.text('M4B'), findsOneWidget);

      repository.dispose();
    });

    testWidgets('refreshes when the watched folder changes', (tester) async {
      final repository = MockLibraryRepository(initialBooks: []);
      await tester.pumpWidget(
        MaterialApp(
          home: LibraryPage(
            repository: repository,
            onBookSelected: (_) {},
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.text('No Audiobooks Found'), findsOneWidget);

      repository.simulateLibraryChange([
        BookSummary(
          bookId: 'uploaded',
          filePath: '/path/uploaded.m4b',
          fingerprint: 'uploaded-fingerprint',
          title: 'Automatically Detected',
          durationMs: 3600000,
          format: 'm4b',
          addedAt: DateTime.now(),
        ),
      ]);
      await tester.pumpAndSettle();

      expect(find.text('Automatically Detected'), findsOneWidget);
      expect(find.text('No Audiobooks Found'), findsNothing);
      repository.dispose();
    });

    testWidgets('filters book list when query is entered into search bar',
        (tester) async {
      final sampleBooks = [
        BookSummary(
          bookId: 'b1',
          filePath: '/path/dune.m4b',
          fingerprint: 'fp1',
          title: 'Dune',
          author: 'Frank Herbert',
          durationMs: 3600000,
          format: 'm4b',
          addedAt: DateTime.now(),
        ),
        BookSummary(
          bookId: 'b2',
          filePath: '/path/hobbit.m4b',
          fingerprint: 'fp2',
          title: 'The Hobbit',
          author: 'J.R.R. Tolkien',
          durationMs: 3600000,
          format: 'm4b',
          addedAt: DateTime.now(),
        ),
      ];
      final repository = MockLibraryRepository(initialBooks: sampleBooks);

      await tester.pumpWidget(
        MaterialApp(
          home: LibraryPage(
            repository: repository,
            onBookSelected: (_) {},
          ),
        ),
      );
      await tester.pumpAndSettle();

      expect(find.text('Dune'), findsOneWidget);
      expect(find.text('The Hobbit'), findsOneWidget);

      // Enter search query "Hobbit"
      await tester.enterText(find.byType(TextField), 'Hobbit');
      await tester.pump(const Duration(milliseconds: 350));
      await tester.pumpAndSettle();

      expect(find.text('The Hobbit'), findsOneWidget);
      expect(find.text('Dune'), findsNothing);

      repository.dispose();
    });

    testWidgets('invokes onBookSelected when play button on card is tapped',
        (tester) async {
      BookSummary? selectedBook;
      final sampleBooks = [
        BookSummary(
          bookId: 'b1',
          filePath: '/path/selected.m4b',
          fingerprint: 'fp1',
          title: 'Playable Book',
          author: 'Author Name',
          durationMs: 7200000,
          format: 'm4b',
          addedAt: DateTime.now(),
        ),
      ];
      final repository = MockLibraryRepository(initialBooks: sampleBooks);

      await tester.pumpWidget(
        MaterialApp(
          home: LibraryPage(
            repository: repository,
            onBookSelected: (book) => selectedBook = book,
          ),
        ),
      );
      await tester.pumpAndSettle();

      final playButton = find.byTooltip('Play Playable Book');
      expect(playButton, findsOneWidget);

      await tester.tap(playButton);
      await tester.pumpAndSettle();

      expect(selectedBook, isNotNull);
      expect(selectedBook!.title, equals('Playable Book'));
      expect(selectedBook!.filePath, equals('/path/selected.m4b'));

      repository.dispose();
    });
  });
}
