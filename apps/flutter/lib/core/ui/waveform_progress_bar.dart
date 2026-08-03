import 'dart:math' as math;
import 'package:flutter/material.dart';
import '../theme/theme_controller.dart';

/// Waveform audio progress visualizer with active theme palette support.
class WaveformProgressBar extends StatelessWidget {
  final Duration position;
  final Duration duration;
  final ValueChanged<Duration>? onSeek;
  final int barCount;

  const WaveformProgressBar({
    super.key,
    required this.position,
    required this.duration,
    this.onSeek,
    this.barCount = 52,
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
        child: Container(
          height: 40,
          padding: const EdgeInsets.symmetric(vertical: 4),
          child: Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: List.generate(barCount, (index) {
              final double barProgress = index / (barCount - 1);
              final bool isActive = barProgress <= progress;

              final double seed = (index * 0.4);
              final double heightFactor = 0.35 +
                  0.65 * (0.5 + 0.5 * math.sin(seed) * math.cos(seed * 0.8));
              final double barHeight = heightFactor * 28;

              return Container(
                width: 3.0,
                height: barHeight,
                decoration: BoxDecoration(
                  color: isActive ? palette.accentHero : palette.bgCardHover,
                  borderRadius: BorderRadius.circular(2),
                ),
              );
            }),
          ),
        ),
      ),
    );
  }
}
