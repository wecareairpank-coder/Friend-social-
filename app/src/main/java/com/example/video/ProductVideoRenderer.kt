package com.example.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.example.R
import com.example.data.MotionType
import com.example.data.MusicMood
import com.example.data.ProjectRepository
import com.example.data.TransitionType
import com.example.data.VideoProject
import com.example.data.VideoScene
import com.example.data.VideoStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val TAG = "ProductVideoRenderer"
private const val VIDEO_MIME = MediaFormat.MIMETYPE_VIDEO_AVC
private const val AUDIO_MIME = MediaFormat.MIMETYPE_AUDIO_AAC
private const val FRAME_RATE = 24
private const val VIDEO_BITRATE = 3_200_000
private const val AUDIO_BITRATE = 128_000
private const val I_FRAME_INTERVAL = 2
private const val TRANSITION_SEC = 0.45f

data class RenderResult(
    val videoFile: File,
    val thumbnailFile: File
)

data class RenderProgressUpdate(
    val phase: String,
    val fraction: Float,
    val sceneIndex: Int,
    val totalScenes: Int
)

private data class SceneWindow(
    val scene: VideoScene,
    val startSec: Float,
    val endSec: Float,
    val index: Int
)

private data class BokehDot(
    val xFrac: Float,
    val yFrac: Float,
    val radiusFrac: Float,
    val speed: Float,
    val alpha: Float,
    val phase: Float
)

/**
 * Renders genuine, playable H.264/AVC + AAC MP4 promotional videos directly on-device using
 * MediaCodec + Canvas + MediaMuxer with Ken Burns motion, kinetic typography, studio lighting,
 * animated badges, smooth transitions, and royalty-free background music.
 */
