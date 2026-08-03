import 'package:flutter/material.dart';

import 'app_shell.dart';
import 'core/theme/theme_controller.dart';
import 'features/library/repository/mock_library_repository.dart';
import 'playback/fake_backend.dart';

/// Temporary web screenshot harness: renders the app shell with the mock
/// repository and a fake playback backend so each screen can be captured
/// in headless Chrome via `?screen=library|collections|player|history|settings`.
void main() {
  WidgetsFlutterBinding.ensureInitialized();
  final screen = Uri.base.queryParameters['screen'] ?? 'library';
  final index = switch (screen) {
    'collections' => 1,
    'player' => 2,
    'history' => 3,
    'settings' => 4,
    _ => 0,
  };
  runApp(MaterialApp(
    debugShowCheckedModeBanner: false,
    title: 'Audiobool',
    theme: ThemeController.instance.buildThemeData(),
    home: AppShell(
      repository: MockLibraryRepository(),
      playbackBackend: FakePlaybackBackend(),
      initialIndex: index,
    ),
  ));
}
