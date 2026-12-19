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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CallSession
import com.example.data.LiveStream
import com.example.data.UserProfile
import com.example.media.CallAudioController
import com.example.ui.components.EmptyLuxuryState
import com.example.ui.components.LuxuryAvatar
import com.example.ui.components.ScreenBackHeader
import com.example.ui.components.gradientForIndex
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.ObsidianBg
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LiveStreamingScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val streams by vm.liveStreams.collectAsStateWithLifecycle()
    var activeStreamId by remember { mutableStateOf<String?>(null) }
    var showGoLiveForm by remember { mutableStateOf(false) }
    var liveTitle by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Lifestyle") }

    val activeStream = streams.firstOrNull { it.id == activeStreamId }
    if (activeStream != null) {
        LiveRoomView(
            vm = vm,
            stream = activeStream,
            myProfile = myProfile,
            onLeave = { activeStreamId = null }
        )
        return
    }

    BackHandler { onBack() }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ScreenBackHeader(title = "Live Streaming", subtitle = "Real-time rooms & interactive chat", onBack = onBack)

        if (showGoLiveForm) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Start Live Broadcast", style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = liveTitle,
                        onValueChange = { liveTitle = it.take(120) },
                        label = { Text("Stream Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Lifestyle", "Music", "Q&A", "Creator").forEach { cat ->
                            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                        }
                    }
                    Text(
                        "Signaling runs live on Firestore. For low-latency video ingest/fan-out, configure LiveKit or Agora in backend settings.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = {
                            scope.launch {
                                vm.socialRepo.startLiveStream(myProfile, liveTitle, category)
                                    .onSuccess { id ->
                                        showGoLiveForm = false
                                        liveTitle = ""
                                        activeStreamId = id
                                    }
                                    .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to start live") }
                            }
                        }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("Go Live Now")
                        }
                    }
                }
            }
        }

        if (streams.isEmpty()) {
            EmptyLuxuryState(
                icon = Icons.Default.LiveTv,
                title = "No live rooms active",
                description = "Start a live broadcast to connect with followers in real time.",
                action = {
                    Button(onClick = { showGoLiveForm = true }) {
                        Text("Start Live Stream")
                    }
                }
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(streams, key = { it.id }) { stream ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LuxuryAvatar(name = stream.hostName.ifBlank { stream.hostUsername }, size = 48.dp, ringActive = true)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(color = CrimsonAlert, shape = RoundedCornerShape(6.dp)) {
                                        Text("LIVE", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                    }
                                    Text(stream.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(stream.title, style = MaterialTheme.typography.titleMedium)
                                Text("@${stream.hostUsername} • ${stream.viewerCount} watching • ${stream.quality}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(onClick = { activeStreamId = stream.id }, modifier = Modifier.height(48.dp)) {
                                Text("Join")
                            }
                        }
                    }
                }
            }
        }
    }

    if (!showGoLiveForm) {
        Box(modifier = Modifier.fillMaxSize()) {
            FloatingActionButton(
                onClick = { showGoLiveForm = true },
                containerColor = CrimsonAlert,
                contentColor = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
            ) {
                Icon(Icons.Default.LiveTv, contentDescription = "Go Live")
            }
        }
    }
}

