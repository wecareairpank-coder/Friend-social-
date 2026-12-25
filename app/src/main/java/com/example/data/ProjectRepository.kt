package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Persists product photos, rendered MP4 files, thumbnails, and editable storyboard projects
 * in app-private storage with zero storage permissions required.
 */
class ProjectRepository(private val context: Context) {
    private val metaDir = File(context.filesDir, "adclip_projects").apply { mkdirs() }
    private val indexFile = File(metaDir, "projects.json")
    val videosDir = File(context.filesDir, "adclip_videos").apply { mkdirs() }
    private val photosDir = File(context.filesDir, "adclip_photos").apply { mkdirs() }

    suspend fun loadProjects(): List<VideoProject> = withContext(Dispatchers.IO) {
        if (!indexFile.exists()) return@withContext emptyList()
        try {
            val raw = indexFile.readText()
            if (raw.isBlank()) return@withContext emptyList()
            val arr = JSONArray(raw)
            val list = mutableListOf<VideoProject>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                list.add(VideoProject.fromJson(item))
            }
            list.sortedByDescending { it.createdAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun upsertProject(project: VideoProject): List<VideoProject> = withContext(Dispatchers.IO) {
        val current = loadProjects().toMutableList()
        val idx = current.indexOfFirst { it.id == project.id }
        if (idx >= 0) {
            current[idx] = project
        } else {
            current.add(0, project)
        }
        val sorted = current.sortedByDescending { it.createdAtMs }
        writeIndex(sorted)
        sorted
    }

    suspend fun deleteProject(projectId: String): List<VideoProject> = withContext(Dispatchers.IO) {
        val current = loadProjects()
        val target = current.firstOrNull { it.id == projectId }
        if (target != null) {
            target.videoPath?.let { runCatching { File(it).delete() } }
            target.thumbnailPath?.let { runCatching { File(it).delete() } }
            // Delete photo copies & AI scene images not referenced by any other project
            val stillUsed = current
                .filter { it.id != projectId }
                .flatMap { it.photoPaths + it.scenes.mapNotNull { s -> s.generatedImagePath } }
                .toSet()
            target.photoPaths.filterNot { it in stillUsed }.forEach {
                runCatching { File(it).delete() }
            }
            target.scenes.mapNotNull { it.generatedImagePath }.filterNot { it in stillUsed }.forEach {
                runCatching { File(it).delete() }
            }
        }
        val remaining = current.filter { it.id != projectId }
        writeIndex(remaining)
        remaining
    }

    suspend fun saveGeneratedSceneImage(sceneId: String, bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val destFile = File(photosDir, "ai_scene_${sceneId.take(8)}_${System.currentTimeMillis()}.jpg")
        FileOutputStream(destFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        destFile.absolutePath
    }

    suspend fun clearAllProjects(): List<VideoProject> = withContext(Dispatchers.IO) {
        runCatching { videosDir.listFiles()?.forEach { it.delete() } }
        runCatching { photosDir.listFiles()?.forEach { it.delete() } }
        writeIndex(emptyList())
        emptyList()
    }

    private fun writeIndex(projects: List<VideoProject>) {
        val arr = JSONArray()
        projects.forEach { arr.put(it.toJson()) }
        val tmp = File(metaDir, "projects.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(indexFile)
    }

    /**
     * Copies a picked photo URI into app-private storage, downscaled to a max edge of 1440px
     * as a crisp JPEG so rendering and Gemini multimodal uploads remain fast and memory-safe.
     */
    suspend fun importProductPhoto(uri: Uri): String = withContext(Dispatchers.IO) {
        val decoded = decodeScaledBitmap(uri, maxEdge = 1440)
            ?: throw IllegalStateException("Could not read selected image.")
        val destFile = File(photosDir, "product_${UUID.randomUUID()}.jpg")
        FileOutputStream(destFile).use { out ->
            decoded.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        decoded.recycle()
        destFile.absolutePath
    }

    fun newVideoOutputFile(projectId: String): File =
        File(videosDir, "adclip_${projectId.take(8)}_${System.currentTimeMillis()}.mp4")

    fun newThumbnailFile(projectId: String): File =
        File(videosDir, "thumb_${projectId.take(8)}_${System.currentTimeMillis()}.jpg")

    suspend fun loadBitmapForAi(path: String, maxEdge: Int = 768): Bitmap? = withContext(Dispatchers.IO) {
        decodeFileScaled(path, maxEdge)
    }

    fun decodeFileScaled(path: String, maxEdge: Int): Bitmap? {
        return try {
            val file = File(path)
            if (!file.exists()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = BitmapFactory.decodeFile(path, opts) ?: return null
            scaleDownIfNeeded(raw, maxEdge)
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeScaledBitmap(uri: Uri, maxEdge: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null
            scaleDownIfNeeded(raw, maxEdge)
        } catch (_: Exception) {
            null
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var sample = 1
        val largest = maxOf(width, height)
        while (largest / sample > maxEdge * 2) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxEdge || largest <= 0) return bitmap
        val ratio = maxEdge.toFloat() / largest.toFloat()
        val matrix = Matrix().apply { postScale(ratio, ratio) }
        val scaled = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }
}
