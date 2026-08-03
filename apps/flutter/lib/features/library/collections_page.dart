import 'package:flutter/material.dart';

import '../../core/theme/theme_controller.dart';
import '../../core/ui/cover_art.dart';
import '../../core/ui/glass_card.dart';
import 'models/book_summary.dart';
import 'repository/library_repository.dart';

/// Collections Page for Audiobool: Displays audiobooks organized by Series & Authors.
class CollectionsPage extends StatefulWidget {
  final LibraryRepository repository;
  final ValueChanged<BookSummary> onBookSelected;

  const CollectionsPage({
    super.key,
    required this.repository,
    required this.onBookSelected,
  });

  @override
  State<CollectionsPage> createState() => _CollectionsPageState();
}

class _CollectionsPageState extends State<CollectionsPage> {
  List<BookSummary> _books = [];
  bool _isLoading = true;

  @override
  void initState() {
    super.initState();
    _loadBooks();
  }

  Future<void> _loadBooks() async {
    final books = await widget.repository.fetchBooks();
    if (mounted) {
      setState(() {
        _books = books;
        _isLoading = false;
      });
    }
  }

  /// Groups books by series name, unsorted books land in 'Other'.
  Map<String, List<BookSummary>> get _seriesGroups {
    final groups = <String, List<BookSummary>>{};
    for (final book in _books) {
      final series = (book.series ?? '').trim();
      final key = series.isEmpty ? 'Other' : series;
      (groups[key] ??= []).add(book);
    }
    return Map.fromEntries(
      groups.entries.toList()
        ..sort((a, b) => a.key.toLowerCase().compareTo(b.key.toLowerCase())),
    );
  }

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;

    return Scaffold(
      backgroundColor: palette.bgBase,
      appBar: AppBar(
        backgroundColor: Colors.transparent,
        elevation: 0,
        scrolledUnderElevation: 0,
        title: Row(
          children: [
            Icon(Icons.collections_bookmark_rounded,
                color: palette.accentPrimary, size: 22),
            const SizedBox(width: 8),
            Text(
              'Collections & Series',
              style: TextStyle(
                color: palette.textPrimary,
                fontSize: 20,
                fontWeight: FontWeight.bold,
              ),
            ),
          ],
        ),
      ),
      body: SafeArea(
        child: _isLoading
            ? Center(
                child: CircularProgressIndicator(color: palette.accentPrimary))
            : RefreshIndicator(
                onRefresh: _loadBooks,
                color: palette.accentPrimary,
                backgroundColor: palette.bgCard,
                child: _books.isEmpty
                    ? ListView(
                        physics: const AlwaysScrollableScrollPhysics(),
                        padding: const EdgeInsets.only(bottom: 110),
                        children: [
                          SizedBox(
                            height: MediaQuery.of(context).size.height * 0.6,
                            child: Center(
                              child: Text(
                                'No audiobooks yet.\nAdd a folder to build your collections.',
                                textAlign: TextAlign.center,
                                style: TextStyle(color: palette.textMuted),
                              ),
                            ),
                          ),
                        ],
                      )
                    : ListView(
                        padding:
                            const EdgeInsets.fromLTRB(16.0, 8.0, 16.0, 110),
                        children: [
                          Text(
                            'All Series',
                            style: TextStyle(
                              color: palette.textPrimary,
                              fontSize: 16,
                              fontWeight: FontWeight.bold,
                            ),
                          ),
                          const SizedBox(height: 12),
                          for (final entry in _seriesGroups.entries) ...[
                            _buildSeriesCard(palette, entry.key, entry.value),
                            const SizedBox(height: 12),
                          ],
                        ],
                      ),
              ),
      ),
    );
  }

  Widget _buildSeriesCard(
    AppThemePalette palette,
    String seriesName,
    List<BookSummary> books,
  ) {
    final firstAuthor = books.map((book) => book.author).firstWhere(
          (author) => author != null && author.isNotEmpty,
          orElse: () => null,
        );
    final narrators = books
        .map((book) => book.narrator)
        .where((narrator) => narrator != null && narrator.isNotEmpty)
        .toSet();

    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(Icons.auto_stories_rounded,
                  color: palette.accentHero, size: 20),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  seriesName,
                  style: TextStyle(
                    color: palette.textPrimary,
                    fontSize: 16,
                    fontWeight: FontWeight.bold,
                  ),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                ),
              ),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                decoration: BoxDecoration(
                  color: palette.accentPrimary.withValues(alpha: 0.15),
                  borderRadius: BorderRadius.circular(100),
                ),
                child: Text(
                  '${books.length} Book${books.length == 1 ? '' : 's'}',
                  style: TextStyle(
                    color: palette.accentPrimaryLight,
                    fontSize: 11,
                    fontWeight: FontWeight.bold,
                  ),
                ),
              ),
            ],
          ),
          if (firstAuthor != null || narrators.isNotEmpty) ...[
            const SizedBox(height: 8),
            Text(
              [
                if (firstAuthor != null) 'Author: $firstAuthor',
                if (narrators.isNotEmpty) 'Narrator: ${narrators.join(', ')}',
              ].join(' • '),
              style: TextStyle(
                color: palette.textSecondary,
                fontSize: 13,
              ),
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
            ),
          ],
          const SizedBox(height: 16),
          ...books.map((book) => Material(
                color: Colors.transparent,
                child: ListTile(
                  contentPadding: EdgeInsets.zero,
                  leading: CoverArt(
                    path: book.coverArtPath,
                    width: 44,
                    height: 44,
                    borderRadius: 8,
                    backgroundColor: palette.bgElevated,
                    iconColor: palette.accentPrimary,
                  ),
                  title: Text(book.title,
                      style: TextStyle(
                          color: palette.textPrimary,
                          fontWeight: FontWeight.w600)),
                  subtitle: Text(book.formattedDuration,
                      style: TextStyle(color: palette.textMuted, fontSize: 12)),
                  trailing: Icon(Icons.chevron_right_rounded,
                      color: palette.textMuted),
                  onTap: () => widget.onBookSelected(book),
                ),
              )),
        ],
      ),
    );
  }
}
