import 'dart:io';

import 'package:flutter/material.dart';

import '../../core/theme/theme_controller.dart';
import '../../core/ui/cover_art.dart';
import '../../core/ui/glass_card.dart';
import '../../core/ui/waveform_progress_bar.dart';
import '../library/models/chapter.dart';
import '../../playback/player_controller.dart';
import '../../playback/playback_state.dart';
import 'widgets/bookmark_list_sheet.dart';

class PlayerPage extends StatelessWidget {
  const PlayerPage({
    required this.controller,
    this.onOpenChapters,
    super.key,
  });

  final PlayerController controller;
  final VoidCallback? onOpenChapters;

  void _showSpeedMenu(BuildContext context) {
    final palette = ThemeController.instance.palette;
    double currentSpeed = controller.state.speed;

    showModalBottomSheet(
      context: context,
      backgroundColor: Colors.transparent,
      isScrollControlled: true,
      builder: (_) => StatefulBuilder(
        builder: (context, setModalState) => Container(
          decoration: BoxDecoration(
            color: palette.bgElevated,
            borderRadius: const BorderRadius.vertical(top: Radius.circular(20)),
          ),
          padding: const EdgeInsets.only(bottom: 24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Container(
                margin: const EdgeInsets.only(top: 12),
                width: 40,
                height: 4,
                decoration: BoxDecoration(
                  color: palette.textMuted,
                  borderRadius: BorderRadius.circular(2),
                ),
              ),
              Padding(
                padding: const EdgeInsets.all(16),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text('Playback Speed',
                        style: TextStyle(
                            color: palette.textPrimary,
                            fontSize: 16,
                            fontWeight: FontWeight.bold)),
                    Text('${currentSpeed.toStringAsFixed(2)}x',
                        style: TextStyle(
                            color: palette.accentPrimary,
                            fontSize: 18,
                            fontWeight: FontWeight.bold)),
                  ],
                ),
              ),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 24),
                child: Column(
                  children: [
                    SliderTheme(
                      data: SliderTheme.of(context).copyWith(
                        activeTrackColor: palette.accentPrimary,
                        inactiveTrackColor: palette.bgCard,
                        thumbColor: palette.accentPrimary,
                        overlayColor: palette.accentPrimary.withValues(alpha: 0.2),
                        valueIndicatorColor: palette.accentPrimary,
                        valueIndicatorTextStyle: TextStyle(
                            color: Colors.white, fontWeight: FontWeight.bold),
                      ),
                      child: Slider(
                        value: currentSpeed,
                        min: 0.5,
                        max: 3.0,
                        divisions: 50,
                        label: '${currentSpeed.toStringAsFixed(2)}x',
                        onChanged: (value) {
                          setModalState(() => currentSpeed = value);
                        },
                        onChangeEnd: (value) {
                          controller.setSpeed(value);
                        },
                      ),
                    ),
                    Row(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      children: [
                        Text('0.5x',
                            style: TextStyle(
                                color: palette.textMuted, fontSize: 11)),
                        Text('3.0x',
                            style: TextStyle(
                                color: palette.textMuted, fontSize: 11)),
                      ],
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 8),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 16),
                child: Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  alignment: WrapAlignment.center,
                  children: [0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5, 3.0]
                      .map((speed) {
                    final isSelected =
                        (currentSpeed - speed).abs() < 0.01;
                    return FilterChip(
                      label: Text('${speed}x',
                          style: TextStyle(
                              color: isSelected
                                  ? Colors.white
                                  : palette.textPrimary,
                              fontWeight: isSelected
                                  ? FontWeight.bold
                                  : FontWeight.normal,
                              fontSize: 13)),
                      selected: isSelected,
                      selectedColor: palette.accentPrimary,
                      backgroundColor: palette.bgCard,
                      checkmarkColor: Colors.white,
                      onSelected: (_) {
                        setModalState(() => currentSpeed = speed);
                        controller.setSpeed(speed);
                      },
                    );
                  }).toList(),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  void _showSleepMenu(BuildContext context) {
    final palette = ThemeController.instance.palette;
    showModalBottomSheet(
      context: context,
      backgroundColor: Colors.transparent,
      builder: (_) => Container(
        decoration: BoxDecoration(
          color: palette.bgElevated,
          borderRadius: const BorderRadius.vertical(top: Radius.circular(20)),
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              margin: const EdgeInsets.only(top: 12),
              width: 40,
              height: 4,
              decoration: BoxDecoration(
                color: palette.textMuted,
                borderRadius: BorderRadius.circular(2),
              ),
            ),
            Padding(
              padding: const EdgeInsets.all(16),
              child: Text('Sleep Timer',
                  style: TextStyle(
                      color: palette.textPrimary,
                      fontSize: 16,
                      fontWeight: FontWeight.bold)),
            ),
            ListTile(
              title: const Text('15 minutes'),
              onTap: () {
                controller.setCountdownSleepTimer(const Duration(minutes: 15));
                Navigator.pop(context);
              },
            ),
            ListTile(
              title: const Text('30 minutes'),
              onTap: () {
                controller.setCountdownSleepTimer(const Duration(minutes: 30));
                Navigator.pop(context);
              },
            ),
            ListTile(
              title: const Text('End of chapter'),
              onTap: () {
                controller.setEndOfChapterSleepTimer();
                Navigator.pop(context);
              },
            ),
            ListTile(
              title: const Text('Turn off'),
              onTap: () {
                controller.cancelSleepTimer();
                Navigator.pop(context);
              },
            ),
          ],
        ),
      ),
    );
  }

  void _showBookmarksSheet(BuildContext context) {
    if (controller.bookId == null) return;
    showModalBottomSheet(
      context: context,
      backgroundColor: Colors.transparent,
      isScrollControlled: true,
      builder: (_) => BookmarkListSheet(controller: controller),
    );
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: Listenable.merge([controller, ThemeController.instance]),
      builder: (context, _) {
        final palette = ThemeController.instance.palette;
        final state = controller.state;
        final currentChapter = controller.currentChapter;
        final progressMode = controller.progressMode;

        Duration effectivePosition = state.position;
        Duration effectiveDuration = state.duration;
        Duration effectiveRemaining = Duration(
            milliseconds:
                (state.duration.inMilliseconds - state.position.inMilliseconds)
                    .clamp(0, state.duration.inMilliseconds));

        if (progressMode == ProgressMode.chapter && currentChapter != null) {
          final chapterStartMs = currentChapter.startMs;
          final chapterEndMs = currentChapter.endMs > currentChapter.startMs
              ? currentChapter.endMs
              : state.duration.inMilliseconds;
          final chapterDurationMs = chapterEndMs - chapterStartMs;
          final positionInChapterMs =
              (state.position.inMilliseconds - chapterStartMs)
                  .clamp(0, chapterDurationMs);
          effectivePosition = Duration(milliseconds: positionInChapterMs);
          effectiveDuration = Duration(milliseconds: chapterDurationMs);
          effectiveRemaining =
              Duration(milliseconds: chapterDurationMs - positionInChapterMs);
        }

        final progressPercent = effectiveDuration.inMilliseconds > 0
            ? ((effectivePosition.inMilliseconds / effectiveDuration.inMilliseconds) *
                    100)
                .round()
            : 0;
        final chaptersLeft = controller.chapters.isEmpty
            ? 0
            : controller.chapters.length -
                ((currentChapter?.chapterIndex ?? -1) + 1);
        final sleepRemaining =
            controller.sleepTimerMode != SleepTimerMode.off
                ? controller.sleepTimerRemaining
                : null;

        final totalMs = state.duration.inMilliseconds;
        final waveformWindow = progressMode == ProgressMode.chapter &&
                currentChapter != null &&
                totalMs > 0
            ? (
                startFraction:
                    (currentChapter.startMs / totalMs).clamp(0.0, 1.0),
                endFraction: (currentChapter.endMs > currentChapter.startMs
                        ? currentChapter.endMs
                        : totalMs) /
                    totalMs,
              )
            : (startFraction: 0.0, endFraction: 1.0);

        return Scaffold(
          backgroundColor: palette.bgBase,
          body: Stack(
            children: [
              AmbientArtworkBackdrop(
                coverArtPath: controller.coverArtPath,
                isPlaying: state.isPlaying,
              ),
              SafeArea(
                child: SingleChildScrollView(
                  padding: const EdgeInsets.symmetric(
                      horizontal: 32.0, vertical: 16.0),
                  child: Center(
                    child: ConstrainedBox(
                      constraints: const BoxConstraints(maxWidth: 860),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          _buildHeaderRow(context, palette, state.isPlaying),
                          const SizedBox(height: 28),
                          Center(child: _buildHeroSection(palette)),
                          const SizedBox(height: 28),
                          WaveformProgressBar(
                            position: effectivePosition,
                            duration: effectiveDuration,
                            peaks: controller.waveformPeaks,
                            startFraction: waveformWindow.startFraction,
                            endFraction: waveformWindow.endFraction,
                            onSeek: controller.hasSource
                                ? (relativePosition) {
                                    final absolute = progressMode ==
                                                ProgressMode.chapter &&
                                            currentChapter != null
                                        ? Duration(
                                            milliseconds: currentChapter.startMs +
                                                relativePosition
                                                    .inMilliseconds)
                                        : relativePosition;
                                    controller.seek(absolute);
                                  }
                                : null,
                          ),
                          const SizedBox(height: 6),
                          _buildTimeRow(
                              palette, effectivePosition, effectiveRemaining),
                          const SizedBox(height: 24),
                          PlayerControlsRow(
                            controller: controller,
                            state: state,
                            currentChapter: currentChapter,
                            onOpenChapters: onOpenChapters,
                          ),
                          const SizedBox(height: 24),
                          _buildChaptersSection(palette, currentChapter),
                          const SizedBox(height: 24),
                          _buildNavigationBlock(
                              palette, progressPercent, chaptersLeft,
                              effectiveRemaining, sleepRemaining),
                          const SizedBox(height: 24),
                        ],
                      ),
                    ),
                  ),
                ),
              ),
            ],
          ),
        );
      },
    );
  }

  Widget _buildHeroSection(AppThemePalette palette) {
    final narrator = controller.narrator;
    final series = controller.series;
    return Column(
      children: [
        PlayerArtworkCard(
          coverArtPath: controller.coverArtPath,
          isPlaying: controller.state.isPlaying,
        ),
        const SizedBox(height: 26),
        Text(
          controller.title,
          textAlign: TextAlign.center,
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
          style: TextStyle(
            color: palette.textPrimary,
            fontSize: 24,
            fontWeight: FontWeight.w700,
            letterSpacing: -0.3,
          ),
        ),
        const SizedBox(height: 6),
        Text(
          controller.author,
          textAlign: TextAlign.center,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: TextStyle(
            color: palette.textSecondary,
            fontSize: 15,
            fontWeight: FontWeight.w500,
          ),
        ),
        if (narrator != null || series != null) ...[
          const SizedBox(height: 4),
          Text(
            [
              if (series != null) series,
              if (narrator != null) 'Narrated by $narrator',
            ].join(' · '),
            textAlign: TextAlign.center,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: TextStyle(
              color: palette.textMuted,
              fontSize: 12,
              fontWeight: FontWeight.w400,
            ),
          ),
        ],
      ],
    );
  }

  Widget _buildHeaderRow(
      BuildContext context, AppThemePalette palette, bool isPlaying) {
    return Row(
      children: [
        if (isPlaying) const _PlayingBars(),
        Text(
          'Now Playing',
          style: TextStyle(
            color: palette.textPrimary,
            fontSize: 18,
            fontWeight: FontWeight.bold,
          ),
        ),
        const Spacer(),
        if (controller.chapters.isNotEmpty)
          Container(
            margin: const EdgeInsets.only(right: 8),
            child: IconButton(
              onPressed: onOpenChapters,
              icon: Icon(
                Icons.menu_book_rounded,
                color: palette.accentPrimary,
                size: 24,
              ),
              tooltip: 'Chapters',
            ),
          ),
        IconButton(
          onPressed: () => _showSleepMenu(context),
          icon: Icon(
            Icons.bedtime_rounded,
            color: palette.accentPrimary,
            size: 24,
          ),
          tooltip: 'Sleep Timer',
        ),
        PopupMenuButton<String>(
          icon: Container(
            width: 36,
            height: 36,
            decoration: BoxDecoration(
              color: palette.bgGlass,
              shape: BoxShape.circle,
              border: Border.all(color: const Color(0x14FFFFFF)),
            ),
            child: Icon(Icons.more_horiz_rounded,
                color: palette.textSecondary, size: 20),
          ),
          onSelected: (value) {
            switch (value) {
              case 'speed':
                _showSpeedMenu(context);
                break;
              case 'sleep':
                _showSleepMenu(context);
                break;
              case 'bookmarks':
                _showBookmarksSheet(context);
                break;
              case 'chapters':
                onOpenChapters?.call();
                break;
              case 'progress_total':
                controller.setProgressMode(ProgressMode.total);
                break;
              case 'progress_chapter':
                controller.setProgressMode(ProgressMode.chapter);
                break;
            }
          },
          itemBuilder: (context) => [
            if (controller.chapters.isNotEmpty)
              const PopupMenuItem(
                value: 'chapters',
                child: ListTile(
                  leading: Icon(Icons.menu_book_rounded),
                  title: Text('Chapters'),
                  dense: true,
                ),
              ),
            const PopupMenuItem(
              value: 'speed',
              child: ListTile(
                leading: Icon(Icons.speed_rounded),
                title: Text('Playback Speed'),
                dense: true,
              ),
            ),
            const PopupMenuItem(
              value: 'sleep',
              child: ListTile(
                leading: Icon(Icons.bedtime_rounded),
                title: Text('Sleep Timer'),
                dense: true,
              ),
            ),
            const PopupMenuItem(
              value: 'bookmarks',
              child: ListTile(
                leading: Icon(Icons.bookmark_rounded),
                title: Text('Bookmarks'),
                dense: true,
              ),
            ),
            const PopupMenuDivider(),
            PopupMenuItem(
              value: 'progress_total',
              child: ListTile(
                leading: Icon(
                  controller.progressMode == ProgressMode.total
                      ? Icons.check_circle
                      : Icons.radio_button_unchecked,
                  color: controller.progressMode == ProgressMode.total
                      ? ThemeController.instance.palette.accentPrimary
                      : null,
                ),
                title: const Text('Total Progress'),
                dense: true,
              ),
            ),
            PopupMenuItem(
              value: 'progress_chapter',
              child: ListTile(
                leading: Icon(
                  controller.progressMode == ProgressMode.chapter
                      ? Icons.check_circle
                      : Icons.radio_button_unchecked,
                  color: controller.progressMode == ProgressMode.chapter
                      ? ThemeController.instance.palette.accentPrimary
                      : null,
                ),
                title: const Text('Chapter Progress'),
                dense: true,
              ),
            ),
          ],
        ),
      ],
    );
  }

  Widget _buildChaptersSection(
      AppThemePalette palette, Chapter? currentChapter) {
    if (controller.chapters.isEmpty) return const SizedBox.shrink();
    return GlassCard(
      onTap: onOpenChapters,
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
      child: Row(
        children: [
          Icon(Icons.menu_book_rounded,
              color: palette.accentHero, size: 18),
          const SizedBox(width: 10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  currentChapter != null
                      ? 'Chapter ${currentChapter.chapterIndex + 1} of ${controller.chapters.length}'
                      : controller.chapters.isEmpty
                          ? 'No chapters available'
                          : 'Chapter 1 of ${controller.chapters.length}',
                  style: TextStyle(color: palette.textMuted, fontSize: 11),
                ),
                Text(
                  currentChapter?.displayTitle ??
                      (controller.chapters.isEmpty
                          ? 'Tap to open the chapter list'
                          : controller.chapters.first.displayTitle),
                  style: TextStyle(
                      color: palette.textPrimary,
                      fontSize: 13,
                      fontWeight: FontWeight.bold),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                ),
              ],
            ),
          ),
          Icon(Icons.keyboard_arrow_down_rounded,
              color: palette.textMuted, size: 20),
        ],
      ),
    );
  }

  Widget _buildNavigationBlock(
    AppThemePalette palette,
    int progressPercent,
    int chaptersLeft,
    Duration effectiveRemaining,
    Duration? sleepRemaining,
  ) {
    return Row(
      children: [
        Expanded(
            child: PlayerStatTile(
                value: _formatDuration(effectiveRemaining),
                label: 'Time Left',
                icon: Icons.schedule_rounded,
                palette: palette)),
        const SizedBox(width: 8),
        Expanded(
            child: PlayerStatTile(
                value: '$chaptersLeft',
                label: 'Chapters Left',
                icon: Icons.menu_book_rounded,
                palette: palette)),
        const SizedBox(width: 8),
        Expanded(
            child: PlayerStatTile(
                value: '$progressPercent%',
                label: 'Completed',
                icon: Icons.bar_chart_rounded,
                palette: palette)),
        if (sleepRemaining != null) ...[
          const SizedBox(width: 8),
          Expanded(
              child: PlayerStatTile(
                  value: _formatDuration(sleepRemaining),
                  label: 'Sleep Timer',
                  icon: Icons.bedtime_rounded,
                  palette: palette)),
        ],
      ],
    );
  }

  Widget _buildTimeRow(
    AppThemePalette palette,
    Duration position,
    Duration remaining,
  ) {
    return Row(
      mainAxisAlignment: MainAxisAlignment.spaceBetween,
      children: [
        Text(_formatDuration(position),
            style: TextStyle(
                color: palette.textSecondary,
                fontSize: 12,
                fontWeight: FontWeight.w500)),
        Text('-${_formatDuration(remaining)}',
            style: TextStyle(
                color: palette.textMuted, fontSize: 12)),
      ],
    );
  }
}

