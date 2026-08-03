import 'package:flutter/material.dart';

import '../models/scan_status.dart';

/// Banner widget showing live folder scanning status and progress.
class ScanProgressBanner extends StatelessWidget {
  final ScanStatus status;

  const ScanProgressBanner({
    super.key,
    required this.status,
  });

  @override
  Widget build(BuildContext context) {
    if (!status.isScanning) return const SizedBox.shrink();

    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return Container(
      margin: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: colorScheme.surfaceContainerHigh,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(
          color: colorScheme.primary.withValues(alpha: 0.3),
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          Row(
            children: [
              SizedBox(
                width: 16,
                height: 16,
                child: CircularProgressIndicator(
                  strokeWidth: 2,
                  value: status.progress > 0 ? status.progress : null,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Text(
                  'Scanning library... (${status.scannedCount}/${status.totalCount})',
                  style: theme.textTheme.labelLarge?.copyWith(
                    fontWeight: FontWeight.bold,
                  ),
                ),
              ),
              Text(
                '${(status.progress * 100).toInt()}%',
                style: theme.textTheme.labelMedium?.copyWith(
                  color: colorScheme.primary,
                  fontWeight: FontWeight.bold,
                ),
              ),
            ],
          ),
          if (status.currentPath != null && status.currentPath!.isNotEmpty) ...[
            const SizedBox(height: 6),
            Text(
              status.currentPath!,
              style: theme.textTheme.labelSmall?.copyWith(
                color: colorScheme.onSurfaceVariant,
              ),
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
            ),
          ],
          const SizedBox(height: 8),
          ClipRRect(
            borderRadius: BorderRadius.circular(4),
            child: LinearProgressIndicator(
              value: status.progress > 0 ? status.progress : null,
              minHeight: 4,
            ),
          ),
        ],
      ),
    );
  }
}
