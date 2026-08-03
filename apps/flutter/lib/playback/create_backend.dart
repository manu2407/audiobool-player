import 'package:flutter/foundation.dart';

import 'audio_service_backend.dart';
import 'media_kit_backend.dart';
import 'playback_backend.dart';

PlaybackBackend createPlaybackBackend() {
  switch (defaultTargetPlatform) {
    case TargetPlatform.windows:
    case TargetPlatform.linux:
      return MediaKitBackend();
    case TargetPlatform.android:
    case TargetPlatform.iOS:
    case TargetPlatform.macOS:
    case TargetPlatform.fuchsia:
      return AudioServiceBackend();
  }
}