/// Ambient background that bleeds the cover art into the whole screen,
/// blurred and dimmed, with a soft accent glow (Spotify-style immersion).
class AmbientArtworkBackdrop extends StatelessWidget {
  final String? coverArtPath;
  final bool isPlaying;

  const AmbientArtworkBackdrop({
    required this.coverArtPath,
    required this.isPlaying,
    super.key,
  });

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;
    return Positioned.fill(
      child: IgnorePointer(
        child: AnimatedSwitcher(
          duration: const Duration(milliseconds: 600),
          child: Container(
            key: ValueKey(coverArtPath ?? 'none'),
            decoration: BoxDecoration(
              gradient: LinearGradient(
                begin: Alignment.topCenter,
                end: Alignment.bottomCenter,
                colors: [
                  palette.bgBase.withValues(alpha: 0.55),
                  palette.bgBase.withValues(alpha: 0.82),
                  palette.bgBase,
                ],
              ),
            ),
            child: Stack(
              fit: StackFit.expand,
              children: [
                if (coverArtPath != null)
                  Image.file(
                    File(coverArtPath!),
                    fit: BoxFit.cover,
                    cacheWidth: 96,
                    errorBuilder: (_, __, ___) => const SizedBox.shrink(),
                  ),
                DecoratedBox(
                  decoration: BoxDecoration(
                    gradient: LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      colors: [
                        palette.bgBase.withValues(alpha: 0.45),
                        palette.bgBase.withValues(alpha: 0.75),
                        palette.bgBase.withValues(alpha: 0.97),
                      ],
                    ),
                  ),
                ),
                Align(
                  alignment: const Alignment(0, -1.15),
                  child: Container(
                    width: 480,
                    height: 480,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      gradient: RadialGradient(
                        colors: [
                          palette.accentHero.withValues(
                              alpha: isPlaying ? 0.30 : 0.14),
                          palette.accentHero.withValues(alpha: 0.0),
                        ],
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Three animated equalizer bars shown next to the header while playing.
class _PlayingBars extends StatefulWidget {
  const _PlayingBars();

  @override
  State<_PlayingBars> createState() => _PlayingBarsState();
}

class _PlayingBarsState extends State<_PlayingBars>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 900),
  )..repeat();

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, _) {
        final t = _controller.value;
        return Container(
          width: 20,
          height: 18,
          margin: const EdgeInsets.only(right: 8),
          child: Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            crossAxisAlignment: CrossAxisAlignment.center,
            children: List.generate(3, (index) {
              final phase = ((t * 2) + index * 0.4) % 2.0;
              final factor = (phase - 1).abs() > 1 ? 1.0 : phase;
              return Container(
                width: 3,
                height: 5 + 10 * factor,
                decoration: BoxDecoration(
                  color: palette.accentHero,
                  borderRadius: BorderRadius.circular(2),
                ),
              );
            }),
          ),
        );
      },
    );
  }
}

class PlayerArtworkCard extends StatelessWidget {
  final String? coverArtPath;
  final bool isPlaying;

  const PlayerArtworkCard({
    required this.coverArtPath,
    required this.isPlaying,
    super.key,
  });

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;
    return RepaintBoundary(
      child: Stack(
        alignment: Alignment.center,
        children: [
          Container(
            width: 300,
            height: 300,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              border: Border.all(
                color:
                    palette.accentHero.withValues(alpha: isPlaying ? 0.55 : 0.2),
                width: 2,
              ),
              boxShadow: [
                BoxShadow(
                  color: palette.accentHero
                      .withValues(alpha: isPlaying ? 0.4 : 0.12),
                  blurRadius: isPlaying ? 48 : 18,
                  spreadRadius: isPlaying ? 4 : 1,
                ),
              ],
            ),
          ),
          Container(
            width: 280,
            height: 280,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              boxShadow: [
                BoxShadow(
                  color: Colors.black.withValues(alpha: isPlaying ? 0.45 : 0.3),
                  blurRadius: 28,
                  offset: const Offset(0, 12),
                ),
              ],
            ),
          ),
          CoverArt(
            path: coverArtPath,
            width: 252,
            height: 252,
            borderRadius: 30.0,
            backgroundColor: palette.bgElevated,
            iconColor: palette.accentPrimary,
            icon: Icons.auto_stories_rounded,
          ),
        ],
      ),
    );
  }
}

