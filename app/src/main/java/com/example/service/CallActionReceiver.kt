package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.R
import com.example.media.LocalNotificationHelper
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Handles native incoming call notification actions (Decline) without opening the full UI.
 */
class CallActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_DECLINE_CALL) return
        val callId = intent.getStringExtra(LocalNotificationHelper.EXTRA_CALL_ID).orEmpty()

        FriendSocialBackgroundService.stopRinging(context.applicationContext)
        LocalNotificationHelper.cancelCallNotification(context.applicationContext)

        if (callId.isBlank()) return
        val pendingResult = goAsync()
        try {
            val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
            db.collection("calls").document(callId)
                .update(
                    mapOf(
                        "status" to "rejected",
                        "endedAt" to FieldValue.serverTimestamp()
                    )
                )
                .addOnCompleteListener { pendingResult.finish() }
        } catch (_: Exception) {
            pendingResult.finish()
        }
    }

    companion object {
        const val ACTION_DECLINE_CALL = "com.example.service.ACTION_DECLINE_CALL"
    }
}
