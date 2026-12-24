package com.example.video

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

/**
 * Zero-permission video export helpers:
 * - Saves rendered MP4 files into the user's Gallery via MediaStore (API 29+ scoped storage).
 * - Shares MP4 files securely with other apps via FileProvider.
 */
object MediaExportHelper {

    suspend fun saveVideoToGallery(
        context: Context,
        videoPath: String,
        displayTitle: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(videoPath)
            require(file.exists() && file.length() > 0L) { "Rendered video file was not found." }

            val safeName = displayTitle
                .replace(Regex("""[^a-zA-Z0-9_\- ]"""), "")
                .trim()
                .replace(Regex("""\s+"""), "_")
                .ifBlank { "AdClip_Promo" }
            val fileName = "${safeName}_${System.currentTimeMillis() / 1000}.mp4"

            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/AdClipStudio")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }

            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create Gallery video entry.")

            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(file).use { input ->
                    input.copyTo(out)
                }
            } ?: throw IllegalStateException("Could not write video to Gallery.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
            }
            "Saved to Movies/AdClipStudio/$fileName"
        }
    }

    fun shareVideo(context: Context, videoPath: String, title: String) {
        val file = File(videoPath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Share Product Video").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