class PlayerStatTile extends StatelessWidget {
  final String value;
  final String label;
  final IconData icon;
  final AppThemePalette palette;

  const PlayerStatTile({
    required this.value,
    required this.label,
    required this.icon,
    required this.palette,
    super.key,
  });

  @override
  Widget build(BuildContext context) {
    return GlassCard(
      borderRadius: 20,
      padding: const EdgeInsets.symmetric(vertical: 12, horizontal: 8),
      child: Column(
        children: [
          Container(
            width: 30,
            height: 30,
            decoration: BoxDecoration(
              color: palette.accentHero.withValues(alpha: 0.16),
              shape: BoxShape.circle,
            ),
            child: Icon(icon, color: palette.accentHero, size: 15),
          ),
          const SizedBox(height: 7),
          Text(value,
              style: TextStyle(
                  color: palette.textPrimary,
                  fontSize: 13,
                  fontWeight: FontWeight.bold),
              maxLines: 1,
              overflow: TextOverflow.ellipsis),
          const SizedBox(height: 2),
          Text(label,
              style: TextStyle(color: palette.textMuted, fontSize: 10),
              textAlign: TextAlign.center,
              maxLines: 2,
              overflow: TextOverflow.ellipsis),
        ],
      ),
    );
  }
}

class PlayerControlsRow extends StatelessWidget {
  final PlayerController controller;
  final PlaybackState state;
  final Chapter? currentChapter;
  final VoidCallback? onOpenChapters;

