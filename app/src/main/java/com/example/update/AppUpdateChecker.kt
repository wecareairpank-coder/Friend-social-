package com.example.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val versionCode: Int,
    val versionLabel: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val htmlUrl: String
)

data class UpdateDownloadProgress(
    val status: Int,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val reasonCode: Int = 0
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null

    val isComplete: Boolean get() = status == DownloadManager.STATUS_SUCCESSFUL
    val isFailed: Boolean get() = status == DownloadManager.STATUS_FAILED
    val isActive: Boolean
        get() = status == DownloadManager.STATUS_PENDING ||
            status == DownloadManager.STATUS_RUNNING ||
            status == DownloadManager.STATUS_PAUSED
}

/**
 * Checks the public GitHub Releases API for newer APK builds pushed to main.
 * Downloads APK updates via Android's system DownloadManager with live in-app progress,
 * then hands off to the system Downloads screen / notification without requesting
 * restricted self-install permissions or using Dynamic Code Loading.
 */
object AppUpdateChecker {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdate(): AppReleaseInfo? = withContext(Dispatchers.IO) {
        val repo = BuildConfig.GITHUB_REPO.trim()
        if (repo.isBlank()) return@withContext null
        try {
            val request = Request.Builder()
                .url("https://api.github.com/repos/$repo/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "FriendSocialAndroid/${BuildConfig.VERSION_NAME}")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val raw = response.body?.string().orEmpty()
                if (raw.isBlank()) return@withContext null
                val json = JSONObject(raw)
                val tag = json.optString("tag_name")
                val name = json.optString("name").ifBlank { tag }
                val body = json.optString("body")
                val htmlUrl = json.optString("html_url")

                val remoteBuild = extractBuildNumber(tag, name)
                if (remoteBuild <= BuildConfig.VERSION_CODE) {
                    return@withContext null
                }

                var apkUrl = ""
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val assetName = asset.optString("name").lowercase()
                        if (assetName.endsWith(".apk")) {
                            apkUrl = asset.optString("browser_download_url")
                            break
                        }
                    }
                }

                val targetUrl = apkUrl.ifBlank { htmlUrl }
                if (targetUrl.isBlank()) return@withContext null

                AppReleaseInfo(
                    versionCode = remoteBuild,
                    versionLabel = "v1.0.$remoteBuild",
                    releaseNotes = body.trim().take(500),
                    downloadUrl = targetUrl,
                    htmlUrl = htmlUrl
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractBuildNumber(tag: String, title: String): Int {
        // Matches tags like "debug-apk-build-12-1" or "build-12" or titles like "Debug APK Build #12"
        val tagRegex = Regex("""build[-_ ]+#?(\d+)""", RegexOption.IGNORE_CASE)
        tagRegex.find(tag)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        tagRegex.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        return Regex("""(\d+)""").find(tag)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    fun enqueueUpdateDownload(context: Context, release: AppReleaseInfo): Long? {
        val url = release.downloadUrl.ifBlank { release.htmlUrl }
        if (url.isBlank() || !url.lowercase().endsWith(".apk")) return null
        return try {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return null
            val fileName = "friend-social-v${release.versionCode}.apk"
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle("Friend Social Update (${release.versionLabel})")
                .setDescription("Downloading update… tap when finished to install.")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
            dm.enqueue(request)
        } catch (_: Exception) {
            null
        }
    }

    fun queryDownloadProgress(context: Context, downloadId: Long): UpdateDownloadProgress {
        return try {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                ?: return UpdateDownloadProgress(DownloadManager.STATUS_FAILED, 0L, 0L)
            val query = DownloadManager.Query().setFilterById(downloadId)
            dm.query(query)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val downloadedIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)

                    val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_PENDING
                    val downloaded = if (downloadedIdx >= 0) cursor.getLong(downloadedIdx).coerceAtLeast(0L) else 0L
                    val total = if (totalIdx >= 0) cursor.getLong(totalIdx).coerceAtLeast(0L) else 0L
                    val reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else 0
                    UpdateDownloadProgress(status, downloaded, total, reason)
                } else {
                    UpdateDownloadProgress(DownloadManager.STATUS_FAILED, 0L, 0L)
                }
            } ?: UpdateDownloadProgress(DownloadManager.STATUS_FAILED, 0L, 0L)
        } catch (_: Exception) {
            UpdateDownloadProgress(DownloadManager.STATUS_FAILED, 0L, 0L)
        }
    }

    fun cancelDownload(context: Context, downloadId: Long) {
        try {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            dm?.remove(downloadId)
        } catch (_: Exception) {
        }
    }

    fun openDownloadsScreen(context: Context): Boolean {
        return try {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openInBrowser(context: Context, release: AppReleaseInfo) {
        val url = release.downloadUrl.ifBlank { release.htmlUrl }
        if (url.isBlank()) return
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    fun openDownload(context: Context, release: AppReleaseInfo) {
        val id = enqueueUpdateDownload(context, release)
        if (id != null) {
            android.widget.Toast.makeText(
                context,
                "Downloading update (${release.versionLabel})… Tap the download notification when complete to install.",
                android.widget.Toast.LENGTH_LONG
            ).show()
            return
        }
        openInBrowser(context, release)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }
}
