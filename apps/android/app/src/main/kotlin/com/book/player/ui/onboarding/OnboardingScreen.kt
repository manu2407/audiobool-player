package com.book.player.ui.onboarding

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
import com.book.player.discovery.plugins.KestrelPlugin
import com.book.player.ui.components.BookPlayerBackground
import com.book.player.ui.settings.SettingsViewModel
import com.book.player.ui.settings.TestStatus
import com.book.player.ui.theme.BookPlayerTheme
import com.book.player.ui.theme.ThemePreset
import com.book.player.ui.theme.displayName
import com.book.player.ui.theme.getThemeColors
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
    val uiState by settingsViewModel.uiState.collectAsState()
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

    BookPlayerBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = BookPlayerTheme.spacing.large, vertical = 12.dp)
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
                    color = BookPlayerTheme.colors.accentPrimary
                )
                TextButton(onClick = onFinish) {
                    Text(
                        text = if (isReplay) "Close" else "Skip",
                        color = BookPlayerTheme.colors.textSecondary,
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
                                if (active) BookPlayerTheme.colors.accentPrimary
                                else BookPlayerTheme.colors.borderColor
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
                        border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor),
                        modifier = Modifier.weight(0.4f)
                    ) {
                        Text("Back", color = BookPlayerTheme.colors.textPrimary)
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
                        containerColor = BookPlayerTheme.colors.accentPrimary,
                        contentColor = BookPlayerTheme.colors.onAccentPrimary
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
        Text(
            text = "How do you listen?",
            style = BookPlayerTheme.typography.serifHeader,
            color = BookPlayerTheme.colors.textPrimary
        )
        Text(
            text = "Choose how your audiobooks are stored. You can change this anytime.",
            style = MaterialTheme.typography.bodyMedium,
            color = BookPlayerTheme.colors.textMuted
        )
        Spacer(modifier = Modifier.height(4.dp))

        OnboardingMode.entries.forEach { option ->
            val isSelected = option == selected
            Surface(
                onClick = { onSelect(option) },
                shape = RoundedCornerShape(20.dp),
                color = if (isSelected) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.14f) else BookPlayerTheme.colors.bgCard,
                border = if (isSelected) BorderStroke(1.5.dp, BookPlayerTheme.colors.accentPrimary) else border,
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
                                BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.15f),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.accentPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = BookPlayerTheme.colors.textPrimary
                        )
                        Text(
                            text = option.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.accentPrimary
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
            style = BookPlayerTheme.typography.serifHeader,
            color = BookPlayerTheme.colors.textPrimary
        )
        Text(
            text = "Set up now or tap Next to explore first.",
            style = MaterialTheme.typography.bodyMedium,
            color = BookPlayerTheme.colors.textMuted
        )

        if (showKestrel) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = BookPlayerTheme.colors.bgCard,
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
                            color = BookPlayerTheme.colors.textPrimary
                        )
                        if (kestrelStatus == TestStatus.SUCCESS) {
                            Text(
                                text = kestrelMessage.ifBlank { "Connected" },
                                style = MaterialTheme.typography.labelSmall,
                                color = BookPlayerTheme.colors.statusSuccess,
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
                            "Home LAN" to "http://192.168.1.58:8000",
                            "Localhost" to "http://127.0.0.1:8000"
                        ).forEach { (label, url) ->
                            val selected = kestrelEndpoint.trim().trimEnd('/') == url.trimEnd('/')
                            Surface(
                                onClick = { settingsViewModel.onKestrelEndpointChanged(url) },
                                shape = RoundedCornerShape(50),
                                color = if (selected) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.18f) else BookPlayerTheme.colors.bgSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.borderColor
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textSecondary,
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
                            containerColor = BookPlayerTheme.colors.accentPrimary,
                            contentColor = BookPlayerTheme.colors.onAccentPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (kestrelStatus == TestStatus.TESTING) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = BookPlayerTheme.colors.onAccentPrimary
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
                color = BookPlayerTheme.colors.bgCard,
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
                        tint = BookPlayerTheme.colors.accentPrimary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Choose Audiobook Folder",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = BookPlayerTheme.colors.textPrimary
                        )
                        Text(
                            text = "Select where your M4B or MP3 files live",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.textMuted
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
        Text(
            text = "How it works",
            style = BookPlayerTheme.typography.serifHeader,
            color = BookPlayerTheme.colors.textPrimary
        )
        Text(
            text = "Four simple tabs at the bottom — everything within one tap.",
            style = MaterialTheme.typography.bodyMedium,
            color = BookPlayerTheme.colors.textMuted
        )

        items.forEach { (icon, title, desc) ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = BookPlayerTheme.colors.bgCard,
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
                                BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.14f),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.accentPrimary
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = BookPlayerTheme.colors.textPrimary
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted,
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
            style = BookPlayerTheme.typography.serifHeader,
            color = BookPlayerTheme.colors.textPrimary
        )
        Text(
            text = "Pick a theme and which tab opens first.",
            style = MaterialTheme.typography.bodyMedium,
            color = BookPlayerTheme.colors.textMuted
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
                            border = if (selected) BorderStroke(2.dp, BookPlayerTheme.colors.accentPrimary) else border,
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
            color = BookPlayerTheme.colors.bgCard,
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
                    color = BookPlayerTheme.colors.textPrimary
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
                            color = if (selected) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.18f) else BookPlayerTheme.colors.bgSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.borderColor
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = tab,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textSecondary,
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
