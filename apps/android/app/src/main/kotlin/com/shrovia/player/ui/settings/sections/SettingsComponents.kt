package com.shrovia.player.ui.settings.sections

internal data class InfoMessage(val title: String, val message: String)

/** Drill-down destinations inside Settings — hub first, like a real settings app. */
internal sealed interface SettingsDestination {
    object Hub : SettingsDestination
    object Appearance : SettingsDestination
    object Playback : SettingsDestination
    object Library : SettingsDestination
    object Audio : SettingsDestination
    object AboutHelp : SettingsDestination
    object Preferences : SettingsDestination
    object About : SettingsDestination
    object Plugins : SettingsDestination
}
