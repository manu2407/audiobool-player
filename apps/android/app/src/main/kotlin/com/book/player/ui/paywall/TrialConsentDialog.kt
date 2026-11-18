package com.book.player.ui.paywall

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.book.player.ui.components.BookPlayerBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme

@Composable
fun TrialConsentDialog(
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    BookPlayerBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = BookPlayerTheme.spacing.large,
                    vertical = BookPlayerTheme.spacing.xlarge
                ),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GlassCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(BookPlayerTheme.spacing.large),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
                ) {
                    Icon(
                        imageVector = Icons.Default.WorkspacePremium,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.accentSecondary,
                        modifier = Modifier.size(48.dp)
                    )

                    Text(
                        text = "Try BookPlayer Pro free?",
                        style = BookPlayerTheme.typography.serifTitle,
                        color = BookPlayerTheme.colors.textPrimary,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "Unlock every Pro feature free for 15 days — equalizer, ambient themes, waveform seekbar, unlimited bookmarks and folders, and more.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BookPlayerTheme.colors.textSecondary,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "You choose — no trial starts without your consent.",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.accentSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))

                    Button(
                        onClick = onAccept,
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BookPlayerTheme.colors.accentSecondary,
                            contentColor = BookPlayerTheme.colors.onAccentSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Start Free Trial (15 days)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = BookPlayerTheme.spacing.xsmall)
                        )
                    }

                    OutlinedButton(
                        onClick = onDecline,
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = BookPlayerTheme.colors.textPrimary
                        ),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            BookPlayerTheme.colors.borderColor
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Continue with Free Version",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(vertical = BookPlayerTheme.spacing.xsmall)
                        )
                    }

                    Text(
                        text = "We only start the trial with your explicit consent. You can stay on the free version forever.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = BookPlayerTheme.spacing.small)
                    )
                }
            }
        }
    }
}
