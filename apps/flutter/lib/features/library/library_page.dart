import 'dart:async';
import 'dart:io';

import 'package:flutter/material.dart';

import '../../core/theme/theme_controller.dart';
import '../../core/platform/storage_access.dart';
import '../../core/ui/category_chip.dart';
import '../../core/ui/cover_art.dart';
import '../../core/ui/folder_picker_dialog.dart';
import '../../core/ui/glass_card.dart';
import '../player/models/playback_resume.dart';
import '../player/repository/playback_store.dart';
import 'models/book_summary.dart';
import 'models/chapter.dart';
import 'models/scan_status.dart';
import 'models/sort_option.dart';
import 'repository/library_repository.dart';
import 'repository/resume_loader.dart';
import 'widgets/book_card.dart';
import 'widgets/book_detail_sheet.dart';
import 'widgets/chapter_selection_sheet.dart';
import 'widgets/empty_library_view.dart';
import 'widgets/library_search_bar.dart';
import 'widgets/scan_progress_banner.dart';

/// Main Local Library Screen widget for Audiobool.
/// Supports Grid, Detailed List, and Compact List layout views.
class LibraryPage extends StatefulWidget {
  final LibraryRepository repository;
  final ValueChanged<BookSummary> onBookSelected;
  final void Function(BookSummary book, Chapter chapter)? onChapterSelected;

  const LibraryPage({
    super.key,
    required this.repository,
    required this.onBookSelected,
    this.onChapterSelected,
  });

  @override
  State<LibraryPage> createState() => _LibraryPageState();
}

class _LibraryPageState extends State<LibraryPage> {
  late StreamSubscription<ScanStatus> _scanSubscription;
  Timer? _searchDebounce;

  List<BookSummary> _books = [];
  Map<String, PlaybackResume> _resumes = {};
  ScanStatus _scanStatus = ScanStatus.idle;
  bool _isLoading = true;
  String _searchQuery = '';
  SortOption _sortOption = SortOption.recentlyAdded;
  int _selectedCategoryIndex =
      0; // 0: All, 1: In Progress, 2: Finished, 3: Favorites

  final List<String> _categories = [
    'All',
    'In Progress',
    'Finished',
    'Favorites'
  ];

  PlaybackStore? get _playbackStore => widget.repository is PlaybackStore
      ? widget.repository as PlaybackStore
      : null;

  @override
  void initState() {
    super.initState();
    _loadBooks();
    _scanSubscription = widget.repository.scanStatus.listen((status) {
      if (mounted) {
        setState(() => _scanStatus = status);
        if (!status.isScanning) {
          _loadBooks();
        }
      }
    });
  }

  @override
  void dispose() {
    _searchDebounce?.cancel();
    _scanSubscription.cancel();
    super.dispose();
  }

  Future<void> _loadBooks() async {
    final books = await widget.repository.fetchBooks(
      searchQuery: _searchQuery,
      sort: _sortOption,
    );

    // Fetch live playback progress for books that have been started.
    final resumes = await loadPlaybackResumes(_playbackStore, books);

    // Apply local category filtering.
    List<BookSummary> filteredBooks = books;
    if (_selectedCategoryIndex == 1) {
      filteredBooks = books.where(_isInProgress).toList();
    } else if (_selectedCategoryIndex == 2) {
      filteredBooks = books.where(_isFinished).toList();
    }

    if (mounted) {
      setState(() {
        _books = filteredBooks;
        _resumes = resumes;
        _isLoading = false;
      });
    }
  }

  bool _isInProgress(BookSummary book) {
    final resume = _resumes[book.bookId];
    if (resume == null) return false;
    return !isBookFinished(resume.savedPositionMs, resume.durationMs);
  }

  bool _isFinished(BookSummary book) {
    final resume = _resumes[book.bookId];
    if (resume == null) return false;
    return isBookFinished(resume.savedPositionMs, resume.durationMs);
  }

  double _progressOf(BookSummary book) {
    final resume = _resumes[book.bookId];
    if (resume == null) return 0.0;
    return bookProgress(resume);
  }

