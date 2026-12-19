package com.example.update

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * In-app update dialog displaying live DownloadManager progress (0%-100%, MB downloaded)
 * inside Friend Social, then providing a one-tap shortcut to open the downloaded APK
 * from the system Downloads screen or notification — with zero restricted install permissions.
 */
@Composable
fun AppUpdateDialog(
    release: AppReleaseInfo,
    onDismiss: () -> Unit,
    testTagPrefix: String = "update"
) {
    val context = LocalContext.current
    var downloadId by remember(release.versionCode) { mutableStateOf<Long?>(null) }
    var progress by remember(release.versionCode) { mutableStateOf<UpdateDownloadProgress?>(null) }

    LaunchedEffect(downloadId) {
        val activeId = downloadId ?: return@LaunchedEffect
        while (true) {
            val current = withContext(Dispatchers.IO) {
                AppUpdateChecker.queryDownloadProgress(context, activeId)
            }
            progress = current
            if (current.isComplete || current.isFailed) {
                break
            }
            delay(350L)
        }
    }

    val currentProgress = progress
    val isDownloading = downloadId != null && (currentProgress == null || currentProgress.isActive)
    val isComplete = currentProgress?.isComplete == true
    val isFailed = currentProgress?.isFailed == true

    AlertDialog(
        onDismissRequest = { onDismiss() },
        icon = {
            val iconTint = when {
                isComplete -> MaterialTheme.colorScheme.primary
                isFailed -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.primary
            }
            val iconVector = when {
                isComplete -> Icons.Default.CheckCircle
                isFailed -> Icons.Default.ErrorOutline
                else -> Icons.Default.SystemUpdate
            }
            Icon(
                imageVector = iconVector,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = when {
                    isComplete -> "Update Ready (${release.versionLabel})"
                    isFailed -> "Download Failed"
                    isDownloading -> "Downloading Update…"
                    else -> "New Update Available (${release.versionLabel})"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    isComplete -> {
                        Text(
                            text = "Build #${release.versionCode} finished downloading inside Friend Social. " +
                                "Tap Open Downloads (or the finished download notification above) and tap the APK to install over your current app without losing your login.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    isFailed -> {
                        Text(
                            text = "Could not complete the download inside the app. Check your internet connection and retry, or open the release page in your browser.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    isDownloading -> {
                        val fraction = currentProgress?.fraction
                        Text(
                            text = "Downloading ${release.versionLabel} (Build #${release.versionCode})…",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(2.dp))
                        if (fraction != null) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            val pct = (fraction * 100f).toInt().coerceIn(0, 100)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$pct%",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "${AppUpdateChecker.formatBytes(currentProgress.bytesDownloaded)} / ${AppUpdateChecker.formatBytes(currentProgress.totalBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            val downloaded = currentProgress?.bytesDownloaded ?: 0L
                            Text(
                                text = if (downloaded > 0L) {
                                    "Downloaded ${AppUpdateChecker.formatBytes(downloaded)}…"
                                } else {
                                    "Starting download…"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "You can tap Hide to keep downloading in the background.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        Text(
                            text = buildString {
                                append("A newer version of Friend Social is ready (Build #${release.versionCode}). ")
                                append("Tap Update Now to download it right here with live progress, then install directly over your current app.")
                                if (release.releaseNotes.isNotBlank()) {
                                    append("\n\n")
                                    append(release.releaseNotes)
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                isComplete -> {
                    Button(
                        onClick = {
                            val opened = AppUpdateChecker.openDownloadsScreen(context)
                            if (!opened) {
                                Toast.makeText(
                                    context,
                                    "Tap the finished download notification above to install.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            onDismiss()
                        },
                        modifier = Modifier.testTag("${testTagPrefix}_open_downloads_button")
                    ) {
                        Text("Open Downloads")
                    }
                }
                isFailed -> {
                    Button(
                        onClick = {
                            val newId = AppUpdateChecker.enqueueUpdateDownload(context, release)
                            if (newId != null) {
                                progress = null
                                downloadId = newId
                            } else {
                                AppUpdateChecker.openInBrowser(context, release)
                                onDismiss()
                            }
                        },
                        modifier = Modifier.testTag("${testTagPrefix}_retry_button")
                    ) {
                        Text("Retry")
                    }
                }
                isDownloading -> {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("${testTagPrefix}_hide_button")
                    ) {
                        Text("Hide")
                    }
                }
                else -> {
                    Button(
                        onClick = {
                            val id = AppUpdateChecker.enqueueUpdateDownload(context, release)
                            if (id != null) {
                                progress = null
                                downloadId = id
                            } else {
                                AppUpdateChecker.openInBrowser(context, release)
                                onDismiss()
                            }
                        },
                        modifier = Modifier.testTag("${testTagPrefix}_now_button")
                    ) {
                        Text("Update Now")
                    }
                }
            }
        },
        dismissButton = {
            when {
                isComplete -> {
                    TextButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }
                isFailed -> {
                    TextButton(onClick = {
                        AppUpdateChecker.openInBrowser(context, release)
                        onDismiss()
                    }) {
                        Text("Open Browser")
                    }
                }
                isDownloading -> {
                    TextButton(onClick = {
                        downloadId?.let { AppUpdateChecker.cancelDownload(context, it) }
                        downloadId = null
                        progress = null
                        onDismiss()
                    }) {
                        Text("Cancel")
                    }
                }
                else -> {
                    TextButton(onClick = onDismiss) {
                        Text("Later")
                    }
                }
            }
        }
    )
}
