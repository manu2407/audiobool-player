import 'package:flutter/material.dart';

import '../../core/theme/theme_controller.dart';
import '../../core/ui/glass_card.dart';
import '../player/repository/playback_store.dart';
import 'changelog.dart';

/// Comprehensive Customization & Audio Optimization Settings Hub.
class SettingsPage extends StatefulWidget {
  final PlaybackStore? store;

  const SettingsPage({super.key, this.store});

  @override
  State<SettingsPage> createState() => _SettingsPageState();
}

class _SettingsPageState extends State<SettingsPage> {
  int _rewindSeconds = 15;
  double _defaultSpeed = 1.0;

  final List<Color> _accentColors = const [
    Color(0xFFFF6F59), // Coral
    Color(0xFFD0F244), // Electric Lime
    Color(0xFF34D399), // Emerald
    Color(0xFF38BDF8), // Iceberg Cyan
    Color(0xFF9D4EDD), // Neon Violet
    Color(0xFFF97316), // Amber Orange
    Color(0xFFE11D48), // Rose Crimson
  ];

  @override
  void initState() {
    super.initState();
    _loadPreferences();
  }

  /// Restores persisted preferences from the settings store, if available.
  Future<void> _loadPreferences() async {
    final store = widget.store;
    if (store == null) return;
    final rewind = await store.setting('rewind_seconds');
    final speed = await store.setting('default_speed');
    if (!mounted) return;
    setState(() {
      _rewindSeconds = int.tryParse(rewind ?? '') ?? 15;
      _defaultSpeed = double.tryParse(speed ?? '') ?? 1.0;
    });
  }

  void _persist(String key, String value) {
    widget.store?.setSetting(key, value);
  }

