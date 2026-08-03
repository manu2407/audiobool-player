import 'dart:async';

import 'package:audio_service/audio_service.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:media_kit/media_kit.dart';

import 'core/platform/storage_access.dart';
import 'core/theme/theme_controller.dart';
import 'core/ui/desktop_nav_sidebar.dart';
import 'core/ui/floating_dock.dart';
import 'features/history/history_page.dart';
import 'features/library/collections_page.dart';
import 'features/library/library_page.dart';
import 'features/library/models/book_summary.dart';
import 'features/library/models/sort_option.dart';
import 'features/library/repository/library_repository.dart';
import 'features/library/repository/mock_library_repository.dart';
import 'features/library/repository/rust_library_repository.dart';
import 'features/library/widgets/chapter_selection_sheet.dart';
import 'features/player/player_page.dart';
import 'features/player/repository/playback_store.dart';
import 'features/player/widgets/desktop_chapters_panel.dart';
import 'features/settings/settings_page.dart';
import 'playback/audio_handler.dart';
import 'playback/audio_service_backend.dart';
import 'playback/create_backend.dart';
import 'playback/playback_backend.dart';
import 'playback/player_controller.dart';
import 'src/rust/frb_generated.dart';

bool get _isAudioServicePlatform =>
    defaultTargetPlatform == TargetPlatform.android ||
    defaultTargetPlatform == TargetPlatform.iOS ||
    defaultTargetPlatform == TargetPlatform.macOS;

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await RustLib.init();
  // iOS: re-grant access to the picked audiobook folder so library paths
  // stored in SQLite stay readable after a restart.
  await StorageAccess.restoreFolderAccess();
  if (defaultTargetPlatform == TargetPlatform.windows ||
      defaultTargetPlatform == TargetPlatform.linux) {
    MediaKit.ensureInitialized();
  }
  final repository = await RustLibraryRepository.create();
  await _restorePersistedPreferences(repository);
  if (_isAudioServicePlatform) {
    audioServiceHandler = await AudioService.init(
      builder: () => AudiobookAudioHandler(),
      config: AudioServiceConfig(
        androidNotificationChannelId: 'com.audiobool.player.channel.audio',
        androidNotificationChannelName: 'Audiobool playback',
        androidNotificationIcon: 'drawable/ic_notification',
        notificationColor: ThemeController.instance.palette.accentHero,
        androidNotificationOngoing: true,
        androidStopForegroundOnPause: true,
      ),
    );
  }
  runApp(AudioboolApp(repository: repository));
}

/// Restores persisted theme and accent preferences before the first frame.
Future<void> _restorePersistedPreferences(PlaybackStore store) async {
  final preset = await store.setting('theme_preset');
  if (preset != null && ThemePreset.values.asNameMap().containsKey(preset)) {
    ThemeController.instance.setPreset(ThemePreset.values.byName(preset));
  }
  final accent = await store.setting('hero_accent');
  if (accent != null && accent.length == 8) {
    final color = int.tryParse(accent, radix: 16);
    if (color != null) {
      ThemeController.instance.setCustomHeroAccent(Color(color));
    }
  }
  final audioPreset = await store.setting('audio_preset');
  if (audioPreset != null &&
      AudioPreset.values.asNameMap().containsKey(audioPreset)) {
    ThemeController.instance
        .setAudioPreset(AudioPreset.values.byName(audioPreset));
  }
}

/// Root application widget for Audiobool with live dynamic theme switching.
class AudioboolApp extends StatelessWidget {
  final LibraryRepository? repository;

  const AudioboolApp({super.key, this.repository});

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: ThemeController.instance,
      builder: (context, _) {
        return MaterialApp(
          title: 'Audiobool',
          debugShowCheckedModeBanner: false,
          theme: ThemeController.instance.buildThemeData(),
          home: AppShell(repository: repository),
        );
      },
    );
  }
}

/// Owns the main app-level player controller, library repository, responsive desktop layout, and navigation.
class AppShell extends StatefulWidget {
  final LibraryRepository? repository;
  final PlaybackBackend? playbackBackend;

  const AppShell({
    super.key,
    this.repository,
    this.playbackBackend,
  });

  @override
  State<AppShell> createState() => _AppShellState();
}

class _AppShellState extends State<AppShell> {
  late final PlayerController _playerController = PlayerController(
    widget.playbackBackend ?? createPlaybackBackend(),
    playbackStore: widget.repository is PlaybackStore
        ? widget.repository as PlaybackStore
        : null,
  );
  late final LibraryRepository _repository =
      widget.repository ?? MockLibraryRepository();
  BookSummary? _selectedBook;

  Duration _smartRewind = const Duration(seconds: 15);
  double _defaultSpeed = 1.0;

  int _selectedIndex = 0; // Default to Local Library

  PlaybackStore? get _store =>
      _repository is PlaybackStore ? _repository as PlaybackStore : null;

  @override
  void initState() {
    super.initState();
    // Defer non-essential work until after the first frame so the cold start
    // paints the library immediately instead of competing with preference
    // loads and the last-book preload.
    WidgetsBinding.instance.addPostFrameCallback((_) {
      _loadPreferences();
      _restoreLastPlayedState();
    });
  }

