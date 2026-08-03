import 'dart:io';

import 'package:flutter/services.dart';

/// Platform access helpers for the native storage layer.
abstract final class StorageAccess {
  static const MethodChannel _channel = MethodChannel('audiobool/storage');

  static bool get isAndroid => Platform.isAndroid;

  /// Whether the app can read arbitrary external storage paths
  /// (Android "All files access"). Always true on other platforms.
  static Future<bool> hasAllFilesAccess() async {
    if (!isAndroid) {
      return true;
    }
    try {
      return await _channel.invokeMethod<bool>('hasAllFilesAccess') ?? false;
    } on PlatformException {
      return false;
    }
  }

  /// Opens the Android settings screen for granting "All files access".
  static Future<void> requestAllFilesAccess() async {
    if (!isAndroid) {
      return;
    }
    try {
      await _channel.invokeMethod<void>('requestAllFilesAccess');
    } on PlatformException {
      // Ignore: the folder picker reports the permission state again.
    }
  }

  /// Root directory the folder picker starts from.
  static String get browserRoot {
    if (isAndroid) {
      const external = '/storage/emulated/0';
      return Directory(external).existsSync() ? external : '/storage';
    }
    return Platform.environment['HOME'] ?? '/';
  }
}
