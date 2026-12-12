package com.shrovia.player

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.shrovia.player.kestrel.KestrelPlugin
import com.shrovia.player.repository.ShroviaRepository
import com.shrovia.player.ui.components.ShroviaLogo
import com.shrovia.player.ui.settings.SettingsViewModel
import com.shrovia.player.ui.theme.ShroviaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

/**
 * Renders the self-hosted APK update prompt and streams/installs the
 * downloaded package via [FileProvider].
 */
@Composable
fun UpdatePromptDialog(
    activity: ComponentActivity,
    update: KestrelPlugin.KestrelAppVersion,
    kestrelEndpoint: String,
    repository: ShroviaRepository,
    httpClient: OkHttpClient,
    settingsViewModel: SettingsViewModel,
    scope: CoroutineScope
) {
    var isDownloadingApk by remember(update.versionCode) { mutableStateOf(false) }
    var apkProgress by remember(update.versionCode) { mutableStateOf(0f) }
    var apkError by remember(update.versionCode) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = {
            if (!isDownloadingApk) settingsViewModel.dismissUpdateDialog()
        },
        containerColor = ShroviaTheme.colors.bgElevated,
        titleContentColor = ShroviaTheme.colors.textPrimary,
        textContentColor = ShroviaTheme.colors.textSecondary,
        title = {
            androidx.compose.foundation.layout.Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShroviaLogo(size = 28.dp)
                Text(
                    text = "Update Available · v${update.versionName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (update.publishedAt.isNotBlank()) {
                    Text(
                        text = "Released ${update.publishedAt}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ShroviaTheme.colors.accentPrimary
                    )
                }
                update.changelog.forEach { entry ->
                    Text(
                        text = "• $entry",
                        style = MaterialTheme.typography.bodySmall,
                        color = ShroviaTheme.colors.textSecondary
                    )
                }
                if (isDownloadingApk) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = apkProgress.coerceIn(0f, 1f),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Downloading APK… ${(apkProgress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = ShroviaTheme.colors.accentPrimary
                    )
                }
                apkError?.let { err ->
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isDownloadingApk,
                onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        !activity.packageManager.canRequestPackageInstalls()
                    ) {
                        apkError = "Allow unknown app installs, then tap Download & Install again."
                        try {
                            activity.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:${activity.packageName}")
                                )
                            )
                        } catch (_: Exception) {}
                        return@Button
                    }
                    val base = repository.getEffectiveKestrelEndpoint(kestrelEndpoint)
                        .trim()
                        .trimEnd('/')
                    val url = if (update.apkUrl.startsWith("http")) update.apkUrl else "$base${update.apkUrl}"
                    isDownloadingApk = true
                    apkProgress = 0f
                    apkError = null
                    scope.launch {
                        try {
                            val apkFile = withContext(Dispatchers.IO) {
                                val updatesDir = File(activity.cacheDir, "updates").apply { mkdirs() }
                                val destFile = File(updatesDir, "BookPlayer.apk")
                                if (destFile.exists()) destFile.delete()
                                val req = Request.Builder().url(url).get().build()
                                httpClient.newCall(req).execute().use { resp ->
                                    if (!resp.isSuccessful) {
                                        throw java.io.IOException("HTTP ${resp.code}")
                                    }
                                    val body = resp.body ?: throw java.io.IOException("Empty APK response")
                                    val total = body.contentLength()
                                    var readTotal = 0L
                                    body.byteStream().use { input ->
                                        FileOutputStream(destFile).use { out ->
                                            val buf = ByteArray(32 * 1024)
                                            var n: Int
                                            while (input.read(buf).also { n = it } != -1) {
                                                out.write(buf, 0, n)
                                                readTotal += n
                                                if (total > 0L) {
                                                    val pct = (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                                    withContext(Dispatchers.Main) { apkProgress = pct }
                                                }
                                            }
                                            out.flush()
                                        }
                                    }
                                }
                                destFile
                            }
                            val apkUri = FileProvider.getUriForFile(
                                activity,
                                "${activity.packageName}.fileprovider",
                                apkFile
                            )
                            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(apkUri, "application/vnd.android.package-archive")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            activity.startActivity(installIntent)
                            isDownloadingApk = false
                            settingsViewModel.dismissUpdateDialog()
                        } catch (e: Exception) {
                            isDownloadingApk = false
                            apkError = "Update download failed: ${e.localizedMessage ?: "network error"}"
                        }
                    }
                }
            ) {
                Text(if (isDownloadingApk) "Downloading…" else "Download & Install")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isDownloadingApk,
                onClick = { settingsViewModel.dismissUpdateDialog() }
            ) {
                Text("Later")
            }
        }
    )
}