  void _onSearchChanged(String query) {
    setState(() => _searchQuery = query);
    _searchDebounce?.cancel();
    _searchDebounce = Timer(const Duration(milliseconds: 300), _loadBooks);
  }

  void _onSortChanged(SortOption option) {
    setState(() => _sortOption = option);
    _loadBooks();
  }

  Future<void> _onPickFolder() async {
    if (Platform.isIOS) {
      // iOS is sandboxed: the native document picker is the only way to
      // reach user audiobooks, and it grants security-scoped access.
      final folder = await StorageAccess.pickFolder();
      if (folder != null && mounted) {
        await widget.repository.scanFolder(folder);
      }
      return;
    }
    final hasAccess = await StorageAccess.hasAllFilesAccess();
    if (!hasAccess && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(
            'Grant "All files access" in the next screen so Audiobool can '
            'read your audiobook folders.',
          ),
        ),
      );
      await StorageAccess.requestAllFilesAccess();
    }
    if (!mounted) return;
    final folder = await FolderPickerDialog.show(
      context,
      initialPath: StorageAccess.browserRoot,
    );
    if (folder != null && mounted) {
      await widget.repository.scanFolder(folder);
    }
  }

  Future<void> _showChapters(BookSummary book) async {
    final chapters = await widget.repository.fetchChapters(book.bookId);
    if (!mounted) return;

    await ChapterSelectionSheet.show(
      context,
      bookTitle: book.title,
      chapters: chapters,
      onChapterSelected: (chapter) {
        widget.onChapterSelected?.call(book, chapter);
        if (widget.onChapterSelected == null) {
          widget.onBookSelected(book);
        }
      },
    );
  }

  @override
  Widget build(BuildContext context) {
    final themeController = ThemeController.instance;
    final palette = themeController.palette;
    final viewMode = themeController.libraryViewMode;
    final continueBook =
        _books.where((book) => book.lastPlayedAt != null).fold<BookSummary?>(
              null,
              (best, book) =>
                  best == null || book.lastPlayedAt!.isAfter(best.lastPlayedAt!)
                      ? book
                      : best,
            );

    return Scaffold(
      backgroundColor: palette.bgBase,
      appBar: AppBar(
        backgroundColor: Colors.transparent,
        elevation: 0,
        scrolledUnderElevation: 0,
        title: Row(
          children: [
            Icon(Icons.folder_open_rounded,
                color: palette.accentPrimary, size: 22),
            const SizedBox(width: 8),
            Text(
              'Local Library',
              style: TextStyle(
                color: palette.textPrimary,
                fontSize: 20,
                fontWeight: FontWeight.bold,
              ),
            ),
          ],
        ),
        actions: [
          // View Mode Selector Action
          IconButton(
            icon: Icon(
              viewMode == LibraryViewMode.grid
                  ? Icons.grid_view_rounded
                  : viewMode == LibraryViewMode.compact
                      ? Icons.view_headline_rounded
                      : Icons.view_list_rounded,
              color: palette.textPrimary,
            ),
            tooltip: 'Switch View Mode',
            onPressed: () {
              setState(() {
                if (viewMode == LibraryViewMode.list) {
                  themeController.setLibraryViewMode(LibraryViewMode.grid);
                } else if (viewMode == LibraryViewMode.grid) {
                  themeController.setLibraryViewMode(LibraryViewMode.compact);
                } else {
                  themeController.setLibraryViewMode(LibraryViewMode.list);
                }
              });
            },
          ),
          IconButton(
            icon: Icon(Icons.create_new_folder_outlined,
                color: palette.textPrimary),
            tooltip: 'Add Local Folder',
            onPressed: _onPickFolder,
          ),
          IconButton(
            icon: Icon(Icons.refresh_rounded, color: palette.textSecondary),
            tooltip: 'Refresh library',
            onPressed: _loadBooks,
          ),
        ],
      ),
      body: SafeArea(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            // Search and Sort Bar
            LibrarySearchBar(
              searchQuery: _searchQuery,
              onSearchChanged: _onSearchChanged,
              selectedSort: _sortOption,
              onSortChanged: _onSortChanged,
              onScanTap: _onPickFolder,
            ),

            // Category Filter Chips
            SizedBox(
              height: 38,
              child: ListView.separated(
                padding: const EdgeInsets.symmetric(horizontal: 16.0),
                scrollDirection: Axis.horizontal,
                itemCount: _categories.length,
                separatorBuilder: (context, index) =>
                    const SizedBox(width: 8.0),
                itemBuilder: (context, index) {
                  return CategoryChip(
                    label: _categories[index],
                    isSelected: _selectedCategoryIndex == index,
                    onTap: () {
                      setState(() => _selectedCategoryIndex = index);
                      _loadBooks();
                    },
                  );
                },
              ),
            ),
            const SizedBox(height: 8),

            // Live Scan Progress Indicator
            ScanProgressBanner(status: _scanStatus),

            // Main Content Area
            Expanded(
              child: _isLoading
                  ? Center(
                      child: CircularProgressIndicator(
                          color: palette.accentPrimary),
                    )
                  : _books.isEmpty
                      ? EmptyLibraryView(onSelectFolder: _onPickFolder)
                      : RefreshIndicator(
                          onRefresh: _loadBooks,
                          color: palette.accentPrimary,
                          backgroundColor: palette.bgCard,
                          child: _buildBooksSlivers(
                              palette, viewMode, continueBook),
                        ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildBooksSlivers(
    AppThemePalette palette,
    LibraryViewMode viewMode,
    BookSummary? continueBook,
  ) {
    final showHero = continueBook != null &&
        _searchQuery.isEmpty &&
        _selectedCategoryIndex == 0;

    return CustomScrollView(
      slivers: [
        if (showHero)
          SliverToBoxAdapter(
            child: Padding(
              padding: const EdgeInsets.fromLTRB(16.0, 8.0, 16.0, 0),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Continue Listening',
                    style: TextStyle(
                      color: palette.textPrimary,
                      fontSize: 18,
                      fontWeight: FontWeight.bold,
                    ),
                  ),
                  const SizedBox(height: 12),
                  GlassCard(
                    onTap: () => widget.onBookSelected(continueBook),
                    child: Row(
                      children: [
                        // Cover art
                        CoverArt(
                          path: continueBook.coverArtPath,
                          width: 72,
                          height: 72,
                          borderRadius: 12.0,
                          backgroundColor: palette.bgElevated,
                          iconColor: palette.accentPrimary,
                        ),
                        const SizedBox(width: 16.0),
                        // Info & Progress
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Row(
                                children: [
                                  Expanded(
                                    child: Text(
                                      continueBook.title,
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
                                    padding: const EdgeInsets.symmetric(
                                        horizontal: 6, vertical: 2),
                                    decoration: BoxDecoration(
                                      color: palette.accentPrimary
                                          .withValues(alpha: 0.15),
                                      borderRadius:
                                          BorderRadius.circular(100.0),
                                    ),
                                    child: Text(
                                      continueBook.format.toUpperCase(),
                                      style: TextStyle(
                                        color: palette.accentPrimaryLight,
                                        fontSize: 10,
                                        fontWeight: FontWeight.bold,
                                      ),
                                    ),
                                  ),
                                ],
                              ),
                              const SizedBox(height: 4),
                              Text(
                                continueBook.author ?? 'Unknown Author',
                                style: TextStyle(
                                  color: palette.textSecondary,
                                  fontSize: 13,
                                ),
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                              ),
                              const SizedBox(height: 10),
                              // Progress Bar
                              ClipRRect(
                                borderRadius: BorderRadius.circular(100.0),
                                child: LinearProgressIndicator(
                                  value: _progressOf(continueBook),
                                  backgroundColor: palette.bgElevated,
                                  valueColor: AlwaysStoppedAnimation<Color>(
                                      palette.accentHero),
                                  minHeight: 4,
                                ),
                              ),
                            ],
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 24.0),
                  Text(
                    'All Local Audiobooks',
                    style: TextStyle(
                      color: palette.textPrimary,
                      fontSize: 18,
                      fontWeight: FontWeight.bold,
                    ),
                  ),
                  const SizedBox(height: 12),
                ],
              ),
            ),
          ),

        // View Mode Render (Grid vs Detailed List vs Compact List)
        if (viewMode == LibraryViewMode.grid)
          SliverPadding(
            padding: const EdgeInsets.fromLTRB(16.0, 0, 16.0, 96),
            sliver: SliverGrid.builder(
              gridDelegate: const SliverGridDelegateWithMaxCrossAxisExtent(
                maxCrossAxisExtent: 280,
                childAspectRatio: 0.78,
                crossAxisSpacing: 12,
                mainAxisSpacing: 12,
              ),
              itemCount: _books.length,
              itemBuilder: (context, index) {
                final book = _books[index];
                return _buildGridCard(context, book, palette);
              },
            ),
          )
        else
          SliverPadding(
            padding: const EdgeInsets.fromLTRB(16.0, 8.0, 16.0, 96),
            sliver: SliverList.builder(
              itemCount: _books.length,
              itemBuilder: (context, index) {
                final book = _books[index];
                if (viewMode == LibraryViewMode.compact) {
                  return _buildCompactTile(context, book, palette);
                }
                return Padding(
                  padding: const EdgeInsets.only(bottom: 12.0),
                  child: BookCard(
                    book: book,
                    onTap: () {
                      BookDetailSheet.show(
                        context,
                        book: book,
                        onPlay: () => widget.onBookSelected(book),
                        onViewChapters: () => _showChapters(book),
                      );
                    },
                    onPlayTap: () => widget.onBookSelected(book),
                  ),
                );
              },
            ),
          ),
      ],
    );
  }

  Widget _buildGridCard(
      BuildContext context, BookSummary book, AppThemePalette palette) {
    return Container(
      decoration: BoxDecoration(
        color: palette.bgCard,
        borderRadius: BorderRadius.circular(20),
        border: Border.all(color: const Color(0x14FFFFFF)),
      ),
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: () => widget.onBookSelected(book),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Expanded(
              child: LayoutBuilder(
                builder: (context, constraints) => CoverArt(
                  path: book.coverArtPath,
                  width: constraints.maxWidth,
                  height: constraints.maxHeight,
                  borderRadius: 0,
                  backgroundColor: palette.bgElevated,
                  iconColor: palette.accentPrimary,
                  icon: Icons.menu_book_rounded,
                ),
              ),
            ),
            Padding(
              padding: const EdgeInsets.all(10.0),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    book.title,
                    style: TextStyle(
                        color: palette.textPrimary,
                        fontSize: 14,
                        fontWeight: FontWeight.bold),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                  ),
                  const SizedBox(height: 2),
                  Text(
                    book.author ?? 'Unknown Author',
                    style:
                        TextStyle(color: palette.textSecondary, fontSize: 12),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildCompactTile(
      BuildContext context, BookSummary book, AppThemePalette palette) {
    return Container(
      margin: const EdgeInsets.only(bottom: 8),
      decoration: BoxDecoration(
        color: palette.bgCard,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: const Color(0x14FFFFFF)),
      ),
      child: ListTile(
        dense: true,
        leading: CoverArt(
          path: book.coverArtPath,
          width: 40,
          height: 40,
          borderRadius: 8,
          backgroundColor: palette.bgElevated,
          iconColor: palette.accentPrimary,
          icon: Icons.menu_book_rounded,
        ),
        title: Text(book.title,
            style: TextStyle(
                color: palette.textPrimary,
                fontSize: 14,
                fontWeight: FontWeight.w600)),
        subtitle: Text(book.author ?? 'Unknown Author',
            style: TextStyle(color: palette.textSecondary, fontSize: 12)),
        trailing: Text(book.formattedDuration,
            style: TextStyle(color: palette.textMuted, fontSize: 11)),
        onTap: () => widget.onBookSelected(book),
      ),
    );
  }
}
