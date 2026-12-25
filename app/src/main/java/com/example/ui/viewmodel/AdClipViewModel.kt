package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiTryOnImageService
import com.example.ai.DeviceTtsFallback
import com.example.ai.StoryboardAiService
import com.example.ai.VoiceoverAiService
import com.example.data.MotionType
import com.example.data.MusicMood
import com.example.data.ProductKind
import com.example.data.ProjectRepository
import com.example.data.SceneVisualRole
import com.example.data.ScriptLanguage
import com.example.data.TargetAudience
import com.example.data.TransitionType
import com.example.data.VideoAspectRatio
import com.example.data.VideoProject
import com.example.data.VideoScene
import com.example.data.VideoStyle
import com.example.data.VideoTemplate
import com.example.data.VoicePersona
import com.example.video.BackgroundMusicSynth
import com.example.video.MediaExportHelper
import com.example.video.ProductVideoRenderer
import com.example.video.RenderProgressUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

private const val TAG = "AdClipViewModel"

enum class StudioTab(val label: String) {
    CREATE("Studio"),
    STORYBOARD("Scenes"),
    LIBRARY("Videos")
}

sealed interface AiDirectorState {
    data object Idle : AiDirectorState
    data object Generating : AiDirectorState
    data class Error(val message: String) : AiDirectorState
}

sealed interface AiImageGenState {
    data object Idle : AiImageGenState
    data class Generating(val currentIndex: Int, val totalCount: Int, val label: String) : AiImageGenState
    data class Error(val message: String) : AiImageGenState
}

sealed interface VoiceoverGenState {
    data object Idle : VoiceoverGenState
    data class Generating(val currentIndex: Int, val totalCount: Int, val label: String) : VoiceoverGenState
    data class Notice(val message: String) : VoiceoverGenState
    data class Error(val message: String) : VoiceoverGenState
}

sealed interface RenderState {
    data object Idle : RenderState
    data class Rendering(val update: RenderProgressUpdate) : RenderState
    data class Completed(val project: VideoProject) : RenderState
    data class Error(val message: String) : RenderState
}

data class StudioDraft(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val productName: String = "",
    val userPrompt: String = "",
    val priceOffer: String = "",
    val ctaText: String = VideoTemplate.HAUL_REVIEW.defaultCta,
    val hasCustomCta: Boolean = false,
    val targetDurationSec: Int = 25,
    val aspectRatio: VideoAspectRatio = VideoAspectRatio.REELS_9_16,
    val style: VideoStyle = VideoStyle.BOUTIQUE_HAUL,
    val musicMood: MusicMood = MusicMood.MODERN_POP,
    val musicVolume: Float = 0.72f,
    val language: ScriptLanguage = ScriptLanguage.AUTO,
    val audience: TargetAudience = TargetAudience.AUTO,
    val detectedAudience: TargetAudience? = null,
    val productKind: ProductKind = ProductKind.AUTO,
    val detectedProductKind: ProductKind? = null,
    val voicePersona: VoicePersona = VoicePersona.AUTO,
    val voiceoverEnabled: Boolean = true,
    val template: VideoTemplate = VideoTemplate.HAUL_REVIEW,
    val photoPaths: List<String> = emptyList(),
    val scenes: List<VideoScene> = emptyList(),
    val existingVideoPath: String? = null,
    val existingThumbPath: String? = null
) {
    val totalSceneDurationSec: Int get() = scenes.sumOf { it.durationSec }
    val canGenerate: Boolean get() = photoPaths.isNotEmpty() && userPrompt.isNotBlank()
    val canRender: Boolean get() = photoPaths.isNotEmpty() && scenes.isNotEmpty()
    val resolvedAudience: TargetAudience
        get() = when {
            audience != TargetAudience.AUTO -> audience
            detectedAudience != null && detectedAudience != TargetAudience.AUTO -> detectedAudience
            else -> TargetAudience.UNISEX_PRODUCT
        }
    val resolvedProductKind: ProductKind
        get() = when {
            productKind != ProductKind.AUTO -> productKind
            detectedProductKind != null && detectedProductKind != ProductKind.AUTO -> detectedProductKind
            else -> ProductKind.DRESS_GARMENT
        }
    val activeVoiceIsMale: Boolean
        get() = voicePersona.isMaleFor(resolvedAudience)
    val activeVoiceLabel: String
        get() = if (activeVoiceIsMale) "Male Advisor Voice" else "Female Advisor Voice"
    val voiceReadyCount: Int
        get() = scenes.count { !it.voiceAudioPath.isNullOrBlank() && File(it.voiceAudioPath).exists() }
    val aiFrameCount: Int
        get() = scenes.count { !it.generatedImagePath.isNullOrBlank() && File(it.generatedImagePath).exists() }
}

