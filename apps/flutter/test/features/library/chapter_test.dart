import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:audiobool_player/features/library/models/chapter.dart';
import 'package:audiobool_player/features/library/widgets/chapter_selection_sheet.dart';

void main() {
  group('ChapterSelectionSheet', () {
    testWidgets('renders chapters list with formatted timestamps',
        (tester) async {
      final chapters = [
        const Chapter(
          chapterId: 'ch1',
          bookId: 'b1',
          title: 'Chapter 1: The Gathering',
          startMs: 0,
          endMs: 300000,
          chapterIndex: 0,
        ),
        const Chapter(
          chapterId: 'ch2',
          bookId: 'b1',
          title: 'Chapter 2: The Journey',
          startMs: 300000,
          endMs: 900000,
          chapterIndex: 1,
        ),
      ];

      await tester.pumpWidget(
        MaterialApp(
          home: Scaffold(
            body: Builder(
              builder: (context) => ElevatedButton(
                onPressed: () => ChapterSelectionSheet.show(
                  context,
                  bookTitle: 'Test Book Title',
                  chapters: chapters,
                  onChapterSelected: (_) {},
                ),
                child: const Text('Open Chapters'),
              ),
            ),
          ),
        ),
      );

      await tester.tap(find.text('Open Chapters'));
      await tester.pumpAndSettle();

      expect(find.text('Chapters'), findsOneWidget);
      expect(find.text('Test Book Title'), findsOneWidget);
      expect(find.text('Chapter 1: The Gathering'), findsOneWidget);
      expect(find.text('00:00'), findsOneWidget);
      expect(find.text('Chapter 2: The Journey'), findsOneWidget);
      expect(find.text('05:00'), findsOneWidget);
    });

    testWidgets('triggers onChapterSelected callback when a chapter is tapped',
        (tester) async {
      Chapter? selected;
      final chapters = [
        const Chapter(
          chapterId: 'ch1',
          bookId: 'b1',
          title: 'Chapter 1: Arrival',
          startMs: 0,
          endMs: 300000,
          chapterIndex: 0,
        ),
      ];

      await tester.pumpWidget(
        MaterialApp(
          home: Scaffold(
            body: Builder(
              builder: (context) => ElevatedButton(
                onPressed: () => ChapterSelectionSheet.show(
                  context,
                  bookTitle: 'Test Book',
                  chapters: chapters,
                  onChapterSelected: (ch) => selected = ch,
                ),
                child: const Text('Open'),
              ),
            ),
          ),
        ),
      );

      await tester.tap(find.text('Open'));
      await tester.pumpAndSettle();

      await tester.tap(find.text('Chapter 1: Arrival'));
      await tester.pumpAndSettle();

      expect(selected, isNotNull);
      expect(selected!.title, equals('Chapter 1: Arrival'));
    });
  });
}
