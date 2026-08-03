import 'package:flutter/material.dart';
import '../../../core/theme/theme_controller.dart';
import '../../../core/ui/cover_art.dart';
import '../models/book_summary.dart';

/// Standardized audiobook card component with live theme palette support.
class BookCard extends StatelessWidget {
  final BookSummary book;
  final VoidCallback onTap;
  final VoidCallback? onPlayTap;

  const BookCard({
    super.key,
    required this.book,
    required this.onTap,
    this.onPlayTap,
  });

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;

    return Container(
      decoration: BoxDecoration(
        color: palette.bgCard,
        borderRadius: BorderRadius.circular(24.0),
        border: Border.all(
          color: const Color(0x14FFFFFF),
          width: 1,
        ),
      ),
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(24.0),
        child: Padding(
          padding: const EdgeInsets.all(16.0),
          child: Row(
            children: [
              // Cover Art thumbnail with rounded corners
              CoverArt(
                path: book.coverArtPath,
                width: 64,
                height: 64,
                borderRadius: 12.0,
                backgroundColor: palette.bgElevated,
                iconColor: palette.accentPrimary,
              ),
              const SizedBox(width: 16.0),
              // Book Metadata
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      book.title,
                      style: TextStyle(
                        color: palette.textPrimary,
                        fontSize: 16,
                        fontWeight: FontWeight.w600,
                      ),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                    ),
                    if (book.author != null && book.author!.isNotEmpty) ...[
                      const SizedBox(height: 4),
                      Text(
                        book.author!,
                        style: TextStyle(
                          color: palette.textSecondary,
                          fontSize: 13,
                          fontWeight: FontWeight.w400,
                        ),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                      ),
                    ],
                    const SizedBox(height: 8),
                    Row(
                      children: [
                        Container(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 8,
                            vertical: 3,
                          ),
                          decoration: BoxDecoration(
                            color:
                                palette.accentPrimary.withValues(alpha: 0.15),
                            borderRadius: BorderRadius.circular(100.0),
                          ),
                          child: Text(
                            book.format.toUpperCase(),
                            style: TextStyle(
                              color: palette.accentPrimaryLight,
                              fontSize: 10,
                              fontWeight: FontWeight.bold,
                            ),
                          ),
                        ),
                        const SizedBox(width: 8.0),
                        Icon(
                          Icons.schedule_rounded,
                          size: 14,
                          color: palette.textMuted,
                        ),
                        const SizedBox(width: 4),
                        Text(
                          book.formattedDuration,
                          style: TextStyle(
                            color: palette.textMuted,
                            fontSize: 12,
                          ),
                        ),
                      ],
                    ),
                  ],
                ),
              ),
              // Quick Play Hero action button
              if (onPlayTap != null)
                Tooltip(
                  message: 'Play ${book.title}',
                  child: Material(
                    color: Colors.transparent,
                    child: InkWell(
                      onTap: onPlayTap,
                      borderRadius: BorderRadius.circular(100.0),
                      child: Container(
                        width: 44,
                        height: 44,
                        decoration: BoxDecoration(
                          color: palette.accentHero,
                          shape: BoxShape.circle,
                          boxShadow: [
                            BoxShadow(
                              color: palette.accentHero.withValues(alpha: 0.35),
                              blurRadius: 10,
                              offset: const Offset(0, 3),
                            ),
                          ],
                        ),
                        child: const Icon(
                          Icons.play_arrow_rounded,
                          color: Colors.white,
                          size: 26,
                        ),
                      ),
                    ),
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }
}
