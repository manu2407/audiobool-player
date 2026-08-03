import 'package:flutter/material.dart';

import '../models/sort_option.dart';

/// Search input and sort selection dropdown for the library list.
class LibrarySearchBar extends StatelessWidget {
  final String searchQuery;
  final ValueChanged<String> onSearchChanged;
  final SortOption selectedSort;
  final ValueChanged<SortOption> onSortChanged;
  final VoidCallback onScanTap;

  const LibrarySearchBar({
    super.key,
    required this.searchQuery,
    required this.onSearchChanged,
    required this.selectedSort,
    required this.onSortChanged,
    required this.onScanTap,
  });

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
      child: Row(
        children: [
          // Search TextField
          Expanded(
            child: TextField(
              onChanged: onSearchChanged,
              decoration: InputDecoration(
                hintText: 'Search title, author, series...',
                prefixIcon: const Icon(Icons.search_rounded),
                suffixIcon: searchQuery.isNotEmpty
                    ? IconButton(
                        icon: const Icon(Icons.clear_rounded),
                        onPressed: () => onSearchChanged(''),
                      )
                    : null,
                contentPadding: const EdgeInsets.symmetric(horizontal: 16),
                filled: true,
                fillColor: colorScheme.surfaceContainerHigh,
                border: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(12),
                  borderSide: BorderSide.none,
                ),
              ),
            ),
          ),
          const SizedBox(width: 8),

          // Sort Menu
          PopupMenuButton<SortOption>(
            initialValue: selectedSort,
            icon: Icon(
              Icons.sort_rounded,
              color: colorScheme.onSurfaceVariant,
            ),
            tooltip: 'Sort audiobooks',
            onSelected: onSortChanged,
            itemBuilder: (context) => SortOption.values
                .map(
                  (option) => PopupMenuItem<SortOption>(
                    value: option,
                    child: Row(
                      children: [
                        if (option == selectedSort)
                          Icon(Icons.check_rounded,
                              size: 18, color: colorScheme.primary)
                        else
                          const SizedBox(width: 18),
                        const SizedBox(width: 8),
                        Text(option.label),
                      ],
                    ),
                  ),
                )
                .toList(),
          ),

          // Rescan / Folder pick button
          IconButton(
            icon: const Icon(Icons.folder_open_rounded),
            tooltip: 'Scan folder',
            onPressed: onScanTap,
          ),
        ],
      ),
    );
  }
}
