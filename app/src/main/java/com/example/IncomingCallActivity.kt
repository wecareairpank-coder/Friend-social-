package com.example

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.media.AppSoundPlayer
import com.example.media.LocalNotificationHelper
import com.example.service.FriendSocialBackgroundService
import com.example.ui.components.LuxuryAvatar
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.FriendSocialTheme
import com.example.ui.theme.ObsidianBg
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * Full-screen incoming call Activity shown over the lock screen and waking up the display
 * when a voice or video call arrives while Friend Social is closed or locked.
 */
class IncomingCallActivity : ComponentActivity() {

    private var callListener: ListenerRegistration? = null
    private var soundPlayer: AppSoundPlayer? = null
    private var activeCallId: String = ""
    private var callerName: String = "Someone"
    private var callerId: String = ""
    private var callType: String = "voice"
    private var handledAction = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockScreenDisplay()
        readExtras(intent)

        // Stop the service ringtone once this dedicated full-screen UI takes over ringing
        FriendSocialBackgroundService.stopRinging(applicationContext)
        soundPlayer = AppSoundPlayer(applicationContext).also {
            it.startIncomingRinging()
        }

        val db = try {
            FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        } catch (_: Exception) {
            null
        }

        setContent {
            FriendSocialTheme(darkTheme = true) {
                var avatarUrl by remember { mutableStateOf("") }
                var avatarBase64 by remember { mutableStateOf("") }
                var displayName by remember { mutableStateOf(callerName) }
                val isVideo = callType == "video"

                LaunchedEffect(callerId, db) {
                    if (callerId.isNotBlank() && db != null) {
                        db.collection("users").document(callerId).get()
                            .addOnSuccessListener { snap ->
                                if (snap.exists()) {
                                    avatarUrl = snap.getString("avatarUrl").orEmpty()
                                    avatarBase64 = snap.getString("avatarBase64").orEmpty()
                                    val full = snap.getString("fullName").orEmpty()
                                    if (full.isNotBlank()) displayName = full
                                }
                            }
                    }
                }

                DisposableEffect(activeCallId, db) {
                    if (activeCallId.isNotBlank() && db != null) {
                        callListener?.remove()
                        callListener = db.collection("calls").document(activeCallId)
                            .addSnapshotListener { snap, _ ->
                                val status = snap?.getString("status").orEmpty()
                                if (!handledAction && snap != null && snap.exists() && status != "ringing") {
                                    finishSafely()
                                }
                            }
                    }
                    onDispose {
                        callListener?.remove()
                        callListener = null
                    }
                }

                BackHandler {
                    // Prevent accidental back-button dismissal of an active ringing call
                }

                FullScreenIncomingCallContent(
                    callerName = displayName,
                    isVideo = isVideo,
                    avatarUrl = avatarUrl,
                    avatarBase64 = avatarBase64,
                    onDecline = { declineCall(db) },
                    onAccept = { acceptCall(db) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readExtras(intent)
    }

    private fun readExtras(intent: Intent?) {
        activeCallId = intent?.getStringExtra(LocalNotificationHelper.EXTRA_CALL_ID).orEmpty()
        callerName = intent?.getStringExtra(LocalNotificationHelper.EXTRA_CALLER_NAME)
            ?.takeIf { it.isNotBlank() } ?: "Someone"
        callerId = intent?.getStringExtra(LocalNotificationHelper.EXTRA_CALLER_ID).orEmpty()
        callType = intent?.getStringExtra(LocalNotificationHelper.EXTRA_CALL_TYPE)
            ?.takeIf { it.isNotBlank() } ?: "voice"
    }

    @Suppress("DEPRECATION")
    private fun configureLockScreenDisplay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun acceptCall(db: FirebaseFirestore?) {
        if (handledAction) return
        handledAction = true
        stopRingingAndCancelNotif()

        val launchMain = {
            if (activeCallId.isNotBlank() && db != null) {
                db.collection("calls").document(activeCallId)
                    .update("status", "accepted")
            }
            val mainIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(LocalNotificationHelper.EXTRA_OPEN_CALLS, true)
                if (activeCallId.isNotBlank()) {
                    putExtra(LocalNotificationHelper.EXTRA_ACCEPT_CALL_ID, activeCallId)
                }
            }
            startActivity(mainIntent)
            finish()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val km = getSystemService(KEYGUARD_SERVICE) as? KeyguardManager
            if (km != null && km.isKeyguardLocked) {
                km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() = launchMain()
                    override fun onDismissError() = launchMain()
                    override fun onDismissCancelled() {
                        // Still enter the call on top of lock screen if user cancels unlock
                        launchMain()
                    }
                })
                return
            }
        }
        launchMain()
    }

