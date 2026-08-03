import 'package:audio_service/audio_service.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:media_kit/media_kit.dart';

import 'app_shell.dart';
import 'core/platform/storage_access.dart';
import 'core/theme/theme_controller.dart';
import 'features/library/repository/rust_library_repository.dart';
import 'features/player/repository/playback_store.dart';
import 'playback/audio_handler.dart';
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
