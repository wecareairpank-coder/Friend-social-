package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.findActivity
import com.example.data.UserProfile
import com.example.media.BuiltInMusicLibrary
import com.example.media.BuiltInMusicPicker
import com.example.media.BuiltInMusicPlayer
import com.example.media.CameraFilters
import com.example.media.MediaLimits
import com.example.media.VideoMetadata
import com.example.media.VideoPlayerSurface
import com.example.media.copyVideoUriToAppStorage
import com.example.media.extractVideoMetadata
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ObsidianBg
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

@Composable
fun CameraScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    openGalleryInitially: Boolean = false,
    forStatus: Boolean = false,
    initialMusicTrack: String = "",
    initialMusicSourceReelId: String = "",
    onBack: () -> Unit,
    onPublished: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var rearTorchOn by remember { mutableStateOf(false) }
    var selfieLightOn by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableLongStateOf(0L) }
    var inPreviewMode by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var videoCaptureRef by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var currentOutputFile by remember { mutableStateOf<File?>(null) }
    var videoMeta by remember { mutableStateOf<VideoMetadata?>(null) }
    var processingMedia by remember { mutableStateOf(false) }

    var caption by remember { mutableStateOf("") }
    var hashtags by remember { mutableStateOf("#friendsocial #reels") }
    var overlayText by remember { mutableStateOf("") }
    var externalVideoUrl by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("Original") }
    var filterIntensity by remember { mutableFloatStateOf(0.85f) }
    var showFilterDrawer by remember { mutableStateOf(true) }
    val sharedMusic by vm.sharedMusic.collectAsStateWithLifecycle()
    var selectedMusic by remember(initialMusicTrack) {
        mutableStateOf(initialMusicTrack.ifBlank { BuiltInMusicLibrary.ORIGINAL_SOUND })
    }
    var selectedSourceReelId by remember(initialMusicSourceReelId) {
        mutableStateOf(initialMusicSourceReelId)
    }
    var previewingTrack by remember { mutableStateOf<String?>(null) }
    val musicPlayer = remember { BuiltInMusicPlayer(context) }
    var selectedSpeed by remember { mutableStateOf("1.0x") }
    var trimStartSec by remember { mutableFloatStateOf(0f) }
    var trimEndSec by remember { mutableFloatStateOf(0f) }
    var previewMuted by remember { mutableStateOf(false) }
    var publishing by remember { mutableStateOf(false) }
    var uploadProgress by remember { mutableFloatStateOf(0f) }

    DisposableEffect(Unit) {
        onDispose { musicPlayer.stop() }
    }

    val isFrontCamera = lensFacing == CameraSelector.LENS_FACING_FRONT

    // Restore window brightness when leaving camera or turning off selfie light
    DisposableEffect(isFrontCamera, selfieLightOn, inPreviewMode) {
        val window = context.findActivity()?.window
        val lp = window?.attributes
        if (lp != null) {
            if (!inPreviewMode && isFrontCamera && selfieLightOn) {
                lp.screenBrightness = 1.0f
                window.attributes = lp
            } else {
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
        }
        onDispose {
            val w = context.findActivity()?.window
            val attr = w?.attributes
            if (attr != null && attr.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                attr.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = attr
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasCameraPermission = result[Manifest.permission.CAMERA] == true
        hasAudioPermission = result[Manifest.permission.RECORD_AUDIO] == true
    }

    // Zero-permission Android Photo/Video Picker for Gallery Reels
    val galleryVideoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            processingMedia = true
            scope.launch {
                try {
                    val copied = copyVideoUriToAppStorage(context, uri)
                    val meta = extractVideoMetadata(copied)
                    currentOutputFile = copied
                    videoMeta = meta
                    trimStartSec = 0f
                    trimEndSec = meta.durationSec.toFloat()
                    elapsedSec = meta.durationSec
                    inPreviewMode = true
                } catch (e: Exception) {
                    vm.emitMessage(e.localizedMessage ?: "Failed to load video from gallery")
                } finally {
                    processingMedia = false
                }
            }
        }
    }

    LaunchedEffect(openGalleryInitially) {
        if (openGalleryInitially) {
            galleryVideoLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
            )
        }
    }

    // Stop active recording safely and open preview with real video
    fun stopActiveRecording() {
        val rec = activeRecording
        if (rec != null) {
            rec.stop()
            activeRecording = null
        }
        recording = false
    }

    // Bind CameraX cleanly only when permission, lensFacing, or previewView changes
    LaunchedEffect(hasCameraPermission, lensFacing, previewViewRef, inPreviewMode) {
        val pv = previewViewRef
        if (!hasCameraPermission || pv == null || inPreviewMode) return@LaunchedEffect

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                val desiredSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                if (!cameraProvider.hasCamera(desiredSelector)) {
                    cameraError = if (isFrontCamera) "Front selfie camera not available on this device." else "Back camera not available."
                    // Revert safely if requested lens missing
                    val fallback = if (isFrontCamera) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                    if (cameraProvider.hasCamera(fallback)) {
                        lensFacing = if (isFrontCamera) CameraSelector.LENS_FACING_BACK else CameraSelector.LENS_FACING_FRONT
                    }
                    return@addListener
                }
                cameraError = null

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = pv.surfaceProvider
                }

                // SD vertical recorder produces compact MP4s ideal for cross-device Reel upload
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.SD))
                    .build()
                val videoCapture = VideoCapture.withOutput(recorder)

                cameraProvider.unbindAll()
                val boundCamera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    desiredSelector,
                    preview,
                    videoCapture
                )
                cameraRef = boundCamera
                videoCaptureRef = videoCapture

                // CRITICAL: NEVER enable hardware torch on front camera!
                if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                    rearTorchOn = false
                    if (boundCamera.cameraInfo.hasFlashUnit()) {
                        boundCamera.cameraControl.enableTorch(false)
                    }
                } else {
                    selfieLightOn = false
                    if (boundCamera.cameraInfo.hasFlashUnit()) {
                        boundCamera.cameraControl.enableTorch(rearTorchOn)
                    } else {
                        rearTorchOn = false
                    }
                }
            } catch (e: Exception) {
                cameraError = "Unable to start camera: ${e.localizedMessage ?: "unknown error"}"
            }
        }, ContextCompat.getMainExecutor(context))
    }

    // Apply rear torch toggle directly without rebinding the camera!
    LaunchedEffect(rearTorchOn, cameraRef, lensFacing) {
        val cam = cameraRef ?: return@LaunchedEffect
        if (lensFacing == CameraSelector.LENS_FACING_BACK && cam.cameraInfo.hasFlashUnit()) {
            try {
                cam.cameraControl.enableTorch(rearTorchOn)
            } catch (_: Exception) {
            }
        } else if (cam.cameraInfo.hasFlashUnit()) {
            try {
                cam.cameraControl.enableTorch(false)
            } catch (_: Exception) {
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                activeRecording?.stop()
            } catch (_: Exception) {
            }
            try {
                if (cameraRef?.cameraInfo?.hasFlashUnit() == true) {
                    cameraRef?.cameraControl?.enableTorch(false)
                }
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(recording) {
        if (recording) {
            elapsedSec = 0L
            while (recording && elapsedSec < 60L) {
                delay(1000L)
                elapsedSec++
            }
            if (elapsedSec >= 60L && recording) {
                stopActiveRecording()
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startRealRecording() {
        val vc = videoCaptureRef
        if (vc == null) {
            vm.emitMessage("Camera is still initializing. Please try again.")
            return
        }
        val dir = File(context.filesDir, "reels").apply { mkdirs() }
        val file = File(dir, "reel_${UUID.randomUUID()}.mp4")
        val outputOptions = FileOutputOptions.Builder(file).build()
        var pending = vc.output.prepareRecording(context, outputOptions)
        if (hasAudioPermission) {
            pending = pending.withAudioEnabled()
        }
        recording = true
        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    recording = false
                    if (!event.hasError() && file.exists() && file.length() > 0L) {
                        processingMedia = true
                        scope.launch {
                            try {
                                val meta = extractVideoMetadata(file)
                                currentOutputFile = file
                                videoMeta = meta
                                trimStartSec = 0f
                                trimEndSec = meta.durationSec.toFloat()
                                elapsedSec = meta.durationSec
                                inPreviewMode = true
                            } finally {
                                processingMedia = false
                            }
                        }
                    } else {
                        vm.emitMessage("Recording failed (${event.error}). Try recording again or upload from Gallery.")
                    }
                }
                else -> Unit
            }
        }
    }

    val activePreset = remember(selectedFilter) { CameraFilters.byId(selectedFilter) }
    val filterOverlayBrush = remember(activePreset, filterIntensity) {
        CameraFilters.overlayBrush(activePreset, filterIntensity)
    }

    // Apply live hardware ColorMatrix filter directly to CameraX PreviewView without rebinding!
    LaunchedEffect(activePreset, filterIntensity, previewViewRef) {
        val pv = previewViewRef ?: return@LaunchedEffect
        CameraFilters.applyToView(pv, activePreset, filterIntensity)
    }

    if (inPreviewMode) {
        val file = currentOutputFile
        val meta = videoMeta
        val totalDuration = (meta?.durationSec ?: elapsedSec.coerceAtLeast(1L)).coerceAtLeast(1L)
        val fileSizeMb = (meta?.sizeBytes ?: file?.length() ?: 0L) / (1024.0 * 1024.0)
        val fitsCloudSync = file != null && file.length() in 1L..MediaLimits.MAX_SYNC_VIDEO_BYTES.toLong()
        val previewSource = when {
            externalVideoUrl.trim().startsWith("http") -> externalVideoUrl.trim()
            file != null && file.exists() -> file.absolutePath
            else -> ""
        }
        val speedFloat = selectedSpeed.removeSuffix("x").toFloatOrNull() ?: 1.0f

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { inPreviewMode = false }) {
                    Icon(Icons.Default.Close, contentDescription = "Back to camera")
                }
                Text(
                    if (forStatus) "Preview & Post Status" else "Preview & Publish Reel",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { previewMuted = !previewMuted }) {
                    Icon(
                        if (previewMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                        contentDescription = "Toggle audio"
                    )
                }
            }

            // Real Video Preview Stage
            Surface(
                color = ObsidianBg,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().height(320.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (previewSource.isNotBlank()) {
                        VideoPlayerSurface(
                            source = previewSource,
                            playing = !publishing,
                            muted = previewMuted,
                            speed = speedFloat,
                            trimStartSec = trimStartSec.toLong(),
                            trimEndSec = trimEndSec.toLong(),
                            filterName = selectedFilter,
                            filterIntensity = filterIntensity,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Column(
                            modifier = Modifier.align(Alignment.Center).padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Default.Videocam, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(44.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Pick a video from Gallery or paste a video URL below.",
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    Box(modifier = Modifier.fillMaxSize().background(filterOverlayBrush))
                    if (overlayText.isNotBlank()) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp)
                        ) {
                            Text(
                                overlayText,
                                color = ChampagneGold,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                    ) {
                        Text(
                            "${totalDuration}s • ${"%.1f".format(fileSizeMb)} MB • $selectedFilter",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (file != null && !fitsCloudSync) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Video is ${"%.1f".format(fileSizeMb)} MB. Clips under 6.5 MB sync to all users automatically; larger clips play directly on your device unless you add a hosted HTTPS video URL below.",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            } else if (fitsCloudSync) {
                Text(
                    "Ready to sync original video (${"%.1f".format(fileSizeMb)} MB) to all Friend Social users.",
                    style = MaterialTheme.typography.labelSmall,
                    color = ChampagneGold
                )
            }

            OutlinedButton(
                onClick = {
                    galleryVideoLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                    )
                },
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pick_gallery_video_button")
            ) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (file == null) "Select Video from Gallery" else "Change Gallery Video")
            }

            if (totalDuration > 3L && previewSource.isNotBlank()) {
                Text(
                    "Trim Window: ${trimStartSec.toLong()}s – ${trimEndSec.toLong().coerceAtLeast(trimStartSec.toLong() + 1L)}s",
                    style = MaterialTheme.typography.titleMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Start", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(36.dp))
                    Slider(
                        value = trimStartSec,
                        onValueChange = { v ->
                            trimStartSec = v.coerceIn(0f, (trimEndSec - 1f).coerceAtLeast(0f))
                        },
                        valueRange = 0f..totalDuration.toFloat(),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("End", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(36.dp))
                    Slider(
                        value = trimEndSec.coerceAtLeast(1f),
                        onValueChange = { v ->
                            trimEndSec = v.coerceIn((trimStartSec + 1f).coerceAtMost(totalDuration.toFloat()), totalDuration.toFloat())
                        },
                        valueRange = 1f..totalDuration.toFloat(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            OutlinedTextField(
                value = caption,
                onValueChange = { caption = it.take(500) },
                label = { Text("Caption") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth().testTag("reel_caption_input")
            )
            OutlinedTextField(
                value = hashtags,
                onValueChange = { hashtags = it.take(200) },
                label = { Text("Hashtags") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = overlayText,
                onValueChange = { overlayText = it.take(120) },
                label = { Text("Text Overlay (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = externalVideoUrl,
                onValueChange = { externalVideoUrl = it.take(1000) },
                label = { Text("Optional HTTPS Video URL (for large HD clips)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Studio Filter: ${activePreset.label}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (activePreset.id != "Original") {
                    Text("${(filterIntensity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = ChampagneGold)
                }
            }
            FilterSwatchStrip(
                selectedId = selectedFilter,
                onSelect = { selectedFilter = it }
            )
            if (activePreset.id != "Original") {
                Slider(
                    value = filterIntensity,
                    onValueChange = { filterIntensity = it },
                    valueRange = 0.1f..1f,
                    colors = SliderDefaults.colors(thumbColor = ChampagneGold, activeTrackColor = ChampagneGold),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text("Speed", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("0.5x", "1.0x", "1.5x", "2.0x").forEach { sp ->
                    FilterChip(selected = selectedSpeed == sp, onClick = { selectedSpeed = sp }, label = { Text(sp) })
                }
            }

            if (selectedSourceReelId.isNotBlank()) {
                Surface(
                    color = ChampagneGold.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Using sound: $selectedMusic",
                            style = MaterialTheme.typography.labelLarge,
                            color = ChampagneGold,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            selectedSourceReelId = ""
                            selectedMusic = BuiltInMusicLibrary.ORIGINAL_SOUND
                            musicPlayer.stop()
                            previewingTrack = null
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Remove reused sound", tint = ChampagneGold)
                        }
                    }
                }
            }

            BuiltInMusicPicker(
                selectedTrack = selectedMusic,
                previewingTrack = previewingTrack,
                sharedTracks = sharedMusic,
                selectedSourceReelId = selectedSourceReelId,
                onSelect = {
                    selectedMusic = it
                    selectedSourceReelId = ""
                },
                onTogglePreview = { trackId ->
                    if (trackId == BuiltInMusicLibrary.ORIGINAL_SOUND || previewingTrack == trackId) {
                        musicPlayer.stop()
                        previewingTrack = null
                    } else {
                        previewingTrack = trackId
                        scope.launch { musicPlayer.playTrack(trackId, volume = 0.65f, muted = previewMuted) }
                    }
                },
                onSelectShared = { sTrack ->
                    val key = if (sTrack.sourceReelId.isNotBlank()) "reel:${sTrack.sourceReelId}" else sTrack.builtInTrackId.ifBlank { sTrack.id }
                    selectedMusic = sTrack.title
                    selectedSourceReelId = sTrack.sourceReelId
                    if (previewingTrack == key) {
                        musicPlayer.stop()
                        previewingTrack = null
                    } else {
                        previewingTrack = key
                        scope.launch {
                            if (sTrack.sourceReelId.isNotBlank()) {
                                val srcFile = vm.socialRepo.downloadReelVideoById(context, sTrack.sourceReelId)
                                if (srcFile != null) musicPlayer.playFile(srcFile, key, volume = 0.65f, muted = previewMuted)
                            } else if (sTrack.builtInTrackId.isNotBlank()) {
                                musicPlayer.playTrack(sTrack.builtInTrackId, volume = 0.65f, muted = previewMuted)
                            }
                        }
                    }
                }
            )

            if (publishing && fitsCloudSync) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Uploading original video… ${(uploadProgress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                    LinearProgressIndicator(progress = { uploadProgress }, modifier = Modifier.fillMaxWidth())
                }
            }

            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    if (!forStatus && caption.isBlank()) {
                        vm.emitMessage("Please enter a caption before publishing.")
                        return@Button
                    }
                    if (file == null && externalVideoUrl.trim().isBlank()) {
                        vm.emitMessage("Please record a video, pick one from Gallery, or paste a video URL.")
                        return@Button
                    }
                    publishing = true
                    uploadProgress = 0f
                    musicPlayer.stop()
                    scope.launch {
                        if (forStatus) {
                            vm.socialRepo.createStatus(
                                author = myProfile,
                                kind = "video",
                                text = caption.ifBlank { overlayText.ifBlank { "Shared a video status" } },
                                accentIndex = CameraFilters.all.indexOfFirst { it.id == selectedFilter }.toLong().coerceAtLeast(0L),
                                privacy = "public",
                                thumbnailBase64 = meta?.thumbnailBase64 ?: "",
                                musicTrack = selectedMusic,
                                musicSourceReelId = selectedSourceReelId,
                                videoUrl = externalVideoUrl.trim(),
                                localVideoPath = file?.absolutePath ?: ""
                            ).onSuccess {
                                publishing = false
                                vm.emitMessage("24h video status posted!")
                                onPublished()
                            }.onFailure {
                                publishing = false
                                vm.emitMessage(it.localizedMessage ?: "Failed to post status")
                            }
                        } else {
                            vm.socialRepo.createReel(
                                author = myProfile,
                                caption = caption,
                                hashtags = hashtags,
                                musicTrack = selectedMusic,
                                musicSourceReelId = selectedSourceReelId,
                                filterName = selectedFilter,
                                filterIntensity = filterIntensity.toDouble(),
                                overlayText = overlayText,
                                speedLabel = selectedSpeed,
                                durationSec = totalDuration,
                                accentIndex = CameraFilters.all.indexOfFirst { it.id == selectedFilter }.toLong().coerceAtLeast(0L),
                                videoUrl = externalVideoUrl.trim(),
                                localVideoPath = file?.absolutePath ?: "",
                                thumbnailBase64 = meta?.thumbnailBase64 ?: "",
                                trimStartSec = trimStartSec.toLong(),
                                trimEndSec = trimEndSec.toLong(),
                                videoFile = if (fitsCloudSync) file else null,
                                onUploadProgress = { p -> uploadProgress = p }
                            ).onSuccess {
                                publishing = false
                                vm.emitMessage("Reel published & sound saved to app library!")
                                onPublished()
                            }.onFailure {
                                publishing = false
                                vm.emitMessage(it.localizedMessage ?: "Failed to publish Reel")
                            }
                        }
                    }
                },
                enabled = !publishing && !processingMedia,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("publish_reel_button")
            ) {
                Text(
                    when {
                        publishing -> "Publishing…"
                        forStatus -> "Post 24h Video Status"
                        else -> "Confirm & Publish Reel"
                    }
                )
            }
            OutlinedButton(
                onClick = {
                    musicPlayer.stop()
                    previewingTrack = null
                    inPreviewMode = false
                },
                enabled = !publishing,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Retake Video")
            }
        }
        return
    }

    // Live Camera Viewfinder
    Box(modifier = Modifier.fillMaxSize().background(ObsidianBg)) {
        if (hasCameraPermission) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }.also { previewViewRef = it }
                },
                update = { pv ->
                    previewViewRef = pv
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(Icons.Default.Videocam, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(54.dp))
                Text("Camera Studio", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Text(
                    "Allow camera and microphone access to record real Reels, or upload directly from your phone Gallery.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = {
                        permissionLauncher.launch(
                            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Grant Camera & Mic Permission")
                }
                OutlinedButton(
                    onClick = {
                        galleryVideoLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("gallery_upload_permission_button")
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Upload Video from Gallery", color = Color.White)
                }
            }
        }

        // Live Studio Filter Glow / Vignette Overlay
        Box(modifier = Modifier.fillMaxSize().background(filterOverlayBrush))

        // Front-camera soft screen fill light (replaces rear torch when using selfie camera!)
        if (isFrontCamera && selfieLightOn) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(26.dp, Color(0xFFFFF8E7).copy(alpha = 0.92f))
                    .background(Color(0xFFFFF8E7).copy(alpha = 0.14f))
            )
        }

        // Top controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.Close, contentDescription = "Close camera", tint = Color.White)
            }
            Spacer(Modifier.weight(1f))
            if (recording) {
                Surface(color = CrimsonAlert, shape = RoundedCornerShape(999.dp)) {
                    Text(
                        "REC 00:${elapsedSec.toString().padStart(2, '0')}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            } else if (isFrontCamera) {
                Surface(color = Color.Black.copy(alpha = 0.45f), shape = RoundedCornerShape(999.dp)) {
                    Text(
                        if (selfieLightOn) "Selfie Light ON" else "Selfie Camera",
                        color = ChampagneGold,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
            Spacer(Modifier.weight(1f))

            // Smart flash/light button: hardware torch on rear camera, screen fill light on front camera
            IconButton(
                onClick = {
                    if (isFrontCamera) {
                        selfieLightOn = !selfieLightOn
                        rearTorchOn = false
                    } else {
                        val hasFlash = cameraRef?.cameraInfo?.hasFlashUnit() == true
                        if (hasFlash) {
                            rearTorchOn = !rearTorchOn
                        } else {
                            vm.emitMessage("Back camera flash is not available on this device.")
                        }
                    }
                },
                modifier = Modifier.testTag("camera_flash_toggle")
            ) {
                Icon(
                    imageVector = when {
                        isFrontCamera && selfieLightOn -> Icons.Default.WbSunny
                        !isFrontCamera && rearTorchOn -> Icons.Default.FlashOn
                        else -> Icons.Default.FlashOff
                    },
                    contentDescription = if (isFrontCamera) "Toggle selfie screen light" else "Toggle rear flash",
                    tint = if ((isFrontCamera && selfieLightOn) || (!isFrontCamera && rearTorchOn)) ChampagneGold else Color.White
                )
            }

            IconButton(
                enabled = !recording,
                onClick = {
                    // Always shut off rear torch BEFORE flipping to front selfie camera
                    if (cameraRef?.cameraInfo?.hasFlashUnit() == true) {
                        try {
                            cameraRef?.cameraControl?.enableTorch(false)
                        } catch (_: Exception) {
                        }
                    }
                    rearTorchOn = false
                    selfieLightOn = false
                    lensFacing = if (isFrontCamera) {
                        CameraSelector.LENS_FACING_BACK
                    } else {
                        CameraSelector.LENS_FACING_FRONT
                    }
                },
                modifier = Modifier.testTag("camera_switch_button")
            ) {
                Icon(Icons.Default.Cameraswitch, contentDescription = "Switch selfie or rear camera", tint = Color.White)
            }
        }

        if (!cameraError.isNullOrBlank()) {
            Surface(
                color = CrimsonAlert.copy(alpha = 0.85f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
            ) {
                Text(cameraError!!, color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
            }
        }

        if (processingMedia) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Preparing video preview…", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(modifier = Modifier.width(180.dp))
                }
            }
        }

        // Bottom record & gallery controls
        if (hasCameraPermission) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (showFilterDrawer) {
                    if (activePreset.id != "Original") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.Black.copy(alpha = 0.45f))
                                .padding(horizontal = 14.dp, vertical = 2.dp)
                        ) {
                            Text(
                                activePreset.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = ChampagneGold,
                                modifier = Modifier.width(56.dp)
                            )
                            Slider(
                                value = filterIntensity,
                                onValueChange = { filterIntensity = it },
                                valueRange = 0.1f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = ChampagneGold,
                                    activeTrackColor = ChampagneGold,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "${(filterIntensity * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                    FilterSwatchStrip(
                        selectedId = selectedFilter,
                        onSelect = { selectedFilter = it },
                        darkGlass = true,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 36.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        enabled = !recording,
                        onClick = {
                            galleryVideoLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .testTag("camera_gallery_button")
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = "Upload video from gallery", tint = ChampagneGold)
                    }

                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .border(4.dp, Color.White, CircleShape)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(if (recording) CrimsonAlert else ChampagneGold)
                            .clickable {
                                if (recording) {
                                    stopActiveRecording()
                                } else {
                                    startRealRecording()
                                }
                            }
                            .testTag("camera_record_button")
                    )

                    IconButton(
                        onClick = { showFilterDrawer = !showFilterDrawer },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(if (showFilterDrawer) ChampagneGold.copy(alpha = 0.30f) else Color.Black.copy(alpha = 0.55f))
                            .testTag("camera_filters_toggle")
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = "Toggle beauty filters",
                            tint = if (showFilterDrawer) ChampagneGold else Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterSwatchStrip(
    selectedId: String,
    onSelect: (String) -> Unit,
    darkGlass: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp)
    ) {
        CameraFilters.all.forEach { preset ->
            val selected = preset.id.equals(selectedId, ignoreCase = true)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelect(preset.id) }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (selected) 52.dp else 48.dp)
                        .clip(CircleShape)
                        .border(
                            width = if (selected) 3.dp else 1.5.dp,
                            color = if (selected) ChampagneGold else Color.White.copy(alpha = 0.55f),
                            shape = CircleShape
                        )
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(preset.swatchColors)),
                    contentAlignment = Alignment.Center
                ) {
                    if (preset.id == "Beauty Glow") {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF831843), modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = preset.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = when {
                        selected -> ChampagneGold
                        darkGlass -> Color.White
                        else -> MaterialTheme.colorScheme.onBackground
                    }
                )
            }
        }
    }
}
