package com.example.media

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.example.IncomingCallActivity
import com.example.MainActivity
import com.example.R
import com.example.service.CallActionReceiver
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates crisp, subtle synthesized UI sound effects (send pop, receive chime)
 * and manages incoming call ringtone + outgoing ringback tone.
 */
class AppSoundPlayer(private val context: Context) {

    private var activeEffect: MediaPlayer? = null
    private var incomingRingtone: Ringtone? = null
    private var ringbackPlayer: MediaPlayer? = null

    private fun ensureWavFile(name: String, generator: () -> ByteArray): File {
        val dir = File(context.cacheDir, "ui_sounds").apply { mkdirs() }
        val file = File(dir, name)
        if (!file.exists() || file.length() == 0L) {
            FileOutputStream(file).use { it.write(generator()) }
        }
        return file
    }

    fun playMessageSent() {
        try {
            val file = ensureWavFile("msg_sent_v1.wav") { buildMessageSentWav() }
            playOneShot(file, volume = 0.65f, usage = AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        } catch (_: Exception) {
        }
    }

    fun playMessageReceived() {
        try {
            val file = ensureWavFile("msg_recv_v1.wav") { buildMessageReceivedWav() }
            playOneShot(file, volume = 0.85f, usage = AudioAttributes.USAGE_NOTIFICATION)
        } catch (_: Exception) {
        }
    }

    private fun playOneShot(file: File, volume: Float, usage: Int) {
        try {
            activeEffect?.release()
        } catch (_: Exception) {
        }
        val mp = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            setDataSource(file.absolutePath)
            setVolume(volume, volume)
            setOnPreparedListener { start() }
            setOnCompletionListener {
                it.release()
                if (activeEffect === it) activeEffect = null
            }
            setOnErrorListener { player, _, _ ->
                player.release()
                if (activeEffect === player) activeEffect = null
                true
            }
            prepareAsync()
        }
        activeEffect = mp
    }

