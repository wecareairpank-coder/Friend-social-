package com.example.ui.screens

import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.MotionType
import com.example.data.MusicMood
import com.example.data.SceneVisualRole
import com.example.data.TargetAudience
import com.example.data.TransitionType
import com.example.data.VideoProject
import com.example.data.VideoScene
import com.example.data.VideoTemplate
import com.example.data.VoicePersona
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CoralFlame
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RosePulse
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.viewmodel.AiImageGenState
import com.example.ui.viewmodel.RenderState
import com.example.ui.viewmodel.StudioDraft
import com.example.ui.viewmodel.VoiceoverGenState
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

@Composable
fun StoryboardEditorScreen(
    draft: StudioDraft,
    renderState: RenderState,
    aiImageState: AiImageGenState,
    voiceoverState: VoiceoverGenState,
    onUpdateScene: (VideoScene) -> Unit,
    onAddScene: () -> Unit,
    onRemoveScene: (String) -> Unit,
    onMoveScene: (Int, Int) -> Unit,
    onMusicVolumeChange: (Float) -> Unit,
    onVoicePersonaChange: (VoicePersona) -> Unit,
    onVoiceoverEnabledChange: (Boolean) -> Unit,
    onGenerateAllVoiceovers: () -> Unit,
    onGenerateVoiceoverForScene: (String) -> Unit,
    onDismissVoiceoverError: () -> Unit,
    onRenderVideo: () -> Unit,
    onCancelRender: () -> Unit,
    onDismissRenderState: () -> Unit,
    onOpenPlayer: (VideoProject) -> Unit,
    onGoToCreate: () -> Unit,
    onRegenerateAi: () -> Unit,
    onGenerateAllHaulVisuals: () -> Unit,
    onGenerateAiImageForScene: (String) -> Unit,
    onClearGeneratedImage: (String) -> Unit,
    onDismissAiImageError: () -> Unit
) {
    val context = LocalContext.current
    var editingScene by remember { mutableStateOf<VideoScene?>(null) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var previewSceneIndex by remember { mutableIntStateOf(0) }
    var voicePreviewEnabled by remember { mutableStateOf(true) }
    var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instance?.language = Locale.getDefault()
                ttsReady = true
            }
        }
        instance
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                activePlayer?.stop()
                activePlayer?.release()
                activePlayer = null
            }
            runCatching {
                tts.stop()
                tts.shutdown()
            }
        }
    }

    LaunchedEffect(isPreviewPlaying, previewSceneIndex, draft.scenes, voicePreviewEnabled) {
        runCatching {
            activePlayer?.stop()
            activePlayer?.release()
            activePlayer = null
        }
        if (!isPreviewPlaying || draft.scenes.isEmpty()) {
            runCatching { tts.stop() }
            return@LaunchedEffect
        }
        val safeIdx = previewSceneIndex.coerceIn(0, draft.scenes.lastIndex)
        val scene = draft.scenes[safeIdx]
        var waitMs = scene.durationSec.coerceAtLeast(2) * 1000L

        val wavPath = scene.voiceAudioPath?.takeIf { File(it).exists() }
        if (voicePreviewEnabled && wavPath != null) {
            runCatching { tts.stop() }
            val mp = runCatching {
                MediaPlayer().apply {
                    setDataSource(wavPath)
                    prepare()
                    val durMs = duration.toLong()
                    if (durMs > waitMs) waitMs = durMs + 300L
                    start()
                }
            }.getOrNull()
            activePlayer = mp
        } else if (voicePreviewEnabled && ttsReady) {
            val previewText = scene.spokenScript.ifBlank { scene.narration }
            if (previewText.isNotBlank()) {
                runCatching {
                    tts.speak(previewText, TextToSpeech.QUEUE_FLUSH, null, scene.id)
                }
            }
        }

        delay(waitMs)
        runCatching {
            activePlayer?.stop()
            activePlayer?.release()
            activePlayer = null
        }
        if (safeIdx < draft.scenes.lastIndex) {
            previewSceneIndex = safeIdx + 1
        } else {
            previewSceneIndex = 0
            isPreviewPlaying = false
        }
    }

    if (draft.scenes.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = StudioSurface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, StudioOutline.copy(alpha = 0.6f)),
                modifier = Modifier.widthIn(max = 420.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(28.dp)
                ) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = CoralFlame,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("No Storyboard Yet", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Pick a product photo and describe your video in Studio to generate a 20–30 second storyboard.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = onGoToCreate,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Go to Studio")
                    }
                }
            }
        }
        return
    }

    val safePreviewIdx = previewSceneIndex.coerceIn(0, draft.scenes.lastIndex)
    val activePreviewScene = draft.scenes[safePreviewIdx]
    val activeAiPath = activePreviewScene.generatedImagePath?.takeIf { File(it).exists() }
    val previewPhotoPath = activeAiPath ?: draft.photoPaths.getOrNull(
        activePreviewScene.photoIndex.coerceIn(0, (draft.photoPaths.size - 1).coerceAtLeast(0))
    )
    val isHaulMode = draft.template == VideoTemplate.HAUL_REVIEW || draft.style.usesBoutiqueBackdrop
    val isPreviewFirst = safePreviewIdx == 0 || activePreviewScene.visualRole == SceneVisualRole.UNBOXING
    val isPreviewLast = safePreviewIdx == draft.scenes.lastIndex || activePreviewScene.visualRole == SceneVisualRole.CTA_OUTRO

    val animatedScale by animateFloatAsState(
        targetValue = if (isPreviewPlaying) 1.07f else 1.0f,
        animationSpec = tween(durationMillis = activePreviewScene.durationSec * 850),
        label = "previewZoom"
    )

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = draft.title.ifBlank { draft.productName.ifBlank { "Storyboard" } },
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${draft.resolvedAudience.shortLabel} • ${draft.resolvedProductKind.shortLabel} • ${draft.activeVoiceLabel} • ${draft.scenes.size} scenes",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedButton(
                        onClick = onRegenerateAi,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Redo AI")
                    }
                }
            }

            // Live Interactive Preview Box
            item {
                Surface(
                    color = Color(draft.style.bgBottomHex),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, Color(draft.style.accentHex).copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(4f / 3.8f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(draft.style.bgTopHex), Color(draft.style.bgBottomHex))
                                    )
                                )
                        ) {
                            if (isHaulMode) {
                                AsyncImage(
                                    model = R.drawable.img_boutique_backdrop,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Color(draft.style.bgTopHex).copy(
                                                alpha = if (draft.style.isLight) 0.42f else 0.72f
                                            )
                                        )
                                )
                            }
                            if (previewPhotoPath != null) {
                                AsyncImage(
                                    model = File(previewPhotoPath),
                                    contentDescription = "Preview scene photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            scaleX = animatedScale
                                            scaleY = animatedScale
                                        }
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.Black.copy(alpha = if (isHaulMode && isPreviewFirst) 0.36f else 0.18f),
                                                Color.Black.copy(alpha = 0.68f)
                                            )
                                        )
                                    )
                            )

                            // Segmented top progress indicators
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .align(Alignment.TopCenter)
                            ) {
                                draft.scenes.forEachIndexed { idx, _ ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(
                                                when {
                                                    idx < safePreviewIdx -> Color(draft.style.accentHex)
                                                    idx == safePreviewIdx -> Color.White
                                                    else -> Color.White.copy(alpha = 0.3f)
                                                }
                                            )
                                    )
                                }
                            }

                            // Role pill in top-right corner of preview
                            Surface(
                                color = Color.Black.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(end = 12.dp, top = 24.dp)
                            ) {
                                Text(
                                    text = if (activeAiPath != null) "AI ${activePreviewScene.visualRole.label}" else activePreviewScene.visualRole.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (activeAiPath != null) AmberGold else Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }

                            if (activePreviewScene.badge.isNotBlank() && !(isHaulMode && isPreviewFirst)) {
                                Surface(
                                    color = Color(draft.style.accentHex),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(start = 12.dp, top = 24.dp)
                                ) {
                                    Text(
                                        text = activePreviewScene.badge.uppercase(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (draft.style.isLight) Color.White else StudioObsidian,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            // Top haul header on Scene 1 / Unboxing
                            if (isHaulMode && isPreviewFirst) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 24.dp, start = 16.dp, end = 16.dp)
                                ) {
                                    Text(
                                        text = activePreviewScene.headline.ifBlank { "Top Picks" },
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                        color = Color.White,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            ) {
                                if (isHaulMode && isPreviewLast && draft.ctaText.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.5.dp, Color.White),
                                        color = Color.Transparent,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(Color(draft.style.accentHex), Color(draft.style.secondaryHex))
                                                )
                                            )
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                                        ) {
                                            if (draft.resolvedAudience != TargetAudience.MEN) {
                                                Icon(
                                                    Icons.Default.Favorite,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                            }
                                            Text(
                                                text = draft.ctaText,
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                } else {
                                    if (!(isHaulMode && isPreviewFirst)) {
                                        Text(
                                            text = activePreviewScene.headline,
                                            style = MaterialTheme.typography.titleLarge,
                                            color = Color.White,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (activePreviewScene.subtitle.isNotBlank()) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = activePreviewScene.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.90f),
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    if (isPreviewPlaying) {
                                        isPreviewPlaying = false
                                    } else {
                                        previewSceneIndex = 0
                                        isPreviewPlaying = true
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("preview_storyboard_button")
                            ) {
                                Icon(
                                    if (isPreviewPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPreviewPlaying) "Stop Preview" else "Preview Scenes")
                            }

                            IconButton(
                                onClick = { voicePreviewEnabled = !voicePreviewEnabled },
                                modifier = Modifier.testTag("toggle_tts_preview_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RecordVoiceOver,
                                    contentDescription = "Toggle voiceover preview",
                                    tint = if (voicePreviewEnabled) AmberGold else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Music Volume
            if (draft.musicMood != MusicMood.SILENT) {
                item {
                    Surface(
                        color = StudioSurface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, StudioOutline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = if (draft.musicVolume > 0.05f) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                                contentDescription = "Music volume",
                                tint = CoralFlame
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = draft.musicMood.label,
                                style = MaterialTheme.typography.labelMedium
                            )
                            Slider(
                                value = draft.musicVolume,
                                onValueChange = onMusicVolumeChange,
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = CoralFlame,
                                    activeTrackColor = CoralFlame
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 8.dp)
                            )
                            Text(
                                text = "${(draft.musicVolume * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Prominent AI Human Model / Wearing & Using Demo Card (right below Preview!)
            item {
                val aiGenBusy = aiImageState is AiImageGenState.Generating
                val humanReady = draft.aiFrameCount
                Surface(
                    color = StudioSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.2.dp, AmberGold.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = AmberGold, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "AI Human Demo • Wear, Pin & Use (${draft.resolvedProductKind.shortLabel})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = "$humanReady/${draft.scenes.size} AI human demo frames ready",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (humanReady > 0) EmeraldSuccess else AmberGold
                                )
                            }
                        }
                        Text(
                            text = "Creates photorealistic frames of a human wearing your dress/jacket, holding & pinning details, wearing shoes on feet, or using your gadget. (Requires Firebase Blaze billing; or upload a real person photo in Studio.)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (aiImageState is AiImageGenState.Error) {
                            Surface(
                                color = AmberGold.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Text(
                                        text = aiImageState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AmberGold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = onDismissAiImageError) {
                                        Text("OK", color = AmberGold)
                                    }
                                }
                            }
                        }
                        Button(
                            enabled = !aiGenBusy,
                            onClick = onGenerateAllHaulVisuals,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmberGold,
                                contentColor = StudioObsidian
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("generate_ai_haul_frames_button")
                        ) {
                            if (aiGenBusy) {
                                CircularProgressIndicator(
                                    color = StudioObsidian,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Creating Human Demo…", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (humanReady == draft.scenes.size && draft.scenes.isNotEmpty()) {
                                        "AI Human Demo Frames Ready"
                                    } else {
                                        "Generate AI Human Demo Frames"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // AI Advisor Voiceover Card (1 batched call + automatic free device voice fallback!)
            item {
                val voiceBusy = voiceoverState is VoiceoverGenState.Generating
                val voiceReadyCount = draft.voiceReadyCount
                Surface(
                    color = StudioSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, CoralFlame.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Default.RecordVoiceOver,
                                contentDescription = null,
                                tint = CoralFlame,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${draft.activeVoiceLabel} (In MP4)",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = "$voiceReadyCount/${draft.scenes.size} scenes voice ready • ${draft.language.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (voiceReadyCount == draft.scenes.size && draft.scenes.isNotEmpty()) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = draft.voiceoverEnabled,
                                onCheckedChange = onVoiceoverEnabledChange,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = CoralFlame
                                ),
                                modifier = Modifier.testTag("storyboard_voiceover_switch")
                            )
                        }

                        if (draft.voiceoverEnabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                VoicePersona.entries.forEach { persona ->
                                    val selected = draft.voicePersona == persona
                                    Surface(
                                        color = if (selected) CoralFlame.copy(alpha = 0.22f) else StudioSurfaceElevated,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(
                                            if (selected) 1.5.dp else 1.dp,
                                            if (selected) CoralFlame else StudioOutline
                                        ),
                                        onClick = { onVoicePersonaChange(persona) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("editor_voice_${persona.name.lowercase()}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                            Text(
                                                text = persona.shortLabel,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = if (selected) CoralFlame else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            if (voiceoverState is VoiceoverGenState.Notice) {
                                Surface(
                                    color = AmberGold.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        modifier = Modifier.padding(10.dp)
                                    ) {
                                        Text(
                                            text = voiceoverState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AmberGold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = onDismissVoiceoverError) {
                                            Text("OK", color = AmberGold)
                                        }
                                    }
                                }
                            }

                            if (voiceoverState is VoiceoverGenState.Error) {
                                Surface(
                                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        modifier = Modifier.padding(10.dp)
                                    ) {
                                        Text(
                                            text = voiceoverState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = onDismissVoiceoverError) {
                                            Text("OK")
                                        }
                                    }
                                }
                            }

                            Button(
                                enabled = !voiceBusy,
                                onClick = onGenerateAllVoiceovers,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = CoralFlame),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("generate_all_voiceovers_button")
                            ) {
                                if (voiceBusy) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Generating Advisor Voice…", maxLines = 1)
                                } else {
                                    Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (voiceReadyCount == draft.scenes.size && draft.scenes.isNotEmpty()) {
                                            "All Advisor Voices Ready"
                                        } else {
                                            "Generate Voiceover (All Scenes)"
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Scene Cards
            itemsIndexed(draft.scenes, key = { _, s -> s.id }) { index, scene ->
                val sceneAiPath = scene.generatedImagePath?.takeIf { File(it).exists() }
                val photoPath = sceneAiPath ?: draft.photoPaths.getOrNull(
                    scene.photoIndex.coerceIn(0, (draft.photoPaths.size - 1).coerceAtLeast(0))
                )
                val isSelectedPreview = index == safePreviewIdx
                Surface(
                    color = StudioSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(
                        if (isSelectedPreview) 1.5.dp else 1.dp,
                        if (isSelectedPreview) CoralFlame else StudioOutline.copy(alpha = 0.55f)
                    ),
                    onClick = { previewSceneIndex = index },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scene_card_$index")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        if (photoPath != null) {
                            Box(modifier = Modifier.size(64.dp)) {
                                AsyncImage(
                                    model = File(photoPath),
                                    contentDescription = "Scene ${index + 1} thumbnail",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                if (sceneAiPath != null) {
                                    Surface(
                                        color = AmberGold,
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(3.dp)
                                    ) {
                                        Text(
                                            text = "AI",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                                            color = StudioObsidian,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = "S${index + 1} • ${scene.durationSec}s",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = AmberGold
                                )
                                Surface(
                                    color = CoralFlame.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = scene.motion.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CoralFlame,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                val hasVoice = !scene.voiceAudioPath.isNullOrBlank() && File(scene.voiceAudioPath).exists()
                                if (hasVoice) {
                                    Surface(
                                        color = EmeraldSuccess.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "Voice",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = EmeraldSuccess,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = scene.headline.ifBlank { "(No headline)" },
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (scene.pinLabel.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        Icons.Default.PushPin,
                                        contentDescription = null,
                                        tint = AmberGold,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = scene.pinLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberGold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (scene.subtitle.isNotBlank()) {
                                Text(
                                    text = scene.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Row {
                                IconButton(
                                    enabled = voiceoverState !is VoiceoverGenState.Generating,
                                    onClick = { onGenerateVoiceoverForScene(scene.id) },
                                    modifier = Modifier.testTag("generate_scene_voice_$index")
                                ) {
                                    val hasVoice = !scene.voiceAudioPath.isNullOrBlank() && File(scene.voiceAudioPath).exists()
                                    Icon(
                                        Icons.Default.RecordVoiceOver,
                                        contentDescription = "Generate advisor voice for scene ${index + 1}",
                                        tint = if (hasVoice) EmeraldSuccess else CoralFlame,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    enabled = aiImageState !is AiImageGenState.Generating,
                                    onClick = { onGenerateAiImageForScene(scene.id) },
                                    modifier = Modifier.testTag("generate_scene_ai_$index")
                                ) {
                                    Icon(
                                        Icons.Default.AutoAwesome,
                                        contentDescription = "Generate AI frame for scene ${index + 1}",
                                        tint = AmberGold,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { editingScene = scene },
                                    modifier = Modifier.testTag("edit_scene_$index")
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit scene", modifier = Modifier.size(18.dp))
                                }
                            }
                            Row {
                                IconButton(
                                    enabled = index > 0,
                                    onClick = { onMoveScene(index, -1) }
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                                }
                                if (draft.scenes.size > 1) {
                                    IconButton(
                                        onClick = { onRemoveScene(scene.id) },
                                        modifier = Modifier.testTag("delete_scene_$index")
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Delete scene",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    enabled = index < draft.scenes.lastIndex,
                                    onClick = { onMoveScene(index, 1) }
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = onAddScene,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("add_scene_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Scene")
                }
            }

            // Render Primary CTA
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.horizontalGradient(listOf(CoralFlame, RosePulse)))
                        .clickable { onRenderVideo() }
                        .testTag("render_mp4_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.MovieCreation, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Render Full-Screen MP4",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    // Scene editor dialog
    editingScene?.let { target ->
        EditSceneDialog(
            scene = target,
            photoCount = draft.photoPaths.size.coerceAtLeast(1),
            onDismiss = { editingScene = null },
            onClearGeneratedImage = {
                onClearGeneratedImage(target.id)
                editingScene = target.copy(generatedImagePath = null)
            },
            onSave = { updated ->
                onUpdateScene(updated)
                editingScene = null
            }
        )
    }

    // AI Voiceover Generation Progress Dialog
    if (voiceoverState is VoiceoverGenState.Generating) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Recording AI Advisor Voice…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = voiceoverState.label,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    LinearProgressIndicator(
                        color = CoralFlame,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = "Synthesizing spoken audio (${voiceoverState.currentIndex}/${voiceoverState.totalCount}) to mix inside your MP4…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = { }
        )
    }

    // AI Try-On / Unboxing Image Generation Progress Dialog
    if (aiImageState is AiImageGenState.Generating) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Creating AI Haul Frame…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Frame ${aiImageState.currentIndex}/${aiImageState.totalCount}: ${aiImageState.label}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    LinearProgressIndicator(
                        color = AmberGold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = "Keeping your exact dress / product colors & details…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = { }
        )
    }

    // Render progress / completion / error dialog
    when (renderState) {
        is RenderState.Rendering -> {
            val u = renderState.update
            AlertDialog(
                onDismissRequest = { },
                title = { Text("Creating Your Video…") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(u.phase, style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(
                            progress = { u.fraction.coerceIn(0f, 1f) },
                            color = CoralFlame,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = "${(u.fraction * 100f).toInt().coerceIn(0, 100)}%",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = CoralFlame
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = onCancelRender) {
                        Text("Cancel")
                    }
                }
            )
        }
        is RenderState.Completed -> {
            AlertDialog(
                onDismissRequest = onDismissRenderState,
                icon = {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = EmeraldSuccess,
                        modifier = Modifier.size(34.dp)
                    )
                },
                title = { Text("Video Ready!") },
                text = {
                    Text("Your ${renderState.project.targetDurationSec}-second full-screen MP4 video (synced with voiceover) has been saved to your Library.")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onDismissRenderState()
                            onOpenPlayer(renderState.project)
                        },
                        modifier = Modifier.testTag("watch_rendered_video_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Watch Now")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismissRenderState) {
                        Text("Later")
                    }
                }
            )
        }
        is RenderState.Error -> {
            AlertDialog(
                onDismissRequest = onDismissRenderState,
                title = { Text("Render Failed") },
                text = { Text(renderState.message, color = MaterialTheme.colorScheme.error) },
                confirmButton = {
                    Button(onClick = onDismissRenderState) {
                        Text("OK")
                    }
                }
            )
        }
        RenderState.Idle -> Unit
    }
}

@Composable
private fun EditSceneDialog(
    scene: VideoScene,
    photoCount: Int,
    onDismiss: () -> Unit,
    onClearGeneratedImage: () -> Unit,
    onSave: (VideoScene) -> Unit
) {
    var headline by remember(scene.id) { mutableStateOf(scene.headline) }
    var subtitle by remember(scene.id) { mutableStateOf(scene.subtitle) }
    var badge by remember(scene.id) { mutableStateOf(scene.badge) }
    var pinLabel by remember(scene.id) { mutableStateOf(scene.pinLabel) }
    var narration by remember(scene.id) { mutableStateOf(scene.narration) }
    var spokenScript by remember(scene.id) { mutableStateOf(scene.spokenScript.ifBlank { scene.narration }) }
    var durationSec by remember(scene.id) { mutableIntStateOf(scene.durationSec) }
    var motion by remember(scene.id) { mutableStateOf(scene.motion) }
    var transition by remember(scene.id) { mutableStateOf(scene.transition) }
    var visualRole by remember(scene.id) { mutableStateOf(scene.visualRole) }
    var photoIndex by remember(scene.id) { mutableIntStateOf(scene.photoIndex.coerceIn(0, photoCount - 1)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Scene") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                if (!scene.generatedImagePath.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onClearGeneratedImage,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Use Original Uploaded Photo")
                    }
                }
                OutlinedTextField(
                    value = headline,
                    onValueChange = { headline = it },
                    label = { Text("Headline") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text("Subtitle / Caption") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = badge,
                    onValueChange = { badge = it },
                    label = { Text("Promo Badge (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pinLabel,
                    onValueChange = { pinLabel = it },
                    label = { Text("Pin Callout Label (e.g. Soft Cotton)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = spokenScript,
                    onValueChange = { spokenScript = it },
                    label = { Text("Spoken Advisor Script (In MP4 Voice)") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = narration,
                    onValueChange = { narration = it },
                    label = { Text("Caption / Narration Note") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Duration: ${durationSec}s", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { if (durationSec > 2) durationSec-- }) { Text("−") }
                    TextButton(onClick = { if (durationSec < 12) durationSec++ }) { Text("+") }
                }

                Text("Scene Role", style = MaterialTheme.typography.labelMedium)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    SceneVisualRole.entries.forEach { role ->
                        FilterChip(
                            selected = visualRole == role,
                            onClick = { visualRole = role },
                            label = { Text(role.label) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }

                if (photoCount > 1) {
                    Text("Product Photo", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (i in 0 until photoCount) {
                            FilterChip(
                                selected = photoIndex == i,
                                onClick = { photoIndex = i },
                                label = { Text("Photo ${i + 1}") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CoralFlame.copy(alpha = 0.22f),
                                    selectedLabelColor = CoralFlame
                                ),
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }

                Text("Camera Motion", style = MaterialTheme.typography.labelMedium)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    MotionType.entries.forEach { m ->
                        FilterChip(
                            selected = motion == m,
                            onClick = { motion = m },
                            label = { Text(m.label) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }

                Text("Transition", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TransitionType.entries.forEach { t ->
                        FilterChip(
                            selected = transition == t,
                            onClick = { transition = t },
                            label = { Text(t.label) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        scene.copy(
                            headline = headline.trim(),
                            subtitle = subtitle.trim(),
                            badge = badge.trim(),
                            pinLabel = pinLabel.trim(),
                            narration = narration.trim(),
                            spokenScript = spokenScript.trim(),
                            durationSec = durationSec,
                            motion = motion,
                            transition = transition,
                            visualRole = visualRole,
                            photoIndex = photoIndex
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = CoralFlame)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
