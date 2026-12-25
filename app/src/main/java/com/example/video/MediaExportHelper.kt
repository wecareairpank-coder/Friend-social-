package com.example.video

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

private const val TAG = "MediaExportHelper"

/**
 * Zero-permission video export helpers:
 * - Saves rendered MP4 files into the user's Gallery (Movies/AdClipStudio) with accurate
 *   duration/dimension metadata & MediaScanner indexing so Gallery & players recognize it immediately.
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
                .ifBlank { "AdClip_Review" }
            val fileName = "${safeName}_${System.currentTimeMillis() / 1000}.mp4"

            var durationMs = 0L
            var videoW = 0
            var videoH = 0
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                videoW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                videoH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            } catch (e: Exception) {
                Log.w(TAG, "Could not inspect video metadata before save", e)
            } finally {
                runCatching { retriever.release() }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val nowSec = System.currentTimeMillis() / 1000L
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.TITLE, safeName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/AdClipStudio")
                    put(MediaStore.Video.Media.SIZE, file.length())
                    put(MediaStore.Video.Media.DATE_ADDED, nowSec)
                    put(MediaStore.Video.Media.DATE_MODIFIED, nowSec)
                    if (durationMs > 0L) put(MediaStore.Video.Media.DURATION, durationMs)
                    if (videoW > 0) put(MediaStore.Video.Media.WIDTH, videoW)
                    if (videoH > 0) put(MediaStore.Video.Media.HEIGHT, videoH)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }

                val resolver = context.contentResolver
                val uri: Uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create Gallery video entry.")

                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(file).use { input ->
                            input.copyTo(out, bufferSize = 64 * 1024)
                            out.flush()
                        }
                    } ?: throw IllegalStateException("Could not write video to Gallery.")

                    val done = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                        put(MediaStore.Video.Media.SIZE, file.length())
                    }
                    resolver.update(uri, done, null, null)
                } catch (e: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }

                val durLabel = if (durationMs > 0L) " (${durationMs / 1000}s)" else ""
                "Downloaded to Gallery → Movies/AdClipStudio/$fileName$durLabel"
            } else {
                val moviesDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "AdClipStudio"
                )
                if (!moviesDir.exists()) moviesDir.mkdirs()
                val dest = File(moviesDir, fileName)
                FileInputStream(file).use { input ->
                    FileOutputStream(dest).use { out ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                        out.flush()
                    }
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(dest.absolutePath),
                    arrayOf("video/mp4"),
                    null
                )
                val durLabel = if (durationMs > 0L) " (${durationMs / 1000}s)" else ""
                "Downloaded to Gallery → Movies/AdClipStudio/$fileName$durLabel"
            }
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
