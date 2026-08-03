/// A single version entry in the in-app changelog.
class ChangelogEntry {
  final String version;
  final String date;
  final List<String> notes;

  const ChangelogEntry({
    required this.version,
    required this.date,
    required this.notes,
  });
}

/// App version shown in the About section.
const appVersion = '0.1.0 (build 1)';

/// Version history, newest first. Shown in Settings under "What's New".
const changelog = <ChangelogEntry>[
  ChangelogEntry(
    version: '0.1.0',
    date: 'Aug 2026',
    notes: [
      'Rust-powered library scanner for local audiobook folders',
      'Immersive glass player with ambient cover artwork',
      'Background playback with notification & lock screen controls',
      'Notification media controls: play/pause, +/-30s seek, chapter skip',
      'Customizable themes, accent colors and audio presets',
      'Playback speed, smart rewind, bookmarks and chapter navigation',
    ],
  ),
];
