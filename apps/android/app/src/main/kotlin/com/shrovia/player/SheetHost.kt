package com.shrovia.player

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.shrovia.player.repository.ShroviaRepository
import com.shrovia.player.ui.audio.AudioEnhancementsScreen
import com.shrovia.player.ui.audio.EqualizerScreen
import com.shrovia.player.ui.onboarding.OnboardingScreen
import com.shrovia.player.ui.repair.RepairScreen
import com.shrovia.player.ui.repair.RepairViewModel
import com.shrovia.player.ui.settings.MediaButtonRemapScreen
import com.shrovia.player.ui.settings.SettingsViewModel
import com.shrovia.player.ui.stats.StatsScreen

enum class ModalOverlay {
    Repair,
    Equalizer,
    Enhancements,
    MediaButtons,
    Stats
}

/**
 * Renders full-screen modal overlays (onboarding, EQ, enhancements, repair,
 * button remapping, stats) above the main pager shell and wires their back handlers.
 *
 * Returns `true` if a modal screen replaced the pager content.
 */
@Composable
fun SheetHost(
    showOnboarding: Boolean,
    isReplayOnboarding: Boolean,
    onFinishOnboarding: () -> Unit,
    activeOverlay: ModalOverlay?,
    onDismissOverlay: () -> Unit,
    settingsViewModel: SettingsViewModel,
    repairViewModel: RepairViewModel,
    repository: ShroviaRepository,
    onPickFolder: () -> Unit
): Boolean {
    if (activeOverlay != null && !showOnboarding) {
        BackHandler { onDismissOverlay() }
    }

    return when {
        showOnboarding -> {
            OnboardingScreen(
                settingsViewModel = settingsViewModel,
                isReplay = isReplayOnboarding,
                onPickFolder = onPickFolder,
                onFinish = onFinishOnboarding
            )
            true
        }
        activeOverlay == ModalOverlay.Equalizer -> {
            EqualizerScreen(onBackClick = onDismissOverlay, isPro = true, onProClick = {})
            true
        }
        activeOverlay == ModalOverlay.Enhancements -> {
            AudioEnhancementsScreen(onBackClick = onDismissOverlay, isPro = true, onProClick = {})
            true
        }
        activeOverlay == ModalOverlay.Repair -> {
            RepairScreen(viewModel = repairViewModel, onBackClick = onDismissOverlay, isPro = true, onProClick = {})
            true
        }
        activeOverlay == ModalOverlay.MediaButtons -> {
            MediaButtonRemapScreen(onBackClick = onDismissOverlay)
            true
        }
        activeOverlay == ModalOverlay.Stats -> {
            val statsBooks by repository.books.collectAsStateWithLifecycle()
            StatsScreen(books = statsBooks, onBackClick = onDismissOverlay)
            true
        }
        else -> false
    }
}
