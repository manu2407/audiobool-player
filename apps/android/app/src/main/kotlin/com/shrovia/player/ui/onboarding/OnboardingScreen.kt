package com.shrovia.player.ui.onboarding

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shrovia.player.kestrel.KestrelPlugin
import com.shrovia.player.ui.components.ShroviaBackground
import com.shrovia.player.ui.components.ShroviaLogo
import com.shrovia.player.ui.settings.SettingsViewModel
import com.shrovia.player.ui.settings.TestStatus
import com.shrovia.player.ui.theme.ShroviaTheme
import com.shrovia.player.ui.theme.ThemePreset
import com.shrovia.player.ui.theme.displayName
import com.shrovia.player.ui.theme.getThemeColors
import kotlinx.coroutines.launch

private enum class OnboardingMode(val label: String, val subtitle: String, val icon: ImageVector) {
    Kestrel("Stream from Kestrel", "Your self-hosted audiobook server", Icons.Default.CloudQueue),
    Local("Local Phone Folders", "M4B & MP3 files on this device", Icons.Default.FolderOpen),
    Hybrid("Both (Hybrid)", "Stream & local together", Icons.Default.AutoAwesome)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(
    settingsViewModel: SettingsViewModel,
    isReplay: Boolean = false,
    onPickFolder: () -> Unit,
    onFinish: () -> Unit
) {
    val uiState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState(initialPage = 0) { 4 }
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(OnboardingMode.Kestrel) }