class AdClipViewModel(application: Application) : AndroidViewModel(application) {
    val repository = ProjectRepository(application)
    private val aiService = StoryboardAiService()
    private val tryOnImageService = AiTryOnImageService()
    private val voiceoverService = VoiceoverAiService()
    private val deviceTtsFallback = DeviceTtsFallback(application)
    private val renderer = ProductVideoRenderer(application, repository)

    private val _activeTab = MutableStateFlow(StudioTab.CREATE)
    val activeTab: StateFlow<StudioTab> = _activeTab.asStateFlow()

    private val _draft = MutableStateFlow(StudioDraft())
    val draft: StateFlow<StudioDraft> = _draft.asStateFlow()

    private val _aiState = MutableStateFlow<AiDirectorState>(AiDirectorState.Idle)
    val aiState: StateFlow<AiDirectorState> = _aiState.asStateFlow()

    private val _aiImageState = MutableStateFlow<AiImageGenState>(AiImageGenState.Idle)
    val aiImageState: StateFlow<AiImageGenState> = _aiImageState.asStateFlow()

    private val _voiceoverState = MutableStateFlow<VoiceoverGenState>(VoiceoverGenState.Idle)
    val voiceoverState: StateFlow<VoiceoverGenState> = _voiceoverState.asStateFlow()

    private val _renderState = MutableStateFlow<RenderState>(RenderState.Idle)
    val renderState: StateFlow<RenderState> = _renderState.asStateFlow()

    private val _projects = MutableStateFlow<List<VideoProject>>(emptyList())
    val projects: StateFlow<List<VideoProject>> = _projects.asStateFlow()

    private val _playingProject = MutableStateFlow<VideoProject?>(null)
    val playingProject: StateFlow<VideoProject?> = _playingProject.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var renderJob: Job? = null

    init {
        viewModelScope.launch {
            _projects.value = repository.loadProjects()
        }
    }

    fun selectTab(tab: StudioTab) {
        _activeTab.value = tab
    }

    fun openPlayer(project: VideoProject) {
        _playingProject.value = project
    }

    fun closePlayer() {
        _playingProject.value = null
    }

    fun dismissAiError() {
        if (_aiState.value is AiDirectorState.Error) {
            _aiState.value = AiDirectorState.Idle
        }
    }

    fun dismissRenderState() {
        if (_renderState.value !is RenderState.Rendering) {
            _renderState.value = RenderState.Idle
        }
    }

    fun cancelRender() {
        renderJob?.cancel()
        renderJob = null
        _renderState.value = RenderState.Idle
        _messages.tryEmit("Video rendering cancelled.")
    }

