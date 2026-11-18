package com.book.player.ui.paywall

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.book.player.ui.theme.BookPlayerTheme

@Composable
fun WhyProNudgeDialog(
    onSeeWhyPro: () -> Unit,
    onDismiss: () -> Unit,
    onDonate: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(BookPlayerTheme.shapes.dialog),
            color = BookPlayerTheme.colors.bgElevated,
            border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor),
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(BookPlayerTheme.spacing.large),
                verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
            ) {
                Text(
                    text = "Enjoying BookPlayer?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.textPrimary
                )
                Text(
                    text = "Pro keeps BookPlayer ad-free and independent. Your support funds new features and keeps your library truly yours.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BookPlayerTheme.colors.textSecondary
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small)
                ) {
                    Button(
                        onClick = onSeeWhyPro,
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BookPlayerTheme.colors.accentSecondary,
                            contentColor = BookPlayerTheme.colors.onAccentSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Why Pro?",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small)
                    ) {
                        OutlinedButton(
                            onClick = onDonate,
                            shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = BookPlayerTheme.colors.textPrimary
                            ),
                            border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Donate",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = BookPlayerTheme.colors.textMuted
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Not now",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}
