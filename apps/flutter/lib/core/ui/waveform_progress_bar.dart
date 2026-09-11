import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../theme/theme_controller.dart';

/// Real-audio waveform progress visualizer.
///
/// Renders the book's actual peak levels (decoded from the audio file) as a
/// dense bar row, coloring everything before [position] with the accent
/// color. While no peaks are available yet the bars fall back to a soft
/// placeholder pattern.
class WaveformProgressBar extends StatelessWidget {
  final Duration position;
  final Duration duration;
  final ValueChanged<Duration>? onSeek;

  /// Whole-book peak levels (0.0–1.0), or `null` when not yet extracted.
  final List<double>? peaks;

  /// Visible window over the whole book (0.0–1.0). In chapter progress mode
  /// this is the chapter's slice of the book.
  final double startFraction;
  final double endFraction;

  const WaveformProgressBar({
    super.key,
    required this.position,
    required this.duration,
    this.onSeek,
    this.peaks,
    this.startFraction = 0,
    this.endFraction = 1,
  });

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;

    final double progress = duration.inMilliseconds > 0
        ? (position.inMilliseconds / duration.inMilliseconds).clamp(0.0, 1.0)
        : 0.0;

    return RepaintBoundary(
      child: GestureDetector(
        onHorizontalDragUpdate: (details) {
          if (onSeek == null || duration.inMilliseconds == 0) return;
          final RenderBox box = context.findRenderObject() as RenderBox;
          final double width = box.size.width;
          final double dx = details.localPosition.dx.clamp(0.0, width);
          final double newFraction = dx / width;
          onSeek!(Duration(
              milliseconds: (newFraction * duration.inMilliseconds).round()));
        },
        onTapDown: (details) {
          if (onSeek == null || duration.inMilliseconds == 0) return;
          final RenderBox box = context.findRenderObject() as RenderBox;
          final double width = box.size.width;
          final double dx = details.localPosition.dx.clamp(0.0, width);
          final double newFraction = dx / width;
          onSeek!(Duration(
              milliseconds: (newFraction * duration.inMilliseconds).round()));
        },
        child: LayoutBuilder(
          builder: (context, constraints) {
            final int barCount =
                (constraints.maxWidth / 5).clamp(32.0, 640.0).round();
            final heights = _barHeights(barCount);
            return Container(
              height: 40,
              padding: const EdgeInsets.symmetric(vertical: 4),
              child: Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: List.generate(barCount, (index) {
                  final double barProgress = index / (barCount - 1);
                  final bool isActive = barProgress <= progress;
                  return Container(
                    width: 3.0,
                    height: heights[index],
                    decoration: BoxDecoration(
                      color: isActive ? palette.accentHero : palette.bgCardHover,
                      borderRadius: BorderRadius.circular(2),
                    ),
                  );
                }),
              ),
            );
          },
        ),
      ),
    );
  }

  List<double> _barHeights(int barCount) {
    final peaks = this.peaks;
    if (peaks == null || peaks.isEmpty) {
      return List.generate(barCount, (index) {
        final double seed = (index * 0.4);
        final double heightFactor = 0.35 +
            0.65 * (0.5 + 0.5 * math.sin(seed) * math.cos(seed * 0.8));
        return heightFactor * 28;
      });
    }

    final start =
        (startFraction * peaks.length).round().clamp(0, peaks.length - 1);
    var end = (endFraction * peaks.length).round().clamp(1, peaks.length);
    if (end <= start) end = start + 1;
    final window = peaks.sublist(start, end);
    return _resample(window, barCount)
        .map((peak) => 2.0 + peak.clamp(0.0, 1.0) * 26.0)
        .toList();
  }

  /// Linearly resamples [source] to [count] buckets, preserving the overall
  /// contour of the waveform.
  List<double> _resample(List<double> source, int count) {
    if (source.length == count) return List.of(source);
    final result = List<double>.filled(count, 0);
    if (count == 0) return result;
    for (var i = 0; i < count; i++) {
      final pos = (i / (count - 1)) * (source.length - 1);
      final lower = pos.floor();
      final upper = (lower + 1).clamp(0, source.length - 1);
      final t = pos - lower;
      result[i] = source[lower] * (1 - t) + source[upper] * t;
    }
    return result;
  }
}