  /// Loads persisted playback preferences (rewind duration, default speed).
  Future<void> _loadPreferences() async {
    final store = _store;
    if (store == null) return;
    final rewind = await store.setting('rewind_seconds');
    final speed = await store.setting('default_speed');
    _smartRewind = Duration(seconds: int.tryParse(rewind ?? '') ?? 15);
    _defaultSpeed = double.tryParse(speed ?? '') ?? 1.0;
  }

  /// Automatically restores the last listened audiobook and position from SQLite on startup.
  Future<void> _restoreLastPlayedState() async {
    final books = await _repository.fetchBooks(sort: SortOption.recentlyAdded);
    if (books.isEmpty) return;
    final lastBook = books.first;

    await _loadBook(lastBook);
    if (mounted) {
      setState(() => _selectedBook = lastBook);
    }
  }

  @override
  void dispose() {
    _playerController.dispose();
    if (_repository is MockLibraryRepository) {
      _repository.dispose();
    } else if (_repository is RustLibraryRepository) {
      _repository.dispose();
    }
    super.dispose();
  }

  void _handleBookSelected(BookSummary book) {
    unawaited(_openBook(book));
  }

  /// Loads [book] into the player, applying persisted preferences and resume.
  Future<void> _loadBook(BookSummary book) async {
    unawaited(requestNotificationPermission());
    final chapters = await _repository.fetchChapters(book.bookId);
    await _playerController.loadFile(
      path: book.filePath,
      title: book.title,
      author: book.author ?? 'Unknown author',
      coverArtPath: book.coverArtPath,
      bookId: book.bookId,
      narrator: book.narrator,
      series: book.series,
      chapters: chapters,
      smartRewind: _smartRewind,
      defaultSpeed: _defaultSpeed,
    );
  }

  Future<void> _openBook(BookSummary book, {Duration? startAt}) async {
    await _loadBook(book);
    if (startAt != null) {
      await _playerController.seek(startAt);
    }
    if (!mounted) return;
    _selectedBook = book;
    setState(() {
      _selectedIndex = 2; // Switch to Player view
    });
  }

  Future<void> _handleOpenChapters() async {
    final book = _selectedBook;
    if (book == null) return;
    final chapters = await _repository.fetchChapters(book.bookId);
    if (!mounted) return;

    await ChapterSelectionSheet.show(
      context,
      bookTitle: _playerController.title,
      chapters: chapters,
      currentChapterId: _playerController.currentChapter?.chapterId,
      onChapterSelected: (chapter) {
        _playerController.seek(Duration(milliseconds: chapter.startMs));
      },
    );
  }

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;

    final pages = [
      LibraryPage(
        repository: _repository,
        onBookSelected: _handleBookSelected,
        onChapterSelected: (book, chapter) =>
            _openBook(book, startAt: Duration(milliseconds: chapter.startMs)),
      ),
      CollectionsPage(
        repository: _repository,
        onBookSelected: _handleBookSelected,
      ),
      PlayerPage(
        controller: _playerController,
        onOpenChapters: _handleOpenChapters,
      ),
      HistoryPage(
        repository: _repository,
        onBookSelected: _handleBookSelected,
      ),
      SettingsPage(store: _store),
    ];

    return LayoutBuilder(
      builder: (context, constraints) {
        final isDesktop = constraints.maxWidth >= 1000;

        if (isDesktop) {
          // Clean Desktop Architecture
          return Scaffold(
            backgroundColor: palette.bgBase,
            body: Row(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                // Desktop Navigation Sidebar
                DesktopNavSidebar(
                  selectedIndex: _selectedIndex,
                  onDestinationSelected: (index) =>
                      setState(() => _selectedIndex = index),
                  playerController: _playerController,
                  repository: _repository,
                  onBookSelected: _handleBookSelected,
                ),
                const VerticalDivider(width: 1, color: Color(0x14FFFFFF)),

                // Main Workspace Pane
                Expanded(
                  child: pages[_selectedIndex],
                ),

                // Right Chapters Panel (only when on Player View)
                if (_selectedIndex == 2) ...[
                  const VerticalDivider(width: 1, color: Color(0x14FFFFFF)),
                  SizedBox(
                    width: 300,
                    child: DesktopChaptersPanel(
                      controller: _playerController,
                      onOpenChapters: _handleOpenChapters,
                    ),
                  ),
                ],
              ],
            ),
          );
        }

        // Mobile Shell with Floating Glass Navigation Dock
        return Scaffold(
          extendBody: true,
          body: IndexedStack(
            index: _selectedIndex,
            children: pages,
          ),
          bottomNavigationBar: FloatingDockNav(
            selectedIndex: _selectedIndex,
            onDestinationSelected: (index) =>
                setState(() => _selectedIndex = index),
            destinations: const [
              DockDestination(
                icon: Icons.grid_view_outlined,
                selectedIcon: Icons.grid_view_rounded,
                label: 'Library',
              ),
              DockDestination(
                icon: Icons.collections_bookmark_outlined,
                selectedIcon: Icons.collections_bookmark_rounded,
                label: 'Collections',
              ),
              DockDestination(
                icon: Icons.headphones_outlined,
                selectedIcon: Icons.headphones_rounded,
                label: 'Player',
              ),
              DockDestination(
                icon: Icons.history_outlined,
                selectedIcon: Icons.history_rounded,
                label: 'History',
              ),
              DockDestination(
                icon: Icons.tune_outlined,
                selectedIcon: Icons.tune_rounded,
                label: 'Settings',
              ),
            ],
          ),
        );
      },
    );
  }
}
