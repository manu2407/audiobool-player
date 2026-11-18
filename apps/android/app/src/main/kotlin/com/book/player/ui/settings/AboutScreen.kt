package com.book.player.ui.settings

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme
import kotlinx.coroutines.delay

/**
 * The About goldmine. Almost nobody opens an About page — so everyone who
 * does gets a game: a bouncing yellow splash (Minecraft tradition), five
 * buried secrets with hints, and a release story. All state is dumb local
 * counters; found secrets persist via SettingsViewModel as CSV.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ColumnScope.AboutContent(
    secretsFound: Set<String>,
    onSecretFound: (String) -> Unit,
    crownedForCompletion: Boolean = false,
    onCrowned: () -> Unit = {}
) {
    val context = LocalContext.current
    val complete = secretsFound.size >= AboutSecret.entries.size
    val board = remember(complete) { splashBoard(complete) }
    var splashTapCount by remember { mutableIntStateOf(0) }
    var splashText by remember { mutableStateOf(SPLASH_LINES[0]) }
    var logoTaps by remember { mutableIntStateOf(0) }
    var trustTaps by remember { mutableIntStateOf(0) }
    var lastUnlock by remember { mutableStateOf<String?>(null) }
    var bannerVisible by remember { mutableStateOf(false) }

    fun unlock(secret: AboutSecret) {
        if (secret.id in secretsFound) return
        onSecretFound(secret.id)
        lastUnlock = secret.reveal
        bannerVisible = true
        Toast.makeText(context, secret.reveal, Toast.LENGTH_LONG).show()
    }

    LaunchedEffect(lastUnlock) {
        if (lastUnlock != null) {
            delay(4000)
            bannerVisible = false
        }
    }

    // The finale: first time at 5/5, crown once, then it stays golden forever.
    LaunchedEffect(complete, crownedForCompletion) {
        if (complete && !crownedForCompletion) {
            onCrowned()
            lastUnlock = "Completionist — all five secrets found. Herobrine nods respectfully. " +
                "A golden line now hides in the splash rotation."
            bannerVisible = true
            Toast.makeText(context, "Completionist — you found everything!", Toast.LENGTH_LONG).show()
        }
    }

    // The splash breathes — Minecraft-tradition pulse on a tilted yellow line.
    val pulse = rememberInfiniteTransition(label = "splashPulse")
    val splashScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "splashScale"
    )
    val logoGlow by animateFloatAsState(
        targetValue = if (logoTaps > 0) 1f + (logoTaps.coerceAtMost(7) * 0.04f) else 1f,
        label = "logoWarmup"
    )

    AnimatedVisibility(
        visible = bannerVisible && lastUnlock != null,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(BookPlayerTheme.spacing.large),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.LockOpen,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentSecondary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = lastUnlock ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = BookPlayerTheme.colors.textPrimary
                )
            }
        }
        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))
    }

    // ---- Hero: logo (knock 7x) + name + version (hold) + splash (tap) ----
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = BookPlayerTheme.spacing.xlarge),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .scale(logoGlow)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                BookPlayerTheme.colors.accentSecondary,
                                BookPlayerTheme.colors.accentHero
                            )
                        ),
                        CircleShape
                    )
                    .clip(CircleShape)
                    .clickable {
                        logoTaps++
                        if (logoTaps >= 7) unlock(AboutSecret.SEVEN_TAPS)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoStories,
                    contentDescription = "Knock knock",
                    tint = BookPlayerTheme.colors.onAccentSecondary,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "BOOKPLAYER",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = BookPlayerTheme.colors.textPrimary
            )
            Text(
                text = "Version ${BookPlayerRelease.VERSION_LABEL}",
                style = MaterialTheme.typography.bodyMedium,
                color = BookPlayerTheme.colors.textMuted,
                modifier = Modifier.combinedClickable(
                    onClick = {},
                    onLongClick = { unlock(AboutSecret.PATIENT_VERSION) }
                )
            )
            Spacer(modifier = Modifier.height(10.dp))
            // The splash itself — tilted, yellow, shameless.
            Text(
                text = splashText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                ),
                color = Color(0xFFFFFF00),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .rotate(-12f)
                    .scale(splashScale)
                    .clickable {
                        splashTapCount++
                        splashText = if (rollUltraRare()) ULTRA_RARE_SPLASH
                        else board[splashTapCount % board.size]
                        if (splashTapCount >= 10) unlock(AboutSecret.SPLASH_TAPPER)
                    }
                    .padding(horizontal = 24.dp, vertical = 8.dp)
            )
        }
    }

    if (complete) {
        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(BookPlayerTheme.spacing.large),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "\u265B COMPLETIONIST \u265B",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.accentSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "You turned the most-ignored page in the app into a finished game. " +
                        "The gold mine is yours — come back any time, the splash still bounces.",
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted,
                    textAlign = TextAlign.Center,
                    lineHeight = 19.sp
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))

    // ---- Release story ----
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(BookPlayerTheme.spacing.large)) {
            Text(
                text = "Release \"${BookPlayerRelease.VERSION_CODENAME}\"",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = BookPlayerTheme.colors.textPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Named for Minecraft's legendary yellow title text: small, bouncing, " +
                    "beloved only by whoever finds it. This page is our splash screen. " +
                    "Five secrets are buried here — the hints below are all you get.",
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted,
                lineHeight = 19.sp
            )
        }
    }

    Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))

    // ---- Secret ledger ----
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(BookPlayerTheme.spacing.large)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Secret ledger",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.textPrimary
                )
                Text(
                    text = if (complete) "${secretsFound.size}/5 — Completionist" else "${secretsFound.size}/5 found",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.accentSecondary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            AboutSecret.entries.forEach { secret ->
                val found = secret.id in secretsFound
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (found) Icons.Default.LockOpen else Icons.Default.Lock,
                        contentDescription = null,
                        tint = if (found) BookPlayerTheme.colors.accentSecondary
                        else BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (found) secret.reveal else "??? — ${secret.hint}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (found) BookPlayerTheme.colors.textPrimary
                        else BookPlayerTheme.colors.textMuted,
                        lineHeight = 18.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }

    Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))

    // ---- The promise (poke it and see) ----
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    trustTaps++
                    if (trustTaps >= 5) unlock(AboutSecret.TRUST_FALL)
                }
                .padding(BookPlayerTheme.spacing.large),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = BookPlayerTheme.colors.textMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Offline playback · No accounts · No tracking",
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted
            )
        }
    }
}
