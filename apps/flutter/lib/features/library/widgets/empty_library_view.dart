import 'package:flutter/material.dart';

/// Clean empty state view when no audiobooks exist in the library.
class EmptyLibraryView extends StatelessWidget {
  final VoidCallback onSelectFolder;

  const EmptyLibraryView({
    super.key,
    required this.onSelectFolder,
  });

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return Center(
      child: Padding(
        padding: const EdgeInsets.all(32),
        child: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Image.asset(
              'assets/logo_light.png',
              height: 88,
              fit: BoxFit.contain,
            ),
            const SizedBox(height: 24),
            Text(
              'No Audiobooks Found',
              style: theme.textTheme.headlineSmall?.copyWith(
                fontWeight: FontWeight.bold,
              ),
              textAlign: TextAlign.center,
            ),
            const SizedBox(height: 8),
            Text(
              'Select a folder on your device containing MP3, M4B, M4A, or Opus audiobooks to scan your library.',
              style: theme.textTheme.bodyMedium?.copyWith(
                color: colorScheme.onSurfaceVariant,
              ),
              textAlign: TextAlign.center,
            ),
            const SizedBox(height: 24),
            ElevatedButton.icon(
              onPressed: onSelectFolder,
              icon: const Icon(Icons.folder_open),
              label: const Text('Choose Audiobook Folder'),
              style: ElevatedButton.styleFrom(
                padding: const EdgeInsets.symmetric(
                  horizontal: 24,
                  vertical: 14,
                ),
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(12),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
