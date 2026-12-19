package com.example.media

import android.content.Context
import android.util.Log
import com.example.data.CallSession
import com.example.data.FriendSocialRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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

/**
 * Real peer-to-peer WebRTC voice & video engine using Firestore for SDP Offer/Answer
 * and ICE candidate exchange. Uses public STUN + TURN relay servers so calls connect
 * reliably across both Wi-Fi and carrier 4G/5G CGNAT networks.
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

    private val _localVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrack: StateFlow<VideoTrack?> = _localVideoTrack.asStateFlow()

    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _hasRemoteAudio = MutableStateFlow(false)
    val hasRemoteAudio: StateFlow<Boolean> = _hasRemoteAudio.asStateFlow()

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
    private val seenCandidateIds = mutableSetOf<String>()
    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
    private var sessionJob: Job? = null
    private var iceJob: Job? = null

    fun start(hasAudioPermission: Boolean, hasCameraPermission: Boolean) {
        if (started || disposed) return
        started = true
        try {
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

            // STUN + TURN relay servers so audio & video traverse strict 4G/5G carrier NATs
            val iceServers = listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun.relay.metered.ca:80").createIceServer(),
                PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
                    .setUsername("openrelayproject")
                    .setPassword("openrelayproject")
                    .createIceServer(),
                PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443")
                    .setUsername("openrelayproject")
                    .setPassword("openrelayproject")
                    .createIceServer(),
                PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
                    .setUsername("openrelayproject")
                    .setPassword("openrelayproject")
                    .createIceServer(),
                PeerConnection.IceServer.builder("turns:openrelay.metered.ca:443?transport=tcp")
                    .setUsername("openrelayproject")
                    .setPassword("openrelayproject")
                    .createIceServer()
            )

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
                    scope.launch {
                        repo.addIceCandidate(
                            callId = callId,
                            candidate = candidate.sdp,
                            sdpMid = candidate.sdpMid ?: "",
                            sdpMLineIndex = candidate.sdpMLineIndex
                        )
                    }
                }

                override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                    when (newState) {
                        PeerConnection.IceConnectionState.CHECKING -> {
                            if (!_isConnected.value) {
                                _connectionLabel.value = "Finding relay path…"
                            }
                        }
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> {
                            _isConnected.value = true
                            _connectionLabel.value = if (isVideoCall) "Live Video & Voice Connected" else "HD Voice Connected"
                        }
                        PeerConnection.IceConnectionState.DISCONNECTED -> {
                            _isConnected.value = false
                            _connectionLabel.value = "Network weak — reconnecting…"
                        }
                        PeerConnection.IceConnectionState.FAILED -> {
                            _isConnected.value = false
                            _connectionLabel.value = "Relay failed — check internet or switch Wi-Fi/4G"
                        }
                        else -> Unit
                    }
                }

                override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                    when (newState) {
                        PeerConnection.PeerConnectionState.CONNECTED -> {
                            _isConnected.value = true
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
                            _connectionLabel.value = "Connection blocked — try Wi-Fi or check data"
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
            }) ?: return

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
                createAndSendOffer(pc)
            }
        } catch (e: Exception) {
            Log.e(TAG, "WebRTC start failed", e)
            _connectionLabel.value = "Media setup failed: ${e.localizedMessage ?: "unknown"}"
        }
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
        val alreadySet = synchronized(iceLock) { remoteDescSet }
        if (alreadySet) return
        if (isCaller) {
            if (session.answerSdp.isNotBlank() && session.answerType.isNotBlank()) {
                val type = SessionDescription.Type.fromCanonicalForm(session.answerType)
                val desc = SessionDescription(type, session.answerSdp)
                pc.setRemoteDescription(simpleSdpObserver("setRemoteAnswer") {
                    flushPendingCandidates(pc)
                }, desc)
            }
        } else {
            if (session.offerSdp.isNotBlank() && session.offerType.isNotBlank()) {
                val type = SessionDescription.Type.fromCanonicalForm(session.offerType)
                val desc = SessionDescription(type, session.offerSdp)
                pc.setRemoteDescription(simpleSdpObserver("setRemoteOffer") {
                    flushPendingCandidates(pc)
                    if (!answerSent) {
                        createAndSendAnswer(pc)
                    }
                }, desc)
            }
        }
    }

    private fun flushPendingCandidates(pc: PeerConnection) {
        val toAdd = synchronized(iceLock) {
            remoteDescSet = true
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

    private fun createAndSendOffer(pc: PeerConnection) {
        if (offerSent || disposed) return
        offerSent = true
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
        }
        pc.createOffer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null || disposed) return
                if (desc.description.length > 23_000) {
                    Log.w(TAG, "Offer SDP unusually large: ${desc.description.length} bytes")
                }
                pc.setLocalDescription(simpleSdpObserver("setLocalOffer") {
                    scope.launch {
                        repo.saveCallOffer(callId, desc.description, desc.type.canonicalForm())
                    }
                }, desc)
            }
            override fun onSetSuccess() {}
            override fun onCreateFailure(err: String?) { Log.w(TAG, "createOffer failed: $err") }
            override fun onSetFailure(err: String?) { Log.w(TAG, "setOffer failed: $err") }
        }, constraints)
    }

    private fun createAndSendAnswer(pc: PeerConnection) {
        if (answerSent || disposed) return
        answerSent = true
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
        }
        pc.createAnswer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null || disposed) return
                if (desc.description.length > 23_000) {
                    Log.w(TAG, "Answer SDP unusually large: ${desc.description.length} bytes")
                }
                pc.setLocalDescription(simpleSdpObserver("setLocalAnswer") {
                    scope.launch {
                        repo.saveCallAnswer(callId, desc.description, desc.type.canonicalForm())
                    }
                }, desc)
            }
            override fun onSetSuccess() {}
            override fun onCreateFailure(err: String?) { Log.w(TAG, "createAnswer failed: $err") }
            override fun onSetFailure(err: String?) { Log.w(TAG, "setAnswer failed: $err") }
        }, constraints)
    }

    private fun createCameraCapturer(): CameraVideoCapturer? {
        val enumerator = Camera2Enumerator(context.applicationContext)
        val devices = enumerator.deviceNames
        // Prefer front selfie camera for video calls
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

    private fun simpleSdpObserver(tag: String, onSuccess: () -> Unit) = object : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() { onSuccess() }
        override fun onCreateFailure(err: String?) { Log.w(TAG, "$tag create fail: $err") }
        override fun onSetFailure(err: String?) { Log.w(TAG, "$tag set fail: $err") }
    }

    companion object {
        private const val TAG = "WebRtcCallEngine"
    }
}
