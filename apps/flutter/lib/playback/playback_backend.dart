import 'playback_state.dart';

/// Native playback operations required by the player feature.
abstract interface class PlaybackBackend {
  /// Emits state changes from the native player.
  Stream<PlaybackState> get states;

  /// Loads a local file or a Flutter asset (`asset:...`) without starting
  /// playback. [chapters] is a list of `{'startMs': int, 'endMs': int}` maps
  /// used by backends that expose chapter navigation outside the app UI.
  Future<void> loadFile({
    required String path,
    String title = '',
    String author = '',
    String? coverArtPath,
    String? bookId,
    List<Map<String, int>> chapters = const [],
  });

  /// Starts the loaded source.
  Future<void> play();

  /// Pauses the loaded source.
  Future<void> pause();

  /// Moves the loaded source to [position].
  Future<void> seek(Duration position);

  /// Changes the playback rate.
  Future<void> setSpeed(double speed);

  /// Sets the player output volume (0.0–1.0). No-op where unsupported.
  Future<void> setVolume(double volume) async {}

  /// Plays a short confirmation chime (sleep-timer expiry). No-op where
  /// unsupported.
  Future<void> playChime() async {}

  /// Releases native playback resources.
  Future<void> dispose();
}
