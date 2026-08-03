import 'package:flutter/material.dart';

import '../../../core/theme/theme_controller.dart';
import '../../../playback/player_controller.dart';

/// Bottom sheet listing bookmarks for the active book with seek and delete.
class BookmarkListSheet extends StatelessWidget {
  final PlayerController controller;

  const BookmarkListSheet({
    super.key,
    required this.controller,
  });

  static Future<void> show(
    BuildContext context,
    PlayerController controller,
  ) {
    return showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (context) => BookmarkListSheet(controller: controller),
    );
  }

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;

    return AnimatedBuilder(
      animation: controller,
      builder: (context, _) {
        final bookmarks = controller.bookmarks;
        return Container(
          constraints: BoxConstraints(
            maxHeight: MediaQuery.of(context).size.height * 0.7,
          ),
          decoration: BoxDecoration(
            color: palette.bgSurface,
            borderRadius: const BorderRadius.vertical(top: Radius.circular(24)),
          ),
          padding: EdgeInsets.only(
            bottom: MediaQuery.of(context).padding.bottom + 16,
          ),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Center(
                child: Container(
                  width: 36,
                  height: 4,
                  decoration: BoxDecoration(
                    color: palette.textMuted.withValues(alpha: 0.4),
                    borderRadius: BorderRadius.circular(2),
                  ),
                ),
              ),
              const SizedBox(height: 16),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 24),
                child: Row(
                  children: [
                    Icon(Icons.bookmark_rounded, color: palette.accentPrimary),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Text(
                        'Bookmarks (${bookmarks.length})',
                        style: TextStyle(
                          color: palette.textPrimary,
                          fontSize: 18,
                          fontWeight: FontWeight.bold,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 12),
              const Divider(height: 1),
              if (bookmarks.isEmpty)
                Expanded(
                  child: Center(
                    child: Padding(
                      padding: const EdgeInsets.all(24),
                      child: Text(
                        'No bookmarks yet.\nTap Bookmark while listening to add one.',
                        textAlign: TextAlign.center,
                        style: TextStyle(color: palette.textMuted),
                      ),
                    ),
                  ),
                )
              else
                Expanded(
                  child: ListView.separated(
                    padding: const EdgeInsets.symmetric(horizontal: 16),
                    itemCount: bookmarks.length,
                    separatorBuilder: (_, __) => const Divider(
                      height: 1,
                      indent: 16,
                    ),
                    itemBuilder: (context, index) {
                      final bookmark = bookmarks[index];
                      return ListTile(
                        leading: Icon(
                          Icons.bookmark_outline_rounded,
                          color: palette.accentHero,
                        ),
                        title: Text(
                          bookmark.formattedPosition,
                          style: TextStyle(
                            color: palette.textPrimary,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                        subtitle: bookmark.note != null &&
                                bookmark.note!.isNotEmpty
                            ? Text(
                                bookmark.note!,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: TextStyle(color: palette.textSecondary),
                              )
                            : null,
                        trailing: IconButton(
                          icon: Icon(
                            Icons.delete_outline_rounded,
                            color: palette.textMuted,
                          ),
                          tooltip: 'Delete bookmark',
                          onPressed: () =>
                              controller.deleteBookmark(bookmark.id),
                        ),
                        onTap: () {
                          Navigator.of(context).pop();
                          controller.seek(
                            Duration(milliseconds: bookmark.positionMs),
                          );
                        },
                      );
                    },
                  ),
                ),
            ],
          ),
        );
      },
    );
  }
}
