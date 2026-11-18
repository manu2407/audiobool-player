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
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.book.player.entitlement.EntitlementRepository
import com.book.player.entitlement.EntitlementState
import com.book.player.ui.components.BookPlayerBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme
import kotlinx.coroutines.launch

private const val EARLY_BIRD_PRICE = "$2.99"
private const val REGULAR_PRICE = "$4.99"
private val FREE_COLUMN_WIDTH = 64.dp
private val PRO_COLUMN_WIDTH = 72.dp

@Composable
fun PaywallScreen(
    entitlementRepository: EntitlementRepository,
    onBackClick: () -> Unit
) {
    val entitlement by entitlementRepository.state.collectAsState()
    var licenseKey by remember { mutableStateOf("") }
    var activationMessage by remember { mutableStateOf<String?>(null) }
    var activationSuccess by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun activate() {
        val key = licenseKey.trim()
        if (key.isEmpty()) {
            activationSuccess = false
            activationMessage = "Enter a license key first."
            return
        }
        scope.launch {
            val ok = entitlementRepository.activateLicenseKey(key)
            activationSuccess = ok
            activationMessage = if (ok) {
                "Pro unlocked — buy once, own forever."
            } else {
                "That key wasn't accepted. Check it and try again."
            }
        }
    }

    BookPlayerBackground {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
        ) {
            item { PaywallHeader(onBackClick) }

            item {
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
                        text = "BookPlayer Pro",
                        style = BookPlayerTheme.typography.serifTitle,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = "Buy once. Own forever.",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.accentSecondary
                    )
                    Text(
                        text = "One payment unlocks every Pro feature for a lifetime — including all v1.x updates. No subscription, no ads, ever.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BookPlayerTheme.colors.textSecondary
                    )
                }
            }

            item {
                EntitlementStatusCard(entitlement)
            }

            item {
                PriceCard(onBuyClick = {
                    scope.launch { entitlementRepository.activateLicenseKey("DEV-BUY-NOW") }
                })
            }

            item {
                FeatureComparisonCard()
            }

            item {
                LicenseActivationCard(
                    licenseKey = licenseKey,
                    onLicenseKeyChange = {
                        licenseKey = it
                        if (activationMessage != null) {
                            activationMessage = null
                            activationSuccess = false
                        }
                    },
                    activationMessage = activationMessage,
                    activationSuccess = activationSuccess,
                    onActivateClick = ::activate
                )
            }

            item {
                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
            }
        }
    }
}

@Composable
private fun PaywallHeader(onBackClick: () -> Unit) {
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
            text = "Upgrade",
            style = MaterialTheme.typography.titleLarge,
            color = BookPlayerTheme.colors.textPrimary
        )
    }
}

@Composable
private fun EntitlementStatusCard(state: EntitlementState) {
    GlassCard(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(BookPlayerTheme.spacing.large),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Verified,
                contentDescription = null,
                tint = when {
                    state.isPro -> BookPlayerTheme.colors.statusSuccess
                    state.trialActive -> BookPlayerTheme.colors.accentHero
                    else -> BookPlayerTheme.colors.statusError
                },
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        state.isPro -> "Pro active"
                        state.trialActive -> "Trial — ${state.trialDaysRemaining} days left"
                        else -> "Trial expired"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.textPrimary
                )
                Text(
                    text = when {
                        state.isPro -> "All Pro features are unlocked on this device."
                        state.trialActive -> "Every feature is free while your trial runs."
                        else -> "Your 15-day trial has ended. Upgrade to keep Pro features."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted
                )
            }
        }
    }
}

