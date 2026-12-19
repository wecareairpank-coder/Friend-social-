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
import androidx.compose.material.icons.filled.Cameraswitch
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
import androidx.compose.runtime.key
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
    repository: com.example.data.FriendSocialRepository,
    soundEnabled: Boolean = true,
    otherAvatarUrl: String = "",
    otherAvatarBase64: String = "",
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onEnd: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isCaller = call.callerId == myUserId
    val isIncomingRinging = call.calleeId == myUserId && call.status == "ringing"
    val isOutgoingRinging = isCaller && call.status == "ringing"
    val isVideo = call.callType == "video"
    val otherName = if (isCaller) call.calleeName else call.callerName

    var muted by remember { mutableStateOf(false) }
    var camOff by remember { mutableStateOf(!isVideo) }
    var speakerOn by remember { mutableStateOf(isVideo) }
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
    var permissionSettled by remember {
        mutableStateOf(hasAudioPerm && (!isVideo || hasCameraPerm))
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasAudioPerm = result[Manifest.permission.RECORD_AUDIO] == true || hasAudioPerm
        hasCameraPerm = result[Manifest.permission.CAMERA] == true || hasCameraPerm
        permissionSettled = true
    }

    // Request permissions immediately when entering a call if not yet granted
    LaunchedEffect(call.id) {
        val needed = mutableListOf<String>()
        if (!hasAudioPerm) needed.add(Manifest.permission.RECORD_AUDIO)
        if (isVideo && !hasCameraPerm) needed.add(Manifest.permission.CAMERA)
        if (needed.isNotEmpty()) {
            permLauncher.launch(needed.toTypedArray())
        } else {
            permissionSettled = true
        }
    }

    val soundPlayer = remember { com.example.media.AppSoundPlayer(context) }
    val audioController = remember { CallAudioController(context) }

    // Real peer-to-peer WebRTC engine for two-way voice and face-to-face video
    val rtcEngine = remember(call.id) {
        com.example.media.WebRtcCallEngine(
            context = context,
            repo = repository,
            callId = call.id,
            myUserId = myUserId,
            isCaller = isCaller,
            isVideoCall = isVideo,
            scope = scope
        )
    }
    val remoteVideoTrack by rtcEngine.remoteVideoTrack.collectAsStateWithLifecycle()
    val localVideoTrack by rtcEngine.localVideoTrack.collectAsStateWithLifecycle()
    val rtcLabel by rtcEngine.connectionLabel.collectAsStateWithLifecycle()
    val rtcConnected by rtcEngine.isConnected.collectAsStateWithLifecycle()
    val rtcDiagnostics by rtcEngine.diagnosticsLabel.collectAsStateWithLifecycle()
    val rtcFailed by rtcEngine.connectionFailed.collectAsStateWithLifecycle()
    var remoteFirstFrameRendered by remember(remoteVideoTrack) { mutableStateOf(false) }

    // Ringtone / ringback / OS call notification lifecycle
    LaunchedEffect(call.status, isIncomingRinging, isOutgoingRinging, soundEnabled) {
        when {
            isIncomingRinging -> {
                if (soundEnabled) soundPlayer.startIncomingRinging()
                com.example.media.LocalNotificationHelper.showIncomingCallNotification(
                    context = context,
                    callerName = otherName,
                    callType = call.callType,
                    callId = call.id,
                    callerId = call.callerId
                )
            }
            isOutgoingRinging -> {
                com.example.media.LocalNotificationHelper.cancelCallNotification(context)
                if (soundEnabled) soundPlayer.startOutgoingRingback()
            }
            call.status == "accepted" -> {
                soundPlayer.stopAllCallSounds()
                com.example.media.LocalNotificationHelper.cancelCallNotification(context)
            }
            else -> {
                soundPlayer.stopAllCallSounds()
                com.example.media.LocalNotificationHelper.cancelCallNotification(context)
            }
        }
    }

    // Acquire communication audio mode BEFORE WebRTC starts, and wait until permissions settle
    LaunchedEffect(call.status, permissionSettled, hasAudioPerm, hasCameraPerm) {
        if (call.status == "accepted" && permissionSettled) {
            audioController.acquireCallMode(speakerOn)
            audioController.setMicMuted(muted)
            rtcEngine.start(
                hasAudioPermission = hasAudioPerm,
                hasCameraPermission = hasCameraPerm
            )
        }
    }

    // Re-apply speakerphone routing & mic state once ICE peer media actually connects
    LaunchedEffect(rtcConnected, speakerOn, muted, call.status) {
        if (call.status == "accepted" && rtcConnected) {
            audioController.setSpeakerphone(speakerOn)
            audioController.setMicMuted(muted)
        }
    }

    LaunchedEffect(muted) {
        audioController.setMicMuted(muted)
        rtcEngine.setMicMuted(muted)
    }

    LaunchedEffect(camOff) {
        rtcEngine.setVideoEnabled(!camOff)
    }

    LaunchedEffect(speakerOn, call.status) {
        if (call.status == "accepted") {
            audioController.setSpeakerphone(speakerOn)
        }
    }

    LaunchedEffect(call.status) {
        if (call.status == "accepted") {
            while (true) {
                delay(1000L)
                seconds++
            }
        }
    }

    DisposableEffect(call.id) {
        onDispose {
            soundPlayer.release()
            com.example.media.LocalNotificationHelper.cancelCallNotification(context)
            rtcEngine.dispose()
            audioController.release()
        }
    }

    val showRemoteVideo = isVideo && call.status == "accepted" && remoteVideoTrack != null && remoteFirstFrameRendered

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg.copy(alpha = 0.98f))
    ) {
        // FULL-SCREEN REMOTE CALLER FACE VIDEO (WebRTC) — attaches sink immediately so onFirstFrameRendered fires
        if (isVideo && call.status == "accepted" && remoteVideoTrack != null) {
            key(remoteVideoTrack) {
                AndroidView(
                    factory = { ctx ->
                        org.webrtc.SurfaceViewRenderer(ctx).apply {
                            init(
                                rtcEngine.eglBase.eglBaseContext,
                                object : org.webrtc.RendererCommon.RendererEvents {
                                    override fun onFirstFrameRendered() {
                                        post { remoteFirstFrameRendered = true }
                                    }
                                    override fun onFrameResolutionChanged(videoWidth: Int, videoHeight: Int, rotation: Int) {
                                        if (videoWidth > 0 && videoHeight > 0) {
                                            post { remoteFirstFrameRendered = true }
                                        }
                                    }
                                }
                            )
                            setScalingType(org.webrtc.RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                            setEnableHardwareScaler(true)
                            setMirror(false)
                            remoteVideoTrack?.addSink(this)
                        }
                    },
                    onRelease = { view ->
                        try {
                            remoteVideoTrack?.removeSink(view)
                        } catch (_: Exception) {
                        }
                        try {
                            view.release()
                        } catch (_: Exception) {
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Dark scrim + soft local preview while waiting for remote first frame
        if (isVideo && call.status == "accepted" && !showRemoteVideo) {
            if (!camOff && localVideoTrack != null) {
                key(localVideoTrack) {
                    AndroidView(
                        factory = { ctx ->
                            org.webrtc.SurfaceViewRenderer(ctx).apply {
                                init(rtcEngine.eglBase.eglBaseContext, null)
                                setScalingType(org.webrtc.RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                                setEnableHardwareScaler(true)
                                setMirror(true)
                                setZOrderMediaOverlay(true)
                                localVideoTrack?.addSink(this)
                            }
                        },
                        onRelease = { view ->
                            try {
                                localVideoTrack?.removeSink(view)
                            } catch (_: Exception) {
                            }
                            try {
                                view.release()
                            } catch (_: Exception) {
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.58f)))
        }

        // PICTURE-IN-PICTURE LOCAL SELF CAMERA (when remote first frame is actually rendering)
        if (showRemoteVideo && !camOff && localVideoTrack != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, ChampagneGold),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 20.dp, end = 16.dp)
                    .size(width = 112.dp, height = 156.dp)
            ) {
                key(localVideoTrack) {
                    AndroidView(
                        factory = { ctx ->
                            org.webrtc.SurfaceViewRenderer(ctx).apply {
                                init(rtcEngine.eglBase.eglBaseContext, null)
                                setScalingType(org.webrtc.RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                                setEnableHardwareScaler(true)
                                setMirror(true)
                                setZOrderMediaOverlay(true)
                                localVideoTrack?.addSink(this)
                            }
                        },
                        onRelease = { view ->
                            try {
                                localVideoTrack?.removeSink(view)
                            } catch (_: Exception) {
                            }
                            try {
                                view.release()
                            } catch (_: Exception) {
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Center Avatar & Live Connection Status (stays visible until remote video ACTUALLY renders a frame!)
        if (!showRemoteVideo) {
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
                    "ringing" -> if (isIncomingRinging) "Incoming ${call.callType} call…" else "Ringing…"
                    "accepted" -> "${(seconds / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')} • " +
                        if (muted) "Mic muted" else if (speakerOn) "Speaker ON" else "Earpiece HD"
                    else -> call.status.replaceFirstChar { it.uppercase() }
                }
                Text(statusLabel, style = MaterialTheme.typography.bodyLarge, color = ChampagneGold)

                Surface(
                    color = Color.Black.copy(alpha = 0.50f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(
                        1.dp,
                        if (rtcConnected) EmeraldOnline.copy(alpha = 0.75f) else ChampagneGold.copy(alpha = 0.45f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            if (speakerOn) Icons.Default.VolumeUp else Icons.Default.Hearing,
                            contentDescription = null,
                            tint = if (rtcConnected) EmeraldOnline else ChampagneGold,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            when {
                                call.status != "accepted" -> if (isIncomingRinging) "Ringing…" else "Waiting for answer…"
                                !permissionSettled -> "Waiting for mic & camera permission…"
                                isVideo && rtcConnected && !remoteFirstFrameRendered -> "Connected — waiting for friend's camera…"
                                else -> rtcLabel
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }

                if (call.status == "accepted" && rtcDiagnostics.isNotBlank()) {
                    Text(
                        rtcDiagnostics,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center
                    )
                }

                if (call.status == "accepted" && rtcFailed) {
                    Button(
                        onClick = { rtcEngine.retryConnection() },
                        colors = ButtonDefaults.buttonColors(containerColor = ChampagneGold, contentColor = ObsidianBg),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Retry Call Connection")
                    }
                }

                if (!hasAudioPerm || (isVideo && !hasCameraPerm)) {
                    OutlinedButton(
                        onClick = {
                            permLauncher.launch(
                                if (isVideo) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                                else arrayOf(Manifest.permission.RECORD_AUDIO)
                            )
                        }
                    ) {
                        Text("Allow Mic${if (isVideo) " & Camera" else ""}", color = ChampagneGold)
                    }
                }
            }
        } else {
            // Compact top-left name + timer pill while remote video is filling screen
            Surface(
                color = Color.Black.copy(alpha = 0.45f),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.align(Alignment.TopStart).padding(top = 20.dp, start = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(otherName, color = Color.White, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${(seconds / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}",
                        color = ChampagneGold,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // Bottom Call Controls
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.35f))
                .padding(horizontal = 16.dp, vertical = 24.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isIncomingRinging) {
                IconButton(
                    onClick = {
                        soundPlayer.stopAllCallSounds()
                        com.example.media.LocalNotificationHelper.cancelCallNotification(context)
                        onReject()
                    },
                    modifier = Modifier.size(64.dp).clip(CircleShape).background(CrimsonAlert)
                ) {
                    Icon(Icons.Default.CallEnd, contentDescription = "Reject call", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        soundPlayer.stopAllCallSounds()
                        com.example.media.LocalNotificationHelper.cancelCallNotification(context)
                        if (!hasAudioPerm || (isVideo && !hasCameraPerm)) {
                            permLauncher.launch(
                                if (isVideo) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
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
                    modifier = Modifier.size(52.dp).clip(CircleShape).background(if (muted) CrimsonAlert.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.16f))
                ) {
                    Icon(if (muted) Icons.Default.MicOff else Icons.Default.Mic, contentDescription = "Mute microphone", tint = Color.White)
                }
                if (isVideo) {
                    IconButton(
                        onClick = {
                            if (camOff && !hasCameraPerm) {
                                permLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                            }
                            camOff = !camOff
                        },
                        modifier = Modifier.size(52.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f))
                    ) {
                        Icon(if (camOff) Icons.Default.VideocamOff else Icons.Default.Videocam, contentDescription = "Toggle camera", tint = Color.White)
                    }
                    IconButton(
                        onClick = { rtcEngine.switchCamera() },
                        modifier = Modifier.size(52.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f))
                    ) {
                        Icon(Icons.Default.Cameraswitch, contentDescription = "Switch camera", tint = Color.White)
                    }
                }
                IconButton(
                    onClick = { speakerOn = !speakerOn },
                    modifier = Modifier.size(52.dp).clip(CircleShape).background(if (speakerOn) ChampagneGold.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.16f))
                ) {
                    Icon(Icons.Default.VolumeUp, contentDescription = "Toggle speakerphone", tint = if (speakerOn) ChampagneGold else Color.White)
                }
                IconButton(
                    onClick = {
                        soundPlayer.stopAllCallSounds()
                        com.example.media.LocalNotificationHelper.cancelCallNotification(context)
                        rtcEngine.dispose()
                        onEnd()
                    },
                    modifier = Modifier.size(62.dp).clip(CircleShape).background(CrimsonAlert)
                ) {
                    Icon(Icons.Default.CallEnd, contentDescription = "End call", tint = Color.White)
                }
            }
        }
    }
}