  const PlayerControlsRow({
    required this.controller,
    required this.state,
    required this.currentChapter,
    required this.onOpenChapters,
    super.key,
  });

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;
    return Row(
      mainAxisAlignment: MainAxisAlignment.center,
      children: [
        IconButton(
          iconSize: 28,
          icon: Icon(Icons.replay_30_rounded,
              color: palette.textPrimary),
          tooltip: 'Rewind 30s',
          onPressed: controller.hasSource
              ? () => controller.skipBy(const Duration(seconds: -30))
              : null,
        ),
        const SizedBox(width: 16),
        IconButton(
          iconSize: 32,
          icon: Icon(Icons.skip_previous_rounded,
              color: palette.textPrimary),
          tooltip: 'Previous Chapter',
          onPressed: controller.hasSource
              ? () => _jumpChapter(controller, -1)
              : null,
        ),
        const SizedBox(width: 8),
        GestureDetector(
          onTap: controller.hasSource
              ? controller.togglePlayPause
              : null,
          child: Container(
            width: 68.0,
            height: 68.0,
            decoration: BoxDecoration(
              color: palette.accentHero,
              shape: BoxShape.circle,
              boxShadow: [
                BoxShadow(
                  color: palette.accentHero.withValues(alpha: 0.5),
                  blurRadius: 24,
                  offset: const Offset(0, 6),
                ),
              ],
            ),
            child: Icon(
              state.isPlaying
                  ? Icons.pause_rounded
                  : Icons.play_arrow_rounded,
              color: Colors.white,
              size: 38,
            ),
          ),
        ),
        const SizedBox(width: 20),
        IconButton(
          iconSize: 32,
          icon: Icon(Icons.skip_next_rounded,
              color: palette.textPrimary),
          tooltip: 'Next Chapter',
          onPressed: controller.hasSource
              ? () => _jumpChapter(controller, 1)
              : null,
        ),
        const SizedBox(width: 16),
        IconButton(
          iconSize: 28,
          icon: Icon(Icons.forward_30_rounded,
              color: palette.textPrimary),
          tooltip: 'Forward 30s',
          onPressed: controller.hasSource
              ? () => controller.skipBy(const Duration(seconds: 30))
              : null,
        ),
      ],
    );
  }
}

String _formatDuration(Duration duration) {
  final hours = duration.inHours;
  final minutes = duration.inMinutes.remainder(60).toString().padLeft(2, '0');
  final seconds = duration.inSeconds.remainder(60).toString().padLeft(2, '0');
  return hours > 0 ? '$hours:$minutes:$seconds' : '$minutes:$seconds';
}

void _jumpChapter(PlayerController controller, int direction) {
  final current = controller.currentChapter;
  if (current == null || controller.chapters.isEmpty) return;
  final targetIndex = (current.chapterIndex + direction)
      .clamp(0, controller.chapters.length - 1);
  final targetChapter = controller.chapters[targetIndex];
  controller.seek(Duration(milliseconds: targetChapter.startMs));
}
