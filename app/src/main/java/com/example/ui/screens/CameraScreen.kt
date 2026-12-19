package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.UserProfile
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ObsidianBg
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CameraScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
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
    var lensFacing by remember { mutableStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashOn by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableLongStateOf(0L) }
    var inPreviewMode by remember { mutableStateOf(false) }

    var caption by remember { mutableStateOf("") }
    var hashtags by remember { mutableStateOf("#friendsocial #reels") }
    var overlayText by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("Original") }
    var selectedMusic by remember { mutableStateOf("Original Sound") }
    var publishing by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasCameraPermission = result[Manifest.permission.CAMERA] == true
    }

    LaunchedEffect(recording) {
        if (recording) {
            elapsedSec = 0L
            while (recording && elapsedSec < 60L) {
                delay(1000L)
                elapsedSec++
            }
            if (elapsedSec >= 60L) {
                recording = false
                inPreviewMode = true
            }
        }
    }

    val filterTint = when (selectedFilter) {
        "Golden" -> ChampagneGold.copy(alpha = 0.16f)
        "Noir" -> Color.Black.copy(alpha = 0.28f)
        "Sapphire" -> Color(0xFF1D4ED8).copy(alpha = 0.18f)
        else -> Color.Transparent
    }

    if (inPreviewMode) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { inPreviewMode = false }) {
                    Icon(Icons.Default.Close, contentDescription = "Back to camera")
                }
                Text("Preview & Publish Reel", style = MaterialTheme.typography.headlineSmall)
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().height(120.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.background(filterTint)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            overlayText.ifBlank { "SD Export • ${elapsedSec.coerceAtLeast(5L)}s • $selectedFilter" },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(selectedMusic, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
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

            Text("Filter", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Original", "Golden", "Noir", "Sapphire").forEach { f ->
                    FilterChip(selected = selectedFilter == f, onClick = { selectedFilter = f }, label = { Text(f) })
                }
            }

            Text("Licensed Track", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Original Sound", "Midnight Gold", "Sapphire Pulse").forEach { t ->
                    FilterChip(
                        selected = selectedMusic == t,
                        onClick = { selectedMusic = t },
                        label = { Text(t) },
                        leadingIcon = { Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (caption.isBlank()) {
                        vm.emitMessage("Please enter a caption before publishing.")
                        return@Button
                    }
                    publishing = true
                    scope.launch {
                        vm.socialRepo.createReel(
                            author = myProfile,
                            caption = caption,
                            hashtags = hashtags,
                            musicTrack = selectedMusic,
                            filterName = selectedFilter,
                            overlayText = overlayText,
                            speedLabel = "1.0x",
                            durationSec = elapsedSec.coerceAtLeast(5L),
                            accentIndex = listOf("Original", "Golden", "Noir", "Sapphire").indexOf(selectedFilter).toLong().coerceAtLeast(0L)
                        ).onSuccess {
                            publishing = false
                            vm.emitMessage("Reel published!")
                            onPublished()
                        }.onFailure {
                            publishing = false
                            vm.emitMessage(it.localizedMessage ?: "Failed to publish Reel")
                        }
                    }
                },
                enabled = !publishing,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("publish_reel_button")
            ) {
                Text(if (publishing) "Publishing…" else "Confirm & Publish Reel")
            }
            OutlinedButton(onClick = { inPreviewMode = false }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text("Retake Video")
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(ObsidianBg)) {
        if (hasCameraPermission) {
            AndroidView(
                factory = { ctx -> PreviewView(ctx) },
                update = { previewView ->
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                    cameraProviderFuture.addListener({
                        try {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                            cameraProvider.unbindAll()
                            val camera = cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview)
                            if (camera.cameraInfo.hasFlashUnit()) {
                                camera.cameraControl.enableTorch(flashOn)
                            }
                        } catch (_: Exception) {
                            // Gracefully keep UI usable on devices without camera hardware
                        }
                    }, ContextCompat.getMainExecutor(context))
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(Icons.Default.Videocam, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(54.dp))
                Text("Camera Access", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Text(
                    "Allow camera and microphone permissions to record SD Reels with live filters, or continue straight to the Reel editor.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.75f)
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
                    onClick = { inPreviewMode = true },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Open Reel Studio")
                }
            }
        }

        // Filter overlay
        Box(modifier = Modifier.fillMaxSize().background(filterTint))

        // Top controls
        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(16.dp),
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
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { flashOn = !flashOn }) {
                Icon(
                    if (flashOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    contentDescription = "Toggle flash",
                    tint = Color.White
                )
            }
            IconButton(onClick = {
                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
                    CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
            }) {
                Icon(Icons.Default.Cameraswitch, contentDescription = "Switch camera", tint = Color.White)
            }
        }

        // Bottom record controls
        if (hasCameraPermission) {
            Column(
                modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Original", "Golden", "Noir", "Sapphire").forEach { f ->
                        FilterChip(selected = selectedFilter == f, onClick = { selectedFilter = f }, label = { Text(f) })
                    }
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
                                recording = false
                                inPreviewMode = true
                            } else {
                                recording = true
                            }
                        }
                        .testTag("camera_record_button")
                )
            }
        }
    }
}
