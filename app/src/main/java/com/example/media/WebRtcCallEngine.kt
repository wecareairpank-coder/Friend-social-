package com.example.media

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.data.CallSession
import com.example.data.FriendSocialRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.TimeUnit

/**
 * Real peer-to-peer WebRTC voice & video engine using Firestore for SDP Offer/Answer
 * and ICE candidate exchange. Supports optional private Metered/CoTURN credentials via
 * BuildConfig (GitHub Secrets) for guaranteed 4G/5G NAT traversal, with Cloudflare/Google
 * STUN + OpenRelay fallback, race-free signaling, ICE restart retry, and live diagnostics.
 */
class WebRtcCallEngine(
    private val context: Context,
    private val repo: FriendSocialRepository,
    private val callId: String,
    private val myUserId: String,
    private val isCaller: Boolean,
    private val isVideoCall: Boolean,
    private val scope: CoroutineScope
) {
    val eglBase: EglBase = EglBase.create()

    private val _connectionLabel = MutableStateFlow("Setting up media…")
    val connectionLabel: StateFlow<String> = _connectionLabel.asStateFlow()

    private val _diagnosticsLabel = MutableStateFlow("")
    val diagnosticsLabel: StateFlow<String> = _diagnosticsLabel.asStateFlow()

    private val _connectionFailed = MutableStateFlow(false)
    val connectionFailed: StateFlow<Boolean> = _connectionFailed.asStateFlow()

    private val _localVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrack: StateFlow<VideoTrack?> = _localVideoTrack.asStateFlow()

    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _hasRemoteAudio = MutableStateFlow(false)
    val hasRemoteAudio: StateFlow<Boolean> = _hasRemoteAudio.asStateFlow()

    private val _usingPrivateTurn = MutableStateFlow(false)
    val usingPrivateTurn: StateFlow<Boolean> = _usingPrivateTurn.asStateFlow()

    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var remoteAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null

    private val iceLock = Any()
    private var started = false
    private var disposed = false
    private var offerSent = false
    private var answerSent = false
    private var remoteDescSet = false
    private var remoteDescInFlight = false
    private val seenCandidateIds = mutableSetOf<String>()
    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
    private var sessionJob: Job? = null
    private var iceJob: Job? = null

    @Volatile private var sentIceCount = 0
    @Volatile private var recvIceCount = 0
    @Volatile private var sdpLocalOk = false
    @Volatile private var sdpRemoteOk = false
    @Volatile private var iceStateShort = "NEW"
    @Volatile private var relayModeTag = "PUBLIC"

    private fun updateDiagnostics() {
        val localMark = if (sdpLocalOk) "OK" else ".."
        val remoteMark = if (sdpRemoteOk) "OK" else ".."
        _diagnosticsLabel.value = "SDP $localMark/$remoteMark • ICE ${sentIceCount}↑ ${recvIceCount}↓ • $relayModeTag • $iceStateShort"
    }

    fun start(hasAudioPermission: Boolean, hasCameraPermission: Boolean) {
        if (started || disposed) return
        started = true
        scope.launch {
            try {
                _connectionFailed.value = false
                _connectionLabel.value = "Preparing relay servers…"
                val (iceServers, isPrivate) = loadIceServers()
                if (disposed) return@launch
                _usingPrivateTurn.value = isPrivate
                relayModeTag = if (isPrivate) "TURN" else "PUBLIC"
                updateDiagnostics()

                _connectionLabel.value = "Connecting peer media…"
                val initOptions = PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(initOptions)

                val adm = JavaAudioDeviceModule.builder(context.applicationContext)
                    .setUseHardwareAcousticEchoCanceler(true)
                    .setUseHardwareNoiseSuppressor(true)
                    .createAudioDeviceModule()

                val encoderFactory = DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
                val decoderFactory = DefaultVideoDecoderFactory(eglBase.eglBaseContext)

                val pcf = PeerConnectionFactory.builder()
                    .setAudioDeviceModule(adm)
                    .setVideoEncoderFactory(encoderFactory)
                    .setVideoDecoderFactory(decoderFactory)
                    .createPeerConnectionFactory()
                adm.release()
                factory = pcf

                val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
                    sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                    continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
                    iceTransportsType = PeerConnection.IceTransportsType.ALL
                    tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED
                    bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
                    rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
                }

                val pc = pcf.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
                    override fun onIceCandidate(candidate: IceCandidate) {
                        if (disposed) return
                        sentIceCount++
                        updateDiagnostics()
                        scope.launch {
                            repo.addIceCandidate(
                                callId = callId,
                                candidate = candidate.sdp,
                                sdpMid = candidate.sdpMid ?: "",
                                sdpMLineIndex = candidate.sdpMLineIndex
                            ).onFailure {
                                Log.w(TAG, "addIceCandidate failed: ${it.localizedMessage}")
                            }
                        }
                    }

                    override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                        iceStateShort = newState?.name ?: "UNKNOWN"
                        when (newState) {
                            PeerConnection.IceConnectionState.CHECKING -> {
                                _connectionFailed.value = false
                                if (!_isConnected.value) {
                                    _connectionLabel.value = "Finding relay path…"
                                }
                            }
                            PeerConnection.IceConnectionState.CONNECTED,
                            PeerConnection.IceConnectionState.COMPLETED -> {
                                _isConnected.value = true
                                _connectionFailed.value = false
                                _connectionLabel.value = if (isVideoCall) "Live Video & Voice Connected" else "HD Voice Connected"
                            }
                            PeerConnection.IceConnectionState.DISCONNECTED -> {
                                _isConnected.value = false
                                _connectionLabel.value = "Network weak — reconnecting…"
                            }
                            PeerConnection.IceConnectionState.FAILED -> {
                                _isConnected.value = false
                                _connectionFailed.value = true
                                _connectionLabel.value = if (isPrivate) {
                                    "Relay disconnected — tap Retry"
                                } else {
                                    "4G/5G NAT blocked direct call — tap Retry or try Wi-Fi"
                                }
                            }
                            else -> Unit
                        }
                        updateDiagnostics()
                    }

                    override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                        when (newState) {
                            PeerConnection.PeerConnectionState.CONNECTED -> {
                                _isConnected.value = true
                                _connectionFailed.value = false
                                _connectionLabel.value = if (isVideoCall) "Live Video & Voice Connected" else "HD Voice Connected"
                            }
                            PeerConnection.PeerConnectionState.CONNECTING -> {
                                if (!_isConnected.value) {
                                    _connectionLabel.value = "Connecting peer media…"
                                }
                            }
                            PeerConnection.PeerConnectionState.DISCONNECTED -> {
                                _isConnected.value = false
                                _connectionLabel.value = "Reconnecting…"
                            }
                            PeerConnection.PeerConnectionState.FAILED -> {
                                _isConnected.value = false
                                _connectionFailed.value = true
                                _connectionLabel.value = if (isPrivate) {
                                    "Call relay failed — tap Retry"
                                } else {
                                    "4G/5G NAT blocked direct call — tap Retry or try Wi-Fi"
                                }
                            }
                            else -> Unit
                        }
                    }

                    override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {
                        val track = receiver?.track()
                        if (track is VideoTrack) {
                            track.setEnabled(true)
                            _remoteVideoTrack.value = track
                        } else if (track is AudioTrack) {
                            track.setEnabled(true)
                            try {
                                track.setVolume(1.0)
                            } catch (_: Exception) {
                            }
                            remoteAudioTrack = track
                            _hasRemoteAudio.value = true
                        }
                    }

                    override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
                    override fun onIceConnectionReceivingChange(p0: Boolean) {}
                    override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
                    override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
                    override fun onAddStream(p0: MediaStream?) {
                        p0?.videoTracks?.firstOrNull()?.let {
                            it.setEnabled(true)
                            _remoteVideoTrack.value = it
                        }
                        p0?.audioTracks?.firstOrNull()?.let {
                            it.setEnabled(true)
                            try {
                                it.setVolume(1.0)
                            } catch (_: Exception) {
                            }
                            remoteAudioTrack = it
                            _hasRemoteAudio.value = true
                        }
                    }
                    override fun onRemoveStream(p0: MediaStream?) {}
                    override fun onDataChannel(p0: DataChannel?) {}
                    override fun onRenegotiationNeeded() {}
                }) ?: return@launch

                peerConnection = pc
                val streamIds = listOf("friend_social_stream")

                if (hasAudioPermission) {
                    val audioConstraints = MediaConstraints().apply {
                        mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                        mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                        mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                        mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
                    }
                    val aSrc = pcf.createAudioSource(audioConstraints)
                    val aTrack = pcf.createAudioTrack("audio_$myUserId", aSrc).apply {
                        setEnabled(true)
                        try {
                            setVolume(1.0)
                        } catch (_: Exception) {
                        }
                    }
                    audioSource = aSrc
                    localAudioTrack = aTrack
                    pc.addTrack(aTrack, streamIds)
                }

                if (isVideoCall && hasCameraPermission) {
                    val capturer = createCameraCapturer()
                    if (capturer != null) {
                        val helper = SurfaceTextureHelper.create("WebRtcCaptureThread", eglBase.eglBaseContext)
                        val vSrc = pcf.createVideoSource(capturer.isScreencast)
                        capturer.initialize(helper, context.applicationContext, vSrc.capturerObserver)
                        capturer.startCapture(640, 480, 24)
                        val vTrack = pcf.createVideoTrack("video_$myUserId", vSrc).apply { setEnabled(true) }
                        videoCapturer = capturer
                        surfaceTextureHelper = helper
                        videoSource = vSrc
                        _localVideoTrack.value = vTrack
                        pc.addTrack(vTrack, streamIds)
                    }
                }

                observeSignaling(pc)

                if (isCaller) {
                    createAndSendOffer(pc, iceRestart = false)
                }
            } catch (e: Exception) {
                Log.e(TAG, "WebRTC start failed", e)
                _connectionFailed.value = true
                _connectionLabel.value = "Media setup failed: ${e.localizedMessage ?: "unknown"}"
            }
        }
    }

    /**
     * Triggers a live ICE restart and re-signals an offer so a dropped or NAT-blocked call
     * can renegotiate without hanging up.
     */
    fun retryConnection() {
        val pc = peerConnection ?: return
        if (disposed) return
        _connectionFailed.value = false
        _connectionLabel.value = "Retrying connection…"
        try {
            pc.restartIce()
        } catch (_: Exception) {
        }
        if (isCaller) {
            synchronized(iceLock) {
                offerSent = false
                remoteDescSet = false
                remoteDescInFlight = false
            }
            createAndSendOffer(pc, iceRestart = true)
        } else {
            // Allow callee to accept a restarted offer immediately
            synchronized(iceLock) {
                remoteDescSet = false
                remoteDescInFlight = false
                answerSent = false
            }
        }
        updateDiagnostics()
    }

    private suspend fun loadIceServers(): Pair<List<PeerConnection.IceServer>, Boolean> = withContext(Dispatchers.IO) {
        val result = mutableListOf<PeerConnection.IceServer>()
        var hasPrivateTurn = false

        // Always include fast dual-stack STUN servers first
        result += PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
        result += PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()
        result += PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer()
        result += PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()

        // 1. Optional Metered.ca dynamic TURN API URL from BuildConfig / GitHub Secrets
        val meteredApiUrl = BuildConfig.METERED_TURN_API_URL.trim()
        if (meteredApiUrl.startsWith("https://")) {
            try {
                val client = OkHttpClient.Builder()
                    .connectTimeout(6, TimeUnit.SECONDS)
                    .readTimeout(6, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder().url(meteredApiUrl).build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        val arr = JSONArray(body)
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val url = obj.optString("urls")
                            if (url.isBlank()) continue
                            val user = obj.optString("username")
                            val cred = obj.optString("credential")
                            val builder = PeerConnection.IceServer.builder(url)
                            if (user.isNotBlank() && cred.isNotBlank()) {
                                builder.setUsername(user).setPassword(cred)
                                if (url.startsWith("turn")) hasPrivateTurn = true
                            }
                            result += builder.createIceServer()
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Metered TURN fetch failed: ${e.localizedMessage}")
            }
        }

        // 2. Optional static CoTURN / custom TURN server from BuildConfig / GitHub Secrets
        val customUrl = BuildConfig.TURN_SERVER_URL.trim()
        val customUser = BuildConfig.TURN_USERNAME.trim()
        val customCred = BuildConfig.TURN_CREDENTIAL.trim()
        if (customUrl.isNotBlank() && customUser.isNotBlank() && customCred.isNotBlank()) {
            result += PeerConnection.IceServer.builder(customUrl)
                .setUsername(customUser)
                .setPassword(customCred)
                .createIceServer()
            hasPrivateTurn = true
        }

        // 3. Fallback shared OpenRelay servers when no private TURN is configured
        if (!hasPrivateTurn) {
            result += PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer()
            result += PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer()
            result += PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer()
            result += PeerConnection.IceServer.builder("turns:openrelay.metered.ca:443?transport=tcp")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer()
        }

        Pair(result, hasPrivateTurn)
    }

    private fun observeSignaling(pc: PeerConnection) {
        sessionJob = scope.launch {
            repo.observeCallSession(callId).collect { session ->
                if (session == null || disposed) return@collect
                handleSessionUpdate(pc, session)
            }
        }
        iceJob = scope.launch {
            repo.observeIceCandidates(callId).collect { list ->
                if (disposed) return@collect
                for (cand in list) {
                    if (cand.senderId == myUserId) continue
                    val ice = IceCandidate(cand.sdpMid, cand.sdpMLineIndex, cand.candidate)
                    val addNow = synchronized(iceLock) {
                        if (!seenCandidateIds.add(cand.id)) {
                            null
                        } else if (remoteDescSet) {
                            true
                        } else {
                            pendingRemoteCandidates.add(ice)
                            false
                        }
                    }
                    if (addNow != null) {
                        recvIceCount++
                        updateDiagnostics()
                    }
                    if (addNow == true) {
                        try {
                            pc.addIceCandidate(ice)
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
    }

    private fun handleSessionUpdate(pc: PeerConnection, session: CallSession) {
        val canProceed = synchronized(iceLock) {
            if (remoteDescSet || remoteDescInFlight) false else {
                remoteDescInFlight = true
                true
            }
        }
        if (!canProceed) return

        if (isCaller) {
            if (session.answerSdp.isNotBlank() && session.answerType.isNotBlank()) {
                val type = SessionDescription.Type.fromCanonicalForm(session.answerType)
                val desc = SessionDescription(type, session.answerSdp)
                pc.setRemoteDescription(simpleSdpObserver(
                    tag = "setRemoteAnswer",
                    onSuccess = {
                        sdpRemoteOk = true
                        flushPendingCandidates(pc)
                        updateDiagnostics()
                    },
                    onFailure = {
                        synchronized(iceLock) { remoteDescInFlight = false }
                    }
                ), desc)
            } else {
                synchronized(iceLock) { remoteDescInFlight = false }
            }
        } else {
            if (session.offerSdp.isNotBlank() && session.offerType.isNotBlank()) {
                val type = SessionDescription.Type.fromCanonicalForm(session.offerType)
                val desc = SessionDescription(type, session.offerSdp)
                pc.setRemoteDescription(simpleSdpObserver(
                    tag = "setRemoteOffer",
                    onSuccess = {
                        sdpRemoteOk = true
                        flushPendingCandidates(pc)
                        updateDiagnostics()
                        if (!answerSent) {
                            createAndSendAnswer(pc)
                        }
                    },
                    onFailure = {
                        synchronized(iceLock) { remoteDescInFlight = false }
                    }
                ), desc)
            } else {
                synchronized(iceLock) { remoteDescInFlight = false }
            }
        }
    }

    private fun flushPendingCandidates(pc: PeerConnection) {
        val toAdd = synchronized(iceLock) {
            remoteDescSet = true
            remoteDescInFlight = false
            val copy = pendingRemoteCandidates.toList()
            pendingRemoteCandidates.clear()
            copy
        }
        toAdd.forEach {
            try {
                pc.addIceCandidate(it)
            } catch (_: Exception) {
            }
        }
    }

    private fun createAndSendOffer(pc: PeerConnection, iceRestart: Boolean) {
        synchronized(iceLock) {
            if (offerSent || disposed) return
            offerSent = true
        }
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
            if (iceRestart) {
                mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
            }
        }
        pc.createOffer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null || disposed) return
                pc.setLocalDescription(simpleSdpObserver(
                    tag = "setLocalOffer",
                    onSuccess = {
                        sdpLocalOk = true
                        updateDiagnostics()
                        scope.launch {
                            repo.saveCallOffer(callId, desc.description, desc.type.canonicalForm())
                                .onFailure {
                                    _connectionFailed.value = true
                                    _connectionLabel.value = "Offer sync failed: ${it.localizedMessage ?: "error"}"
                                }
                        }
                    },
                    onFailure = { err ->
                        _connectionLabel.value = "Offer error: ${err ?: "unknown"}"
                    }
                ), desc)
            }
            override fun onSetSuccess() {}
            override fun onCreateFailure(err: String?) { Log.w(TAG, "createOffer failed: $err") }
            override fun onSetFailure(err: String?) { Log.w(TAG, "setOffer failed: $err") }
        }, constraints)
    }

    private fun createAndSendAnswer(pc: PeerConnection) {
        synchronized(iceLock) {
            if (answerSent || disposed) return
            answerSent = true
        }
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
        }
        pc.createAnswer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null || disposed) return
                pc.setLocalDescription(simpleSdpObserver(
                    tag = "setLocalAnswer",
                    onSuccess = {
                        sdpLocalOk = true
                        updateDiagnostics()
                        scope.launch {
                            repo.saveCallAnswer(callId, desc.description, desc.type.canonicalForm())
                                .onFailure {
                                    _connectionFailed.value = true
                                    _connectionLabel.value = "Answer sync failed: ${it.localizedMessage ?: "error"}"
                                }
                        }
                    },
                    onFailure = { err ->
                        _connectionLabel.value = "Answer error: ${err ?: "unknown"}"
                    }
                ), desc)
            }
            override fun onSetSuccess() {}
            override fun onCreateFailure(err: String?) { Log.w(TAG, "createAnswer failed: $err") }
            override fun onSetFailure(err: String?) { Log.w(TAG, "setAnswer failed: $err") }
        }, constraints)
    }

    private fun createCameraCapturer(): CameraVideoCapturer? {
        val enumerator = Camera2Enumerator(context.applicationContext)
        val devices = enumerator.deviceNames
        val front = devices.firstOrNull { enumerator.isFrontFacing(it) }
        if (front != null) {
            enumerator.createCapturer(front, null)?.let { return it }
        }
        val back = devices.firstOrNull { !enumerator.isFrontFacing(it) }
        if (back != null) {
            enumerator.createCapturer(back, null)?.let { return it }
        }
        return null
    }

    fun setMicMuted(muted: Boolean) {
        try {
            localAudioTrack?.setEnabled(!muted)
        } catch (_: Exception) {
        }
    }

    fun setVideoEnabled(enabled: Boolean) {
        try {
            _localVideoTrack.value?.setEnabled(enabled)
        } catch (_: Exception) {
        }
    }

    fun switchCamera() {
        try {
            videoCapturer?.switchCamera(null)
        } catch (_: Exception) {
        }
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        sessionJob?.cancel()
        iceJob?.cancel()
        try {
            videoCapturer?.stopCapture()
        } catch (_: Exception) {
        }
        try {
            videoCapturer?.dispose()
        } catch (_: Exception) {
        }
        videoCapturer = null
        try {
            surfaceTextureHelper?.dispose()
        } catch (_: Exception) {
        }
        surfaceTextureHelper = null
        try {
            _localVideoTrack.value?.dispose()
        } catch (_: Exception) {
        }
        _localVideoTrack.value = null
        _remoteVideoTrack.value = null
        remoteAudioTrack = null
        try {
            videoSource?.dispose()
        } catch (_: Exception) {
        }
        try {
            localAudioTrack?.dispose()
        } catch (_: Exception) {
        }
        try {
            audioSource?.dispose()
        } catch (_: Exception) {
        }
        try {
            peerConnection?.close()
            peerConnection?.dispose()
        } catch (_: Exception) {
        }
        peerConnection = null
        try {
            factory?.dispose()
        } catch (_: Exception) {
        }
        factory = null
        try {
            eglBase.release()
        } catch (_: Exception) {
        }
    }

    private fun simpleSdpObserver(
        tag: String,
        onSuccess: () -> Unit,
        onFailure: (String?) -> Unit = {}
    ) = object : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() { onSuccess() }
        override fun onCreateFailure(err: String?) {
            Log.w(TAG, "$tag create fail: $err")
            onFailure(err)
        }
        override fun onSetFailure(err: String?) {
            Log.w(TAG, "$tag set fail: $err")
            onFailure(err)
        }
    }

    companion object {
        private const val TAG = "WebRtcCallEngine"
    }
}
