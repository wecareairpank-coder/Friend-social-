package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object MediaLimits {
    const val CHUNK_RAW_BYTES = 380_000
    const val MAX_CHUNKS = 18 // ~6.8 MB max cross-device MP4 video sync via Firestore
    const val MAX_SYNC_VIDEO_BYTES = CHUNK_RAW_BYTES * MAX_CHUNKS
    const val MAX_THUMB_BASE64_LEN = 180_000
    const val MAX_AVATAR_BASE64_LEN = 140_000
    const val MAX_COVER_BASE64_LEN = 190_000
}

data class VideoMetadata(
    val durationSec: Long,
    val width: Int,
    val height: Int,
    val thumbnailBase64: String,
    val sizeBytes: Long
)

suspend fun copyVideoUriToAppStorage(context: Context, uri: Uri): File = withContext(Dispatchers.IO) {
    val dir = File(context.filesDir, "reels").apply { mkdirs() }
    val outFile = File(dir, "reel_${UUID.randomUUID()}.mp4")
    val input = context.contentResolver.openInputStream(uri)
        ?: throw IllegalStateException("Unable to read selected video.")
    input.use { src ->
        FileOutputStream(outFile).use { dst ->
            src.copyTo(dst, bufferSize = 64 * 1024)
        }
    }
    if (!outFile.exists() || outFile.length() == 0L) {
        throw IllegalStateException("Selected video file is empty.")
    }
    outFile
}

suspend fun extractVideoMetadata(file: File): VideoMetadata = withContext(Dispatchers.IO) {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(file.absolutePath)
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5000L
        val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        val thumbB64 = if (frame != null) {
            compressBitmapToBase64(frame, maxDim = 480, maxBase64Len = MediaLimits.MAX_THUMB_BASE64_LEN)
        } else {
            ""
        }
        VideoMetadata(
            durationSec = (durationMs / 1000L).coerceIn(1L, 180L),
            width = width,
            height = height,
            thumbnailBase64 = thumbB64,
            sizeBytes = file.length()
        )
    } catch (_: Exception) {
        VideoMetadata(durationSec = 5L, width = 0, height = 0, thumbnailBase64 = "", sizeBytes = file.length())
    } finally {
        try {
            retriever.release()
        } catch (_: Exception) {
        }
    }
}

suspend fun compressImageUriToBase64(
    context: Context,
    uri: Uri,
    maxDim: Int = 720,
    maxBase64Len: Int = MediaLimits.MAX_THUMB_BASE64_LEN
): String = withContext(Dispatchers.IO) {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IllegalStateException("Unable to open selected image.")
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        ?: throw IllegalStateException("Unsupported image format.")
    compressBitmapToBase64(bitmap, maxDim = maxDim, maxBase64Len = maxBase64Len)
}

