import 'package:flutter/material.dart';

import '../theme/theme_controller.dart';
import 'cover_art.dart';
import '../../features/library/models/book_summary.dart';
import '../../features/library/repository/library_repository.dart';
import '../../playback/player_controller.dart';

/// Desktop Navigation Sidebar.
class DesktopNavSidebar extends StatefulWidget {
  final int selectedIndex;
  final ValueChanged<int> onDestinationSelected;
  final PlayerController playerController;
  final LibraryRepository repository;
  final ValueChanged<BookSummary> onBookSelected;

  const DesktopNavSidebar({
    super.key,
    required this.selectedIndex,
    required this.onDestinationSelected,
    required this.playerController,
    required this.repository,
    required this.onBookSelected,
  });

  @override
  State<DesktopNavSidebar> createState() => _DesktopNavSidebarState();
}

class _DesktopNavSidebarState extends State<DesktopNavSidebar> {
  List<BookSummary> _books = [];

  @override
  void initState() {
    super.initState();
    _loadBooks();
  }

  Future<void> _loadBooks() async {
    final books = await widget.repository.fetchBooks();
    if (mounted) {
      setState(() => _books = books);
    }
  }

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;

    final navItems = [
      ('Local Library', Icons.grid_view_outlined, Icons.grid_view_rounded),
      (
        'Collections',
        Icons.collections_bookmark_outlined,
        Icons.collections_bookmark_rounded
      ),
      ('Now Playing', Icons.headphones_outlined, Icons.headphones_rounded),
      ('History', Icons.history_outlined, Icons.history_rounded),
      ('Settings', Icons.tune_outlined, Icons.tune_rounded),
    ];

    return Container(
      width: 240,
      color: palette.bgSurface,
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          // Audiobool Branding
          Row(
            children: [
              Icon(Icons.headphones_rounded,
                  color: palette.accentHero, size: 24),
              const SizedBox(width: 10),
              Text(
                'Audiobool',
                style: TextStyle(
                  color: palette.textPrimary,
                  fontSize: 18,
                  fontWeight: FontWeight.bold,
                ),
              ),
            ],
          ),
          const SizedBox(height: 24),

          // Primary Navigation Menu
          Text('NAVIGATION',
              style: TextStyle(
                  color: palette.textMuted,
                  fontSize: 10,
                  fontWeight: FontWeight.bold,
                  letterSpacing: 1.1)),
          const SizedBox(height: 8),

          ...List.generate(navItems.length, (index) {
            final (label, icon, activeIcon) = navItems[index];
            final isSelected = index == widget.selectedIndex;

            return Padding(
              padding: const EdgeInsets.only(bottom: 4.0),
              child: Material(
                color: isSelected ? palette.accentPrimary : Colors.transparent,
                borderRadius: BorderRadius.circular(12),
                clipBehavior: Clip.antiAlias,
                child: ListTile(
                  dense: true,
                  contentPadding: const EdgeInsets.symmetric(horizontal: 12),
                  leading: Icon(isSelected ? activeIcon : icon,
                      color: isSelected ? Colors.white : palette.textSecondary,
                      size: 20),
                  title: Text(
                    label,
                    style: TextStyle(
                      color: isSelected ? Colors.white : palette.textSecondary,
                      fontSize: 13,
                      fontWeight:
                          isSelected ? FontWeight.bold : FontWeight.normal,
                    ),
                  ),
                  onTap: () => widget.onDestinationSelected(index),
                ),
              ),
            );
          }),

          const SizedBox(height: 20),

          // Local Audiobooks Section
          Text('AUDIOBOOKS (${_books.length})',
              style: TextStyle(
                  color: palette.textMuted,
                  fontSize: 10,
                  fontWeight: FontWeight.bold,
                  letterSpacing: 1.1)),
          const SizedBox(height: 8),

          Expanded(
            child: _books.isEmpty
                ? Align(
                    alignment: Alignment.topLeft,
                    child: Padding(
                      padding: const EdgeInsets.symmetric(
                          horizontal: 4, vertical: 8),
                      child: Text(
                        'No local audiobooks found.',
                        style:
                            TextStyle(color: palette.textMuted, fontSize: 12),
                      ),
                    ),
                  )
                : ListView.builder(
                    itemCount: _books.length,
                    itemBuilder: (context, index) {
                      final book = _books[index];
                      return ListTile(
                        dense: true,
                        contentPadding: EdgeInsets.zero,
                        leading: CoverArt(
                          path: book.coverArtPath,
                          width: 32,
                          height: 32,
                          borderRadius: 6,
                          backgroundColor: palette.bgElevated,
                          iconColor: palette.accentPrimary,
                          icon: Icons.menu_book_rounded,
                        ),
                        title: Text(book.title,
                            style: TextStyle(
                                color: palette.textPrimary,
                                fontSize: 12,
                                fontWeight: FontWeight.w600),
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis),
                        subtitle: Text(book.author ?? 'Local File',
                            style: TextStyle(
                                color: palette.textMuted, fontSize: 10),
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis),
                        onTap: () => widget.onBookSelected(book),
                      );
                    },
                  ),
          ),

          // Now Playing Mini Card at Bottom of Left Sidebar
          if (widget.playerController.hasSource)
            Container(
              padding: const EdgeInsets.all(10),
              decoration: BoxDecoration(
                color: palette.bgCard,
                borderRadius: BorderRadius.circular(14),
                border: Border.all(color: const Color(0x14FFFFFF)),
              ),
              child: Row(
                children: [
                  CoverArt(
                    path: widget.playerController.coverArtPath,
                    width: 36,
                    height: 36,
                    borderRadius: 6,
                    backgroundColor: palette.bgElevated,
                    iconColor: palette.accentPrimary,
                    icon: Icons.menu_book_rounded,
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          widget.playerController.title,
                          style: TextStyle(
                              color: palette.textPrimary,
                              fontSize: 12,
                              fontWeight: FontWeight.bold),
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                        Text(
                          widget.playerController.currentChapter
                                  ?.displayTitle ??
                              'Playing',
                          style:
                              TextStyle(color: palette.textMuted, fontSize: 10),
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}