    fun startIncomingRinging() {
        stopOutgoingRingback()
        if (incomingRingtone?.isPlaying == true) return
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val rt = RingtoneManager.getRingtone(context.applicationContext, uri)
            if (rt != null) {
                rt.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    rt.isLooping = true
                }
                rt.play()
                incomingRingtone = rt
            }
            vibratePattern(longArrayOf(0, 500, 700, 500), repeatIndex = 0)
        } catch (_: Exception) {
        }
    }

    fun startOutgoingRingback() {
        stopIncomingRinging()
        if (ringbackPlayer != null) return
        try {
            val file = ensureWavFile("call_ringback_v1.wav") { buildRingbackWav() }
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(file.absolutePath)
                isLooping = true
                setVolume(0.45f, 0.45f)
                setOnPreparedListener { start() }
                prepareAsync()
            }
            ringbackPlayer = mp
        } catch (_: Exception) {
        }
    }

    fun stopIncomingRinging() {
        try {
            incomingRingtone?.stop()
        } catch (_: Exception) {
        }
        incomingRingtone = null
        stopVibration()
    }

    fun stopOutgoingRingback() {
        try {
            ringbackPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            ringbackPlayer?.release()
        } catch (_: Exception) {
        }
        ringbackPlayer = null
    }

    fun stopAllCallSounds() {
        stopIncomingRinging()
        stopOutgoingRingback()
    }

    fun release() {
        stopAllCallSounds()
        try {
            activeEffect?.release()
        } catch (_: Exception) {
        }
        activeEffect = null
    }

    @Suppress("DEPRECATION")
    private fun vibrator(): Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Exception) {
        null
    }

    @Suppress("DEPRECATION")
    private fun vibratePattern(pattern: LongArray, repeatIndex: Int) {
        try {
            val vib = vibrator() ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(pattern, repeatIndex))
            } else {
                vib.vibrate(pattern, repeatIndex)
            }
        } catch (_: Exception) {
        }
    }

    private fun stopVibration() {
        try {
            vibrator()?.cancel()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val SAMPLE_RATE = 22_050

        private fun buildMessageSentWav(): ByteArray {
            val durationSec = 0.14
            val count = (SAMPLE_RATE * durationSec).toInt()
            val pcm = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toDouble() / SAMPLE_RATE
                val freq = 420.0 + (t / durationSec) * 440.0
                val env = (1.0 - exp(-t * 95.0)) * exp(-t * 28.0)
                val sample = sin(2.0 * PI * freq * t) * env * 0.42
                pcm[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            return wrapPcmAsWav(pcm, SAMPLE_RATE)
        }

        private fun buildMessageReceivedWav(): ByteArray {
            val durationSec = 0.34
            val count = (SAMPLE_RATE * durationSec).toInt()
            val pcm = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toDouble() / SAMPLE_RATE
                val note1 = if (t < 0.16) sin(2.0 * PI * 659.25 * t) * exp(-t * 16.0) else 0.0
                val t2 = (t - 0.10).coerceAtLeast(0.0)
                val note2 = if (t >= 0.10) sin(2.0 * PI * 880.0 * t2) * exp(-t2 * 13.0) else 0.0
                val sample = (note1 * 0.35 + note2 * 0.42)
                pcm[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            return wrapPcmAsWav(pcm, SAMPLE_RATE)
        }

        private fun buildRingbackWav(): ByteArray {
            val durationSec = 2.8
            val count = (SAMPLE_RATE * durationSec).toInt()
            val pcm = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toDouble() / SAMPLE_RATE
                val sample = if (t < 0.85) {
                    val env = minOf(1.0, t / 0.03) * minOf(1.0, (0.85 - t) / 0.04)
                    (sin(2.0 * PI * 440.0 * t) * 0.18 + sin(2.0 * PI * 480.0 * t) * 0.18) * env
                } else 0.0
                pcm[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            return wrapPcmAsWav(pcm, SAMPLE_RATE)
        }

        fun wrapPcmAsWav(pcm: ShortArray, sampleRate: Int): ByteArray {
            val dataSize = pcm.size * 2
            val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
            buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
            buffer.putInt(36 + dataSize)
            buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
            buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
            buffer.putInt(16) // PCM chunk size
            buffer.putShort(1) // AudioFormat PCM
            buffer.putShort(1) // Mono
            buffer.putInt(sampleRate)
            buffer.putInt(sampleRate * 2) // byte rate
            buffer.putShort(2) // block align
            buffer.putShort(16) // bits per sample
            buffer.put("data".toByteArray(Charsets.US_ASCII))
            buffer.putInt(dataSize)
            for (s in pcm) buffer.putShort(s)
            return buffer.array()
        }
    }
}

/**
 * Shared thread-safe deduplicator so MainActivity and FriendSocialBackgroundService
 * never post duplicate OS notifications or sounds for the same Firestore alert.
 */
object NotificationDeduper {
    private val seenIds = mutableSetOf<String>()
    private var currentUid: String? = null

    @Synchronized
    fun resetForUser(userId: String?) {
        if (currentUid != userId) {
            currentUid = userId
            seenIds.clear()
        }
    }

    @Synchronized
    fun markSeen(notifId: String): Boolean {
        if (seenIds.size > 400) {
            seenIds.clear()
        }
        return seenIds.add(notifId)
    }

    @Volatile
    var isAppInForeground: Boolean = false
}

/**
 * Posts real Android OS notifications with sound, vibration, and tap-to-open chat deep-linking.
 */
object LocalNotificationHelper {
    private const val CHANNEL_MESSAGES = "friend_social_messages"
    private const val CHANNEL_CALLS = "friend_social_calls"
    const val CHANNEL_SYNC = "friend_social_sync"
    const val CALL_NOTIF_ID = 9001
    const val SYNC_NOTIF_ID = 9002

    const val EXTRA_OPEN_CHAT_ID = "open_chat_id"
    const val EXTRA_OPEN_USER_ID = "open_user_id"
    const val EXTRA_OPEN_CALLS = "open_calls"
    const val EXTRA_CALL_ID = "call_id"
    const val EXTRA_CALLER_NAME = "caller_name"
    const val EXTRA_CALLER_ID = "caller_id"
    const val EXTRA_CALL_TYPE = "call_type"
    const val EXTRA_ACCEPT_CALL_ID = "accept_call_id"

    private const val REQ_CALL_FULLSCREEN = 9101
    private const val REQ_CALL_ANSWER = 9102
    private const val REQ_CALL_DECLINE = 9103

    fun canUseFullScreenIntent(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.canUseFullScreenIntent()
        } else {
            true
        }
    }

    fun openFullScreenIntentSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            } catch (_: Exception) {
            }
        }
    }

    fun buildIncomingCallIntent(
        context: Context,
        callId: String,
        callerId: String,
        callerName: String,
        callType: String
    ): Intent {
        return Intent(context, IncomingCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_CALLER_ID, callerId)
            putExtra(EXTRA_CALLER_NAME, callerName)
            putExtra(EXTRA_CALL_TYPE, callType)
        }
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val msgSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val msgChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            "Messages & Activity",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts and sound for new messages, likes, comments, and followers."
            enableVibration(true)
            setSound(
                msgSound,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }

        val callSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val callChannel = NotificationChannel(
            CHANNEL_CALLS,
            "Incoming Voice & Video Calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Full-screen ringing alerts for incoming voice and video calls."
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 600, 500)
            setSound(
                callSound,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }

        val syncChannel = NotificationChannel(
            CHANNEL_SYNC,
            "Background Alerts Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps message and call alerts active while Friend Social runs in the background."
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        nm.createNotificationChannel(msgChannel)
        nm.createNotificationChannel(callChannel)
        nm.createNotificationChannel(syncChannel)
    }

    private fun canNotify(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun openAppIntent(
        context: Context,
        requestCode: Int,
        chatId: String = "",
        userId: String = "",
        openCalls: Boolean = false
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            if (chatId.isNotBlank()) putExtra(EXTRA_OPEN_CHAT_ID, chatId)
            if (userId.isNotBlank()) putExtra(EXTRA_OPEN_USER_ID, userId)
            if (openCalls) putExtra(EXTRA_OPEN_CALLS, true)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildBackgroundSyncNotification(context: Context): android.app.Notification {
        ensureChannels(context)
        return NotificationCompat.Builder(context, CHANNEL_SYNC)
            .setSmallIcon(R.drawable.ic_app_logo_1797664103489)
            .setContentTitle("Friend Social")
            .setContentText("Ready for incoming messages & calls")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent(context, requestCode = SYNC_NOTIF_ID))
            .build()
    }

    fun showActivityNotification(
        context: Context,
        id: Int,
        title: String,
        body: String,
        playSound: Boolean = true,
        chatId: String = "",
        userId: String = ""
    ) {
        ensureChannels(context)
        if (!canNotify(context)) return
        val builder = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_app_logo_1797664103489)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(
                openAppIntent(
                    context = context,
                    requestCode = id,
                    chatId = chatId,
                    userId = userId
                )
            )
        if (playSound) {
            builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            builder.setVibrate(longArrayOf(0, 180, 100, 180))
        } else {
            builder.setSilent(true)
        }
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun showIncomingCallNotification(
        context: Context,
        callerName: String,
        callType: String,
        callId: String = "",
        callerId: String = ""
    ) {
        ensureChannels(context)
        if (!canNotify(context)) return
        val safeName = callerName.ifBlank { "Someone" }
        val isVideo = callType == "video"

        val fullScreenIntent = buildIncomingCallIntent(
            context = context,
            callId = callId,
            callerId = callerId,
            callerName = safeName,
            callType = callType
        )
        val fullScreenPending = PendingIntent.getActivity(
            context,
            REQ_CALL_FULLSCREEN,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_CALLS, true)
            if (callId.isNotBlank()) putExtra(EXTRA_ACCEPT_CALL_ID, callId)
        }
        val answerPending = PendingIntent.getActivity(
            context,
            REQ_CALL_ANSWER,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_DECLINE_CALL
            putExtra(EXTRA_CALL_ID, callId)
        }
        val declinePending = PendingIntent.getBroadcast(
            context,
            REQ_CALL_DECLINE,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callerPerson = Person.Builder()
            .setName(safeName)
            .setImportant(true)
            .build()

        val callStyle = NotificationCompat.CallStyle.forIncomingCall(
            callerPerson,
            declinePending,
            answerPending
        ).setIsVideo(isVideo)

        val builder = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_app_logo_1797664103489)
            .setContentTitle(if (isVideo) "Incoming video call" else "Incoming voice call")
            .setContentText("$safeName is calling you on Friend Social")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            .setVibrate(longArrayOf(0, 500, 600, 500))
            .setStyle(callStyle)
            .addPerson(callerPerson)
            .setContentIntent(fullScreenPending)
            .setFullScreenIntent(fullScreenPending, true)
        try {
            NotificationManagerCompat.from(context).notify(CALL_NOTIF_ID, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun cancelCallNotification(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(CALL_NOTIF_ID)
        } catch (_: Exception) {
        }
    }
}