private fun compressBitmapToBase64(source: Bitmap, maxDim: Int, maxBase64Len: Int): String {
    val ratio = minOf(maxDim.toFloat() / source.width.coerceAtLeast(1), maxDim.toFloat() / source.height.coerceAtLeast(1), 1f)
    val scaled = if (ratio < 1f) {
        Bitmap.createScaledBitmap(
            source,
            (source.width * ratio).toInt().coerceAtLeast(1),
            (source.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    } else {
        source
    }
    var quality = 72
    var encoded = ""
    while (quality >= 25) {
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        if (encoded.length <= maxBase64Len) break
        quality -= 12
    }
    if (scaled !== source) scaled.recycle()
    return if (encoded.length <= maxBase64Len) encoded else ""
}

fun decodeBase64ImageBitmap(base64: String): ImageBitmap? {
    if (base64.isBlank()) return null
    return try {
        val raw = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(raw, 0, raw.size)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}

@Composable
fun rememberBase64Image(base64: String): ImageBitmap? =
    remember(base64) { decodeBase64ImageBitmap(base64) }

@Composable
fun VideoPlayerSurface(
    source: String,
    playing: Boolean,
    muted: Boolean,
    speed: Float,
    trimStartSec: Long = 0L,
    trimEndSec: Long = 0L,
    filterName: String = "Original",
    filterIntensity: Float = 1f,
    modifier: Modifier = Modifier,
    onReady: () -> Unit = {},
    onError: () -> Unit = {}
) {
    var mediaPlayer by remember(source) { mutableStateOf<MediaPlayer?>(null) }
    var prepared by remember(source) { mutableStateOf(false) }
    var videoW by remember(source) { mutableIntStateOf(0) }
    var videoH by remember(source) { mutableIntStateOf(0) }
    var viewRef by remember { mutableStateOf<TextureView?>(null) }

    fun applyCenterCrop(tv: TextureView, vw: Int, vh: Int) {
        if (vw <= 0 || vh <= 0 || tv.width <= 0 || tv.height <= 0) return
        val viewRatio = tv.width.toFloat() / tv.height.toFloat()
        val videoRatio = vw.toFloat() / vh.toFloat()
        val scaleX: Float
        val scaleY: Float
        if (videoRatio > viewRatio) {
            scaleX = videoRatio / viewRatio
            scaleY = 1f
        } else {
            scaleX = 1f
            scaleY = viewRatio / videoRatio
        }
        val matrix = Matrix()
        matrix.setScale(scaleX, scaleY, tv.width / 2f, tv.height / 2f)
        tv.setTransform(matrix)
    }

    LaunchedEffect(mediaPlayer, prepared, playing) {
        val mp = mediaPlayer ?: return@LaunchedEffect
        if (!prepared) return@LaunchedEffect
        try {
            if (playing && !mp.isPlaying) {
                mp.start()
            } else if (!playing && mp.isPlaying) {
                mp.pause()
            }
        } catch (_: Exception) {
        }
    }

    LaunchedEffect(mediaPlayer, prepared, muted) {
        val mp = mediaPlayer ?: return@LaunchedEffect
        if (!prepared) return@LaunchedEffect
        try {
            val vol = if (muted) 0f else 1f
            mp.setVolume(vol, vol)
        } catch (_: Exception) {
        }
    }

    LaunchedEffect(mediaPlayer, prepared, speed) {
        val mp = mediaPlayer ?: return@LaunchedEffect
        if (!prepared) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val params = mp.playbackParams ?: PlaybackParams()
                params.speed = speed.coerceIn(0.5f, 2.0f)
                val wasPlaying = mp.isPlaying
                mp.playbackParams = params
                if (!wasPlaying && !playing) mp.pause()
            } catch (_: Exception) {
            }
        }
    }

    // Loop strictly within trim window when set
    LaunchedEffect(mediaPlayer, prepared, playing, trimStartSec, trimEndSec) {
        val mp = mediaPlayer ?: return@LaunchedEffect
        if (!prepared || (trimStartSec <= 0L && trimEndSec <= 0L)) return@LaunchedEffect
        val startMs = (trimStartSec * 1000L).toInt().coerceAtLeast(0)
        val endMs = if (trimEndSec > trimStartSec) (trimEndSec * 1000L).toInt() else Int.MAX_VALUE
        while (playing) {
            try {
                if (mp.isPlaying && (mp.currentPosition >= endMs || mp.currentPosition < startMs - 500)) {
                    mp.seekTo(startMs)
                }
            } catch (_: Exception) {
                break
            }
            delay(250L)
        }
    }

    DisposableEffect(source) {
        onDispose {
            try {
                mediaPlayer?.stop()
            } catch (_: Exception) {
            }
            try {
                mediaPlayer?.release()
            } catch (_: Exception) {
            }
            mediaPlayer = null
            prepared = false
        }
    }

    AndroidView(
        factory = { ctx ->
            TextureView(ctx).also { tv ->
                viewRef = tv
            }
        },
        update = { tv ->
            viewRef = tv
            CameraFilters.applyToView(tv, CameraFilters.byId(filterName), filterIntensity)
            if (videoW > 0 && videoH > 0) {
                applyCenterCrop(tv, videoW, videoH)
            }
            val listener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                    if (mediaPlayer != null) return
                    try {
                        val mp = MediaPlayer()
                        mp.setSurface(Surface(surfaceTexture))
                        mp.isLooping = true
                        val vol = if (muted) 0f else 1f
                        mp.setVolume(vol, vol)
                        if (source.startsWith("http://") || source.startsWith("https://") || source.startsWith("content://")) {
                            mp.setDataSource(tv.context, Uri.parse(source))
                        } else {
                            mp.setDataSource(source)
                        }
                        mp.setOnPreparedListener { readyMp ->
                            prepared = true
                            videoW = readyMp.videoWidth
                            videoH = readyMp.videoHeight
                            applyCenterCrop(tv, videoW, videoH)
                            if (trimStartSec > 0L) {
                                readyMp.seekTo((trimStartSec * 1000L).toInt())
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && speed != 1.0f) {
                                try {
                                    readyMp.playbackParams = PlaybackParams().setSpeed(speed.coerceIn(0.5f, 2.0f))
                                } catch (_: Exception) {
                                }
                            }
                            if (playing) readyMp.start()
                            onReady()
                        }
                        mp.setOnErrorListener { _, _, _ ->
                            onError()
                            true
                        }
                        mp.prepareAsync()
                        mediaPlayer = mp
                    } catch (_: Exception) {
                        onError()
                    }
                }

                override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                    if (videoW > 0 && videoH > 0) applyCenterCrop(tv, videoW, videoH)
                }

                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                    try {
                        mediaPlayer?.stop()
                    } catch (_: Exception) {
                    }
                    try {
                        mediaPlayer?.release()
                    } catch (_: Exception) {
                    }
                    mediaPlayer = null
                    prepared = false
                    return true
                }

                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            }
            if (tv.surfaceTextureListener == null || tv.tag != source) {
                tv.tag = source
                tv.surfaceTextureListener = listener
                if (tv.isAvailable && tv.surfaceTexture != null && mediaPlayer == null) {
                    listener.onSurfaceTextureAvailable(tv.surfaceTexture!!, tv.width, tv.height)
                }
            }
        },
        modifier = modifier.fillMaxSize()
    )
}