class ProductVideoRenderer(
    private val context: Context,
    private val repository: ProjectRepository
) {
    private val displayTypeface: Typeface by lazy {
        ResourcesCompat.getFont(context, R.font.space_grotesk) ?: Typeface.DEFAULT_BOLD
    }
    private val bodyTypeface: Typeface by lazy {
        ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) ?: Typeface.DEFAULT
    }

    suspend fun renderVideo(
        project: VideoProject,
        onProgress: (RenderProgressUpdate) -> Unit
    ): RenderResult = withContext(Dispatchers.Default) {
        require(project.scenes.isNotEmpty()) { "Add at least one scene before rendering." }
        require(project.photoPaths.isNotEmpty()) { "Add at least one product photo before rendering." }

        val width = (project.aspectRatio.width / 16) * 16
        val height = (project.aspectRatio.height / 16) * 16
        val outputFile = repository.newVideoOutputFile(project.id)
        val thumbFile = repository.newThumbnailFile(project.id)

        onProgress(RenderProgressUpdate("Preparing product studio assets…", 0.03f, 0, project.scenes.size))

        val loadedPhotos = project.photoPaths.mapNotNull { path ->
            repository.decodeFileScaled(path, maxEdge = maxOf(width, height))
        }
        require(loadedPhotos.isNotEmpty()) { "Could not load your selected product photo(s)." }

        val dominantTint = extractDominantColor(loadedPhotos.first(), project.style.accentHex.toInt())
        val bokehDots = List(18) { i ->
            val seed = (i * 73 + 19) % 100
            BokehDot(
                xFrac = ((i * 37 + 11) % 97) / 97f,
                yFrac = ((i * 53 + 23) % 93) / 93f,
                radiusFrac = 0.008f + (seed % 18) * 0.0014f,
                speed = 0.015f + (i % 5) * 0.006f,
                alpha = 0.10f + (i % 4) * 0.045f,
                phase = i * 0.9f
            )
        }

        // Compute exact scene timeline
        var cursorSec = 0f
        val windows = project.scenes.mapIndexed { idx, scene ->
            val dur = scene.durationSec.coerceAtLeast(2).toFloat()
            val w = SceneWindow(scene, cursorSec, cursorSec + dur, idx)
            cursorSec += dur
            w
        }
        val totalDurationSec = cursorSec.coerceAtLeast(1f)
        val totalFrames = (totalDurationSec * FRAME_RATE).toInt().coerceAtLeast(FRAME_RATE)

        // Generate crisp thumbnail first from Scene 0 hero frame
        try {
            val thumbBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val thumbCanvas = Canvas(thumbBmp)
            drawTimelineFrame(
                canvas = thumbCanvas,
                width = width,
                height = height,
                timeSec = min(1.4f, windows.first().endSec * 0.45f),
                totalDurationSec = totalDurationSec,
                windows = windows,
                photos = loadedPhotos,
                style = project.style,
                dominantTint = dominantTint,
                bokehDots = bokehDots,
                priceOffer = project.priceOffer,
                ctaText = project.ctaText
            )
            FileOutputStream(thumbFile).use { out ->
                thumbBmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            thumbBmp.recycle()
        } catch (e: Exception) {
            Log.w(TAG, "Thumbnail generation failed", e)
        }

        // Optional synthesized background audio
        val hasAudio = project.musicMood != MusicMood.SILENT && project.musicVolume > 0.02f
        val pcmSamples = if (hasAudio) {
            onProgress(RenderProgressUpdate("Composing background soundtrack…", 0.07f, 0, windows.size))
            BackgroundMusicSynth.synthesizePcm16(
                mood = project.musicMood,
                durationMs = (totalDurationSec * 1000f).toLong(),
                volume = project.musicVolume,
                sceneCutTimesMs = windows.drop(1).map { (it.startSec * 1000f).toLong() }
            )
        } else {
            ShortArray(0)
        }

        var videoEncoder: MediaCodec? = null
        var audioEncoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            val videoFormat = MediaFormat.createVideoFormat(VIDEO_MIME, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE)
                setInteger(MediaFormat.KEY_FRAME_RATE, FRAME_RATE)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL)
            }
            videoEncoder = MediaCodec.createEncoderByType(VIDEO_MIME).apply {
                configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            val inputSurface = videoEncoder.createInputSurface()
            videoEncoder.start()

            if (pcmSamples.isNotEmpty()) {
                try {
                    val audioFormat = MediaFormat.createAudioFormat(
                        AUDIO_MIME,
                        BackgroundMusicSynth.SAMPLE_RATE,
                        1
                    ).apply {
                        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                        setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
                        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                    }
                    audioEncoder = MediaCodec.createEncoderByType(AUDIO_MIME).apply {
                        configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        start()
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Audio AAC encoder unavailable; continuing with video-only MP4", e)
                    runCatching { audioEncoder?.release() }
                    audioEncoder = null
                }
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            val expectAudio = audioEncoder != null

            val videoBufferInfo = MediaCodec.BufferInfo()
            val audioBufferInfo = MediaCodec.BufferInfo()
            var audioSampleOffset = 0
            var audioInputDone = audioEncoder == null
            var audioOutputDone = audioEncoder == null

            fun tryStartMuxer() {
                if (muxerStarted) return
                val readyVideo = videoTrackIndex >= 0
                val readyAudio = !expectAudio || audioTrackIndex >= 0
                if (readyVideo && readyAudio) {
                    muxer?.start()
                    muxerStarted = true
                }
            }

            fun drainVideoEncoder(endOfStream: Boolean) {
                val enc = videoEncoder ?: return
                if (endOfStream) enc.signalEndOfInputStream()
                while (true) {
                    val outIndex = enc.dequeueOutputBuffer(videoBufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (videoTrackIndex < 0) {
                                videoTrackIndex = muxer!!.addTrack(enc.outputFormat)
                                tryStartMuxer()
                            }
                        }
                        outIndex >= 0 -> {
                            val encodedData = enc.getOutputBuffer(outIndex)
                            if (encodedData != null && videoBufferInfo.size > 0 &&
                                (videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                muxerStarted
                            ) {
                                encodedData.position(videoBufferInfo.offset)
                                encodedData.limit(videoBufferInfo.offset + videoBufferInfo.size)
                                muxer!!.writeSampleData(videoTrackIndex, encodedData, videoBufferInfo)
                            }
                            enc.releaseOutputBuffer(outIndex, false)
                            if ((videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }
            }

            fun pumpAudio(endOfStream: Boolean) {
                val enc = audioEncoder ?: return
                if (audioOutputDone) return

                // Queue PCM input chunks
                while (!audioInputDone) {
                    val inIdx = enc.dequeueInputBuffer(0L)
                    if (inIdx < 0) break
                    val inBuf = enc.getInputBuffer(inIdx) ?: break
                    inBuf.clear()
                    val remainingSamples = pcmSamples.size - audioSampleOffset
                    if (remainingSamples <= 0) {
                        val ptsUs = (audioSampleOffset.toLong() * 1_000_000L) / BackgroundMusicSynth.SAMPLE_RATE
                        enc.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        audioInputDone = true
                        break
                    } else {
                        val maxSamples = min(remainingSamples, inBuf.capacity() / 2)
                        val ptsUs = (audioSampleOffset.toLong() * 1_000_000L) / BackgroundMusicSynth.SAMPLE_RATE
                        for (k in 0 until maxSamples) {
                            val s = pcmSamples[audioSampleOffset + k].toInt()
                            inBuf.put((s and 0xFF).toByte())
                            inBuf.put(((s shr 8) and 0xFF).toByte())
                        }
                        enc.queueInputBuffer(inIdx, 0, maxSamples * 2, ptsUs, 0)
                        audioSampleOffset += maxSamples
                    }
                    if (!endOfStream && audioSampleOffset > BackgroundMusicSynth.SAMPLE_RATE * 2) {
                        // Throttle feeding ahead during frame loop so muxer tracks stay balanced
                        break
                    }
                }

                // Drain AAC output
                while (true) {
                    val outIdx = enc.dequeueOutputBuffer(audioBufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream || audioOutputDone) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (audioTrackIndex < 0) {
                                audioTrackIndex = muxer!!.addTrack(enc.outputFormat)
                                tryStartMuxer()
                            }
                        }
                        outIdx >= 0 -> {
                            val encoded = enc.getOutputBuffer(outIdx)
                            if (encoded != null && audioBufferInfo.size > 0 &&
                                (audioBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                muxerStarted
                            ) {
                                encoded.position(audioBufferInfo.offset)
                                encoded.limit(audioBufferInfo.offset + audioBufferInfo.size)
                                muxer!!.writeSampleData(audioTrackIndex, encoded, audioBufferInfo)
                            }
                            enc.releaseOutputBuffer(outIdx, false)
                            if ((audioBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                audioOutputDone = true
                                break
                            }
                        }
                    }
                }
            }

            // Ensure audio format header is discovered before starting heavy video render loop
            if (expectAudio) {
                var warmup = 0
                while (audioTrackIndex < 0 && warmup < 40) {
                    pumpAudio(endOfStream = false)
                    warmup++
                }
            }

            // Render every video frame directly onto MediaCodec input Surface
            for (frameIdx in 0 until totalFrames) {
                currentCoroutineContext().ensureActive()
                val timeSec = frameIdx.toFloat() / FRAME_RATE
                val activeWindow = windows.firstOrNull { timeSec < it.endSec } ?: windows.last()

                val canvas = inputSurface.lockCanvas(null)
                try {
                    drawTimelineFrame(
                        canvas = canvas,
                        width = width,
                        height = height,
                        timeSec = timeSec,
                        totalDurationSec = totalDurationSec,
                        windows = windows,
                        photos = loadedPhotos,
                        style = project.style,
                        dominantTint = dominantTint,
                        bokehDots = bokehDots,
                        priceOffer = project.priceOffer,
                        ctaText = project.ctaText
                    )
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }

                drainVideoEncoder(endOfStream = false)
                if (expectAudio && frameIdx % 4 == 0) {
                    pumpAudio(endOfStream = false)
                }

                if (frameIdx % 6 == 0 || frameIdx == totalFrames - 1) {
                    val frac = 0.10f + 0.85f * ((frameIdx + 1).toFloat() / totalFrames)
                    onProgress(
                        RenderProgressUpdate(
                            phase = "Rendering Scene ${activeWindow.index + 1}/${windows.size} • Encoding MP4…",
                            fraction = frac.coerceIn(0f, 0.96f),
                            sceneIndex = activeWindow.index,
                            totalScenes = windows.size
                        )
                    )
                }
            }

            onProgress(RenderProgressUpdate("Finalizing MP4 video & audio…", 0.97f, windows.size - 1, windows.size))
            drainVideoEncoder(endOfStream = true)
            if (expectAudio) {
                pumpAudio(endOfStream = true)
            }

            inputSurface.release()
            RenderResult(videoFile = outputFile, thumbnailFile = thumbFile)
        } catch (e: Exception) {
            runCatching { outputFile.delete() }
            runCatching { thumbFile.delete() }
            throw e
        } finally {
            runCatching { videoEncoder?.stop() }
            runCatching { videoEncoder?.release() }
            runCatching { audioEncoder?.stop() }
            runCatching { audioEncoder?.release() }
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            loadedPhotos.forEach { runCatching { it.recycle() } }
        }
    }

    private fun drawTimelineFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        timeSec: Float,
        totalDurationSec: Float,
        windows: List<SceneWindow>,
        photos: List<Bitmap>,
        style: VideoStyle,
        dominantTint: Int,
        bokehDots: List<BokehDot>,
        priceOffer: String,
        ctaText: String
    ) {
        val w = width.toFloat()
        val h = height.toFloat()

        // 1. Studio gradient background + dominant color radial glow
        drawStudioBackground(canvas, w, h, timeSec, style, dominantTint, bokehDots)

        // 2. Find current and optional previous scene for smooth transition
        val currentIdx = windows.indexOfFirst { timeSec < it.endSec }.takeIf { it >= 0 } ?: windows.lastIndex
        val current = windows[currentIdx]
        val localTime = (timeSec - current.startSec).coerceAtLeast(0f)
        val sceneDur = (current.endSec - current.startSec).coerceAtLeast(1f)
        val sceneProgress = (localTime / sceneDur).coerceIn(0f, 1f)

        val transAlpha = if (currentIdx > 0 && localTime < TRANSITION_SEC) {
            easeOutCubic(localTime / TRANSITION_SEC)
        } else {
            1f
        }

        if (currentIdx > 0 && transAlpha < 0.99f) {
            val prev = windows[currentIdx - 1]
            drawSceneLayer(
                canvas = canvas,
                w = w,
                h = h,
                window = prev,
                totalScenes = windows.size,
                sceneProgress = 1f,
                alpha = 1f - transAlpha,
                offsetX = if (current.scene.transition == TransitionType.SLIDE_LEFT) -w * 0.25f * transAlpha else 0f,
                scaleBoost = 1f,
                photos = photos,
                style = style,
                priceOffer = priceOffer,
                ctaText = ctaText
            )
        }

        val enterOffsetX = when (current.scene.transition) {
            TransitionType.SLIDE_LEFT -> w * 0.22f * (1f - transAlpha)
            else -> 0f
        }
        val enterScale = when (current.scene.transition) {
            TransitionType.ZOOM_POP -> 0.88f + 0.12f * easeOutBack(transAlpha)
            else -> 1f
        }

        drawSceneLayer(
            canvas = canvas,
            w = w,
            h = h,
            window = current,
            totalScenes = windows.size,
            sceneProgress = sceneProgress,
            alpha = transAlpha,
            offsetX = enterOffsetX,
            scaleBoost = enterScale,
            photos = photos,
            style = style,
            priceOffer = priceOffer,
            ctaText = ctaText
        )

        // 3. Top segmented Story-style progress bar
        drawProgressSegments(canvas, w, h, timeSec, windows, style)
    }

    private fun drawStudioBackground(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSec: Float,
        style: VideoStyle,
        dominantTint: Int,
        bokehDots: List<BokehDot>
    ) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w * 0.4f, h,
                style.bgTopHex.toInt(),
                style.bgBottomHex.toInt(),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Breathing spotlight aura tinted with product color
        val glowX = w * (0.5f + 0.08f * sin(timeSec * 0.6f))
        val glowY = h * (0.38f + 0.05f * cos(timeSec * 0.45f))
        val glowRadius = maxOf(w, h) * 0.62f
        val glowColor = ColorUtils.blendARGB(style.accentHex.toInt(), dominantTint, 0.35f)
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                glowX, glowY, glowRadius,
                ColorUtils.setAlphaComponent(glowColor, if (style.isLight) 42 else 82),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, glowPaint)

        // Secondary rim light glow
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.85f, h * 0.78f, maxOf(w, h) * 0.45f,
                ColorUtils.setAlphaComponent(style.secondaryHex.toInt(), if (style.isLight) 28 else 56),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, rimPaint)

        // Soft floating bokeh particles
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val dotBase = if (style.isLight) style.secondaryHex.toInt() else Color.WHITE
        for (dot in bokehDots) {
            val dy = (dot.yFrac - timeSec * dot.speed).let { y -> ((y % 1f) + 1f) % 1f }
            val dx = (dot.xFrac + 0.02f * sin(timeSec * 0.9f + dot.phase)).coerceIn(0f, 1f)
            val pulse = 0.65f + 0.35f * sin(timeSec * 1.4f + dot.phase)
            dotPaint.color = ColorUtils.setAlphaComponent(dotBase, (dot.alpha * pulse * 255f).toInt().coerceIn(0, 255))
            canvas.drawCircle(dx * w, dy * h, dot.radiusFrac * min(w, h), dotPaint)
        }
    }

    private fun drawSceneLayer(
        canvas: Canvas,
        w: Float,
        h: Float,
        window: SceneWindow,
        totalScenes: Int,
        sceneProgress: Float,
        alpha: Float,
        offsetX: Float,
        scaleBoost: Float,
        photos: List<Bitmap>,
        style: VideoStyle,
        priceOffer: String,
        ctaText: String
    ) {
        val scene = window.scene
        val photo = photos[scene.photoIndex.coerceIn(0, photos.lastIndex)]
        val isPortrait = h > w
        val isSquare = kotlin.math.abs(h - w) < 40f
        val isLastScene = window.index == totalScenes - 1
        val minDim = min(w, h)

        canvas.save()
        canvas.translate(offsetX, 0f)
        if (scaleBoost != 1f) {
            canvas.scale(scaleBoost, scaleBoost, w * 0.5f, h * 0.45f)
        }

        // Compute product pedestal card rectangle
        val cardRect = when {
            isPortrait -> RectF(w * 0.08f, h * 0.12f, w * 0.92f, h * 0.62f)
            isSquare -> RectF(w * 0.11f, h * 0.11f, w * 0.89f, h * 0.61f)
            else -> RectF(w * 0.06f, h * 0.12f, w * 0.54f, h * 0.86f)
        }
        val cornerRadius = minDim * 0.055f

        // Soft shadow behind pedestal card
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(Color.BLACK, (alpha * (if (style.isLight) 45 else 115)).toInt())
        }
        val shadowRect = RectF(
            cardRect.left + 6f,
            cardRect.top + 18f,
            cardRect.right + 6f,
            cardRect.bottom + 24f
        )
        canvas.drawRoundRect(shadowRect, cornerRadius, cornerRadius, shadowPaint)

        // Card fill backdrop
        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(style.cardHex.toInt(), (alpha * 255f).toInt())
        }
        canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, cardBgPaint)

        // Clip and draw product photo with smooth Ken Burns motion
        canvas.save()
        val clipPath = Path().apply {
            addRoundRect(cardRect, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)

        val eased = easeInOutSine(sceneProgress)
        val motionScale: Float
        val panX: Float
        val panY: Float
        val maxPanX = cardRect.width() * 0.045f
        val maxPanY = cardRect.height() * 0.04f
        when (scene.motion) {
            MotionType.ZOOM_IN -> {
                motionScale = 1.0f + 0.14f * eased
                panX = 0f; panY = 0f
            }
            MotionType.ZOOM_OUT -> {
                motionScale = 1.15f - 0.14f * eased
                panX = 0f; panY = 0f
            }
            MotionType.PAN_LEFT -> {
                motionScale = 1.12f
                panX = maxPanX * (1f - 2f * eased)
                panY = 0f
            }
            MotionType.PAN_RIGHT -> {
                motionScale = 1.12f
                panX = maxPanX * (-1f + 2f * eased)
                panY = 0f
            }
            MotionType.FLOAT_UP -> {
                motionScale = 1.10f
                panX = 0f
                panY = maxPanY * (1f - 2f * eased)
            }
            MotionType.KEN_BURNS -> {
                motionScale = 1.02f + 0.14f * eased
                panX = maxPanX * (eased - 0.5f)
                panY = maxPanY * (0.5f - eased)
            }
        }

        // Aspect-fill (center-crop) inside pedestal card
        val baseScale = maxOf(cardRect.width() / photo.width.toFloat(), cardRect.height() / photo.height.toFloat())
        val drawW = photo.width * baseScale * motionScale
        val drawH = photo.height * baseScale * motionScale
        val drawLeft = cardRect.centerX() - drawW * 0.5f + panX
        val drawTop = cardRect.centerY() - drawH * 0.5f + panY
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        }
        canvas.drawBitmap(photo, null, RectF(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH), imgPaint)

        // Subtle inner bottom vignette inside photo card for polish
        val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, cardRect.centerY(), 0f, cardRect.bottom,
                Color.TRANSPARENT,
                ColorUtils.setAlphaComponent(Color.BLACK, (alpha * 85f).toInt()),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(cardRect, vigPaint)
        canvas.restore()

        // Crisp accent rim stroke around product card
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = maxOf(2f, minDim * 0.0045f)
            color = ColorUtils.setAlphaComponent(style.accentHex.toInt(), (alpha * 165f).toInt())
        }
        canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, borderPaint)

        // Badge pill overlapping top-left corner of pedestal card
        if (scene.badge.isNotBlank()) {
            val badgePop = easeOutBack((sceneProgress * 4.5f).coerceIn(0f, 1f))
            val badgeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = displayTypeface
                textSize = minDim * 0.036f
                color = if (style.isLight) Color.WHITE else Color.rgb(12, 16, 24)
                this.alpha = (alpha * 255f).toInt()
            }
            val label = scene.badge.uppercase()
            val textW = badgeTextPaint.measureText(label)
            val padH = minDim * 0.038f
            val padV = minDim * 0.019f
            val bRect = RectF(
                cardRect.left + minDim * 0.032f,
                cardRect.top + minDim * 0.032f,
                cardRect.left + minDim * 0.032f + textW + padH * 2f,
                cardRect.top + minDim * 0.032f + badgeTextPaint.textSize + padV * 2f
            )
            canvas.save()
            canvas.scale(badgePop, badgePop, bRect.centerX(), bRect.centerY())
            val bBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    bRect.left, bRect.top, bRect.right, bRect.bottom,
                    ColorUtils.setAlphaComponent(style.accentHex.toInt(), (alpha * 255f).toInt()),
                    ColorUtils.setAlphaComponent(style.secondaryHex.toInt(), (alpha * 255f).toInt()),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(bRect, bRect.height() * 0.5f, bRect.height() * 0.5f, bBgPaint)
            val baseline = bRect.centerY() - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f
            canvas.drawText(label, bRect.left + padH, baseline, badgeTextPaint)
            canvas.restore()
        }

        // Caption & headline panel (below card on portrait/square, right side on landscape)
        val textEnter = easeOutCubic((sceneProgress * 3.8f).coerceIn(0f, 1f))
        val textAreaLeft: Float
        val textAreaTop: Float
        val textAreaWidth: Float
        val alignment: Layout.Alignment

        if (isPortrait) {
            textAreaLeft = w * 0.08f
            textAreaTop = h * 0.665f + (1f - textEnter) * h * 0.035f
            textAreaWidth = w * 0.84f
            alignment = Layout.Alignment.ALIGN_CENTER
        } else if (isSquare) {
            textAreaLeft = w * 0.08f
            textAreaTop = h * 0.65f + (1f - textEnter) * h * 0.03f
            textAreaWidth = w * 0.84f
            alignment = Layout.Alignment.ALIGN_CENTER
        } else {
            textAreaLeft = w * 0.585f
            textAreaTop = h * 0.25f + (1f - textEnter) * h * 0.04f
            textAreaWidth = w * 0.355f
            alignment = Layout.Alignment.ALIGN_NORMAL
        }

        val combinedTextAlpha = (alpha * textEnter * 255f).toInt().coerceIn(0, 255)
        var cursorY = textAreaTop

        // Headline
        val headlineText = scene.headline.ifBlank { "Featured Product" }
        val headlinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = displayTypeface
            textSize = if (isPortrait) minDim * 0.072f else if (isSquare) minDim * 0.068f else minDim * 0.074f
            color = ColorUtils.setAlphaComponent(style.textHex.toInt(), combinedTextAlpha)
        }
        val headlineLayout = StaticLayout.Builder
            .obtain(headlineText, 0, headlineText.length, headlinePaint, textAreaWidth.toInt().coerceAtLeast(10))
            .setAlignment(alignment)
            .setLineSpacing(4f, 1.04f)
            .setMaxLines(3)
            .build()
        canvas.save()
        canvas.translate(textAreaLeft, cursorY)
        headlineLayout.draw(canvas)
        canvas.restore()
        cursorY += headlineLayout.height + minDim * 0.022f

        // Subtitle
        if (scene.subtitle.isNotBlank()) {
            val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = bodyTypeface
                textSize = if (isPortrait) minDim * 0.042f else minDim * 0.038f
                val baseSub = if (style.isLight) Color.rgb(55, 65, 81) else Color.rgb(212, 220, 236)
                color = ColorUtils.setAlphaComponent(baseSub, combinedTextAlpha)
            }
            val subLayout = StaticLayout.Builder
                .obtain(scene.subtitle, 0, scene.subtitle.length, subPaint, textAreaWidth.toInt().coerceAtLeast(10))
                .setAlignment(alignment)
                .setLineSpacing(4f, 1.12f)
                .setMaxLines(3)
                .build()
            canvas.save()
            canvas.translate(textAreaLeft, cursorY)
            subLayout.draw(canvas)
            canvas.restore()
            cursorY += subLayout.height + minDim * 0.032f
        }

        // Price offer + CTA pill on final scene (or price offer pill on penultimate/final)
        if (isLastScene && (ctaText.isNotBlank() || priceOffer.isNotBlank())) {
            val ctaPulse = 1f + 0.03f * sin(sceneProgress * PI.toFloat() * 4f)
            if (priceOffer.isNotBlank()) {
                val pricePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = displayTypeface
                    textSize = minDim * 0.048f
                    color = ColorUtils.setAlphaComponent(style.accentHex.toInt(), combinedTextAlpha)
                }
                val pw = pricePaint.measureText(priceOffer)
                val px = if (alignment == Layout.Alignment.ALIGN_CENTER) {
                    textAreaLeft + (textAreaWidth - pw) * 0.5f
                } else {
                    textAreaLeft
                }
                canvas.drawText(priceOffer, px, cursorY + pricePaint.textSize, pricePaint)
                cursorY += pricePaint.textSize + minDim * 0.035f
            }

            if (ctaText.isNotBlank()) {
                val ctaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = displayTypeface
                    textSize = minDim * 0.044f
                    color = ColorUtils.setAlphaComponent(
                        if (style.isLight) Color.WHITE else Color.rgb(12, 16, 24),
                        combinedTextAlpha
                    )
                }
                val tw = ctaPaint.measureText(ctaText)
                val padX = minDim * 0.075f
                val padY = minDim * 0.028f
                val btnW = min(textAreaWidth, tw + padX * 2f)
                val btnH = ctaPaint.textSize + padY * 2f
                val btnLeft = if (alignment == Layout.Alignment.ALIGN_CENTER) {
                    textAreaLeft + (textAreaWidth - btnW) * 0.5f
                } else {
                    textAreaLeft
                }
                val btnRect = RectF(btnLeft, cursorY, btnLeft + btnW, cursorY + btnH)
                canvas.save()
                canvas.scale(ctaPulse, ctaPulse, btnRect.centerX(), btnRect.centerY())
                val btnBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        btnRect.left, btnRect.top, btnRect.right, btnRect.bottom,
                        ColorUtils.setAlphaComponent(style.accentHex.toInt(), combinedTextAlpha),
                        ColorUtils.setAlphaComponent(style.secondaryHex.toInt(), combinedTextAlpha),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRoundRect(btnRect, btnH * 0.5f, btnH * 0.5f, btnBg)
                val bl = btnRect.centerY() - (ctaPaint.descent() + ctaPaint.ascent()) * 0.5f
                canvas.drawText(ctaText, btnRect.centerX() - tw * 0.5f, bl, ctaPaint)
                canvas.restore()
            }
        } else if (window.index == totalScenes - 2 && priceOffer.isNotBlank()) {
            val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = displayTypeface
                textSize = minDim * 0.04f
                color = ColorUtils.setAlphaComponent(style.accentHex.toInt(), combinedTextAlpha)
            }
            val tw = tagPaint.measureText(priceOffer)
            val padX = minDim * 0.048f
            val padY = minDim * 0.018f
            val pillW = min(textAreaWidth, tw + padX * 2f)
            val pillH = tagPaint.textSize + padY * 2f
            val pillLeft = if (alignment == Layout.Alignment.ALIGN_CENTER) {
                textAreaLeft + (textAreaWidth - pillW) * 0.5f
            } else {
                textAreaLeft
            }
            val pillRect = RectF(pillLeft, cursorY, pillLeft + pillW, cursorY + pillH)
            val pillStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = 3f
                color = ColorUtils.setAlphaComponent(style.accentHex.toInt(), combinedTextAlpha)
            }
            canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, pillStroke)
            val bl = pillRect.centerY() - (tagPaint.descent() + tagPaint.ascent()) * 0.5f
            canvas.drawText(priceOffer, pillRect.centerX() - tw * 0.5f, bl, tagPaint)
        }

        canvas.restore()
    }

    private fun drawProgressSegments(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSec: Float,
        windows: List<SceneWindow>,
        style: VideoStyle
    ) {
        val marginH = w * 0.06f
        val topY = h * 0.048f
        val barH = maxOf(5f, min(w, h) * 0.0085f)
        val gap = w * 0.015f
        val totalGap = gap * (windows.size - 1)
        val segW = (w - marginH * 2f - totalGap) / windows.size.coerceAtLeast(1)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (style.isLight) Color.argb(55, 17, 24, 39) else Color.argb(72, 255, 255, 255)
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.accentHex.toInt()
        }

        windows.forEachIndexed { idx, win ->
            val left = marginH + idx * (segW + gap)
            val trackRect = RectF(left, topY, left + segW, topY + barH)
            canvas.drawRoundRect(trackRect, barH * 0.5f, barH * 0.5f, trackPaint)
            val frac = when {
                timeSec >= win.endSec -> 1f
                timeSec <= win.startSec -> 0f
                else -> (timeSec - win.startSec) / (win.endSec - win.startSec)
            }
            if (frac > 0f) {
                val fillRect = RectF(left, topY, left + segW * frac, topY + barH)
                canvas.drawRoundRect(fillRect, barH * 0.5f, barH * 0.5f, fillPaint)
            }
        }
    }

    private fun extractDominantColor(bitmap: Bitmap, fallback: Int): Int {
        return try {
            val tiny = Bitmap.createScaledBitmap(bitmap, 12, 12, true)
            var r = 0L; var g = 0L; var b = 0L; var count = 0L
            for (x in 0 until tiny.width) {
                for (y in 0 until tiny.height) {
                    val c = tiny.getPixel(x, y)
                    val red = Color.red(c)
                    val grn = Color.green(c)
                    val blu = Color.blue(c)
                    // Prefer moderately saturated colors over pure white/black backgrounds
                    val maxC = maxOf(red, grn, blu)
                    val minC = minOf(red, grn, blu)
                    if (maxC - minC > 22) {
                        r += red; g += grn; b += blu; count++
                    }
                }
            }
            tiny.recycle()
            if (count > 0L) Color.rgb((r / count).toInt(), (g / count).toInt(), (b / count).toInt()) else fallback
        } catch (_: Exception) {
            fallback
        }
    }

    private fun easeInOutSine(t: Float): Float = (-(cos(PI * t) - 1.0) / 2.0).toFloat()
    private fun easeOutCubic(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)
    private fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val tm1 = t - 1f
        return (1f + c3 * tm1 * tm1 * tm1 + c1 * tm1 * tm1).coerceIn(0f, 1.18f)
    }
}
