package com.book.player.ui.paywall

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.book.player.ui.components.BookPlayerBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme

private const val WHY_PRO_PRICE = "$2.99"
private val WHY_FREE_COLUMN_WIDTH = 64.dp
private val WHY_PRO_COLUMN_WIDTH = 72.dp

@Composable
fun WhyProScreen(
    onBackClick: () -> Unit,
    onSeeProClick: () -> Unit,
    onDonateClick: () -> Unit
) {
    BookPlayerBackground {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
        ) {
            item { WhyProHeader(onBackClick) }

            item {
                WhyProHero()
            }

            item {
                PillarsCard()
            }

            item {
                WhyProFeatureComparisonCard()
            }

            item {
                WhyProCtaCard(
                    onSeeProClick = onSeeProClick,
                    onDonateClick = onDonateClick
                )
            }

            item {
                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
            }
        }
    }
}

@Composable
private fun WhyProHeader(onBackClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BookPlayerTheme.spacing.large, vertical = BookPlayerTheme.spacing.large),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBackClick) {
            Icon(
                imageVector = Icons.Default.ArrowBack,
                contentDescription = "Back",
                tint = BookPlayerTheme.colors.textPrimary
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Why Pro?",
            style = MaterialTheme.typography.titleLarge,
            color = BookPlayerTheme.colors.textPrimary
        )
    }
}

@Composable
private fun WhyProHero() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BookPlayerTheme.spacing.large),
        verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.WorkspacePremium,
            contentDescription = null,
            tint = BookPlayerTheme.colors.accentSecondary,
            modifier = Modifier.size(48.dp)
        )
        Text(
            text = "Why Pro?",
            style = BookPlayerTheme.typography.serifTitle,
            color = BookPlayerTheme.colors.textPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Support the app you own",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = BookPlayerTheme.colors.accentSecondary,
            textAlign = TextAlign.Center
        )
        Text(
            text = "BookPlayer is built for listeners who want to own their library — no ads, no subscriptions, no tracking. Pro keeps it that way.",
            style = MaterialTheme.typography.bodyMedium,
            color = BookPlayerTheme.colors.textSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PillarsCard() {
    GlassCard(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(BookPlayerTheme.spacing.large),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
        ) {
            PillarRow(
                icon = Icons.Default.FolderOpen,
                text = "Your files. Your device. Your rules."
            )
            PillarRow(
                icon = Icons.Default.Verified,
                text = "Buy once, own forever, v1.x included"
            )
            PillarRow(
                icon = Icons.Default.Favorite,
                text = "Direct support keeps it ad-free"
            )
        }
    }
}

@Composable
private fun PillarRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = BookPlayerTheme.colors.accentPrimary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = BookPlayerTheme.colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun WhyProFeatureComparisonCard() {
    GlassCard(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(BookPlayerTheme.spacing.large),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Free vs Pro",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.weight(1f)
                )
                Box(modifier = Modifier.width(WHY_FREE_COLUMN_WIDTH), contentAlignment = Alignment.Center) {
                    WhyProComparisonBadge(text = "FREE", highlighted = false)
                }
                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                Box(modifier = Modifier.width(WHY_PRO_COLUMN_WIDTH), contentAlignment = Alignment.Center) {
                    WhyProComparisonBadge(text = "PRO", highlighted = true)
                }
            }
            WhyProFeatureRow("Playback & library", "✓", "✓")
            WhyProFeatureRow("Speed control & sleep timer", "✓", "✓")
            WhyProFeatureRow("Bookmarks per book", "10", "Unlimited")
            WhyProFeatureRow("Folders per library", "1", "Unlimited")
            WhyProFeatureRow("Equalizer & enhancements", null, "✓")
            WhyProFeatureRow("Ambient themes", null, "✓")
            WhyProFeatureRow("Waveform seekbar", null, "✓")
            WhyProFeatureRow("M4B Repair tool", null, "✓")
            WhyProFeatureRow("Ads", "None, ever", "None, ever")
        }
    }
}

@Composable
private fun WhyProComparisonBadge(text: String, highlighted: Boolean) {
    Surface(
        shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
        color = if (highlighted) BookPlayerTheme.colors.accentSecondary else BookPlayerTheme.colors.bgCard,
        border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (highlighted) BookPlayerTheme.colors.onAccentSecondary else BookPlayerTheme.colors.textMuted
        )
    }
}

@Composable
private fun WhyProFeatureRow(feature: String, freeValue: String?, proValue: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = feature,
            style = MaterialTheme.typography.bodyMedium,
            color = BookPlayerTheme.colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        WhyProComparisonValue(freeValue, WHY_FREE_COLUMN_WIDTH)
        Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
        WhyProComparisonValue(proValue, WHY_PRO_COLUMN_WIDTH)
    }
}

@Composable
private fun WhyProComparisonValue(value: String?, width: Dp) {
    Box(modifier = Modifier.width(width), contentAlignment = Alignment.Center) {
        when (value) {
            null -> Icon(
                imageVector = Icons.Default.Close,
                contentDescription = null,
                tint = BookPlayerTheme.colors.textMuted.copy(alpha = 0.5f),
                modifier = Modifier.size(14.dp)
            )
            "✓" -> Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = BookPlayerTheme.colors.statusSuccess,
                modifier = Modifier.size(16.dp)
            )
            else -> Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                color = BookPlayerTheme.colors.textSecondary
            )
        }
    }
}

@Composable
private fun WhyProCtaCard(
    onSeeProClick: () -> Unit,
    onDonateClick: () -> Unit
) {
    GlassCard(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(BookPlayerTheme.spacing.large),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Button(
                onClick = onSeeProClick,
                shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BookPlayerTheme.colors.accentSecondary,
                    contentColor = BookPlayerTheme.colors.onAccentSecondary
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "See Pro — $WHY_PRO_PRICE",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = BookPlayerTheme.spacing.xsmall)
                )
            }
            OutlinedButton(
                onClick = onDonateClick,
                shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = BookPlayerTheme.colors.textPrimary
                ),
                border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Support with Donation",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(vertical = BookPlayerTheme.spacing.xsmall)
                )
            }
            Text(
                text = "One-time purchase · all v1.x updates included · no subscription",
                style = MaterialTheme.typography.labelSmall,
                color = BookPlayerTheme.colors.textMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}
