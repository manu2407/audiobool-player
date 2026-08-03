import 'package:flutter/material.dart';

import '../../../core/theme/theme_controller.dart';
import '../../../playback/player_controller.dart';

/// Active Chapters Panel.
class DesktopChaptersPanel extends StatelessWidget {
  final PlayerController controller;
  final VoidCallback onOpenChapters;

  const DesktopChaptersPanel({
    super.key,
    required this.controller,
    required this.onOpenChapters,
  });

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;

    return AnimatedBuilder(
      animation: controller,
      builder: (context, _) {
        final chapters = controller.chapters;
        final currentChapter = controller.currentChapter;

        return Container(
          color: palette.bgSurface,
          padding: const EdgeInsets.all(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('ACTIVE CHAPTERS (${chapters.length})',
                  style: TextStyle(
                      color: palette.textMuted,
                      fontSize: 11,
                      fontWeight: FontWeight.bold,
                      letterSpacing: 1.1)),
              const SizedBox(height: 12),
              Expanded(
                child: chapters.isEmpty
                    ? Center(
                        child: Text('No chapters available.',
                            style: TextStyle(color: palette.textMuted)))
                    : ListView.builder(
                        itemCount: chapters.length,
                        itemBuilder: (context, index) {
                          final ch = chapters[index];
                          final isCurrent =
                              currentChapter?.chapterId == ch.chapterId;

                          return Padding(
                            padding: const EdgeInsets.only(bottom: 6.0),
                            child: Material(
                              color: isCurrent
                                  ? palette.accentHero.withValues(alpha: 0.12)
                                  : palette.bgCard,
                              borderRadius: BorderRadius.circular(12),
                              clipBehavior: Clip.antiAlias,
                              child: Container(
                                decoration: BoxDecoration(
                                  border: Border.all(
                                    color: isCurrent
                                        ? palette.accentHero
                                        : const Color(0x14FFFFFF),
                                  ),
                                  borderRadius: BorderRadius.circular(12),
                                ),
                                child: ListTile(
                                  dense: true,
                                  contentPadding: const EdgeInsets.symmetric(
                                      horizontal: 12, vertical: 2),
                                  leading: Text('${ch.chapterIndex + 1}',
                                      style: TextStyle(
                                          color: isCurrent
                                              ? palette.accentHero
                                              : palette.textMuted,
                                          fontSize: 12,
                                          fontWeight: FontWeight.bold)),
                                  title: Text(
                                    ch.displayTitle,
                                    style: TextStyle(
                                      color: isCurrent
                                          ? palette.textPrimary
                                          : palette.textSecondary,
                                      fontSize: 13,
                                      fontWeight: isCurrent
                                          ? FontWeight.bold
                                          : FontWeight.normal,
                                    ),
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                  ),
                                  trailing: isCurrent
                                      ? Icon(Icons.bar_chart_rounded,
                                          color: palette.accentHero, size: 16)
                                      : null,
                                  onTap: () => controller
                                      .seek(Duration(milliseconds: ch.startMs)),
                                ),
                              ),
                            ),
                          );
                        },
                      ),
              ),
              const SizedBox(height: 12),
              SizedBox(
                width: double.infinity,
                child: OutlinedButton(
                  style: OutlinedButton.styleFrom(
                    side: const BorderSide(color: Color(0x14FFFFFF)),
                    shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(12)),
                  ),
                  onPressed: onOpenChapters,
                  child: Text('View Full Chapter List',
                      style: TextStyle(
                          color: palette.textSecondary, fontSize: 12)),
                ),
              ),
            ],
          ),
        );
      },
    );
  }
}
