package com.shrovia.player.repository

/** Central registry of raw settings keys (additive; call sites migrate later). KestrelKeys constants are NOT duplicated here. */
object SettingsKeys {
    const val LIBRARY_TREE_URI = "library_tree_uri"
    const val DEFAULT_LIBRARY_TAB = "default_library_tab"
    const val LIBRARY_VIEW_MODE = "library_view_mode"
    const val ONBOARDING_COMPLETED = "onboarding_completed"
    const val LAST_UPDATE_CHECK_MS = "last_update_check_ms"
    const val THEME_PRESET = "theme_preset"
    const val REWIND_MS = "rewind_ms"
    const val SHOW_CHAPTER_MARKS = "show_chapter_marks"
    const val PLAYBACK_SPEED = "playback_speed"
    const val DEFAULT_SPEED = "default_speed"
    const val SKIP_SILENCE = "skip_silence"

    // Audio EQ / loudness / bass boost keys backed up in settings backups.
    const val AUDIO_EQ_PRESET = "audio_eq_preset"
    const val AUDIO_EQ_BANDS = "audio_eq_bands"
    const val AUDIO_LOUDNESS_ENABLED = "audio_loudness_enabled"
    const val AUDIO_LOUDNESS_GAIN = "audio_loudness_gain"
    const val AUDIO_BASS_BOOST_ENABLED = "audio_bass_boost_enabled"
    const val AUDIO_BASS_BOOST_STRENGTH = "audio_bass_boost_strength"

    // AUD-060: read-never-written (reader defaults true); keep until a writer toggle is wired or key removed.

    // Media button action keys and kestrel plugin toggle backed up in settings backups.
    const val MEDIA_BUTTON_ACTION_SINGLE = "media_button_action_single"
    const val MEDIA_BUTTON_ACTION_DOUBLE = "media_button_action_double"
    const val MEDIA_BUTTON_ACTION_TRIPLE = "media_button_action_triple"
    const val PLUGIN_ENABLED_KESTREL = "plugin_enabled_kestrel"
}