@Composable
private fun PriceCard(onBuyClick: () -> Unit) {
    GlassCard(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(BookPlayerTheme.spacing.large),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small)
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = EARLY_BIRD_PRICE,
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.accentSecondary
                )
                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                Text(
                    text = REGULAR_PRICE,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = TextDecoration.LineThrough,
                    color = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Text(
                text = "Early-bird launch offer · one-time payment",
                style = MaterialTheme.typography.labelLarge,
                color = BookPlayerTheme.colors.textSecondary
            )
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.xsmall))
            Button(
                onClick = onBuyClick,
                enabled = true,
                shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BookPlayerTheme.colors.accentSecondary,
                    contentColor = BookPlayerTheme.colors.onAccentSecondary
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Buy lifetime Pro — $EARLY_BIRD_PRICE",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = BookPlayerTheme.spacing.xsmall)
                )
            }
            Text(
                text = "Tap to simulate purchase — Play Billing lands in next update",
                style = MaterialTheme.typography.labelSmall,
                color = BookPlayerTheme.colors.textMuted
            )
        }
    }
}

@Composable
private fun FeatureComparisonCard() {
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
                Box(modifier = Modifier.width(FREE_COLUMN_WIDTH), contentAlignment = Alignment.Center) {
                    ComparisonBadge(text = "FREE", highlighted = false)
                }
                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                Box(modifier = Modifier.width(PRO_COLUMN_WIDTH), contentAlignment = Alignment.Center) {
                    ComparisonBadge(text = "PRO", highlighted = true)
                }
            }
            FeatureRow("Playback & library", "✓", "✓")
            FeatureRow("Speed control & sleep timer", "✓", "✓")
            FeatureRow("Bookmarks per book", "10", "Unlimited")
            FeatureRow("Folders per library", "1", "Unlimited")
            FeatureRow("Equalizer & enhancements", null, "✓")
            FeatureRow("Ambient themes", null, "✓")
            FeatureRow("Waveform seekbar", null, "✓")
            FeatureRow("M4B Repair tool", null, "✓")
            FeatureRow("Ads", "None, ever", "None, ever")
        }
    }
}

@Composable
private fun ComparisonBadge(text: String, highlighted: Boolean) {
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
private fun FeatureRow(feature: String, freeValue: String?, proValue: String? = null) {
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
        ComparisonValue(freeValue, FREE_COLUMN_WIDTH)
        Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
        ComparisonValue(proValue, PRO_COLUMN_WIDTH)
    }
}

@Composable
private fun ComparisonValue(value: String?, width: Dp) {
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
private fun LicenseActivationCard(
    licenseKey: String,
    onLicenseKeyChange: (String) -> Unit,
    activationMessage: String?,
    activationSuccess: Boolean,
    onActivateClick: () -> Unit
) {
    GlassCard(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(BookPlayerTheme.spacing.large),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Key,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                Text(
                    text = "Have a license key?",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.textPrimary
                )
            }
            OutlinedTextField(
                value = licenseKey,
                onValueChange = onLicenseKeyChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text(
                        text = "XXXX-XXXX-XXXX",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BookPlayerTheme.colors.textMuted
                    )
                },
                isError = activationMessage != null && !activationSuccess,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BookPlayerTheme.colors.accentPrimary,
                    unfocusedBorderColor = BookPlayerTheme.colors.borderColor,
                    focusedTextColor = BookPlayerTheme.colors.textPrimary,
                    unfocusedTextColor = BookPlayerTheme.colors.textPrimary,
                    cursorColor = BookPlayerTheme.colors.accentPrimary
                ),
                shape = RoundedCornerShape(BookPlayerTheme.shapes.medium)
            )
            if (activationMessage != null) {
                Text(
                    text = activationMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (activationSuccess) {
                        BookPlayerTheme.colors.statusSuccess
                    } else {
                        BookPlayerTheme.colors.statusError
                    }
                )
            }
            Button(
                onClick = onActivateClick,
                enabled = licenseKey.isNotBlank(),
                shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BookPlayerTheme.colors.accentPrimary,
                    contentColor = BookPlayerTheme.colors.onAccentPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Activate Pro",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = BookPlayerTheme.spacing.xsmall)
                )
            }
        }
    }
}
