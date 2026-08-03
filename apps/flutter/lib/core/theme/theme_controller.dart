import 'package:flutter/material.dart';

/// Pre-configured color palette presets for Audiobool multi-theme engine.
enum ThemePreset {
  obsidian,
  midnightCyber,
  nordicSlate,
  sunsetEmber,
  oledBlack,
  custom,
}

/// Library screen layout modes.
enum LibraryViewMode {
  grid,
  list,
  compact,
}

/// Player screen visualizer styles.
enum VisualizerStyle {
  waveform,
  circularArc,
  classicSlider,
}

/// Audiobook Audio Pipeline Equalizer & Processing Presets.
enum AudioPreset {
  speechClarity, // Optimized for Narrators & Audiobooks (Default)
  flat,
  bassBoost,
  trebleBoost,
  nightMode,
}

class AppThemePalette {
  final String name;
  final Color bgBase;
  final Color bgSurface;
  final Color bgCard;
  final Color bgCardHover;
  final Color bgElevated;
  final Color bgGlass;
  final Color accentPrimary;
  final Color accentPrimaryLight;
  final Color accentSecondary;
  final Color accentHero;
  final Color textPrimary;
  final Color textSecondary;
  final Color textMuted;

  const AppThemePalette({
    required this.name,
    required this.bgBase,
    required this.bgSurface,
    required this.bgCard,
    required this.bgCardHover,
    required this.bgElevated,
    required this.bgGlass,
    required this.accentPrimary,
    required this.accentPrimaryLight,
    required this.accentSecondary,
    required this.accentHero,
    required this.textPrimary,
    required this.textSecondary,
    required this.textMuted,
  });

  AppThemePalette copyWith({
    String? name,
    Color? bgBase,
    Color? bgSurface,
    Color? bgCard,
    Color? bgCardHover,
    Color? bgElevated,
    Color? bgGlass,
    Color? accentPrimary,
    Color? accentPrimaryLight,
    Color? accentSecondary,
    Color? accentHero,
    Color? textPrimary,
    Color? textSecondary,
    Color? textMuted,
  }) {
    return AppThemePalette(
      name: name ?? this.name,
      bgBase: bgBase ?? this.bgBase,
      bgSurface: bgSurface ?? this.bgSurface,
      bgCard: bgCard ?? this.bgCard,
      bgCardHover: bgCardHover ?? this.bgCardHover,
      bgElevated: bgElevated ?? this.bgElevated,
      bgGlass: bgGlass ?? this.bgGlass,
      accentPrimary: accentPrimary ?? this.accentPrimary,
      accentPrimaryLight: accentPrimaryLight ?? this.accentPrimaryLight,
      accentSecondary: accentSecondary ?? this.accentSecondary,
      accentHero: accentHero ?? this.accentHero,
      textPrimary: textPrimary ?? this.textPrimary,
      textSecondary: textSecondary ?? this.textSecondary,
      textMuted: textMuted ?? this.textMuted,
    );
  }

  static const obsidian = AppThemePalette(
    name: 'Obsidian Dark',
    bgBase: Color(0xFF0F1115),
    bgSurface: Color(0xFF161920),
    bgCard: Color(0xFF1E222D),
    bgCardHover: Color(0xFF262B39),
    bgElevated: Color(0xFF2A2F3E),
    bgGlass: Color(0xBF1E222D),
    accentPrimary: Color(0xFF6E85B7),
    accentPrimaryLight: Color(0xFF8A9ECC),
    accentSecondary: Color(0xFF4C5D8A),
    accentHero: Color(0xFFFF6F59), // Warm Coral
    textPrimary: Color(0xFFF0F2F5),
    textSecondary: Color(0xA6F0F2F5),
    textMuted: Color(0xFF6C7485),
  );

  static const midnightCyber = AppThemePalette(
    name: 'Midnight Cyber',
    bgBase: Color(0xFF08090E),
    bgSurface: Color(0xFF11131F),
    bgCard: Color(0xFF181B2E),
    bgCardHover: Color(0xFF22263F),
    bgElevated: Color(0xFF2A2F4C),
    bgGlass: Color(0xBF181B2E),
    accentPrimary: Color(0xFF9D4EDD),
    accentPrimaryLight: Color(0xFFC77DFF),
    accentSecondary: Color(0xFF7B2CBF),
    accentHero: Color(0xFFD0F244), // Electric Lime
    textPrimary: Color(0xFFF8F9FA),
    textSecondary: Color(0xA6F8F9FA),
    textMuted: Color(0xFF6C757D),
  );

  static const nordicSlate = AppThemePalette(
    name: 'Nordic Slate',
    bgBase: Color(0xFF0F172A),
    bgSurface: Color(0xFF1E293B),
    bgCard: Color(0xFF334155),
    bgCardHover: Color(0xFF475569),
    bgElevated: Color(0xFF334155),
    bgGlass: Color(0xBF1E293B),
    accentPrimary: Color(0xFF38BDF8),
    accentPrimaryLight: Color(0xFF7DD3FC),
    accentSecondary: Color(0xFF0284C7),
    accentHero: Color(0xFF34D399), // Emerald Green
    textPrimary: Color(0xFFF8FAFC),
    textSecondary: Color(0xA6F8FAFC),
    textMuted: Color(0xFF94A3B8),
  );

