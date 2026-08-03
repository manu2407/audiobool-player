import 'dart:io';

import 'package:flutter/material.dart';

import '../theme/theme_controller.dart';
import 'glass_card.dart';

/// Lets the user browse the filesystem and pick a folder to scan for
/// audiobooks. Uses plain [Directory] listing, so it works on Android
/// (with "All files access" granted) and on desktop.
class FolderPickerDialog extends StatefulWidget {
  final String initialPath;

  const FolderPickerDialog({super.key, required this.initialPath});

  static Future<String?> show(
    BuildContext context, {
    required String initialPath,
  }) {
    return showDialog<String>(
      context: context,
      builder: (_) => FolderPickerDialog(initialPath: initialPath),
    );
  }

  @override
  State<FolderPickerDialog> createState() => _FolderPickerDialogState();
}

class _FolderPickerDialogState extends State<FolderPickerDialog> {
  late String _currentPath = widget.initialPath;
  List<Directory> _folders = const [];

  @override
  void initState() {
    super.initState();
    _reload();
  }

  void _reload() {
    final dir = Directory(_currentPath);
    List<Directory> folders;
    try {
      folders = dir.existsSync()
          ? dir.listSync().whereType<Directory>().toList()
          : const [];
    } on FileSystemException {
      folders = const [];
    }
    folders.sort((a, b) {
      final nameA = a.path.split(Platform.pathSeparator).last.toLowerCase();
      final nameB = b.path.split(Platform.pathSeparator).last.toLowerCase();
      return nameA.compareTo(nameB);
    });
    if (mounted) {
      setState(() => _folders = folders);
    }
  }

  void _navigateTo(String path) {
    setState(() => _currentPath = path);
    _reload();
  }

  String _folderName(String path) {
    final normalized =
        path.endsWith('/') ? path.substring(0, path.length - 1) : path;
    final segments = normalized.split(Platform.pathSeparator);
    return segments.isNotEmpty ? segments.last : path;
  }

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;

    return Dialog(
      backgroundColor: Colors.transparent,
      insetPadding: const EdgeInsets.symmetric(horizontal: 24, vertical: 32),
      child: GlassCard(
        padding: EdgeInsets.zero,
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 420, maxHeight: 480),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(20, 16, 8, 8),
                child: Row(
                  children: [
                    Icon(Icons.create_new_folder_outlined,
                        color: palette.accentPrimary, size: 22),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Text(
                        'Choose a folder',
                        style: TextStyle(
                          color: palette.textPrimary,
                          fontSize: 16,
                          fontWeight: FontWeight.bold,
                        ),
                      ),
                    ),
                    IconButton(
                      icon: Icon(Icons.close_rounded,
                          color: palette.textSecondary, size: 20),
                      tooltip: 'Close',
                      onPressed: () => Navigator.of(context).pop(),
                    ),
                  ],
                ),
              ),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 20),
                child: Row(
                  children: [
                    IconButton(
                      icon: Icon(Icons.arrow_upward_rounded,
                          color: palette.textSecondary, size: 20),
                      tooltip: 'Parent folder',
                      onPressed: _currentPath == '/' ||
                              _currentPath == Platform.pathSeparator
                          ? null
                          : () {
                              final parent = Directory(_currentPath).parent;
                              if (parent.path != _currentPath) {
                                _navigateTo(parent.path);
                              }
                            },
                    ),
                    Expanded(
                      child: Text(
                        _currentPath,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          color: palette.textSecondary,
                          fontSize: 13,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 4),
              Flexible(
                child: _folders.isEmpty
                    ? Padding(
                        padding: const EdgeInsets.all(32),
                        child: Center(
                          child: Text(
                            'No sub-folders here.',
                            style: TextStyle(
                              color: palette.textSecondary,
                              fontSize: 14,
                            ),
                          ),
                        ),
                      )
                    : ListView.builder(
                        shrinkWrap: true,
                        itemCount: _folders.length,
                        itemBuilder: (context, index) {
                          final folder = _folders[index];
                          return ListTile(
                            dense: true,
                            leading: Icon(Icons.folder_rounded,
                                color: palette.accentSecondary, size: 22),
                            title: Text(
                              _folderName(folder.path),
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                color: palette.textPrimary,
                                fontSize: 14,
                              ),
                            ),
                            onTap: () => _navigateTo(folder.path),
                          );
                        },
                      ),
              ),
              Padding(
                padding: const EdgeInsets.all(16),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.end,
                  children: [
                    TextButton(
                      onPressed: () => Navigator.of(context).pop(),
                      child: Text(
                        'Cancel',
                        style: TextStyle(color: palette.textSecondary),
                      ),
                    ),
                    const SizedBox(width: 8),
                    FilledButton.icon(
                      style: FilledButton.styleFrom(
                        backgroundColor: palette.accentPrimary,
                      ),
                      onPressed: () => Navigator.of(context).pop(_currentPath),
                      icon: const Icon(Icons.radar_rounded,
                          size: 18, color: Colors.white),
                      label: const Text('Scan this folder',
                          style: TextStyle(color: Colors.white)),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
