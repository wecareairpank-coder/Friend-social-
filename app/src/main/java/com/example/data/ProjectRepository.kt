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
    private val audioDir = File(context.filesDir, "adclip_audio").apply { mkdirs() }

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
            // Delete photo copies, AI scene images & voiceovers not referenced by any other project
            val stillUsed = current
                .filter { it.id != projectId }
                .flatMap {
                    it.photoPaths +
                        it.scenes.mapNotNull { s -> s.generatedImagePath } +
                        it.scenes.mapNotNull { s -> s.voiceAudioPath }
                }
                .toSet()
            target.photoPaths.filterNot { it in stillUsed }.forEach {
                runCatching { File(it).delete() }
            }
            target.scenes.mapNotNull { it.generatedImagePath }.filterNot { it in stillUsed }.forEach {
                runCatching { File(it).delete() }
            }
            target.scenes.mapNotNull { it.voiceAudioPath }.filterNot { it in stillUsed }.forEach {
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

    suspend fun saveSceneVoicePcm(sceneId: String, pcmSamples: ShortArray, sampleRate: Int): String =
        withContext(Dispatchers.IO) {
            val destFile = File(audioDir, "voice_${sceneId.take(8)}_${System.currentTimeMillis()}.wav")
            val dataByteLen = pcmSamples.size * 2
            val totalDataLen = dataByteLen + 36
            val byteRate = sampleRate * 2

            FileOutputStream(destFile).use { out ->
                val header = ByteArray(44)
                header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte()
                header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
                writeIntLE(header, 4, totalDataLen)
                header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte()
                header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
                header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte()
                header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
                writeIntLE(header, 16, 16)
                writeShortLE(header, 20, 1) // PCM
                writeShortLE(header, 22, 1) // Mono
                writeIntLE(header, 24, sampleRate)
                writeIntLE(header, 28, byteRate)
                writeShortLE(header, 32, 2) // block align
                writeShortLE(header, 34, 16) // bits per sample
                header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte()
                header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
                writeIntLE(header, 40, dataByteLen)
                out.write(header)

                val buf = ByteArray(dataByteLen)
                for (i in pcmSamples.indices) {
                    val v = pcmSamples[i].toInt()
                    buf[i * 2] = (v and 0xFF).toByte()
                    buf[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
                }
                out.write(buf)
            }
            destFile.absolutePath
        }

    fun loadWavAsPcm16(path: String): ShortArray {
        val file = File(path)
        if (!file.exists()) return ShortArray(0)
        val bytes = file.readBytes()
        if (bytes.size <= 44) return ShortArray(0)
        val offset = findWavDataOffset(bytes)
        val sampleCount = (bytes.size - offset) / 2
        if (sampleCount <= 0) return ShortArray(0)
        val out = ShortArray(sampleCount)
        for (i in 0 until sampleCount) {
            val lo = bytes[offset + i * 2].toInt() and 0xFF
            val hi = bytes[offset + i * 2 + 1].toInt()
            out[i] = ((hi shl 8) or lo).toShort()
        }
        return out
    }

    private fun findWavDataOffset(bytes: ByteArray): Int {
        if (bytes.size >= 44 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
        ) {
            var pos = 12
            while (pos + 8 <= bytes.size) {
                val id = String(bytes, pos, 4, Charsets.US_ASCII)
                val size = readIntLE(bytes, pos + 4)
                if (id == "data") return pos + 8
                pos += 8 + size.coerceAtLeast(0)
            }
            return 44
        }
        return 0
    }

    private fun writeIntLE(dst: ByteArray, offset: Int, value: Int) {
        dst[offset] = (value and 0xFF).toByte()
        dst[offset + 1] = ((value shr 8) and 0xFF).toByte()
        dst[offset + 2] = ((value shr 16) and 0xFF).toByte()
        dst[offset + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun writeShortLE(dst: ByteArray, offset: Int, value: Int) {
        dst[offset] = (value and 0xFF).toByte()
        dst[offset + 1] = ((value shr 8) and 0xFF).toByte()
    }

    private fun readIntLE(src: ByteArray, offset: Int): Int =
        (src[offset].toInt() and 0xFF) or
            ((src[offset + 1].toInt() and 0xFF) shl 8) or
            ((src[offset + 2].toInt() and 0xFF) shl 16) or
            ((src[offset + 3].toInt() and 0xFF) shl 24)

    suspend fun clearAllProjects(): List<VideoProject> = withContext(Dispatchers.IO) {
        runCatching { videosDir.listFiles()?.forEach { it.delete() } }
        runCatching { photosDir.listFiles()?.forEach { it.delete() } }
        runCatching { audioDir.listFiles()?.forEach { it.delete() } }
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
