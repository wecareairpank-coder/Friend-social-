package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object VoiceLimits {
    const val MAX_DURATION_SEC = 45
    const val MAX_AUDIO_BASE64_LEN = 580_000
}

data class RecordedVoiceNote(
    val file: File,
    val base64: String,
    val durationSec: Long
)

/**
 * High-clarity AAC voice note recorder using VOICE_COMMUNICATION source
 * (activates device hardware echo cancellation & noise suppression when available).
 */
class VoiceNoteRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var startedAtMs: Long = 0L

    @Suppress("DEPRECATION")
    fun start(): Result<Unit> = runCatching {
        stopSilently()
        val dir = File(context.cacheDir, "voice_notes").apply { mkdirs() }
        val file = File(dir, "vn_${UUID.randomUUID()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            MediaRecorder()
        }
        try {
            // VOICE_COMMUNICATION provides crisp speech with built-in AEC/NS on modern phones
            mr.setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
        } catch (_: Exception) {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
        }
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mr.setAudioEncodingBitRate(64_000)
        mr.setAudioSamplingRate(44_100)
        mr.setAudioChannels(1)
        mr.setMaxDuration(VoiceLimits.MAX_DURATION_SEC * 1000)
        mr.setOutputFile(file.absolutePath)
        mr.prepare()
        mr.start()

        recorder = mr
        currentFile = file
        startedAtMs = System.currentTimeMillis()
    }

    fun getNormalizedAmplitude(): Float {
        return try {
            val amp = recorder?.maxAmplitude ?: 0
            (amp / 16000f).coerceIn(0.08f, 1f)
        } catch (_: Exception) {
            0.08f
        }
    }

    suspend fun stopAndEncode(): Result<RecordedVoiceNote> = withContext(Dispatchers.IO) {
        runCatching {
            val mr = recorder ?: throw IllegalStateException("Recorder is not active")
            val file = currentFile ?: throw IllegalStateException("No audio file found")
            val elapsedSec = ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceIn(1L, VoiceLimits.MAX_DURATION_SEC.toLong())
            recorder = null
            try {
                mr.stop()
            } finally {
                mr.release()
            }
            if (!file.exists() || file.length() == 0L) {
                throw IllegalStateException("Voice recording was too short or empty.")
            }
            val rawBytes = file.readBytes()
            val encoded = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
            if (encoded.length > VoiceLimits.MAX_AUDIO_BASE64_LEN) {
                throw IllegalStateException("Voice note is too long. Please keep it under 45 seconds.")
            }
            RecordedVoiceNote(file = file, base64 = encoded, durationSec = elapsedSec)
        }
    }

    fun cancel() {
        val f = currentFile
        stopSilently()
        try {
            f?.delete()
        } catch (_: Exception) {
        }
    }

    private fun stopSilently() {
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        currentFile = null
    }
}

/**
 * Plays Base64-encoded AAC voice notes cleanly over speech audio attributes.
 */
class VoiceNotePlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    private var activeId: String? = null

    fun playBase64(
        messageId: String,
        base64: String,
        onCompletion: () -> Unit,
        onError: (String) -> Unit
    ) {
        stop()
        if (base64.isBlank()) {
            onError("No audio data attached to this voice message.")
            return
        }
        try {
            val cacheDir = File(context.cacheDir, "voice_notes").apply { mkdirs() }
            val file = File(cacheDir, "play_${messageId}.m4a")
            if (!file.exists() || file.length() == 0L) {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                FileOutputStream(file).use { it.write(bytes) }
            }
            if (!file.exists() || file.length() == 0L) {
                onError("Voice message file is empty.")
                return
            }
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setVolume(1.0f, 1.0f)
                setOnPreparedListener { start() }
                setOnCompletionListener {
                    stop()
                    onCompletion()
                }
                setOnErrorListener { _, _, _ ->
                    try { file.delete() } catch (_: Exception) {}
                    stop()
                    onError("Unable to play voice message.")
                    true
                }
                prepareAsync()
            }
            player = mp
            activeId = messageId
        } catch (e: Exception) {
            onError(e.localizedMessage ?: "Failed to decode voice note.")
        }
    }

    fun progress(): Float {
        val mp = player ?: return 0f
        return try {
            val dur = mp.duration
            if (dur > 0) (mp.currentPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
        } catch (_: Exception) {
            0f
        }
    }

    fun currentMessageId(): String? = activeId

    fun stop() {
        val mp = player
        player = null
        activeId = null
        if (mp != null) {
            try {
                if (mp.isPlaying) mp.stop()
            } catch (_: Exception) {
            }
            try {
                mp.reset()
                mp.release()
            } catch (_: Exception) {
            }
        }
    }
}

/**
 * Configures Android AudioManager for crystal-clear two-way voice/video call audio
 * (communication mode, audio focus, mic mute, speaker vs earpiece routing).
 */
class CallAudioController(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previousMode: Int = audioManager.mode
    private var previousSpeaker: Boolean = isSpeakerCurrentlyOn()
    private var previousMute: Boolean = audioManager.isMicrophoneMute
    private var focusRequest: AudioFocusRequest? = null

    fun acquireCallMode(speakerOn: Boolean) {
        try {
            previousMode = audioManager.mode
            previousSpeaker = isSpeakerCurrentlyOn()
            previousMute = audioManager.isMicrophoneMute
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                focusRequest = req
                audioManager.requestAudioFocus(req)
            }
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            setSpeakerphone(speakerOn)
        } catch (_: Exception) {
        }
    }

    fun setMicMuted(muted: Boolean) {
        try {
            audioManager.isMicrophoneMute = muted
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    fun setSpeakerphone(enabled: Boolean) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val targetType = if (enabled) AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                val device = audioManager.availableCommunicationDevices.firstOrNull { it.type == targetType }
                if (device != null) {
                    audioManager.setCommunicationDevice(device)
                } else {
                    audioManager.clearCommunicationDevice()
                }
            } else {
                audioManager.isSpeakerphoneOn = enabled
            }
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun isSpeakerCurrentlyOn(): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        } else {
            audioManager.isSpeakerphoneOn
        }
    } catch (_: Exception) {
        false
    }

    @Suppress("DEPRECATION")
    fun release() {
        try {
            audioManager.isMicrophoneMute = previousMute
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                audioManager.isSpeakerphoneOn = previousSpeaker
            }
            audioManager.mode = previousMode
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            }
        } catch (_: Exception) {
        }
    }
}
