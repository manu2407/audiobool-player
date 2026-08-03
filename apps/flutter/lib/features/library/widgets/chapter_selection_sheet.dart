import 'package:flutter/material.dart';

import '../models/chapter.dart';

/// Modal sheet displaying chapters list and enabling tap-to-seek chapter selection.
class ChapterSelectionSheet extends StatelessWidget {
  final String bookTitle;
  final List<Chapter> chapters;
  final String? currentChapterId;
  final ValueChanged<Chapter> onChapterSelected;

  const ChapterSelectionSheet({
    super.key,
    required this.bookTitle,
    required this.chapters,
    this.currentChapterId,
    required this.onChapterSelected,
  });

  static Future<void> show(
    BuildContext context, {
    required String bookTitle,
    required List<Chapter> chapters,
    String? currentChapterId,
    required ValueChanged<Chapter> onChapterSelected,
  }) {
    return showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (context) => ChapterSelectionSheet(
        bookTitle: bookTitle,
        chapters: chapters,
        currentChapterId: currentChapterId,
        onChapterSelected: (chapter) {
          Navigator.of(context).pop();
          onChapterSelected(chapter);
        },
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return Material(
      color: colorScheme.surface,
      borderRadius: const BorderRadius.vertical(top: Radius.circular(24)),
      clipBehavior: Clip.antiAlias,
      child: Container(
        constraints: BoxConstraints(
          maxHeight: MediaQuery.of(context).size.height * 0.75,
        ),
        padding: EdgeInsets.only(
          top: 16,
          bottom: MediaQuery.of(context).padding.bottom + 16,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            // Drag handle
            Center(
              child: Container(
                width: 36,
                height: 4,
                decoration: BoxDecoration(
                  color: colorScheme.onSurfaceVariant.withValues(alpha: 0.4),
                  borderRadius: BorderRadius.circular(2),
                ),
              ),
            ),
            const SizedBox(height: 16),

            // Header
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 24),
              child: Row(
                children: [
                  Icon(
                    Icons.format_list_bulleted_rounded,
                    color: colorScheme.primary,
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'Chapters',
                          style: theme.textTheme.headlineSmall?.copyWith(
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                        Text(
                          bookTitle,
                          style: theme.textTheme.bodySmall?.copyWith(
                            color: colorScheme.onSurfaceVariant,
                          ),
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                      ],
                    ),
                  ),
                  Chip(
                    label: Text('${chapters.length} chapters'),
                    visualDensity: VisualDensity.compact,
                  ),
                ],
              ),
            ),
            const SizedBox(height: 12),
            const Divider(),

            // Chapters list
            Expanded(
              child: chapters.isEmpty
                  ? Center(
                      child: Padding(
                        padding: const EdgeInsets.all(24),
                        child: Text(
                          'No chapters found for this audiobook.',
                          style: theme.textTheme.bodyMedium?.copyWith(
                            color: colorScheme.onSurfaceVariant,
                          ),
                        ),
                      ),
                    )
                  : ListView.separated(
                      padding: const EdgeInsets.symmetric(horizontal: 16),
                      itemCount: chapters.length,
                      separatorBuilder: (context, index) => const Divider(
                        height: 1,
                        indent: 56,
                      ),
                      itemBuilder: (context, index) {
                        final chapter = chapters[index];
                        final isCurrent = chapter.chapterId == currentChapterId;
                        return ListTile(
                          selected: isCurrent,
                          selectedTileColor: colorScheme.primaryContainer
                              .withValues(alpha: 0.45),
                          leading: CircleAvatar(
                            radius: 16,
                            backgroundColor: colorScheme.primaryContainer,
                            child: Text(
                              '${index + 1}',
                              style: TextStyle(
                                fontSize: 12,
                                fontWeight: FontWeight.bold,
                                color: colorScheme.onPrimaryContainer,
                              ),
                            ),
                          ),
                          title: Text(
                            chapter.displayTitle,
                            style: theme.textTheme.bodyMedium?.copyWith(
                              fontWeight: FontWeight.w600,
                            ),
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                          ),
                          trailing: Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 8,
                              vertical: 4,
                            ),
                            decoration: BoxDecoration(
                              color: colorScheme.surfaceContainerHigh,
                              borderRadius: BorderRadius.circular(6),
                            ),
                            child: Text(
                              chapter.formattedStart,
                              style: theme.textTheme.labelMedium?.copyWith(
                                fontFamily: 'monospace',
                                color: colorScheme.onSurfaceVariant,
                              ),
                            ),
                          ),
                          subtitle: isCurrent
                              ? Text(
                                  'Currently playing',
                                  style: TextStyle(
                                    color: colorScheme.primary,
                                    fontWeight: FontWeight.w600,
                                  ),
                                )
                              : null,
                          onTap: () => onChapterSelected(chapter),
                        );
                      },
                    ),
            ),
          ],
        ),
      ),
    );
  }
}
