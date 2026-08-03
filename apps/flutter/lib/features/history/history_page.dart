import 'package:flutter/material.dart';

import '../../core/theme/theme_controller.dart';
import '../../core/ui/cover_art.dart';
import '../../core/ui/glass_card.dart';
import '../library/models/book_summary.dart';
import '../library/repository/library_repository.dart';
import '../library/repository/resume_loader.dart';
import '../player/models/playback_resume.dart';

/// History & Listening Analytics Page for Audiobool.
class HistoryPage extends StatefulWidget {
  final LibraryRepository repository;
  final ValueChanged<BookSummary> onBookSelected;

  const HistoryPage({
    super.key,
    required this.repository,
    required this.onBookSelected,
  });

  @override
  State<HistoryPage> createState() => _HistoryPageState();
}

class _HistoryPageState extends State<HistoryPage> {
  List<BookSummary> _historyBooks = [];
  Map<String, PlaybackResume> _resumes = {};
  bool _isLoading = true;

  @override
  void initState() {
    super.initState();
    _loadHistory();
  }

  Future<void> _loadHistory() async {
    final books = await widget.repository.fetchBooks();
    final played = books.where((book) => book.lastPlayedAt != null).toList()
      ..sort((a, b) => b.lastPlayedAt!.compareTo(a.lastPlayedAt!));
    final resumes = await loadPlaybackResumes(widget.repository, played);
    if (mounted) {
      setState(() {
        _historyBooks = played;
        _resumes = resumes;
        _isLoading = false;
      });
    }
  }

  int get _finishedCount => _historyBooks.where((book) {
        final resume = _resumes[book.bookId];
        return resume != null &&
            isBookFinished(resume.savedPositionMs, resume.durationMs);
      }).length;

  int get _inProgressCount => _historyBooks.where((book) {
        final resume = _resumes[book.bookId];
        return resume != null &&
            !isBookFinished(resume.savedPositionMs, resume.durationMs);
      }).length;

  /// Approximate listening time this week, derived from saved positions.
  String get _listenedThisWeek {
    final totalMs = _historyBooks.fold<int>(
      0,
      (sum, book) =>
          sum +
          ((_resumes[book.bookId]?.savedPositionMs ?? 0) *
              (book.lastPlayedAt!
                      .isAfter(DateTime.now().subtract(const Duration(days: 7)))
                  ? 1
                  : 0)),
    );
    final minutes = totalMs ~/ 60000;
    if (minutes < 60) return '${minutes}m';
    return '${minutes ~/ 60}h ${minutes.remainder(60)}m';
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
            Icon(Icons.history_rounded, color: palette.accentPrimary, size: 22),
            const SizedBox(width: 8),
            Text(
              'Listening History',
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
                onRefresh: _loadHistory,
                color: palette.accentPrimary,
                backgroundColor: palette.bgCard,
                child: _historyBooks.isEmpty
                    ? ListView(
                        physics: const AlwaysScrollableScrollPhysics(),
                        padding: const EdgeInsets.only(bottom: 110),
                        children: [
                          SizedBox(
                            height: MediaQuery.of(context).size.height * 0.6,
                            child: Center(
                              child: Text(
                                'No listening history yet.\nStart an audiobook to see it here.',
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
                          // Listening Stats Card
                          GlassCard(
                            child: Row(
                              mainAxisAlignment: MainAxisAlignment.spaceAround,
                              children: [
                                _buildStatItem(
                                    'In Progress',
                                    '$_inProgressCount',
                                    Icons.menu_book_rounded,
                                    palette.accentPrimary,
                                    palette),
                                Container(
                                    height: 32,
                                    width: 1,
                                    color: const Color(0x14FFFFFF)),
                                _buildStatItem(
                                    'This Week',
                                    _listenedThisWeek,
                                    Icons.headset_rounded,
                                    palette.accentHero,
                                    palette),
                                Container(
                                    height: 32,
                                    width: 1,
                                    color: const Color(0x14FFFFFF)),
                                _buildStatItem(
                                    'Finished',
                                    '$_finishedCount',
                                    Icons.check_circle_rounded,
                                    palette.accentPrimaryLight,
                                    palette),
                              ],
                            ),
                          ),
                          const SizedBox(height: 24),

                          Text(
                            'Recent Sessions',
                            style: TextStyle(
                              color: palette.textPrimary,
                              fontSize: 16,
                              fontWeight: FontWeight.bold,
                            ),
                          ),
                          const SizedBox(height: 12),

                          ..._historyBooks.map((book) {
                            final resume = _resumes[book.bookId];
                            final progress = resume == null
                                ? 0
                                : (bookProgress(resume) * 100).round();
                            return Container(
                              margin: const EdgeInsets.only(bottom: 10),
                              child: GlassCard(
                                onTap: () => widget.onBookSelected(book),
                                child: Row(
                                  children: [
                                    CoverArt(
                                      path: book.coverArtPath,
                                      width: 48,
                                      height: 48,
                                      borderRadius: 10,
                                      backgroundColor: palette.bgElevated,
                                      iconColor: palette.accentPrimary,
                                    ),
                                    const SizedBox(width: 12),
                                    Expanded(
                                      child: Column(
                                        crossAxisAlignment:
                                            CrossAxisAlignment.start,
                                        children: [
                                          Text(
                                            book.title,
                                            style: TextStyle(
                                                color: palette.textPrimary,
                                                fontWeight: FontWeight.bold,
                                                fontSize: 14),
                                            maxLines: 1,
                                            overflow: TextOverflow.ellipsis,
                                          ),
                                          const SizedBox(height: 2),
                                          Text(
                                            'Last played ${_relativeTime(book.lastPlayedAt!)} • $progress%',
                                            style: TextStyle(
                                                color: palette.textSecondary,
                                                fontSize: 12),
                                            maxLines: 1,
                                            overflow: TextOverflow.ellipsis,
                                          ),
                                        ],
                                      ),
                                    ),
                                    Icon(Icons.play_arrow_rounded,
                                        color: palette.accentHero, size: 24),
                                  ],
                                ),
                              ),
                            );
                          }),
                        ],
                      ),
              ),
      ),
    );
  }

  static String _relativeTime(DateTime time) {
    final diff = DateTime.now().difference(time);
    if (diff.inMinutes < 1) return 'just now';
    if (diff.inMinutes < 60) return '${diff.inMinutes} min ago';
    if (diff.inHours < 24) return '${diff.inHours} h ago';
    if (diff.inDays < 7) return '${diff.inDays} d ago';
    return '${diff.inDays ~/ 7} w ago';
  }

  Widget _buildStatItem(String label, String value, IconData icon,
      Color iconColor, AppThemePalette palette) {
    return Column(
      children: [
        Icon(icon, color: iconColor, size: 22),
        const SizedBox(height: 4),
        Text(value,
            style: TextStyle(
                color: palette.textPrimary,
                fontSize: 15,
                fontWeight: FontWeight.bold)),
        Text(label, style: TextStyle(color: palette.textMuted, fontSize: 11)),
      ],
    );
  }
}