  @override
  Widget build(BuildContext context) {
    final themeController = ThemeController.instance;
    final palette = themeController.palette;

    final themePresets = [
      (ThemePreset.obsidian, AppThemePalette.obsidian),
      (ThemePreset.midnightCyber, AppThemePalette.midnightCyber),
      (ThemePreset.nordicSlate, AppThemePalette.nordicSlate),
      (ThemePreset.sunsetEmber, AppThemePalette.sunsetEmber),
      (ThemePreset.oledBlack, AppThemePalette.oledBlack),
    ];

    return Scaffold(
      backgroundColor: palette.bgBase,
      appBar: AppBar(
        backgroundColor: Colors.transparent,
        elevation: 0,
        scrolledUnderElevation: 0,
        title: Row(
          children: [
            Image.asset(
              'assets/logo_light.png',
              height: 28,
              fit: BoxFit.contain,
            ),
            const SizedBox(width: 10),
            Text(
              'Customization & Audio Pipeline',
              style: TextStyle(
                color: palette.textPrimary,
                fontSize: 20,
                fontWeight: FontWeight.bold,
              ),
            ),
          ],
        ),
      ),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16.0, 8.0, 16.0, 110),
          children: [
            // Audio Engine Optimization & Equalizer
            Text(
              'Audio Pipeline & Equalizer',
              style: TextStyle(
                color: palette.textPrimary,
                fontSize: 16,
                fontWeight: FontWeight.bold,
              ),
            ),
            const SizedBox(height: 12),
            GlassCard(
              child: Column(
                children: [
                  ListTile(
                    leading: Icon(Icons.graphic_eq_rounded,
                        color: palette.accentHero),
                    title: Text('Voice & Speech Optimization',
                        style: TextStyle(
                            color: palette.textPrimary,
                            fontWeight: FontWeight.w600)),
                    subtitle: Text(
                        'Enhances narrator vocal clarity & reduces noise',
                        style: TextStyle(color: palette.textSecondary)),
                    trailing: DropdownButton<AudioPreset>(
                      value: themeController.audioPreset,
                      dropdownColor: palette.bgElevated,
                      underline: const SizedBox(),
                      onChanged: (preset) {
                        if (preset != null) {
                          themeController.setAudioPreset(preset);
                          _persist('audio_preset', preset.name);
                        }
                      },
                      items: const [
                        DropdownMenuItem(
                            value: AudioPreset.speechClarity,
                            child: Text('Speech Clarity (Default)')),
                        DropdownMenuItem(
                            value: AudioPreset.flat,
                            child: Text('Flat Response')),
                        DropdownMenuItem(
                            value: AudioPreset.bassBoost,
                            child: Text('Bass Boost')),
                        DropdownMenuItem(
                            value: AudioPreset.trebleBoost,
                            child: Text('Treble Boost')),
                        DropdownMenuItem(
                            value: AudioPreset.nightMode,
                            child: Text('Night Listening Mode')),
                      ],
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 24),

            // Color Themes & Custom Accent Picker
            Text(
              'Theme & Color Palette',
              style: TextStyle(
                color: palette.textPrimary,
                fontSize: 16,
                fontWeight: FontWeight.bold,
              ),
            ),
            const SizedBox(height: 12),
            SizedBox(
              height: 120,
              child: ListView.separated(
                scrollDirection: Axis.horizontal,
                itemCount: themePresets.length,
                separatorBuilder: (_, __) => const SizedBox(width: 12),
                itemBuilder: (context, index) {
                  final (preset, itemPalette) = themePresets[index];
                  final isSelected = themeController.currentPreset == preset;

                  return GestureDetector(
                    onTap: () {
                      setState(() {
                        themeController.setPreset(preset);
                      });
                      _persist('theme_preset', preset.name);
                    },
                    child: Container(
                      width: 140,
                      padding: const EdgeInsets.all(12),
                      decoration: BoxDecoration(
                        color: itemPalette.bgCard,
                        borderRadius: BorderRadius.circular(20),
                        border: Border.all(
                          color: isSelected
                              ? palette.accentPrimary
                              : const Color(0x14FFFFFF),
                          width: isSelected ? 2 : 1,
                        ),
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [
                          Row(
                            mainAxisAlignment: MainAxisAlignment.spaceBetween,
                            children: [
                              Expanded(
                                child: Text(
                                  itemPalette.name,
                                  style: TextStyle(
                                    color: itemPalette.textPrimary,
                                    fontSize: 12,
                                    fontWeight: FontWeight.bold,
                                  ),
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                ),
                              ),
                              if (isSelected)
                                Icon(Icons.check_circle_rounded,
                                    color: palette.accentPrimary, size: 18),
                            ],
                          ),
                          Row(
                            children: [
                              CircleAvatar(
                                  radius: 10,
                                  backgroundColor: itemPalette.bgBase),
                              const SizedBox(width: 4),
                              CircleAvatar(
                                  radius: 10,
                                  backgroundColor: itemPalette.accentPrimary),
                              const SizedBox(width: 4),
                              CircleAvatar(
                                  radius: 10,
                                  backgroundColor: itemPalette.accentHero),
                            ],
                          ),
                        ],
                      ),
                    ),
                  );
                },
              ),
            ),
            const SizedBox(height: 16),

            // Granular Custom Hero Accent Picker
            GlassCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('Custom Play Accent Color',
                      style: TextStyle(
                          color: palette.textPrimary,
                          fontWeight: FontWeight.w600)),
                  const SizedBox(height: 8),
                  Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: _accentColors.map((color) {
                      final isSelected =
                          palette.accentHero.toARGB32() == color.toARGB32();
                      return GestureDetector(
                        onTap: () {
                          themeController.setCustomHeroAccent(color);
                          _persist(
                            'hero_accent',
                            color.toARGB32().toRadixString(16).padLeft(8, '0'),
                          );
                        },
                        child: Container(
                          width: 34,
                          height: 34,
                          decoration: BoxDecoration(
                            color: color,
                            shape: BoxShape.circle,
                            border: isSelected
                                ? Border.all(color: Colors.white, width: 3)
                                : null,
                            boxShadow: [
                              BoxShadow(
                                  color: color.withValues(alpha: 0.4),
                                  blurRadius: 8,
                                  offset: const Offset(0, 2)),
                            ],
                          ),
                        ),
                      );
                    }).toList(),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 24),

            // Playback Preferences Card
            Text(
              'Playback Preferences',
              style: TextStyle(
                color: palette.textPrimary,
                fontSize: 16,
                fontWeight: FontWeight.bold,
              ),
            ),
            const SizedBox(height: 12),
            GlassCard(
              child: Column(
                children: [
                  ListTile(
                    leading: Icon(Icons.history_rounded,
                        color: palette.accentPrimary),
                    title: Text('Smart Rewind Duration',
                        style: TextStyle(color: palette.textPrimary)),
                    subtitle: Text(
                        'Rewinds ${_rewindSeconds}s when resuming playback',
                        style: TextStyle(color: palette.textSecondary)),
                    trailing: PopupMenuButton<int>(
                      initialValue: _rewindSeconds,
                      onSelected: (sec) {
                        setState(() => _rewindSeconds = sec);
                        _persist('rewind_seconds', '$sec');
                      },
                      itemBuilder: (context) => const [
                        PopupMenuItem(value: 5, child: Text('5 seconds')),
                        PopupMenuItem(value: 10, child: Text('10 seconds')),
                        PopupMenuItem(value: 15, child: Text('15 seconds')),
                        PopupMenuItem(value: 30, child: Text('30 seconds')),
                      ],
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                            horizontal: 10, vertical: 6),
                        decoration: BoxDecoration(
                          color: palette.bgElevated,
                          borderRadius: BorderRadius.circular(100),
                        ),
                        child: Text('${_rewindSeconds}s',
                            style: TextStyle(
                                color: palette.textPrimary,
                                fontWeight: FontWeight.bold)),
                      ),
                    ),
                  ),
                  const Divider(color: Color(0x14FFFFFF)),
                  ListTile(
                    leading:
                        Icon(Icons.speed_rounded, color: palette.accentPrimary),
                    title: Text('Default Playback Speed',
                        style: TextStyle(color: palette.textPrimary)),
                    subtitle: Text('Initial playback rate for new books',
                        style: TextStyle(color: palette.textSecondary)),
                    trailing: PopupMenuButton<double>(
                      initialValue: _defaultSpeed,
                      onSelected: (sp) {
                        setState(() => _defaultSpeed = sp);
                        _persist('default_speed', '$sp');
                      },
                      itemBuilder: (context) => const [
                        PopupMenuItem(value: 0.75, child: Text('0.75x')),
                        PopupMenuItem(value: 1.0, child: Text('1.0x')),
                        PopupMenuItem(value: 1.25, child: Text('1.25x')),
                        PopupMenuItem(value: 1.5, child: Text('1.5x')),
                        PopupMenuItem(value: 2.0, child: Text('2.0x')),
                      ],
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                            horizontal: 10, vertical: 6),
                        decoration: BoxDecoration(
                          color: palette.bgElevated,
                          borderRadius: BorderRadius.circular(100),
                        ),
                        child: Text('${_defaultSpeed}x',
                            style: TextStyle(
                                color: palette.textPrimary,
                                fontWeight: FontWeight.bold)),
                      ),
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 24),

            // Version History / Changelog
            Text(
              "What's New",
              style: TextStyle(
                color: palette.textPrimary,
                fontSize: 16,
                fontWeight: FontWeight.bold,
              ),
            ),
            const SizedBox(height: 12),
            GlassCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  for (var index = 0; index < changelog.length; index++) ...[
                    if (index > 0)
                      const Divider(color: Color(0x14FFFFFF)),
                    _ChangelogTile(entry: changelog[index]),
                  ],
                ],
              ),
            ),
            const SizedBox(height: 24),

            // About
            Text(
              'About',
              style: TextStyle(
                color: palette.textPrimary,
                fontSize: 16,
                fontWeight: FontWeight.bold,
              ),
            ),
            const SizedBox(height: 12),
            GlassCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      ClipRRect(
                        borderRadius: BorderRadius.circular(14),
                        child: Image.asset(
                          'assets/logo_light.png',
                          height: 44,
                          width: 44,
                          fit: BoxFit.contain,
                        ),
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'Audiobool',
                              style: TextStyle(
                                color: palette.textPrimary,
                                fontSize: 18,
                                fontWeight: FontWeight.bold,
                              ),
                            ),
                            Text(
                              'Version $appVersion',
                              style: TextStyle(
                                color: palette.textSecondary,
                                fontSize: 13,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 12),
                  Text(
                    'A local-first audiobook player. Your library lives on '
                    'your device — Audiobool scans your audiobook folders, '
                    'tracks your progress and never uploads your books '
                    'anywhere.',
                    style: TextStyle(
                      color: palette.textSecondary,
                      fontSize: 14,
                      height: 1.5,
                    ),
                  ),
                  const SizedBox(height: 12),
                  Row(
                    children: [
                      Icon(Icons.shield_outlined,
                          color: palette.accentPrimary, size: 16),
                      const SizedBox(width: 6),
                      Text(
                        'Offline playback, no accounts, no tracking',
                        style: TextStyle(
                          color: palette.textSecondary,
                          fontSize: 12,
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _ChangelogTile extends StatelessWidget {
  final ChangelogEntry entry;

  const _ChangelogTile({required this.entry});

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 4),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Container(
                padding:
                    const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                decoration: BoxDecoration(
                  color: palette.accentHero.withValues(alpha: 0.18),
                  borderRadius: BorderRadius.circular(100),
                ),
                child: Text(
                  'v${entry.version}',
                  style: TextStyle(
                    color: palette.accentHero,
                    fontSize: 13,
                    fontWeight: FontWeight.bold,
                  ),
                ),
              ),
              Text(
                entry.date,
                style: TextStyle(
                  color: palette.textSecondary,
                  fontSize: 12,
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          for (final note in entry.notes)
            Padding(
              padding: const EdgeInsets.only(bottom: 4),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    '•  ',
                    style: TextStyle(color: palette.accentPrimary),
                  ),
                  Expanded(
                    child: Text(
                      note,
                      style: TextStyle(
                        color: palette.textPrimary,
                        fontSize: 13,
                        height: 1.4,
                      ),
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}
