/// The backend-independent state rendered by the player UI.
class PlaybackState {
  const PlaybackState({
    this.isPlaying = false,
    this.position = Duration.zero,
    this.duration = Duration.zero,
    this.speed = 1.0,
  });

  /// Whether the active source is currently producing audio.
  final bool isPlaying;

  /// Current position within the active source.
  final Duration position;

  /// Total duration of the active source, when known.
  final Duration duration;

  /// Current playback speed.
  final double speed;

  PlaybackState copyWith({
    bool? isPlaying,
    Duration? position,
    Duration? duration,
    double? speed,
  }) {
    return PlaybackState(
      isPlaying: isPlaying ?? this.isPlaying,
      position: position ?? this.position,
      duration: duration ?? this.duration,
      speed: speed ?? this.speed,
    );
  }
}