  static const sunsetEmber = AppThemePalette(
    name: 'Sunset Ember',
    bgBase: Color(0xFF180E10),
    bgSurface: Color(0xFF221417),
    bgCard: Color(0xFF2E1B1F),
    bgCardHover: Color(0xFF3D2429),
    bgElevated: Color(0xFF4A2C32),
    bgGlass: Color(0xBF2E1B1F),
    accentPrimary: Color(0xFFF97316),
    accentPrimaryLight: Color(0xFFFB923C),
    accentSecondary: Color(0xFFEA580C),
    accentHero: Color(0xFFE11D48), // Rose Crimson
    textPrimary: Color(0xFFFFF1F2),
    textSecondary: Color(0xA6FFF1F2),
    textMuted: Color(0xFF9F1239),
  );

  static const oledBlack = AppThemePalette(
    name: 'OLED Pure Black',
    bgBase: Color(0xFF000000),
    bgSurface: Color(0xFF0D0D0D),
    bgCard: Color(0xFF161616),
    bgCardHover: Color(0xFF222222),
    bgElevated: Color(0xFF2C2C2C),
    bgGlass: Color(0xBF161616),
    accentPrimary: Color(0xFF6366F1),
    accentPrimaryLight: Color(0xFF818CF8),
    accentSecondary: Color(0xFF4F46E5),
    accentHero: Color(0xFFFF4757), // Vivid Red-Coral
    textPrimary: Color(0xFFFFFFFF),
    textSecondary: Color(0xA6FFFFFF),
    textMuted: Color(0xFF71717A),
  );
}

/// Granular Theme & Customization Controller.
class ThemeController extends ChangeNotifier {
  ThemeController._();

  static final ThemeController instance = ThemeController._();

  ThemePreset _currentPreset = ThemePreset.obsidian;
  AppThemePalette _palette = AppThemePalette.obsidian;
  LibraryViewMode _libraryViewMode = LibraryViewMode.list;
  VisualizerStyle _visualizerStyle = VisualizerStyle.waveform;
  AudioPreset _audioPreset = AudioPreset.speechClarity;

  ThemePreset get currentPreset => _currentPreset;
  AppThemePalette get palette => _palette;
  LibraryViewMode get libraryViewMode => _libraryViewMode;
  VisualizerStyle get visualizerStyle => _visualizerStyle;
  AudioPreset get audioPreset => _audioPreset;

  void setPreset(ThemePreset preset) {
    _currentPreset = preset;
    switch (preset) {
      case ThemePreset.obsidian:
        _palette = AppThemePalette.obsidian;
      case ThemePreset.midnightCyber:
        _palette = AppThemePalette.midnightCyber;
      case ThemePreset.nordicSlate:
        _palette = AppThemePalette.nordicSlate;
      case ThemePreset.sunsetEmber:
        _palette = AppThemePalette.sunsetEmber;
      case ThemePreset.oledBlack:
        _palette = AppThemePalette.oledBlack;
      case ThemePreset.custom:
        break;
    }
    notifyListeners();
  }

  void setCustomHeroAccent(Color color) {
    _currentPreset = ThemePreset.custom;
    _palette = _palette.copyWith(accentHero: color);
    notifyListeners();
  }

  void setLibraryViewMode(LibraryViewMode mode) {
    _libraryViewMode = mode;
    notifyListeners();
  }

  void setVisualizerStyle(VisualizerStyle style) {
    _visualizerStyle = style;
    notifyListeners();
  }

  void setAudioPreset(AudioPreset preset) {
    _audioPreset = preset;
    notifyListeners();
  }

  ThemeData buildThemeData() {
    final palette = _palette;
    return ThemeData(
      useMaterial3: true,
      brightness: Brightness.dark,
      scaffoldBackgroundColor: palette.bgBase,
      canvasColor: palette.bgBase,
      dialogTheme: DialogThemeData(backgroundColor: palette.bgElevated),
      dividerColor: const Color(0x14FFFFFF),
      colorScheme: ColorScheme.dark(
        surface: palette.bgSurface,
        primary: palette.accentPrimary,
        secondary: palette.accentSecondary,
        onSurface: palette.textPrimary,
        onPrimary: Colors.white,
        primaryContainer: palette.accentPrimaryLight.withValues(alpha: 0.22),
        onPrimaryContainer: palette.accentPrimaryLight,
        secondaryContainer: palette.accentSecondary.withValues(alpha: 0.35),
        onSecondaryContainer: palette.accentPrimaryLight,
        tertiaryContainer: palette.accentHero.withValues(alpha: 0.18),
        surfaceContainerHigh: palette.bgElevated,
        onSurfaceVariant: palette.textSecondary,
        outline: palette.textMuted,
        outlineVariant: palette.bgCardHover,
      ),
      appBarTheme: AppBarTheme(
        backgroundColor: Colors.transparent,
        elevation: 0,
        scrolledUnderElevation: 0,
        centerTitle: true,
        iconTheme: IconThemeData(color: _palette.textPrimary),
        titleTextStyle: TextStyle(
          color: _palette.textPrimary,
          fontSize: 18,
          fontWeight: FontWeight.w600,
        ),
      ),
      cardTheme: CardThemeData(
        color: _palette.bgCard,
        elevation: 0,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(24),
          side: const BorderSide(color: Color(0x14FFFFFF), width: 1),
        ),
      ),
      iconTheme: IconThemeData(
        color: _palette.textPrimary,
        size: 24,
      ),
    );
  }
}
