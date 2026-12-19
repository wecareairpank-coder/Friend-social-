package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.CallSession
import com.example.data.NotificationItem
import com.example.media.AppSoundPlayer
import com.example.media.LocalNotificationHelper
import com.example.media.NotificationDeduper
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * Lightweight background foreground-sync service that keeps Firestore notification
 * and incoming call listeners active while the app is minimized or swiped away.
 * (For wake-up after full OS force-stop, deploy a Firebase Cloud Function + FCM.)
 */
class FriendSocialBackgroundService : Service() {

    private var notifReg: ListenerRegistration? = null
    private var callReg: ListenerRegistration? = null
    private var prefsReg: ListenerRegistration? = null
    private var listeningUid: String? = null
    private var notifsInitialized = false
    private var activeRingingCallId: String? = null
    private var notificationsEnabled = true
    private var soundEnabled = true
    private var soundPlayer: AppSoundPlayer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        soundPlayer = AppSoundPlayer(applicationContext)
        LocalNotificationHelper.ensureChannels(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP_RINGING) {
            soundPlayer?.stopIncomingRinging()
            return START_STICKY
        }

        val uid = Firebase.auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val notification = LocalNotificationHelper.buildBackgroundSyncNotification(applicationContext)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    LocalNotificationHelper.SYNC_NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(LocalNotificationHelper.SYNC_NOTIF_ID, notification)
            }
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (listeningUid != uid) {
            detachListeners()
            listeningUid = uid
            notifsInitialized = false
            NotificationDeduper.resetForUser(uid)
            attachListeners(uid)
        }

        return START_STICKY
    }

    private fun attachListeners(uid: String) {
        val db = try {
            FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        } catch (_: Exception) {
            return
        }
        val est = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

        prefsReg = db.collection("users").document(uid)
            .collection("private").document("info")
            .addSnapshotListener { snap, _ ->
                if (snap != null && snap.exists()) {
                    notificationsEnabled = snap.getBoolean("notificationsEnabled") ?: true
                    soundEnabled = snap.getBoolean("soundEnabled") ?: true
                }
            }

        notifReg = db.collection("users").document(uid)
            .collection("notifications")
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                val items = snap.toObjects(NotificationItem::class.java, est)
                if (!notifsInitialized) {
                    items.forEach { NotificationDeduper.markSeen(it.id) }
                    notifsInitialized = true
                    return@addSnapshotListener
                }
                for (item in items) {
                    if (item.read) continue
                    if (!NotificationDeduper.markSeen(item.id)) continue
                    if (item.actorId == uid) continue
                    if (item.kind == "call") continue

                    if (soundEnabled && !NotificationDeduper.isAppInForeground) {
                        soundPlayer?.playMessageReceived()
                    }
                    if (notificationsEnabled) {
                        val resolvedChatId = when {
                            item.chatId.isNotBlank() -> item.chatId
                            item.kind == "message" && item.actorId.isNotBlank() -> {
                                val pair = listOf(uid, item.actorId).sorted()
                                "${pair[0]}_${pair[1]}"
                            }
                            else -> ""
                        }
                        val targetUserId = if (resolvedChatId.isBlank() && item.actorId.isNotBlank()) item.actorId else ""
                        LocalNotificationHelper.showActivityNotification(
                            context = applicationContext,
                            id = item.id.hashCode(),
                            title = item.title.ifBlank { "Friend Social" },
                            body = item.body,
                            playSound = soundEnabled,
                            chatId = resolvedChatId,
                            userId = targetUserId
                        )
                    }
                }
            }

        callReg = db.collection("calls")
            .whereArrayContains("memberUids", uid)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                val calls = snap.toObjects(CallSession::class.java, est)
                val incoming = calls.firstOrNull { it.status == "ringing" && it.calleeId == uid }
                if (incoming != null) {
                    if (activeRingingCallId != incoming.id) {
                        activeRingingCallId = incoming.id
                        if (!NotificationDeduper.isAppInForeground) {
                            if (soundEnabled) soundPlayer?.startIncomingRinging()
                            val callerName = incoming.callerName.ifBlank { "Someone" }
                            LocalNotificationHelper.showIncomingCallNotification(
                                context = applicationContext,
                                callerName = callerName,
                                callType = incoming.callType,
                                callId = incoming.id,
                                callerId = incoming.callerId
                            )
                            // Also attempt direct full-screen launch for OEMs that permit background call pop-up
                            try {
                                startActivity(
                                    LocalNotificationHelper.buildIncomingCallIntent(
                                        context = applicationContext,
                                        callId = incoming.id,
                                        callerId = incoming.callerId,
                                        callerName = callerName,
                                        callType = incoming.callType
                                    )
                                )
                            } catch (_: Exception) {
                                // System full-screen intent notification handles lock-screen wake-up cleanly
                            }
                        }
                    }
                } else if (activeRingingCallId != null) {
                    activeRingingCallId = null
                    soundPlayer?.stopIncomingRinging()
                    if (!NotificationDeduper.isAppInForeground) {
                        LocalNotificationHelper.cancelCallNotification(applicationContext)
                    }
                }
            }
    }

    private fun detachListeners() {
        notifReg?.remove()
        notifReg = null
        callReg?.remove()
        callReg = null
        prefsReg?.remove()
        prefsReg = null
        activeRingingCallId = null
        soundPlayer?.stopAllCallSounds()
    }

    private fun stopSelfCleanly() {
        detachListeners()
        listeningUid = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        detachListeners()
        soundPlayer?.release()
        soundPlayer = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.service.ACTION_START_SYNC"
        const val ACTION_STOP = "com.example.service.ACTION_STOP_SYNC"
        const val ACTION_STOP_RINGING = "com.example.service.ACTION_STOP_RINGING"

        fun start(context: Context) {
            try {
                val intent = Intent(context, FriendSocialBackgroundService::class.java).apply {
                    action = ACTION_START
                }
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Gracefully ignore Android 12+ background start restrictions
            }
        }

        fun stopRinging(context: Context) {
            try {
                val intent = Intent(context, FriendSocialBackgroundService::class.java).apply {
                    action = ACTION_STOP_RINGING
                }
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context, FriendSocialBackgroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            } catch (_: Exception) {
                try {
                    context.stopService(Intent(context, FriendSocialBackgroundService::class.java))
                } catch (_: Exception) {
                }
            }
        }
    }
}