    private fun declineCall(db: FirebaseFirestore?) {
        if (handledAction) return
        handledAction = true
        stopRingingAndCancelNotif()
        if (activeCallId.isNotBlank() && db != null) {
            db.collection("calls").document(activeCallId)
                .update(
                    mapOf(
                        "status" to "rejected",
                        "endedAt" to FieldValue.serverTimestamp()
                    )
                )
        }
        finish()
    }

    private fun finishSafely() {
        if (isFinishing) return
        stopRingingAndCancelNotif()
        finish()
    }

    private fun stopRingingAndCancelNotif() {
        soundPlayer?.stopAllCallSounds()
        FriendSocialBackgroundService.stopRinging(applicationContext)
        LocalNotificationHelper.cancelCallNotification(applicationContext)
    }

    override fun onDestroy() {
        callListener?.remove()
        callListener = null
        soundPlayer?.release()
        soundPlayer = null
        super.onDestroy()
    }
}

@Composable
private fun FullScreenIncomingCallContent(
    callerName: String,
    isVideo: Boolean,
    avatarUrl: String,
    avatarBase64: String,
    onDecline: () -> Unit,
    onAccept: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "ring_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val acceptScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "accept_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        ObsidianBg,
                        Color(0xFF1A1612),
                        ObsidianBg
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Top brand pill
        Surface(
            color = Color.White.copy(alpha = 0.08f),
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.35f)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 36.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isVideo) Icons.Default.Videocam else Icons.Default.Call,
                    contentDescription = null,
                    tint = ChampagneGold,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isVideo) "Friend Social • Video Call" else "Friend Social • Voice Call",
                    style = MaterialTheme.typography.labelLarge,
                    color = ChampagneGold
                )
            }
        }

        // Center pulsing avatar + caller name
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(148.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(ChampagneGold.copy(alpha = 0.16f))
                )
                LuxuryAvatar(
                    name = callerName,
                    imageUrl = avatarUrl,
                    avatarBase64 = avatarBase64,
                    size = 124.dp,
                    ringActive = true
                )
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = callerName,
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Text(
                text = if (isVideo) "Incoming video call…" else "Incoming voice call…",
                style = MaterialTheme.typography.titleMedium,
                color = ChampagneGold,
                textAlign = TextAlign.Center
            )
        }

        // Giant full-screen Decline & Accept buttons
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 42.dp, vertical = 56.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = onDecline,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(CrimsonAlert)
                        .testTag("incoming_decline_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.CallEnd,
                        contentDescription = "Decline call",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Text("Decline", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = onAccept,
                    modifier = Modifier
                        .size(72.dp)
                        .scale(acceptScale)
                        .clip(CircleShape)
                        .background(EmeraldOnline)
                        .testTag("incoming_accept_button")
                ) {
                    Icon(
                        imageVector = if (isVideo) Icons.Default.Videocam else Icons.Default.Call,
                        contentDescription = "Accept call",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Text("Answer", style = MaterialTheme.typography.labelLarge, color = EmeraldOnline)
            }
        }
    }
}