    val glassBorder = BorderStroke(
        width = 1.dp,
        brush = Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = 0.75f),
            0.22f to Color.White.copy(alpha = 0.20f),
            1.00f to Color.White.copy(alpha = 0.12f)
        )
    )

    ShroviaBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = ShroviaTheme.spacing.large, vertical = 12.dp)
        ) {
            // Top bar: Step indicator + Skip/Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Step ${pagerState.currentPage + 1} of 4",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = ShroviaTheme.colors.accentPrimary
                )
                TextButton(onClick = onFinish) {
                    Text(
                        text = if (isReplay) "Close" else "Skip",
                        color = ShroviaTheme.colors.textSecondary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Progress dots
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                repeat(4) { i ->
                    val active = i <= pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (active) ShroviaTheme.colors.accentPrimary
                                else ShroviaTheme.colors.borderColor
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                when (page) {
                    0 -> StepChooseMode(
                        selected = mode,
                        onSelect = { mode = it },
                        border = glassBorder
                    )
                    1 -> StepLiveSetup(
                        mode = mode,
                        settingsViewModel = settingsViewModel,
                        kestrelEndpoint = uiState.kestrelEndpoint,
                        tailscaleShortcut = uiState.kestrelTailscaleShortcut,
                        kestrelStatus = uiState.kestrelTestResult.status,
                        kestrelMessage = uiState.kestrelTestResult.message,
                        onPickFolder = onPickFolder,
                        border = glassBorder
                    )
                    2 -> StepAppTour(border = glassBorder)
                    3 -> StepPersonalize(
                        currentTheme = uiState.themePreset,
                        defaultTab = uiState.defaultLibraryTab,
                        onThemeSelected = { settingsViewModel.onThemeChanged(it) },
                        onDefaultTabSelected = { settingsViewModel.onDefaultLibraryTabChanged(it) },
                        border = glassBorder
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Bottom navigation row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (pagerState.currentPage > 0) {
                    OutlinedButton(
                        onClick = {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor),
                        modifier = Modifier.weight(0.4f)
                    ) {
                        Text("Back", color = ShroviaTheme.colors.textPrimary)
                    }
                }
                Button(
                    onClick = {
                        if (pagerState.currentPage < 3) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        } else {
                            onFinish()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ShroviaTheme.colors.accentPrimary,
                        contentColor = ShroviaTheme.colors.onAccentPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (pagerState.currentPage < 3) "Next" else "Start Listening",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StepChooseMode(
    selected: OnboardingMode,
    onSelect: (OnboardingMode) -> Unit,
    border: BorderStroke
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ShroviaLogo(size = 48.dp)
            Column {
                Text(
                    text = "SHROVIA",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    color = ShroviaTheme.colors.accentPrimary
                )
                Text(
                    text = "How do you listen?",
                    style = ShroviaTheme.typography.serifHeader,
                    color = ShroviaTheme.colors.textPrimary
                )
            }
        }
        Text(
            text = "Choose how your audiobooks are stored. You can change this anytime.",
            style = MaterialTheme.typography.bodyMedium,
            color = ShroviaTheme.colors.textMuted
        )
        Spacer(modifier = Modifier.height(4.dp))

        OnboardingMode.entries.forEach { option ->
            val isSelected = option == selected
            Surface(
                onClick = { onSelect(option) },
                shape = RoundedCornerShape(20.dp),
                color = if (isSelected) ShroviaTheme.colors.accentPrimary.copy(alpha = 0.14f) else ShroviaTheme.colors.bgCard,
                border = if (isSelected) BorderStroke(1.5.dp, ShroviaTheme.colors.accentPrimary) else border,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(
                                ShroviaTheme.colors.accentPrimary.copy(alpha = 0.15f),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = null,
                            tint = ShroviaTheme.colors.accentPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ShroviaTheme.colors.textPrimary
                        )
                        Text(
                            text = option.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = ShroviaTheme.colors.textMuted
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = ShroviaTheme.colors.accentPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepLiveSetup(
    mode: OnboardingMode,
    settingsViewModel: SettingsViewModel,
    kestrelEndpoint: String,
    tailscaleShortcut: String,
    kestrelStatus: TestStatus,
    kestrelMessage: String,
    onPickFolder: () -> Unit,
    border: BorderStroke
) {
    val showKestrel = mode == OnboardingMode.Kestrel || mode == OnboardingMode.Hybrid
    val showLocal = mode == OnboardingMode.Local || mode == OnboardingMode.Hybrid

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Connect your books",
            style = ShroviaTheme.typography.serifHeader,
            color = ShroviaTheme.colors.textPrimary
        )
        Text(
            text = "Set up now or tap Next to explore first.",
            style = MaterialTheme.typography.bodyMedium,
            color = ShroviaTheme.colors.textMuted
        )

        if (showKestrel) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ShroviaTheme.colors.bgCard,
                border = border,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Kestrel Server",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ShroviaTheme.colors.textPrimary
                        )
                        if (kestrelStatus == TestStatus.SUCCESS) {
                            Text(
                                text = kestrelMessage.ifBlank { "Connected" },
                                style = MaterialTheme.typography.labelSmall,
                                color = ShroviaTheme.colors.statusSuccess,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    OutlinedTextField(
                        value = kestrelEndpoint,
                        onValueChange = { settingsViewModel.onKestrelEndpointChanged(it) },
                        label = { Text("Server URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "Tailscale" to tailscaleShortcut,
                            "Home LAN" to KestrelPlugin.LAN_MDNS_ENDPOINT,
                            "Local" to KestrelPlugin.LOOPBACK_ENDPOINT
                        ).forEach { (label, url) ->
                            val selected = kestrelEndpoint.trim().trimEnd('/') == url.trimEnd('/')
                            Surface(
                                onClick = { settingsViewModel.onKestrelEndpointChanged(url) },
                                shape = RoundedCornerShape(50),
                                color = if (selected) ShroviaTheme.colors.accentPrimary.copy(alpha = 0.18f) else ShroviaTheme.colors.bgSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.borderColor
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.textSecondary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { settingsViewModel.testKestrelConnection() },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ShroviaTheme.colors.accentPrimary,
                            contentColor = ShroviaTheme.colors.onAccentPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (kestrelStatus == TestStatus.TESTING) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = ShroviaTheme.colors.onAccentPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Test & Sync", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (showLocal) {
            Surface(
                onClick = onPickFolder,
                shape = RoundedCornerShape(20.dp),
                color = ShroviaTheme.colors.bgCard,
                border = border,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = ShroviaTheme.colors.accentPrimary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Choose Audiobook Folder",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ShroviaTheme.colors.textPrimary
                        )
                        Text(
                            text = "Select where your M4B or MP3 files live",
                            style = MaterialTheme.typography.bodySmall,
                            color = ShroviaTheme.colors.textMuted
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = ShroviaTheme.colors.textMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun StepAppTour(border: BorderStroke) {
    val items = listOf(
        Triple(Icons.Default.AutoStories, "Library & Stream", "Filter by All, Local, Stream, or Favorites. Series automatically group into collections."),
        Triple(Icons.Default.Headphones, "Player", "Double-tap cover sides to skip 30s. Adjust speed, sleep timer, chapters, and bookmarks."),
        Triple(Icons.Default.History, "Listening Journal", "Tracks hours listened, finished books, and exact resume points across sessions.")
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ShroviaLogo(size = 36.dp)
            Text(
                text = "How it works",
                style = ShroviaTheme.typography.serifHeader,
                color = ShroviaTheme.colors.textPrimary
            )
        }
        Text(
            text = "Four simple tabs at the bottom — everything within one tap.",
            style = MaterialTheme.typography.bodyMedium,
            color = ShroviaTheme.colors.textMuted
        )

        items.forEach { (icon, title, desc) ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ShroviaTheme.colors.bgCard,
                border = border,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(
                                ShroviaTheme.colors.accentPrimary.copy(alpha = 0.14f),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = ShroviaTheme.colors.accentPrimary
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ShroviaTheme.colors.textPrimary
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = ShroviaTheme.colors.textMuted,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepPersonalize(
    currentTheme: ThemePreset,
    defaultTab: String,
    onThemeSelected: (ThemePreset) -> Unit,
    onDefaultTabSelected: (String) -> Unit,
    border: BorderStroke
) {
    val quickThemes = listOf(
        ThemePreset.MoonlitKingdom,
        ThemePreset.BotanicalSage,
        ThemePreset.ParchmentSaga,
        ThemePreset.Obsidian
    )
    val tabs = listOf("All", "Local", "Stream")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Make it yours",
            style = ShroviaTheme.typography.serifHeader,
            color = ShroviaTheme.colors.textPrimary
        )
        Text(
            text = "Pick a theme and which tab opens first.",
            style = MaterialTheme.typography.bodyMedium,
            color = ShroviaTheme.colors.textMuted
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            quickThemes.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { preset ->
                        val colors = getThemeColors(preset)
                        val selected = preset == currentTheme
                        Surface(
                            onClick = { onThemeSelected(preset) },
                            shape = RoundedCornerShape(16.dp),
                            color = colors.bgCard,
                            border = if (selected) BorderStroke(2.dp, ShroviaTheme.colors.accentPrimary) else border,
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(colors.accentPrimary)
                                )
                                Text(
                                    text = preset.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = ShroviaTheme.colors.bgCard,
            border = border,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Default Starting Tab",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = ShroviaTheme.colors.textPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tabs.forEach { tab ->
                        val selected = defaultTab == tab
                        Surface(
                            onClick = { onDefaultTabSelected(tab) },
                            shape = RoundedCornerShape(50),
                            color = if (selected) ShroviaTheme.colors.accentPrimary.copy(alpha = 0.18f) else ShroviaTheme.colors.bgSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.borderColor
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = tab,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.textSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
