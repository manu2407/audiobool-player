package com.shrovia.player.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.shrovia.player.playback.PlayerController
import com.shrovia.player.playback.SleepTimerMode
import com.shrovia.player.ui.theme.ShroviaTheme

@Composable
internal fun SkipSilenceMenuItem(controller: PlayerController) {
    val skipSilenceFlow = remember(controller) {
        controller.playbackState.map { it.skipSilence }.distinctUntilChanged()
    }
    val skipSilence by skipSilenceFlow.collectAsStateWithLifecycle(initialValue = false)
    DropdownMenuItem(
        text = { Text("Skip Silence") },
        trailingIcon = {
            if (skipSilence) {
                Icon(Icons.Default.Check, contentDescription = null, tint = ShroviaTheme.colors.accentPrimary)
            }
        },
        leadingIcon = { Icon(Icons.Default.FastForward, contentDescription = null) },
        onClick = { controller.setSkipSilenceForBook(!skipSilence) }
    )
}

@Composable
internal fun ChapterMarksMenuItem(controller: PlayerController) {
    val showMarks by controller.showChapterMarks.collectAsStateWithLifecycle()
    DropdownMenuItem(
        text = { Text("Chapter Marks on Bar") },
        trailingIcon = {
            if (showMarks) {
                Icon(Icons.Default.Check, contentDescription = null, tint = ShroviaTheme.colors.accentPrimary)
            }
        },
        leadingIcon = { Icon(Icons.Default.Bookmarks, contentDescription = null) },
        onClick = { controller.setShowChapterMarks(!showMarks) }
    )
}

@Composable
private fun SpeedPanelAction(
    controller: PlayerController,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val speedFlow = remember(controller) {
        controller.playbackState.map { it.speed }.distinctUntilChanged()
    }
    val speed by speedFlow.collectAsStateWithLifecycle(initialValue = 1f)
    PanelAction(
        icon = Icons.Default.Speed,
        iconVisible = false,
        label = "Speed",
        value = "${formatSpeed(speed)}x",
        modifier = modifier
    ) { onOpen() }
}

@Composable
private fun SleepPanelAction(
    controller: PlayerController,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mode by controller.sleepTimerMode.collectAsStateWithLifecycle()
    val remaining by controller.sleepTimerRemaining.collectAsStateWithLifecycle()
    val active = mode != SleepTimerMode.Off && remaining > 0
    PanelAction(
        icon = Icons.Default.Bedtime,
        label = "Sleep",
        value = if (active) formatSleepTime(remaining) else null,
        active = active,
        modifier = modifier
    ) { onOpen() }
}
