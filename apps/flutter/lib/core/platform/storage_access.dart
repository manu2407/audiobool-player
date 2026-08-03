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

  /// Presents the native document picker and returns the chosen folder path
  /// (iOS), or null when the user cancels. No-op elsewhere.
  static Future<String?> pickFolder() async {
    if (!Platform.isIOS) return null;
    try {
      return await _channel.invokeMethod<String>('pickFolder');
    } on PlatformException {
      return null;
    }
  }

  /// Re-grants security-scoped access to the folder picked in a previous
  /// session (iOS) so paths stored in the library stay readable after an
  /// app restart. Returns the folder path, or null when none exists.
  static Future<String?> restoreFolderAccess() async {
    if (!Platform.isIOS) return null;
    try {
      return await _channel.invokeMethod<String>('restoreFolderAccess');
    } on PlatformException {
      return null;
    }
  }
}