@Composable
private fun LiveRoomView(
    vm: FriendSocialViewModel,
    stream: LiveStream,
    myProfile: UserProfile,
    onLeave: () -> Unit
) {
    BackHandler { onLeave() }
    val scope = rememberCoroutineScope()
    val comments by remember(stream.id) { vm.socialRepo.observeLiveComments(stream.id) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var draft by remember { mutableStateOf("") }
    val isHost = stream.hostId == myProfile.userId

    Box(modifier = Modifier.fillMaxSize().background(gradientForIndex(0L))) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                LuxuryAvatar(name = stream.hostName.ifBlank { stream.hostUsername }, size = 40.dp, ringActive = true)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(stream.title, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text("LIVE • @${stream.hostUsername} • ${stream.reactionsCount} reactions", style = MaterialTheme.typography.labelSmall, color = ChampagneGold)
                }
                Button(
                    onClick = {
                        if (isHost) {
                            scope.launch {
                                vm.socialRepo.endLiveStream(stream.id)
                                onLeave()
                            }
                        } else {
                            onLeave()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(if (isHost) "End" else "Leave")
                }
            }

            Spacer(Modifier.weight(1f))

            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(240.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(comments, key = { it.id }) { c ->
                    Surface(color = Color.Black.copy(alpha = 0.45f), shape = RoundedCornerShape(12.dp)) {
                        Text(
                            "@${c.authorUsername}: ${c.body}",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(300) },
                    placeholder = { Text("Say something live…", color = Color.White.copy(alpha = 0.7f)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    if (draft.isBlank()) return@IconButton
                    val txt = draft
                    draft = ""
                    scope.launch { vm.socialRepo.sendLiveComment(stream.id, myProfile, txt) }
                }) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send comment", tint = ChampagneGold)
                }
                IconButton(onClick = {
                    scope.launch { vm.socialRepo.reactToLiveStream(stream.id) }
                }) {
                    Icon(Icons.Default.Favorite, contentDescription = "React", tint = CrimsonAlert)
                }
            }
        }
    }
}

@Composable
fun ActiveCallOverlay(
    call: CallSession,
    myUserId: String,
    otherAvatarUrl: String = "",
    otherAvatarBase64: String = "",
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onEnd: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isIncoming = call.calleeId == myUserId && call.status == "ringing"
    val otherName = if (call.callerId == myUserId) call.calleeName else call.callerName

    var muted by remember { mutableStateOf(false) }
    var camOff by remember { mutableStateOf(call.callType != "video") }
    var speakerOn by remember { mutableStateOf(call.callType == "video") }
    var seconds by remember(call.status) { mutableLongStateOf(0L) }

    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasAudioPerm = result[Manifest.permission.RECORD_AUDIO] == true || hasAudioPerm
        hasCameraPerm = result[Manifest.permission.CAMERA] == true || hasCameraPerm
    }

    // Real Android AudioManager communication mode, speaker/earpiece routing & mic mute
    val audioController = remember { CallAudioController(context) }

    DisposableEffect(call.id) {
        audioController.acquireCallMode(speakerOn)
        onDispose {
            audioController.release()
        }
    }

    LaunchedEffect(muted) {
        audioController.setMicMuted(muted)
    }

    LaunchedEffect(speakerOn) {
        audioController.setSpeakerphone(speakerOn)
    }

    LaunchedEffect(call.status) {
        if (call.status == "accepted") {
            while (true) {
                delay(1000L)
                seconds++
            }
        }
    }

    // Optional live self-camera preview for video calls
    var selfPreviewRef by remember { mutableStateOf<PreviewView?>(null) }
    LaunchedEffect(hasCameraPerm, camOff, call.callType, selfPreviewRef) {
        val pv = selfPreviewRef ?: return@LaunchedEffect
        if (call.callType != "video" || camOff || !hasCameraPerm) return@LaunchedEffect
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = pv.surfaceProvider
                }
                val selector = if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview)
            } catch (_: Exception) {
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            } catch (_: Exception) {
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg.copy(alpha = 0.96f))
    ) {
        // Real self-camera background when video call is active
        if (call.callType == "video" && !camOff && hasCameraPerm) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }.also { selfPreviewRef = it }
                },
                update = { selfPreviewRef = it },
                modifier = Modifier.fillMaxSize()
            )
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
        }

        Column(
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LuxuryAvatar(
                name = otherName,
                imageUrl = otherAvatarUrl,
                avatarBase64 = otherAvatarBase64,
                size = 104.dp,
                ringActive = true
            )
            Text(otherName, style = MaterialTheme.typography.headlineMedium, color = Color.White)
            val statusLabel = when (call.status) {
                "ringing" -> if (isIncoming) "Incoming ${call.callType} call…" else "Ringing…"
                "accepted" -> "${(seconds / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')} • " +
                    if (muted) "Mic muted" else if (speakerOn) "Speakerphone ON" else "Earpiece HD Voice"
                else -> call.status.replaceFirstChar { it.uppercase() }
            }
            Text(statusLabel, style = MaterialTheme.typography.bodyLarge, color = ChampagneGold)

            // Clear Audio Status Pill
            Surface(
                color = Color.White.copy(alpha = 0.10f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        if (speakerOn) Icons.Default.VolumeUp else Icons.Default.Hearing,
                        contentDescription = null,
                        tint = ChampagneGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        if (muted) "Microphone Muted" else "HD Call Audio Mode Active",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }

            if (!hasAudioPerm || (call.callType == "video" && !hasCameraPerm)) {
                OutlinedButton(
                    onClick = {
                        permLauncher.launch(
                            if (call.callType == "video") arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                            else arrayOf(Manifest.permission.RECORD_AUDIO)
                        )
                    }
                ) {
                    Text("Allow Mic${if (call.callType == "video") " & Camera" else ""}", color = ChampagneGold)
                }
            }

            Text(
                "Signaling & audio routing are live. Connect a TURN/LiveKit server for real-time peer voice transport across networks.",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.62f),
                textAlign = TextAlign.Center
            )
        }

        Row(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isIncoming) {
                IconButton(
                    onClick = onReject,
                    modifier = Modifier.size(64.dp).clip(CircleShape).background(CrimsonAlert)
                ) {
                    Icon(Icons.Default.CallEnd, contentDescription = "Reject call", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        if (!hasAudioPerm) {
                            permLauncher.launch(
                                if (call.callType == "video") arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                                else arrayOf(Manifest.permission.RECORD_AUDIO)
                            )
                        }
                        onAccept()
                    },
                    modifier = Modifier.size(64.dp).clip(CircleShape).background(EmeraldOnline)
                ) {
                    Icon(Icons.Default.Call, contentDescription = "Accept call", tint = Color.White)
                }
            } else {
                IconButton(
                    onClick = { muted = !muted },
                    modifier = Modifier.size(54.dp).clip(CircleShape).background(if (muted) CrimsonAlert.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.14f))
                ) {
                    Icon(if (muted) Icons.Default.MicOff else Icons.Default.Mic, contentDescription = "Mute microphone", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        if (camOff && !hasCameraPerm) {
                            permLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                        }
                        camOff = !camOff
                    },
                    modifier = Modifier.size(54.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
                ) {
                    Icon(if (camOff) Icons.Default.VideocamOff else Icons.Default.Videocam, contentDescription = "Toggle camera", tint = Color.White)
                }
                IconButton(
                    onClick = { speakerOn = !speakerOn },
                    modifier = Modifier.size(54.dp).clip(CircleShape).background(if (speakerOn) ChampagneGold.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.14f))
                ) {
                    Icon(Icons.Default.VolumeUp, contentDescription = "Toggle speakerphone", tint = if (speakerOn) ChampagneGold else Color.White)
                }
                IconButton(
                    onClick = onEnd,
                    modifier = Modifier.size(64.dp).clip(CircleShape).background(CrimsonAlert)
                ) {
                    Icon(Icons.Default.CallEnd, contentDescription = "End call", tint = Color.White)
                }
            }
        }
    }
}
