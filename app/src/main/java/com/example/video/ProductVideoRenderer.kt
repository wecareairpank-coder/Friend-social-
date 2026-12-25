package com.example.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import com.example.data.SceneVisualRole
import com.example.data.TargetAudience
import com.example.data.TransitionType
import com.example.data.VideoProject
import com.example.data.VideoScene
import com.example.data.VideoStyle
import com.example.data.VideoTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.abs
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
    val thumbnailFile: File,
    val actualDurationSec: Int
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

        val isHaulMode = project.template == VideoTemplate.HAUL_REVIEW || project.style.usesBoutiqueBackdrop
        val boutiqueBackdrop: Bitmap? = if (isHaulMode) {
            runCatching {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeResource(context.resources, R.drawable.img_boutique_backdrop, opts)
            }.getOrNull()
        } else {
            null
        }

        // Load optional AI-generated haul/try-on images per scene (deduplicated by path for memory safety)
        val aiBitmapCache = mutableMapOf<String, Bitmap>()
        val sceneBitmaps: List<Bitmap?> = project.scenes.map { scene ->
            val path = scene.generatedImagePath
            if (path.isNullOrBlank()) {
                null
            } else {
                aiBitmapCache[path] ?: repository.decodeFileScaled(path, maxEdge = maxOf(width, height))?.also {
                    aiBitmapCache[path] = it
                }
            }
        }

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

        // Load optional spoken voiceover PCM per scene (already resampled to 44100 Hz)
        val sceneVoicePcms: List<ShortArray> = if (project.voiceoverEnabled) {
            project.scenes.map { scene ->
                val path = scene.voiceAudioPath
                if (path.isNullOrBlank()) ShortArray(0) else runCatching { repository.loadWavAsPcm16(path) }.getOrDefault(ShortArray(0))
            }
        } else {
            List(project.scenes.size) { ShortArray(0) }
        }

        // Compute exact scene timeline (auto-expanding slightly if spoken voiceover needs room)
        var cursorSec = 0f
        val windows = project.scenes.mapIndexed { idx, scene ->
            val voiceDurSec = sceneVoicePcms.getOrNull(idx)?.size?.toFloat()?.div(BackgroundMusicSynth.SAMPLE_RATE) ?: 0f
            val baseDur = scene.durationSec.coerceAtLeast(2).toFloat()
            val dur = if (voiceDurSec > 0.2f) maxOf(baseDur, voiceDurSec + 0.55f) else baseDur
            val w = SceneWindow(scene, cursorSec, cursorSec + dur, idx)
            cursorSec += dur
            w
        }
        val totalDurationSec = cursorSec.coerceAtLeast(1f)
        val totalFrames = (totalDurationSec * FRAME_RATE).toInt().coerceAtLeast(FRAME_RATE)

        // Build presenter voice label matching resolved audience & voice persona
        val advisorBadgeLabel = if (project.voiceoverEnabled) {
            val isMale = project.voicePersona.isMaleFor(project.audience)
            if (isMale) "Men's Style Advisor" else "Women's Style Advisor"
        } else {
            ""
        }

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
                sceneBitmaps = sceneBitmaps,
                boutiqueBackdrop = boutiqueBackdrop,
                style = project.style,
                template = project.template,
                audience = project.audience,
                advisorLabel = advisorBadgeLabel,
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

        // Synthesize background music and mix with real spoken AI voiceover (auto-ducking music while speaking!)
        val hasMusic = project.musicMood != MusicMood.SILENT && project.musicVolume > 0.02f
        val hasAnyVoice = sceneVoicePcms.any { it.isNotEmpty() }
        val pcmSamples = if (hasMusic || hasAnyVoice) {
            onProgress(RenderProgressUpdate("Mixing advisor voiceover & music…", 0.07f, 0, windows.size))
            val totalSamples = (totalDurationSec * BackgroundMusicSynth.SAMPLE_RATE).toInt().coerceAtLeast(1)
            val musicPcm = if (hasMusic) {
                BackgroundMusicSynth.synthesizePcm16(
                    mood = project.musicMood,
                    durationMs = (totalDurationSec * 1000f).toLong(),
                    volume = project.musicVolume,
                    sceneCutTimesMs = windows.drop(1).map { (it.startSec * 1000f).toLong() }
                )
            } else {
                ShortArray(0)
            }
            if (hasAnyVoice) {
                mixVoiceWithDuckedMusic(
                    totalSamples = totalSamples,
                    musicPcm = musicPcm,
                    windows = windows,
                    sceneVoices = sceneVoicePcms
                )
            } else {
                musicPcm
            }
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
            val frameDurationUs = 1_000_000L / FRAME_RATE
            var videoOutputFrameCount = 0L
            var lastVideoPtsUs = -1L
            var lastAudioPtsUs = -1L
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
                var eosTries = 0
                while (true) {
                    val outIndex = enc.dequeueOutputBuffer(videoBufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            eosTries++
                            if (eosTries > 120) break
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
                                // CRITICAL FIX: inputSurface.lockCanvas stamps wall-clock uptimeUs (e.g. 12:58:32)!
                                // Rewrite PTS explicitly starting from 0 us so MP4 duration & voiceover sync are exact.
                                val fixedPtsUs = maxOf(lastVideoPtsUs + 1L, videoOutputFrameCount * frameDurationUs)
                                videoBufferInfo.presentationTimeUs = fixedPtsUs
                                lastVideoPtsUs = fixedPtsUs
                                videoOutputFrameCount++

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

            fun pumpAudio(endOfStream: Boolean, targetSampleLimit: Int = pcmSamples.size) {
                val enc = audioEncoder ?: return
                if (audioOutputDone) return
                val feedCap = if (endOfStream) pcmSamples.size else min(pcmSamples.size, targetSampleLimit)

                // Queue PCM input chunks in lockstep with video timeline
                while (!audioInputDone) {
                    val remainingToCap = feedCap - audioSampleOffset
                    if (remainingToCap <= 0 && !endOfStream) break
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
                        val maxSamples = min(min(remainingSamples, inBuf.capacity() / 2), if (endOfStream) remainingSamples else remainingToCap)
                        if (maxSamples <= 0) break
                        val ptsUs = (audioSampleOffset.toLong() * 1_000_000L) / BackgroundMusicSynth.SAMPLE_RATE
                        for (k in 0 until maxSamples) {
                            val s = pcmSamples[audioSampleOffset + k].toInt()
                            inBuf.put((s and 0xFF).toByte())
                            inBuf.put(((s shr 8) and 0xFF).toByte())
                        }
                        enc.queueInputBuffer(inIdx, 0, maxSamples * 2, ptsUs, 0)
                        audioSampleOffset += maxSamples
                    }
                }

                // Drain AAC output with strictly monotonic PTS starting from 0 us
                var eosTries = 0
                while (true) {
                    val outIdx = enc.dequeueOutputBuffer(audioBufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream || audioOutputDone) break
                            eosTries++
                            if (eosTries > 120) break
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
                                val fixedAudioPts = maxOf(lastAudioPtsUs + 1L, audioBufferInfo.presentationTimeUs.coerceAtLeast(0L))
                                audioBufferInfo.presentationTimeUs = fixedAudioPts
                                lastAudioPtsUs = fixedAudioPts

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

            // Ensure audio format header is discovered before starting video render loop
            if (expectAudio) {
                val initLimit = BackgroundMusicSynth.SAMPLE_RATE / 2
                var warmup = 0
                while (audioTrackIndex < 0 && warmup < 40) {
                    pumpAudio(endOfStream = false, targetSampleLimit = initLimit)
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
                        sceneBitmaps = sceneBitmaps,
                        boutiqueBackdrop = boutiqueBackdrop,
                        style = project.style,
                        template = project.template,
                        audience = project.audience,
                        advisorLabel = advisorBadgeLabel,
                        dominantTint = dominantTint,
                        bokehDots = bokehDots,
                        priceOffer = project.priceOffer,
                        ctaText = project.ctaText
                    )
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }

                drainVideoEncoder(endOfStream = false)
                if (expectAudio) {
                    val targetSample = (((frameIdx + 1).toFloat() / FRAME_RATE + 0.35f) * BackgroundMusicSynth.SAMPLE_RATE).toInt()
                    pumpAudio(endOfStream = false, targetSampleLimit = targetSample)
                }

                if (frameIdx % 6 == 0 || frameIdx == totalFrames - 1) {
                    val frac = 0.10f + 0.85f * ((frameIdx + 1).toFloat() / totalFrames)
                    onProgress(
                        RenderProgressUpdate(
                            phase = "Rendering Scene ${activeWindow.index + 1}/${windows.size} • Full-Screen MP4…",
                            fraction = frac.coerceIn(0f, 0.96f),
                            sceneIndex = activeWindow.index,
                            totalScenes = windows.size
                        )
                    )
                }
            }

            onProgress(RenderProgressUpdate("Finalizing MP4 video & voiceover sync…", 0.97f, windows.size - 1, windows.size))
            drainVideoEncoder(endOfStream = true)
            if (expectAudio) {
                pumpAudio(endOfStream = true, targetSampleLimit = pcmSamples.size)
            }

            inputSurface.release()
            val actualSec = ((videoOutputFrameCount.toFloat() / FRAME_RATE).coerceAtLeast(1f)).toInt()
            RenderResult(
                videoFile = outputFile,
                thumbnailFile = thumbFile,
                actualDurationSec = actualSec
            )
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
            aiBitmapCache.values.forEach { runCatching { it.recycle() } }
            runCatching { boutiqueBackdrop?.recycle() }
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
        sceneBitmaps: List<Bitmap?>,
        boutiqueBackdrop: Bitmap?,
        style: VideoStyle,
        template: VideoTemplate,
        audience: TargetAudience,
        advisorLabel: String,
        dominantTint: Int,
        bokehDots: List<BokehDot>,
        priceOffer: String,
        ctaText: String
    ) {
        val w = width.toFloat()
        val h = height.toFloat()
        val isHaulMode = template == VideoTemplate.HAUL_REVIEW || style.usesBoutiqueBackdrop

        // 1. Find current and optional previous scene for smooth transition
        val currentIdx = windows.indexOfFirst { timeSec < it.endSec }.takeIf { it >= 0 } ?: windows.lastIndex
        val current = windows[currentIdx]
        val localTime = (timeSec - current.startSec).coerceAtLeast(0f)
        val sceneDur = (current.endSec - current.startSec).coerceAtLeast(1f)
        val sceneProgress = (localTime / sceneDur).coerceIn(0f, 1f)

        // 2. Studio gradient or sunlit Boutique Haul room backdrop + floating bokeh/hearts
        drawStudioBackground(
            canvas = canvas,
            w = w,
            h = h,
            timeSec = timeSec,
            totalDurationSec = totalDurationSec,
            style = style,
            boutiqueBackdrop = boutiqueBackdrop,
            isHaulMode = isHaulMode,
            dominantTint = dominantTint,
            bokehDots = bokehDots,
            showFloatingHearts = isHaulMode && (
                current.index == 0 ||
                    current.index == windows.lastIndex ||
                    current.scene.visualRole == SceneVisualRole.UNBOXING ||
                    current.scene.visualRole == SceneVisualRole.CTA_OUTRO
                ) && audience != TargetAudience.MEN
        )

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
                timeSec = timeSec,
                window = prev,
                totalScenes = windows.size,
                sceneProgress = 1f,
                alpha = 1f - transAlpha,
                offsetX = if (current.scene.transition == TransitionType.SLIDE_LEFT) -w * 0.25f * transAlpha else 0f,
                scaleBoost = 1f,
                photos = photos,
                sceneBitmaps = sceneBitmaps,
                style = style,
                isHaulMode = isHaulMode,
                audience = audience,
                advisorLabel = advisorLabel,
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
            timeSec = timeSec,
            window = current,
            totalScenes = windows.size,
            sceneProgress = sceneProgress,
            alpha = transAlpha,
            offsetX = enterOffsetX,
            scaleBoost = enterScale,
            photos = photos,
            sceneBitmaps = sceneBitmaps,
            style = style,
            isHaulMode = isHaulMode,
            audience = audience,
            advisorLabel = advisorLabel,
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
        totalDurationSec: Float,
        style: VideoStyle,
        boutiqueBackdrop: Bitmap?,
        isHaulMode: Boolean,
        dominantTint: Int,
        bokehDots: List<BokehDot>,
        showFloatingHearts: Boolean
    ) {
        if (boutiqueBackdrop != null && !boutiqueBackdrop.isRecycled) {
            val globalProgress = (timeSec / totalDurationSec.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val zoom = 1.02f + 0.08f * easeInOutSine(globalProgress)
            val baseScale = maxOf(w / boutiqueBackdrop.width.toFloat(), h / boutiqueBackdrop.height.toFloat())
            val drawW = boutiqueBackdrop.width * baseScale * zoom
            val drawH = boutiqueBackdrop.height * baseScale * zoom
            val driftX = w * 0.015f * sin(timeSec * 0.35f)
            val drawLeft = (w - drawW) * 0.5f + driftX
            val drawTop = (h - drawH) * 0.5f
            val bgImgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(boutiqueBackdrop, null, RectF(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH), bgImgPaint)

            // Soft atmospheric tint matching the selected style (warm airy veil for light themes, moody editorial for dark themes)
            val veilTop = if (style.isLight) {
                ColorUtils.setAlphaComponent(style.bgTopHex.toInt(), 92)
            } else {
                ColorUtils.setAlphaComponent(style.bgTopHex.toInt(), 188)
            }
            val veilBottom = if (style.isLight) {
                ColorUtils.setAlphaComponent(style.bgBottomHex.toInt(), 118)
            } else {
                ColorUtils.setAlphaComponent(style.bgBottomHex.toInt(), 218)
            }
            val veilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, 0f, h, veilTop, veilBottom, Shader.TileMode.CLAMP)
            }
            canvas.drawRect(0f, 0f, w, h, veilPaint)
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, w * 0.4f, h,
                    style.bgTopHex.toInt(),
                    style.bgBottomHex.toInt(),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w, h, bgPaint)
        }

        // Breathing spotlight aura tinted with product color
        val glowX = w * (0.5f + 0.08f * sin(timeSec * 0.6f))
        val glowY = h * (0.38f + 0.05f * cos(timeSec * 0.45f))
        val glowRadius = maxOf(w, h) * 0.62f
        val glowColor = ColorUtils.blendARGB(style.accentHex.toInt(), dominantTint, 0.35f)
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                glowX, glowY, glowRadius,
                ColorUtils.setAlphaComponent(glowColor, if (style.isLight) 34 else 72),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, glowPaint)

        // Secondary rim light glow
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.85f, h * 0.78f, maxOf(w, h) * 0.45f,
                ColorUtils.setAlphaComponent(style.secondaryHex.toInt(), if (style.isLight) 24 else 48),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, rimPaint)

        // Soft floating golden bokeh sparkles
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val dotBase = if (style.isLight || isHaulMode) style.secondaryHex.toInt() else Color.WHITE
        for (dot in bokehDots) {
            val dy = (dot.yFrac - timeSec * dot.speed).let { y -> ((y % 1f) + 1f) % 1f }
            val dx = (dot.xFrac + 0.02f * sin(timeSec * 0.9f + dot.phase)).coerceIn(0f, 1f)
            val pulse = 0.65f + 0.35f * sin(timeSec * 1.4f + dot.phase)
            dotPaint.color = ColorUtils.setAlphaComponent(dotBase, (dot.alpha * pulse * 255f).toInt().coerceIn(0, 255))
            canvas.drawCircle(dx * w, dy * h, dot.radiusFrac * min(w, h), dotPaint)
        }

        // Delicate rising heart accents for boutique fashion haul intros & CTA outros
        if (showFloatingHearts) {
            val heartPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.FILL
            }
            for (i in 0 until 7) {
                val baseX = ((i * 19 + 8) % 92) / 100f
                val drift = 0.03f * sin(timeSec * 1.1f + i * 1.3f)
                val hx = (baseX + drift).coerceIn(0.06f, 0.94f) * w
                val hyFrac = ((0.96f - ((timeSec * (0.045f + (i % 3) * 0.012f) + i * 0.16f) % 1f)))
                val hy = hyFrac * h
                val hs = min(w, h) * (0.024f + (i % 3) * 0.008f)
                val edgeFade = (min(hyFrac, 1f - hyFrac) * 4f).coerceIn(0f, 1f)
                heartPaint.color = ColorUtils.setAlphaComponent(
                    if (i % 2 == 0) style.accentHex.toInt() else style.secondaryHex.toInt(),
                    (edgeFade * 115f).toInt().coerceIn(0, 140)
                )
                drawHeart(canvas, hx, hy, hs, heartPaint)
            }
        }
    }

    private fun drawHeart(canvas: Canvas, cx: Float, cy: Float, size: Float, paint: Paint) {
        val path = Path().apply {
            moveTo(cx, cy + size * 0.42f)
            cubicTo(cx - size * 0.72f, cy - size * 0.08f, cx - size * 0.66f, cy - size * 0.68f, cx, cy - size * 0.22f)
            cubicTo(cx + size * 0.66f, cy - size * 0.68f, cx + size * 0.72f, cy - size * 0.08f, cx, cy + size * 0.42f)
            close()
        }
        canvas.drawPath(path, paint)
    }

    private fun drawSceneLayer(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSec: Float,
        window: SceneWindow,
        totalScenes: Int,
        sceneProgress: Float,
        alpha: Float,
        offsetX: Float,
        scaleBoost: Float,
        photos: List<Bitmap>,
        sceneBitmaps: List<Bitmap?>,
        style: VideoStyle,
        isHaulMode: Boolean,
        audience: TargetAudience,
        advisorLabel: String,
        priceOffer: String,
        ctaText: String
    ) {
        val scene = window.scene
        val aiBmp = sceneBitmaps.getOrNull(window.index)
        val photo = if (aiBmp != null && !aiBmp.isRecycled) {
            aiBmp
        } else {
            photos[scene.photoIndex.coerceIn(0, photos.lastIndex)]
        }
        val isPortrait = h > w
        val isSquare = abs(h - w) < 40f
        val isFirstScene = window.index == 0
        val isLastScene = window.index == totalScenes - 1
        val isTryOnOrOutro = scene.visualRole == SceneVisualRole.TRY_ON ||
            scene.visualRole == SceneVisualRole.CTA_OUTRO ||
            scene.motion == MotionType.TRY_ON_ZOOM ||
            (isHaulMode && isLastScene)
        val isUnboxingIntro = isHaulMode && (isFirstScene || scene.visualRole == SceneVisualRole.UNBOXING)
        val minDim = min(w, h)

        canvas.save()
        canvas.translate(offsetX, 0f)
        if (scaleBoost != 1f) {
            canvas.scale(scaleBoost, scaleBoost, w * 0.5f, h * 0.46f)
        }

        // Expressive Shake & Sway card wiggle (like shaking a dress/shirt in front of the camera!)
        if (scene.motion == MotionType.SHAKE_REVEAL) {
            val localT = (timeSec - window.startSec).coerceAtLeast(0f)
            val damping = kotlin.math.exp(-localT * 1.15f).toFloat()
            val swayAngle = (4.6f * sin(localT * 13.5f) * damping) + 1.1f * sin(localT * 3.1f)
            val swayShiftX = w * 0.018f * sin(localT * 13.5f) * damping
            canvas.translate(swayShiftX, 0f)
            canvas.rotate(swayAngle, w * 0.5f, h * 0.42f)
        }

        // Full-Screen Edge-to-Edge Reels Canvas (product / dress / human try-on fills the ENTIRE screen!)
        val safeAlpha = alpha.coerceIn(0f, 1f)
        val isFullBleedPortrait = isPortrait || isSquare
        val cardRect = RectF(0f, 0f, w, h)
        val badgeSafeTop = h * 0.072f

        // Compute dynamic motion parameters (extra scale margin during shake so edges never show!)
        val eased = easeInOutSine(sceneProgress)
        val motionScale: Float
        val panX: Float
        val panY: Float
        val maxPanX = cardRect.width() * 0.042f
        val maxPanY = cardRect.height() * 0.032f
        when (scene.motion) {
            MotionType.PIN_POINT -> {
                motionScale = 1.05f + 0.14f * eased
                panX = maxPanX * 0.35f * (eased - 0.5f)
                panY = -maxPanY * 0.25f * eased
            }
            MotionType.SHAKE_REVEAL -> {
                val pop = easeOutBack((sceneProgress * 3.5f).coerceIn(0f, 1f))
                motionScale = 1.11f + 0.05f * pop + 0.04f * eased
                panX = 0f; panY = 0f
            }
            MotionType.SMOOTH_GLIDE -> {
                motionScale = 1.08f + 0.09f * eased
                panX = maxPanX * (-0.65f + 1.3f * eased)
                panY = maxPanY * (0.45f - 0.9f * eased)
            }
            MotionType.TRY_ON_ZOOM -> {
                motionScale = 1.04f + 0.14f * eased
                panX = 0f
                panY = -maxPanY * 0.25f * eased
            }
            MotionType.ZOOM_IN -> {
                motionScale = 1.03f + 0.12f * eased
                panX = 0f; panY = 0f
            }
            MotionType.ZOOM_OUT -> {
                motionScale = 1.15f - 0.11f * eased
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
                motionScale = 1.05f + 0.11f * eased
                panX = maxPanX * (eased - 0.5f)
                panY = maxPanY * (0.5f - eased)
            }
        }

        // Full-bleed aspect-fill (center-crop, slightly upper-biased for portraits so faces stay centered)
        val baseScale = maxOf(cardRect.width() / photo.width.toFloat(), cardRect.height() / photo.height.toFloat())
        val drawW = photo.width * baseScale * motionScale
        val drawH = photo.height * baseScale * motionScale
        val drawLeft = cardRect.centerX() - drawW * 0.5f + panX
        val verticalBias = if (isTryOnOrOutro) 0.26f else 0.42f
        val drawTop = cardRect.top + (cardRect.height() - drawH) * verticalBias + panY
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.alpha = (safeAlpha * 255f).toInt().coerceIn(0, 255)
        }
        canvas.drawBitmap(photo, null, RectF(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH), imgPaint)

        // Smooth Silk Specular Light Sheen Sweep (highlights smooth fabric / leather / glossy finish!)
        if (scene.motion == MotionType.SMOOTH_GLIDE || scene.motion == MotionType.TRY_ON_ZOOM) {
            val sweepPos = -0.4f + 1.8f * ((sceneProgress * 1.15f) % 1f)
            val sheenX = cardRect.left + cardRect.width() * sweepPos
            val sheenW = cardRect.width() * 0.34f
            val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    sheenX - sheenW, cardRect.top, sheenX + sheenW, cardRect.bottom,
                    intArrayOf(
                        Color.TRANSPARENT,
                        ColorUtils.setAlphaComponent(Color.WHITE, (safeAlpha * (if (scene.motion == MotionType.SMOOTH_GLIDE) 78f else 44f)).toInt().coerceIn(0, 255)),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(cardRect, sheenPaint)
        }

        // Top subtle readability scrim (keeps progress bar, header & Advisor pill super crisp)
        val topScrimH = if (isUnboxingIntro && isFullBleedPortrait) h * 0.30f else h * 0.16f
        val topScrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, topScrimH,
                ColorUtils.setAlphaComponent(Color.BLACK, (safeAlpha * (if (isUnboxingIntro && isFullBleedPortrait) 155f else 110f)).toInt().coerceIn(0, 255)),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, topScrimH, topScrim)

        // Bottom cinema gradient scrim so captions, price & CTA button always pop clearly over full-screen video
        val bottomScrimStart = if (isFullBleedPortrait) h * 0.56f else 0f
        val bottomScrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = if (isFullBleedPortrait) {
                LinearGradient(
                    0f, bottomScrimStart, 0f, h,
                    intArrayOf(
                        Color.TRANSPARENT,
                        ColorUtils.setAlphaComponent(Color.BLACK, (safeAlpha * 145f).toInt().coerceIn(0, 255)),
                        ColorUtils.setAlphaComponent(Color.BLACK, (safeAlpha * 220f).toInt().coerceIn(0, 255))
                    ),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
            } else {
                LinearGradient(
                    w * 0.40f, 0f, w, 0f,
                    intArrayOf(
                        Color.TRANSPARENT,
                        ColorUtils.setAlphaComponent(Color.BLACK, (safeAlpha * 175f).toInt().coerceIn(0, 255)),
                        ColorUtils.setAlphaComponent(Color.BLACK, (safeAlpha * 225f).toInt().coerceIn(0, 255))
                    ),
                    floatArrayOf(0f, 0.42f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        }
        canvas.drawRect(if (isFullBleedPortrait) 0f else w * 0.40f, bottomScrimStart, w, h, bottomScrim)

        // Subtle glowing full-screen border hint on Wear / Fit spotlight scenes
        if (scene.motion == MotionType.TRY_ON_ZOOM) {
            val frameGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = maxOf(4f, minDim * 0.008f)
                shader = LinearGradient(
                    0f, 0f, w, h,
                    ColorUtils.setAlphaComponent(Color.WHITE, (safeAlpha * 130f).toInt().coerceIn(0, 255)),
                    ColorUtils.setAlphaComponent(style.accentHex.toInt(), (safeAlpha * 135f).toInt().coerceIn(0, 255)),
                    Shader.TileMode.CLAMP
                )
            }
            val inset = minDim * 0.022f
            canvas.drawRoundRect(
                RectF(inset, inset, w - inset, h - inset),
                minDim * 0.04f, minDim * 0.04f, frameGlow
            )
        }

        // Animated Callout Pin Pointer directly over the full-screen dress / shoe / gadget!
        if (scene.motion == MotionType.PIN_POINT) {
            val pinText = scene.pinLabel.ifBlank { scene.badge.ifBlank { "Check This Detail" } }
            drawAnimatedPinCallout(
                canvas = canvas,
                cardRect = cardRect,
                sceneProgress = sceneProgress,
                timeSec = timeSec,
                label = pinText,
                style = style,
                alpha = safeAlpha,
                minDim = minDim
            )
        }

        // Live Presenter Advisor Pill with Animated Equalizer Bars (safe top-right below Story bar)
        if (advisorLabel.isNotBlank()) {
            drawAdvisorEqualizerBadge(
                canvas = canvas,
                cardRect = RectF(0f, badgeSafeTop, w, h),
                label = advisorLabel,
                timeSec = timeSec,
                style = style,
                alpha = safeAlpha,
                minDim = minDim
            )
        }

        // Badge pill at top-left below Story bar (skip when unboxing header dominates top)
        if (scene.badge.isNotBlank() && !(isUnboxingIntro && isPortrait)) {
            val badgePop = easeOutBack((sceneProgress * 4.5f).coerceIn(0f, 1f))
            val badgeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = displayTypeface
                textSize = minDim * 0.035f
                color = if (style.isLight) Color.WHITE else Color.rgb(12, 16, 24)
                this.alpha = (safeAlpha * 255f).toInt().coerceIn(0, 255)
            }
            val label = scene.badge.uppercase()
            val textW = badgeTextPaint.measureText(label)
            val padH = minDim * 0.036f
            val padV = minDim * 0.017f
            val bRect = RectF(
                w * 0.055f,
                badgeSafeTop + minDim * 0.024f,
                w * 0.055f + textW + padH * 2f,
                badgeSafeTop + minDim * 0.024f + badgeTextPaint.textSize + padV * 2f
            )
            canvas.save()
            canvas.scale(badgePop, badgePop, bRect.centerX(), bRect.centerY())
            val bBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    bRect.left, bRect.top, bRect.right, bRect.bottom,
                    ColorUtils.setAlphaComponent(style.accentHex.toInt(), (safeAlpha * 255f).toInt().coerceIn(0, 255)),
                    ColorUtils.setAlphaComponent(style.secondaryHex.toInt(), (safeAlpha * 255f).toInt().coerceIn(0, 255)),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(bRect, bRect.height() * 0.5f, bRect.height() * 0.5f, bBgPaint)
            val baseline = bRect.centerY() - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f
            canvas.drawText(label, bRect.left + padH, baseline, badgeTextPaint)
            canvas.restore()
        }

        val textEnter = easeOutCubic((sceneProgress * 3.8f).coerceIn(0f, 1f))
        val combinedTextAlpha = (safeAlpha * textEnter * 255f).toInt().coerceIn(0, 255)

        // Signature Full-Screen Top Header on Scene 1 / Unboxing in Portrait Mode
        if (isUnboxingIntro && isPortrait) {
            val headerW = (w * 0.88f).toInt().coerceAtLeast(10)
            val headerLeft = w * 0.06f
            val headerTop = h * 0.145f + (1f - textEnter) * h * 0.015f
            val headText = scene.headline.ifBlank { "Top Picks" }

            val headPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = displayTypeface
                textSize = minDim * 0.088f
                color = ColorUtils.setAlphaComponent(Color.WHITE, combinedTextAlpha)
                setShadowLayer(
                    12f, 0f, 4f,
                    ColorUtils.setAlphaComponent(Color.BLACK, (combinedTextAlpha * 0.80f).toInt().coerceIn(0, 255))
                )
            }
            val headLayout = StaticLayout.Builder
                .obtain(headText, 0, headText.length, headPaint, headerW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(1)
                .build()
            canvas.save()
            canvas.translate(headerLeft, headerTop)
            headLayout.draw(canvas)
            canvas.restore()

            if (scene.subtitle.isNotBlank()) {
                val subTop = headerTop + headLayout.height + minDim * 0.012f
                val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = bodyTypeface
                    textSize = minDim * 0.036f
                    color = ColorUtils.setAlphaComponent(Color.WHITE, combinedTextAlpha)
                }
                val subLayout = StaticLayout.Builder
                    .obtain(scene.subtitle, 0, scene.subtitle.length, subPaint, (w * 0.78f).toInt().coerceAtLeast(10))
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setMaxLines(2)
                    .build()
                val pillW = min(w * 0.86f, (0 until subLayout.lineCount).maxOfOrNull { subLayout.getLineWidth(it) }?.plus(minDim * 0.075f) ?: w * 0.5f)
                val pillH = subLayout.height + minDim * 0.022f
                val pillRect = RectF((w - pillW) * 0.5f, subTop, (w + pillW) * 0.5f, subTop + pillH)
                val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(style.accentHex.toInt(), (combinedTextAlpha * 0.9f).toInt())
                }
                canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, pillBg)
                canvas.save()
                canvas.translate(w * 0.11f, subTop + minDim * 0.011f)
                subLayout.draw(canvas)
                canvas.restore()
            }

            // Bottom subtle combo / offer pill cleanly inside full-screen bottom safe zone
            if (scene.badge.isNotBlank() || priceOffer.isNotBlank()) {
                val bottomTag = listOf(scene.badge, priceOffer).filter { it.isNotBlank() }.joinToString(" • ")
                val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = displayTypeface
                    textSize = minDim * 0.044f
                    color = ColorUtils.setAlphaComponent(Color.WHITE, combinedTextAlpha)
                }
                val tw = tagPaint.measureText(bottomTag)
                val padX = minDim * 0.065f
                val padY = minDim * 0.024f
                val btnW = min(w * 0.88f, tw + padX * 2f)
                val btnH = tagPaint.textSize + padY * 2f
                val btnTop = h * 0.835f
                val btnRect = RectF((w - btnW) * 0.5f, btnTop, (w + btnW) * 0.5f, btnTop + btnH)
                val btnBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        btnRect.left, btnRect.top, btnRect.right, btnRect.bottom,
                        ColorUtils.setAlphaComponent(style.accentHex.toInt(), (combinedTextAlpha * 0.92f).toInt().coerceIn(0, 255)),
                        ColorUtils.setAlphaComponent(style.secondaryHex.toInt(), (combinedTextAlpha * 0.92f).toInt().coerceIn(0, 255)),
                        Shader.TileMode.CLAMP
                    )
                }
                val btnStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = 3f
                    color = ColorUtils.setAlphaComponent(Color.WHITE, (combinedTextAlpha * 0.85f).toInt().coerceIn(0, 255))
                }
                canvas.drawRoundRect(btnRect, btnH * 0.5f, btnH * 0.5f, btnBg)
                canvas.drawRoundRect(btnRect, btnH * 0.5f, btnH * 0.5f, btnStroke)
                val bl = btnRect.centerY() - (tagPaint.descent() + tagPaint.ascent()) * 0.5f
                canvas.drawText(bottomTag, btnRect.centerX() - tw * 0.5f, bl, tagPaint)
            }
            canvas.restore()
            return
        }

        // Caption & headline panel (below card on portrait/square, right side on landscape)
        val textAreaLeft: Float
        val textAreaTop: Float
        val textAreaWidth: Float
        val alignment: Layout.Alignment

        if (isPortrait) {
            textAreaLeft = w * 0.07f
            textAreaTop = h * 0.725f + (1f - textEnter) * h * 0.03f
            textAreaWidth = w * 0.86f
            alignment = Layout.Alignment.ALIGN_CENTER
        } else if (isSquare) {
            textAreaLeft = w * 0.07f
            textAreaTop = h * 0.695f + (1f - textEnter) * h * 0.025f
            textAreaWidth = w * 0.86f
            alignment = Layout.Alignment.ALIGN_CENTER
        } else {
            textAreaLeft = w * 0.56f
            textAreaTop = h * 0.28f + (1f - textEnter) * h * 0.04f
            textAreaWidth = w * 0.39f
            alignment = Layout.Alignment.ALIGN_NORMAL
        }

        var cursorY = textAreaTop

        // Headline (compact on portrait haul outro so the glossy CTA sticker pops like the reference video!)
        if (!(isHaulMode && isPortrait && isLastScene && ctaText.isNotBlank())) {
            val headlineText = scene.headline.ifBlank { "Featured Product" }
            val headlinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = displayTypeface
                textSize = when {
                    isHaulMode && isPortrait -> minDim * 0.064f
                    isPortrait -> minDim * 0.070f
                    isSquare -> minDim * 0.062f
                    else -> minDim * 0.074f
                }
                color = ColorUtils.setAlphaComponent(Color.WHITE, combinedTextAlpha)
                setShadowLayer(8f, 0f, 3f, ColorUtils.setAlphaComponent(Color.BLACK, (combinedTextAlpha * 0.72f).toInt().coerceIn(0, 255)))
            }
            val headlineLayout = StaticLayout.Builder
                .obtain(headlineText, 0, headlineText.length, headlinePaint, textAreaWidth.toInt().coerceAtLeast(10))
                .setAlignment(alignment)
                .setLineSpacing(4f, 1.04f)
                .setMaxLines(2)
                .build()
            canvas.save()
            canvas.translate(textAreaLeft, cursorY)
            headlineLayout.draw(canvas)
            canvas.restore()
            cursorY += headlineLayout.height + minDim * 0.014f

            if (scene.subtitle.isNotBlank()) {
                val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = bodyTypeface
                    textSize = if (isPortrait) minDim * 0.039f else minDim * 0.036f
                    color = ColorUtils.setAlphaComponent(Color.rgb(238, 242, 248), combinedTextAlpha)
                    setShadowLayer(6f, 0f, 2f, ColorUtils.setAlphaComponent(Color.BLACK, (combinedTextAlpha * 0.65f).toInt().coerceIn(0, 255)))
                }
                val subLayout = StaticLayout.Builder
                    .obtain(scene.subtitle, 0, scene.subtitle.length, subPaint, textAreaWidth.toInt().coerceAtLeast(10))
                    .setAlignment(alignment)
                    .setLineSpacing(4f, 1.12f)
                    .setMaxLines(2)
                    .build()
                canvas.save()
                canvas.translate(textAreaLeft, cursorY)
                subLayout.draw(canvas)
                canvas.restore()
                cursorY += subLayout.height + minDim * 0.024f
            }
        }

        // Price offer + Glossy Follow & Comment 'Link' CTA sticker on final scene
        if (isLastScene && (ctaText.isNotBlank() || priceOffer.isNotBlank())) {
            val ctaPulse = 1f + 0.036f * sin(sceneProgress * PI.toFloat() * 4.5f)
            if (isHaulMode && isPortrait && ctaText.isNotBlank()) {
                // Reference-video glossy overlapping CTA sticker floating over bottom of the try-on shot
                val stickerText = ctaText.trim()
                val ctaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = displayTypeface
                    textSize = minDim * 0.052f
                    color = ColorUtils.setAlphaComponent(Color.WHITE, combinedTextAlpha)
                    setShadowLayer(6f, 0f, 3f, ColorUtils.setAlphaComponent(Color.BLACK, (combinedTextAlpha * 0.4f).toInt()))
                }
                val tw = ctaPaint.measureText(stickerText)
                val padX = minDim * 0.07f
                val padY = minDim * 0.034f
                val stickerW = min(w * 0.88f, tw + padX * 2f)
                val stickerH = ctaPaint.textSize + padY * 2f
                val stickerTop = h * 0.72f
                val stickerRect = RectF((w - stickerW) * 0.5f, stickerTop, (w + stickerW) * 0.5f, stickerTop + stickerH)

                canvas.save()
                canvas.scale(ctaPulse, ctaPulse, stickerRect.centerX(), stickerRect.centerY())

                // Outer white sticker glow border
                val whiteBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(Color.WHITE, combinedTextAlpha)
                }
                val rimRect = RectF(stickerRect.left - 8f, stickerRect.top - 8f, stickerRect.right + 8f, stickerRect.bottom + 8f)
                canvas.drawRoundRect(rimRect, rimRect.height() * 0.5f, rimRect.height() * 0.5f, whiteBorder)

                // Vibrant gradient pill fill
                val btnBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        stickerRect.left, stickerRect.top, stickerRect.right, stickerRect.bottom,
                        ColorUtils.setAlphaComponent(style.accentHex.toInt(), combinedTextAlpha),
                        ColorUtils.setAlphaComponent(style.secondaryHex.toInt(), combinedTextAlpha),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRoundRect(stickerRect, stickerH * 0.5f, stickerH * 0.5f, btnBg)

                val bl = stickerRect.centerY() - (ctaPaint.descent() + ctaPaint.ascent()) * 0.5f
                canvas.drawText(stickerText, stickerRect.centerX() - tw * 0.5f, bl, ctaPaint)

                // Accent hearts on corners of the sticker
                if (audience != TargetAudience.MEN) {
                    val heartFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ColorUtils.setAlphaComponent(Color.rgb(255, 74, 134), combinedTextAlpha)
                    }
                    val heartStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.style = Paint.Style.STROKE
                        strokeWidth = 4f
                        color = ColorUtils.setAlphaComponent(Color.WHITE, combinedTextAlpha)
                    }
                    val hlSize = minDim * 0.044f
                    drawHeart(canvas, stickerRect.left + minDim * 0.02f, stickerRect.top + minDim * 0.004f, hlSize, heartFill)
                    drawHeart(canvas, stickerRect.left + minDim * 0.02f, stickerRect.top + minDim * 0.004f, hlSize, heartStroke)
                    val hrSize = minDim * 0.036f
                    drawHeart(canvas, stickerRect.right - minDim * 0.02f, stickerRect.bottom - minDim * 0.01f, hrSize, heartFill)
                    drawHeart(canvas, stickerRect.right - minDim * 0.02f, stickerRect.bottom - minDim * 0.01f, hrSize, heartStroke)
                }
                canvas.restore()

                // Price & subtitle cleanly below sticker over the dark bottom scrim
                var belowY = stickerRect.bottom + minDim * 0.042f
                if (priceOffer.isNotBlank()) {
                    val pricePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = displayTypeface
                        textSize = minDim * 0.052f
                        color = ColorUtils.setAlphaComponent(Color.rgb(255, 224, 120), combinedTextAlpha)
                        setShadowLayer(8f, 0f, 3f, ColorUtils.setAlphaComponent(Color.BLACK, (combinedTextAlpha * 0.72f).toInt().coerceIn(0, 255)))
                    }
                    val pw = pricePaint.measureText(priceOffer)
                    canvas.drawText(priceOffer, (w - pw) * 0.5f, belowY + pricePaint.textSize * 0.7f, pricePaint)
                    belowY += pricePaint.textSize + minDim * 0.018f
                }
                if (scene.headline.isNotBlank()) {
                    val hPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = bodyTypeface
                        textSize = minDim * 0.040f
                        color = ColorUtils.setAlphaComponent(Color.WHITE, combinedTextAlpha)
                        setShadowLayer(6f, 0f, 2f, ColorUtils.setAlphaComponent(Color.BLACK, (combinedTextAlpha * 0.72f).toInt().coerceIn(0, 255)))
                    }
                    val hLayout = StaticLayout.Builder
                        .obtain(scene.headline, 0, scene.headline.length, hPaint, (w * 0.86f).toInt().coerceAtLeast(10))
                        .setAlignment(Layout.Alignment.ALIGN_CENTER)
                        .setMaxLines(2)
                        .build()
                    canvas.save()
                    canvas.translate(w * 0.07f, belowY)
                    hLayout.draw(canvas)
                    canvas.restore()
                }
            } else {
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

    private fun drawAnimatedPinCallout(
        canvas: Canvas,
        cardRect: RectF,
        sceneProgress: Float,
        timeSec: Float,
        label: String,
        style: VideoStyle,
        alpha: Float,
        minDim: Float
    ) {
        val pop = easeOutBack(((sceneProgress - 0.06f) * 3.8f).coerceIn(0f, 1f))
        if (pop <= 0.01f) return
        val safeAlpha = alpha.coerceIn(0f, 1f)
        val popAlpha = (safeAlpha * pop).coerceIn(0f, 1f)

        val pinX = cardRect.left + cardRect.width() * 0.40f
        val pinY = cardRect.top + cardRect.height() * 0.46f
        val pulse = (timeSec * 1.4f) % 1f
        val ringR = minDim * (0.025f + 0.055f * pulse)
        val ringAlpha = ((1f - pulse) * safeAlpha * 185f).toInt().coerceIn(0, 200)

        // Pulsing radar ring
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = maxOf(3f, minDim * 0.006f)
            color = ColorUtils.setAlphaComponent(style.accentHex.toInt(), ringAlpha)
        }
        canvas.drawCircle(pinX, pinY, ringR, ringPaint)

        // Leader connector line to floating tag
        val elbowX = pinX + cardRect.width() * 0.14f
        val elbowY = pinY - cardRect.height() * 0.11f
        val lineEndX = elbowX + cardRect.width() * 0.08f
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = maxOf(3f, minDim * 0.0055f)
            strokeCap = Paint.Cap.ROUND
            color = ColorUtils.setAlphaComponent(Color.WHITE, (popAlpha * 245f).toInt().coerceIn(0, 255))
        }
        canvas.drawLine(pinX, pinY, elbowX, elbowY, linePaint)
        canvas.drawLine(elbowX, elbowY, lineEndX, elbowY, linePaint)

        // Crisp glowing pin anchor dot
        val dotOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(style.accentHex.toInt(), (popAlpha * 255f).toInt().coerceIn(0, 255))
        }
        val dotInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(Color.WHITE, (popAlpha * 255f).toInt().coerceIn(0, 255))
        }
        canvas.drawCircle(pinX, pinY, minDim * 0.021f * pop, dotOuter)
        canvas.drawCircle(pinX, pinY, minDim * 0.010f * pop, dotInner)

        // Floating pin label pill (auto-shrinks slightly for long Hindi/Bengali labels)
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = displayTypeface
            textSize = minDim * 0.036f
            color = ColorUtils.setAlphaComponent(Color.WHITE, (popAlpha * 255f).toInt().coerceIn(0, 255))
        }
        val padH = minDim * 0.030f
        val padV = minDim * 0.018f
        val maxPillW = (cardRect.right - lineEndX - minDim * 0.02f).coerceAtLeast(minDim * 0.24f)
        var tw = textPaint.measureText(label)
        val maxTextW = (maxPillW - padH * 1.6f).coerceAtLeast(minDim * 0.14f)
        if (tw > maxTextW && tw > 0f) {
            textPaint.textSize = (textPaint.textSize * (maxTextW / tw)).coerceAtLeast(minDim * 0.022f)
            tw = textPaint.measureText(label)
        }
        val pillW = min(maxPillW, tw + padH * 2f).coerceAtLeast(minDim * 0.16f)
        val pillH = textPaint.textSize + padV * 2f
        val pillLeft = lineEndX.coerceAtMost(cardRect.right - pillW - minDim * 0.02f)
        val pillRect = RectF(pillLeft, elbowY - pillH * 0.5f, pillLeft + pillW, elbowY + pillH * 0.5f)
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                pillRect.left, pillRect.top, pillRect.right, pillRect.bottom,
                ColorUtils.setAlphaComponent(style.accentHex.toInt(), (popAlpha * 245f).toInt().coerceIn(0, 255)),
                ColorUtils.setAlphaComponent(style.secondaryHex.toInt(), (popAlpha * 245f).toInt().coerceIn(0, 255)),
                Shader.TileMode.CLAMP
            )
        }
        val pillStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 3f
            color = ColorUtils.setAlphaComponent(Color.WHITE, (popAlpha * 235f).toInt().coerceIn(0, 255))
        }
        canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, pillBg)
        canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, pillStroke)
        val bl = pillRect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
        canvas.drawText(label, pillRect.left + (pillW - tw) * 0.5f, bl, textPaint)
    }

    private fun drawAdvisorEqualizerBadge(
        canvas: Canvas,
        cardRect: RectF,
        label: String,
        timeSec: Float,
        style: VideoStyle,
        alpha: Float,
        minDim: Float
    ) {
        val safeAlpha = alpha.coerceIn(0f, 1f)
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bodyTypeface
            textSize = minDim * 0.027f
            color = ColorUtils.setAlphaComponent(Color.WHITE, (safeAlpha * 245f).toInt().coerceIn(0, 255))
        }
        val tw = textPaint.measureText(label)
        val eqWidth = minDim * 0.044f
        val padH = minDim * 0.024f
        val pillW = eqWidth + tw + padH * 2.2f
        val pillH = minDim * 0.056f
        val right = cardRect.right - minDim * 0.024f
        val top = cardRect.top + minDim * 0.024f
        val rect = RectF(right - pillW, top, right, top + pillH)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(Color.BLACK, (safeAlpha * 145f).toInt().coerceIn(0, 255))
        }
        canvas.drawRoundRect(rect, pillH * 0.5f, pillH * 0.5f, bgPaint)

        // 3 lively bouncing equalizer bars
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(style.secondaryHex.toInt(), (safeAlpha * 255f).toInt().coerceIn(0, 255))
        }
        val barW = maxOf(3f, minDim * 0.006f)
        val eqStartX = rect.left + padH
        for (b in 0 until 3) {
            val hFrac = 0.35f + 0.62f * kotlin.math.abs(sin(timeSec * (8.5f + b * 2.3f) + b * 1.1f))
            val bh = pillH * 0.48f * hFrac
            val bx = eqStartX + b * (barW * 1.75f)
            val by = rect.centerY() - bh * 0.5f
            canvas.drawRoundRect(RectF(bx, by, bx + barW, by + bh), barW * 0.5f, barW * 0.5f, barPaint)
        }
        val bl = rect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
        canvas.drawText(label, rect.left + padH + eqWidth, bl, textPaint)
    }

    private fun mixVoiceWithDuckedMusic(
        totalSamples: Int,
        musicPcm: ShortArray,
        windows: List<SceneWindow>,
        sceneVoices: List<ShortArray>
    ): ShortArray {
        val voiceTrack = FloatArray(totalSamples)
        val voiceActive = BooleanArray(totalSamples)
        val sr = BackgroundMusicSynth.SAMPLE_RATE

        windows.forEachIndexed { idx, win ->
            val v = sceneVoices.getOrNull(idx) ?: return@forEachIndexed
            if (v.isEmpty()) return@forEachIndexed
            val startIdx = ((win.startSec + 0.16f) * sr).toInt().coerceIn(0, totalSamples - 1)
            val maxLen = min(v.size, totalSamples - startIdx)
            for (i in 0 until maxLen) {
                val sample = v[i] / 32768f
                voiceTrack[startIdx + i] = (voiceTrack[startIdx + i] + sample).coerceIn(-1f, 1f)
                voiceActive[startIdx + i] = true
            }
        }

        // Smooth ducking gain envelope (0.22x music while speaking, 1.0x during pauses/outro)
        val out = ShortArray(totalSamples)
        var duckGain = 1.0f
        val attackCoeff = 0.0022f
        val releaseCoeff = 0.00028f

        for (i in 0 until totalSamples) {
            val targetDuck = if (voiceActive[i]) 0.22f else 1.0f
            val coeff = if (targetDuck < duckGain) attackCoeff else releaseCoeff
            duckGain += (targetDuck - duckGain) * coeff

            val musicSample = if (i < musicPcm.size) (musicPcm[i] / 32768f) * duckGain else 0f
            val combined = (voiceTrack[i] * 0.96f + musicSample).coerceIn(-0.98f, 0.98f)
            out[i] = (combined * Short.MAX_VALUE).toInt().toShort()
        }
        return out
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