    fun addProductPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val current = _draft.value.photoPaths
            val remainingSlots = (3 - current.size).coerceAtLeast(0)
            if (remainingSlots == 0) {
                _messages.tryEmit("Maximum 3 product photos per video.")
                return@launch
            }
            val imported = mutableListOf<String>()
            for (uri in uris.take(remainingSlots)) {
                try {
                    imported.add(repository.importProductPhoto(uri))
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to import photo $uri", e)
                    _messages.tryEmit("Could not read one of the selected photos.")
                }
            }
            if (imported.isNotEmpty()) {
                _draft.update { it.copy(photoPaths = (it.photoPaths + imported).take(3)) }
            }
        }
    }

    fun removePhotoAt(index: Int) {
        _draft.update { current ->
            val updated = current.photoPaths.toMutableList().apply {
                if (index in indices) removeAt(index)
            }
            val maxIdx = (updated.size - 1).coerceAtLeast(0)
            val fixedScenes = current.scenes.map { s ->
                s.copy(photoIndex = s.photoIndex.coerceIn(0, maxIdx))
            }
            current.copy(photoPaths = updated, scenes = fixedScenes)
        }
    }

    fun updateProductName(value: String) {
        _draft.update { it.copy(productName = value) }
    }

    fun updateUserPrompt(value: String) {
        _draft.update { it.copy(userPrompt = value) }
    }

    fun updatePriceOffer(value: String) {
        _draft.update { it.copy(priceOffer = value) }
    }

    fun updateCtaText(value: String) {
        _draft.update { it.copy(ctaText = value, hasCustomCta = value.isNotBlank()) }
    }

    fun updateAudience(audience: TargetAudience) {
        _draft.update { current ->
            val effectiveAudience = if (audience == TargetAudience.AUTO) {
                current.detectedAudience ?: TargetAudience.UNISEX_PRODUCT
            } else {
                audience
            }
            val suggestedStyle = when {
                current.template == VideoTemplate.HAUL_REVIEW && effectiveAudience == TargetAudience.MEN &&
                    current.style == VideoStyle.BOUTIQUE_HAUL -> VideoStyle.MENS_EDITORIAL
                current.template == VideoTemplate.HAUL_REVIEW && effectiveAudience != TargetAudience.MEN &&
                    current.style == VideoStyle.MENS_EDITORIAL -> VideoStyle.BOUTIQUE_HAUL
                else -> current.style
            }
            val oldVoice = current.voicePersona.resolveVoiceName(current.resolvedAudience)
            val newVoice = current.voicePersona.resolveVoiceName(effectiveAudience)
            val clearedScenes = if (oldVoice != newVoice) {
                current.scenes.map { it.copy(voiceAudioPath = null) }
            } else {
                current.scenes
            }
            current.copy(
                audience = audience,
                detectedAudience = if (audience == TargetAudience.AUTO) current.detectedAudience else audience,
                style = suggestedStyle,
                scenes = clearedScenes
            )
        }
    }

    fun updateVoicePersona(persona: VoicePersona) {
        _draft.update { current ->
            val oldVoice = current.voicePersona.resolveVoiceName(current.resolvedAudience)
            val newVoice = persona.resolveVoiceName(current.resolvedAudience)
            val updatedScenes = if (oldVoice != newVoice) {
                current.scenes.map { it.copy(voiceAudioPath = null) }
            } else {
                current.scenes
            }
            current.copy(voicePersona = persona, scenes = updatedScenes)
        }
    }

    fun updateProductKind(kind: ProductKind) {
        _draft.update { current ->
            current.copy(
                productKind = kind,
                detectedProductKind = if (kind == ProductKind.AUTO) current.detectedProductKind else kind
            )
        }
    }

    fun updateVoiceoverEnabled(enabled: Boolean) {
        _draft.update { it.copy(voiceoverEnabled = enabled) }
    }

    fun dismissVoiceoverError() {
        if (_voiceoverState.value is VoiceoverGenState.Error || _voiceoverState.value is VoiceoverGenState.Notice) {
            _voiceoverState.value = VoiceoverGenState.Idle
        }
    }

    fun updateTemplate(template: VideoTemplate) {
        _draft.update { current ->
            val nextCta = if (!current.hasCustomCta) template.defaultCta else current.ctaText
            val nextStyle = when (template) {
                VideoTemplate.HAUL_REVIEW ->
                    if (current.resolvedAudience == TargetAudience.MEN) VideoStyle.MENS_EDITORIAL else VideoStyle.BOUTIQUE_HAUL
                VideoTemplate.STUDIO_PROMO ->
                    if (current.style == VideoStyle.BOUTIQUE_HAUL || current.style == VideoStyle.MENS_EDITORIAL) {
                        VideoStyle.LUXURY_DARK
                    } else current.style
            }
            current.copy(template = template, ctaText = nextCta, style = nextStyle)
        }
    }

    fun dismissAiImageError() {
        if (_aiImageState.value is AiImageGenState.Error) {
            _aiImageState.value = AiImageGenState.Idle
        }
    }

    fun updateTargetDuration(seconds: Int) {
        _draft.update { it.copy(targetDurationSec = seconds.coerceIn(20, 30)) }
    }

    fun updateAspectRatio(ratio: VideoAspectRatio) {
        _draft.update { it.copy(aspectRatio = ratio) }
    }

    fun updateStyle(style: VideoStyle) {
        _draft.update { it.copy(style = style) }
    }

    fun updateMusicMood(mood: MusicMood) {
        _draft.update { it.copy(musicMood = mood) }
    }

    fun updateMusicVolume(volume: Float) {
        _draft.update { it.copy(musicVolume = volume.coerceIn(0f, 1f)) }
    }

    fun updateLanguage(language: ScriptLanguage) {
        _draft.update { it.copy(language = language) }
    }

    fun startNewDraft() {
        _draft.value = StudioDraft()
        _aiState.value = AiDirectorState.Idle
        _aiImageState.value = AiImageGenState.Idle
        _voiceoverState.value = VoiceoverGenState.Idle
        _renderState.value = RenderState.Idle
        _activeTab.value = StudioTab.CREATE
    }

    fun loadProjectIntoEditor(project: VideoProject) {
        _draft.value = StudioDraft(
            id = project.id,
            title = project.title,
            productName = project.productName,
            userPrompt = project.userPrompt,
            priceOffer = project.priceOffer,
            ctaText = project.ctaText,
            hasCustomCta = project.ctaText.isNotBlank() && project.ctaText != project.template.defaultCta,
            targetDurationSec = project.targetDurationSec,
            aspectRatio = project.aspectRatio,
            style = project.style,
            musicMood = project.musicMood,
            musicVolume = project.musicVolume,
            language = project.language,
            audience = project.audience,
            detectedAudience = project.audience.takeIf { it != TargetAudience.AUTO },
            productKind = project.productKind,
            detectedProductKind = project.productKind.takeIf { it != ProductKind.AUTO },
            voicePersona = project.voicePersona,
            voiceoverEnabled = project.voiceoverEnabled,
            template = project.template,
            photoPaths = project.photoPaths,
            scenes = project.scenes,
            existingVideoPath = project.videoPath,
            existingThumbPath = project.thumbnailPath
        )
        _activeTab.value = StudioTab.STORYBOARD
    }

    fun updateScene(updated: VideoScene) {
        _draft.update { current ->
            current.copy(
                scenes = current.scenes.map { old ->
                    if (old.id == updated.id) {
                        val speechChanged = old.spokenScript != updated.spokenScript || old.narration != updated.narration
                        if (speechChanged) updated.copy(voiceAudioPath = null) else updated
                    } else old
                }
            )
        }
    }

    fun addBlankScene() {
        _draft.update { current ->
            val nextIdx = current.scenes.size
            val photoCount = current.photoPaths.size.coerceAtLeast(1)
            val newScene = VideoScene(
                durationSec = 4,
                headline = "Highlight Feature",
                subtitle = "Describe what makes your product special",
                badge = "",
                narration = "",
                motion = MotionType.entries[nextIdx % MotionType.entries.size],
                transition = TransitionType.FADE,
                photoIndex = nextIdx % photoCount
            )
            current.copy(scenes = current.scenes + newScene)
        }
    }

    fun removeScene(sceneId: String) {
        _draft.update { current ->
            if (current.scenes.size <= 1) return@update current
            current.copy(scenes = current.scenes.filterNot { it.id == sceneId })
        }
    }

    fun moveScene(index: Int, delta: Int) {
        _draft.update { current ->
            val target = index + delta
            if (index !in current.scenes.indices || target !in current.scenes.indices) return@update current
            val copy = current.scenes.toMutableList()
            val item = copy.removeAt(index)
            copy.add(target, item)
            current.copy(scenes = copy)
        }
    }

    fun generateAiStoryboard(autoRenderAfter: Boolean = false) {
        val current = _draft.value
        if (current.photoPaths.isEmpty()) {
            _aiState.value = AiDirectorState.Error("Please select at least 1 product photo first.")
            return
        }
        if (current.userPrompt.isBlank()) {
            _aiState.value = AiDirectorState.Error("Please write what you want in your video (features, offer, or script).")
            return
        }

        viewModelScope.launch {
            _aiState.value = AiDirectorState.Generating
            val bitmaps = mutableListOf<android.graphics.Bitmap>()
            try {
                for (path in current.photoPaths.take(3)) {
                    repository.loadBitmapForAi(path, maxEdge = 768)?.let { bitmaps.add(it) }
                }
                if (bitmaps.isEmpty()) {
                    throw IllegalStateException("Could not load product photo for AI analysis.")
                }

                val storyboard = aiService.generateStoryboard(
                    productName = current.productName,
                    userPrompt = current.userPrompt,
                    priceOffer = current.priceOffer,
                    ctaText = current.ctaText,
                    targetDurationSec = current.targetDurationSec,
                    style = current.style,
                    language = current.language,
                    productBitmaps = bitmaps,
                    audience = current.audience,
                    productKind = current.productKind,
                    template = current.template
                )

                _draft.update { prev ->
                    val detected = storyboard.detectedAudience.takeIf { it != TargetAudience.AUTO }
                        ?: prev.resolvedAudience
                    val detectedKind = storyboard.detectedProductKind.takeIf { it != ProductKind.AUTO }
                        ?: prev.resolvedProductKind
                    val suggestedStyle = if (prev.audience == TargetAudience.AUTO && prev.template == VideoTemplate.HAUL_REVIEW) {
                        if (detected == TargetAudience.MEN) VideoStyle.MENS_EDITORIAL else VideoStyle.BOUTIQUE_HAUL
                    } else {
                        prev.style
                    }
                    prev.copy(
                        title = storyboard.title,
                        detectedAudience = detected,
                        detectedProductKind = detectedKind,
                        style = suggestedStyle,
                        scenes = storyboard.scenes
                    )
                }
                _aiState.value = AiDirectorState.Idle
                _activeTab.value = StudioTab.STORYBOARD

                if (autoRenderAfter) {
                    if (_draft.value.voiceoverEnabled) {
                        generateAllVoiceovers(renderAfter = true)
                    } else {
                        renderCurrentVideo()
                    }
                } else {
                    val voiceTag = _draft.value.activeVoiceLabel
                    _messages.tryEmit("Ready • ${_draft.value.resolvedAudience.shortLabel} • ${_draft.value.resolvedProductKind.shortLabel} • $voiceTag!")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI storyboard timed out", e)
                _aiState.value = AiDirectorState.Error(
                    "AI direction timed out. Check your connection and tap retry."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI storyboard failed", e)
                _aiState.value = AiDirectorState.Error(
                    e.localizedMessage ?: "Failed to generate AI storyboard."
                )
            } finally {
                bitmaps.forEach { runCatching { it.recycle() } }
            }
        }
    }

    fun generateAiImageForScene(sceneId: String) {
        val current = _draft.value
        val scene = current.scenes.firstOrNull { it.id == sceneId } ?: return
        val refPath = current.photoPaths.getOrNull(
            scene.photoIndex.coerceIn(0, (current.photoPaths.size - 1).coerceAtLeast(0))
        )
        if (refPath == null) {
            _aiImageState.value = AiImageGenState.Error("Please add a product photo first.")
            return
        }
        viewModelScope.launch {
            _aiImageState.value = AiImageGenState.Generating(1, 1, scene.visualRole.label)
            var refBmp: android.graphics.Bitmap? = null
            var genBmp: android.graphics.Bitmap? = null
            try {
                refBmp = repository.loadBitmapForAi(refPath, maxEdge = 1024)
                    ?: throw IllegalStateException("Could not load reference product photo.")
                genBmp = tryOnImageService.generateSceneFrame(
                    referencePhoto = refBmp,
                    productName = current.productName,
                    userDetails = listOf(current.userPrompt, scene.headline).filter { it.isNotBlank() }.joinToString(" • "),
                    audience = current.resolvedAudience,
                    productKind = current.resolvedProductKind,
                    role = scene.visualRole,
                    aspectRatio = current.aspectRatio
                )
                val savedPath = repository.saveGeneratedSceneImage(scene.id, genBmp)
                _draft.update { draftNow ->
                    draftNow.copy(
                        scenes = draftNow.scenes.map { s ->
                            if (s.id == scene.id) s.copy(generatedImagePath = savedPath) else s
                        }
                    )
                }
                _aiImageState.value = AiImageGenState.Idle
                _messages.tryEmit("AI ${scene.visualRole.label} frame created!")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI image gen failed for scene $sceneId", e)
                _aiImageState.value = AiImageGenState.Error(formatImageGenError(e))
            } finally {
                runCatching { refBmp?.recycle() }
                runCatching { genBmp?.recycle() }
            }
        }
    }

    fun generateAllHaulVisuals() {
        val current = _draft.value
        if (current.photoPaths.isEmpty() || current.scenes.isEmpty()) {
            _aiImageState.value = AiImageGenState.Error("Add a product photo and generate scenes first.")
            return
        }
        // Choose up to 4 distinct scenes needing AI visuals; reuse TRY_ON frame for CTA_OUTRO automatically
        val candidates = current.scenes.filter { scene ->
            val existing = scene.generatedImagePath
            existing.isNullOrBlank() || !File(existing).exists()
        }
        if (candidates.isEmpty()) {
            _messages.tryEmit("All scenes already have AI frames.")
            return
        }
        val toGenerate = candidates.filterIndexed { _, s ->
            !(s.visualRole == SceneVisualRole.CTA_OUTRO && current.scenes.any { it.visualRole == SceneVisualRole.TRY_ON && it.id != s.id })
        }.take(4)

        viewModelScope.launch {
            var generatedTryOnPath: String? = current.scenes
                .firstOrNull { it.visualRole == SceneVisualRole.TRY_ON && !it.generatedImagePath.isNullOrBlank() }
                ?.generatedImagePath

            try {
                toGenerate.forEachIndexed { idx, scene ->
                    _aiImageState.value = AiImageGenState.Generating(
                        currentIndex = idx + 1,
                        totalCount = toGenerate.size,
                        label = "${scene.visualRole.label} (${current.resolvedAudience.shortLabel})"
                    )
                    val refPath = current.photoPaths.getOrNull(
                        scene.photoIndex.coerceIn(0, (current.photoPaths.size - 1).coerceAtLeast(0))
                    ) ?: return@forEachIndexed
                    var refBmp: android.graphics.Bitmap? = null
                    var genBmp: android.graphics.Bitmap? = null
                    try {
                        refBmp = repository.loadBitmapForAi(refPath, maxEdge = 1024)
                            ?: throw IllegalStateException("Could not load reference product photo.")
                        genBmp = tryOnImageService.generateSceneFrame(
                            referencePhoto = refBmp,
                            productName = current.productName,
                            userDetails = listOf(current.userPrompt, scene.headline).filter { it.isNotBlank() }.joinToString(" • "),
                            audience = current.resolvedAudience,
                            productKind = current.resolvedProductKind,
                            role = scene.visualRole,
                            aspectRatio = current.aspectRatio
                        )
                        val savedPath = repository.saveGeneratedSceneImage(scene.id, genBmp)
                        if (scene.visualRole == SceneVisualRole.TRY_ON) {
                            generatedTryOnPath = savedPath
                        }
                        _draft.update { draftNow ->
                            draftNow.copy(
                                scenes = draftNow.scenes.map { s ->
                                    if (s.id == scene.id) s.copy(generatedImagePath = savedPath) else s
                                }
                            )
                        }
                    } finally {
                        runCatching { refBmp?.recycle() }
                        runCatching { genBmp?.recycle() }
                    }
                }

                // Reuse the freshly generated mirror try-on photo on the CTA Outro scene for smooth reel continuity
                val tryOnPathFinal = generatedTryOnPath
                if (!tryOnPathFinal.isNullOrBlank()) {
                    _draft.update { draftNow ->
                        draftNow.copy(
                            scenes = draftNow.scenes.map { s ->
                                if (s.visualRole == SceneVisualRole.CTA_OUTRO &&
                                    (s.generatedImagePath.isNullOrBlank() || !File(s.generatedImagePath).exists())
                                ) {
                                    s.copy(generatedImagePath = tryOnPathFinal)
                                } else {
                                    s
                                }
                            }
                        )
                    }
                }

                _aiImageState.value = AiImageGenState.Idle
                _messages.tryEmit("AI Haul visuals ready! Tap Render MP4 to export.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Batch AI haul frame gen failed", e)
                _aiImageState.value = AiImageGenState.Error(formatImageGenError(e))
            }
        }
    }

    fun clearGeneratedImageForScene(sceneId: String) {
        _draft.update { current ->
            current.copy(
                scenes = current.scenes.map { s ->
                    if (s.id == sceneId) s.copy(generatedImagePath = null) else s
                }
            )
        }
        _messages.tryEmit("Reverted scene to your original photo.")
    }

    fun generateVoiceoverForScene(sceneId: String) {
        val current = _draft.value
        val scene = current.scenes.firstOrNull { it.id == sceneId } ?: return
        val spokenText = scene.spokenScript.ifBlank { scene.narration }.ifBlank { scene.headline }
        if (spokenText.isBlank()) {
            _voiceoverState.value = VoiceoverGenState.Error("This scene has no script to speak. Tap Edit Scene first.")
            return
        }
        viewModelScope.launch {
            _voiceoverState.value = VoiceoverGenState.Generating(
                currentIndex = 1,
                totalCount = 1,
                label = "${current.activeVoiceLabel} • ${scene.visualRole.label}"
            )
            try {
                var usedFallback = false
                val pcm = try {
                    voiceoverService.synthesizeSceneVoice(
                        spokenText = spokenText,
                        resolvedAudience = current.resolvedAudience,
                        voicePersona = current.voicePersona,
                        language = current.language
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (voiceoverService.isQuotaOrRateLimitError(e)) {
                        Log.w(TAG, "Gemini TTS quota hit; switching to on-device TTS fallback", e)
                        usedFallback = true
                        deviceTtsFallback.synthesizeSceneVoice(
                            spokenText = spokenText,
                            resolvedAudience = current.resolvedAudience,
                            voicePersona = current.voicePersona,
                            language = current.language
                        )
                    } else {
                        throw e
                    }
                }
                val wavPath = repository.saveSceneVoicePcm(scene.id, pcm, BackgroundMusicSynth.SAMPLE_RATE)
                _draft.update { draftNow ->
                    draftNow.copy(
                        scenes = draftNow.scenes.map { s ->
                            if (s.id == scene.id) s.copy(voiceAudioPath = wavPath) else s
                        }
                    )
                }
                if (usedFallback) {
                    _voiceoverState.value = VoiceoverGenState.Notice(
                        "Daily cloud AI voice limit reached (10/day) — used free device voice so this scene still speaks."
                    )
                    _messages.tryEmit("Voice ready (free device voice)!")
                } else {
                    _voiceoverState.value = VoiceoverGenState.Idle
                    _messages.tryEmit("${current.activeVoiceLabel} ready for this scene!")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voiceover gen failed for scene $sceneId", e)
                _voiceoverState.value = VoiceoverGenState.Error(formatVoiceoverError(e))
            }
        }
    }

    fun generateAllVoiceovers(renderAfter: Boolean = false) {
        val current = _draft.value
        if (current.scenes.isEmpty()) {
            _voiceoverState.value = VoiceoverGenState.Error("Generate storyboard scenes first.")
            return
        }
        val missing = current.scenes.filter { scene ->
            val path = scene.voiceAudioPath
            val text = scene.spokenScript.ifBlank { scene.narration }.ifBlank { scene.headline }
            text.isNotBlank() && (path.isNullOrBlank() || !File(path).exists())
        }
        if (missing.isEmpty()) {
            if (renderAfter) {
                renderCurrentVideo()
            } else {
                _messages.tryEmit("All scene voiceovers are already ready!")
            }
            return
        }
        viewModelScope.launch {
            try {
                val lines = missing.map { s ->
                    s.spokenScript.ifBlank { s.narration }.ifBlank { s.headline }
                }
                _voiceoverState.value = VoiceoverGenState.Generating(
                    currentIndex = 1,
                    totalCount = missing.size,
                    label = "Synthesizing ${current.activeVoiceLabel} (1 batched request)…"
                )

                var usedFallback = false
                val segments = try {
                    voiceoverService.synthesizeAllScenesBatch(
                        sceneLines = lines,
                        resolvedAudience = current.resolvedAudience,
                        voicePersona = current.voicePersona,
                        language = current.language
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (voiceoverService.isQuotaOrRateLimitError(e)) {
                        Log.w(TAG, "Gemini TTS daily quota reached; synthesizing ${missing.size} scenes with free on-device voice", e)
                        usedFallback = true
                        missing.mapIndexed { idx, scene ->
                            _voiceoverState.value = VoiceoverGenState.Generating(
                                currentIndex = idx + 1,
                                totalCount = missing.size,
                                label = "Free device voice • Scene ${idx + 1}/${missing.size}"
                            )
                            deviceTtsFallback.synthesizeSceneVoice(
                                spokenText = lines[idx],
                                resolvedAudience = current.resolvedAudience,
                                voicePersona = current.voicePersona,
                                language = current.language
                            )
                        }
                    } else {
                        throw e
                    }
                }

                val pathUpdates = mutableMapOf<String, String>()
                missing.forEachIndexed { idx, scene ->
                    val pcm = segments.getOrNull(idx) ?: ShortArray(0)
                    if (pcm.isNotEmpty()) {
                        val wavPath = repository.saveSceneVoicePcm(scene.id, pcm, BackgroundMusicSynth.SAMPLE_RATE)
                        pathUpdates[scene.id] = wavPath
                    }
                }
                if (pathUpdates.isNotEmpty()) {
                    _draft.update { draftNow ->
                        draftNow.copy(
                            scenes = draftNow.scenes.map { s ->
                                pathUpdates[s.id]?.let { s.copy(voiceAudioPath = it) } ?: s
                            }
                        )
                    }
                }

                if (usedFallback) {
                    _voiceoverState.value = VoiceoverGenState.Notice(
                        "Daily cloud AI voice limit reached (10/day) — switched to free device voice so every scene speaks inside your MP4!"
                    )
                } else {
                    _voiceoverState.value = VoiceoverGenState.Idle
                }

                if (renderAfter) {
                    renderCurrentVideo()
                } else if (usedFallback) {
                    _messages.tryEmit("All scenes ready with free device voice! Tap Render MP4.")
                } else {
                    _messages.tryEmit("${current.activeVoiceLabel} ready for all scenes! Tap Render MP4.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Batch voiceover gen failed", e)
                _voiceoverState.value = VoiceoverGenState.Error(formatVoiceoverError(e))
            }
        }
    }

    private fun formatVoiceoverError(e: Exception): String {
        val raw = e.localizedMessage ?: e.message ?: "Failed to generate voiceover."
        val lower = raw.lowercase()
        return when {
            "app check" in lower ->
                "App Check token rejected. Register this phone's debug token in Firebase Console → App Check."
            "quota" in lower || "429" in lower || "resource_exhausted" in lower ->
                "Daily AI voice limit reached (10/day on Free Tier). Wait for reset or check that your phone's Text-to-Speech language pack is installed."
            "timeout" in lower ->
                "Voice generation timed out. Check your internet connection and tap retry."
            raw.length > 180 ->
                raw.substringBefore("For more information").substringBefore("https://").trim().take(160)
            else -> raw
        }
    }

    private fun formatImageGenError(e: Exception): String {
        val raw = e.localizedMessage ?: e.message ?: "Failed to generate AI human demo photo."
        val lower = raw.lowercase()
        return when {
            "billing" in lower || "blaze" in lower || "tier" in lower || "not enabled" in lower || "quota" in lower || "429" in lower ->
                "AI human try-on photos (wearing / pinning / using) require Firebase Blaze billing on this project. You can also upload a photo of a person wearing or holding the item directly — and AdClip Studio will animate & explain it full-screen!"
            "app check" in lower ->
                "App Check token rejected. Register this phone's debug token in Firebase Console → App Check."
            raw.length > 180 ->
                raw.substringBefore("For more information").substringBefore("https://").trim().take(160)
            else -> raw
        }
    }

    fun renderCurrentVideo() {
        val current = _draft.value
        if (current.photoPaths.isEmpty() || current.scenes.isEmpty()) {
            _renderState.value = RenderState.Error("Add a product photo and storyboard scenes first.")
            return
        }
        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            _renderState.value = RenderState.Rendering(
                RenderProgressUpdate("Preparing video renderer…", 0.02f, 0, current.scenes.size)
            )
            try {
                val projectToRender = VideoProject(
                    id = current.id,
                    title = current.title.ifBlank { current.productName.ifBlank { "Product Promo" } },
                    productName = current.productName,
                    userPrompt = current.userPrompt,
                    priceOffer = current.priceOffer,
                    ctaText = current.ctaText,
                    targetDurationSec = current.scenes.sumOf { it.durationSec }.coerceIn(10, 60),
                    aspectRatio = current.aspectRatio,
                    style = current.style,
                    musicMood = current.musicMood,
                    musicVolume = current.musicVolume,
                    language = current.language,
                    audience = current.resolvedAudience,
                    productKind = current.resolvedProductKind,
                    voicePersona = current.voicePersona,
                    voiceoverEnabled = current.voiceoverEnabled,
                    template = current.template,
                    photoPaths = current.photoPaths,
                    scenes = current.scenes,
                    createdAtMs = System.currentTimeMillis()
                )

                val result = renderer.renderVideo(projectToRender) { progress ->
                    _renderState.value = RenderState.Rendering(progress)
                }

                val savedProject = projectToRender.copy(
                    targetDurationSec = result.actualDurationSec,
                    videoPath = result.videoFile.absolutePath,
                    thumbnailPath = result.thumbnailFile.absolutePath
                )
                val updatedList = repository.upsertProject(savedProject)
                _projects.value = updatedList
                _draft.update {
                    it.copy(
                        existingVideoPath = savedProject.videoPath,
                        existingThumbPath = savedProject.thumbnailPath
                    )
                }
                _renderState.value = RenderState.Completed(savedProject)
                _messages.tryEmit("Your full-screen ${result.actualDurationSec}s MP4 video is ready!")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "MP4 render failed", e)
                _renderState.value = RenderState.Error(
                    e.localizedMessage ?: "Video encoding failed on this device."
                )
            }
        }
    }

    fun saveToGallery(project: VideoProject) {
        val path = project.videoPath ?: return
        viewModelScope.launch {
            MediaExportHelper.saveVideoToGallery(getApplication(), path, project.title)
                .onSuccess { msg -> _messages.tryEmit(msg) }
                .onFailure { err -> _messages.tryEmit(err.localizedMessage ?: "Failed to save to Gallery.") }
        }
    }

    fun shareProject(project: VideoProject) {
        val path = project.videoPath ?: return
        try {
            MediaExportHelper.shareVideo(getApplication(), path, project.title)
        } catch (e: Exception) {
            Log.e(TAG, "Share failed", e)
            _messages.tryEmit("Could not open share sheet.")
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            if (_playingProject.value?.id == projectId) {
                _playingProject.value = null
            }
            _projects.value = repository.deleteProject(projectId)
            _messages.tryEmit("Video deleted.")
        }
    }

    fun clearAllProjects() {
        viewModelScope.launch {
            _playingProject.value = null
            _projects.value = repository.clearAllProjects()
            _messages.tryEmit("All saved videos cleared.")
        }
    }
}
