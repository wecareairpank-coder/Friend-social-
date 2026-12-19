package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val versionCode: Int,
    val versionLabel: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val htmlUrl: String
)

/**
 * Checks the public GitHub Releases API for newer APK builds published on push to main.
 * Opens the direct release APK link in the browser so Android installs cleanly over the
 * current app without requesting prohibited self-install permissions or Dynamic Code Loading.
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

    fun openDownload(context: Context, release: AppReleaseInfo) {
        val url = release.downloadUrl.ifBlank { release.htmlUrl }
        if (url.isBlank()) return
        try {
            if (url.lowercase().endsWith(".apk")) {
                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? android.app.DownloadManager
                if (dm != null) {
                    val fileName = "friend-social-v${release.versionCode}.apk"
                    val request = android.app.DownloadManager.Request(Uri.parse(url))
                        .setTitle("Friend Social Update (${release.versionLabel})")
                        .setDescription("Downloading update… tap when finished to install.")
                        .setMimeType("application/vnd.android.package-archive")
                        .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, fileName)
                        .setAllowedOverMetered(true)
                        .setAllowedOverRoaming(true)
                    dm.enqueue(request)
                    android.widget.Toast.makeText(
                        context,
                        "Downloading update (${release.versionLabel})… Tap the download notification when complete to install.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    return
                }
            }
        } catch (_: Exception) {
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}
