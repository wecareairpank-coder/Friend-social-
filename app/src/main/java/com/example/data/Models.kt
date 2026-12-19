package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val username: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val bio: String = "",
    val avatarUrl: String = "",
    val avatarBase64: String = "",
    val coverUrl: String = "",
    val coverBase64: String = "",
    val accountPrivacy: String = "public",
    val accountStatus: String = "active",
    val followersCount: Long = 0L,
    val followingCount: Long = 0L,
    val reelsCount: Long = 0L,
    val verified: Boolean = false,
    val online: Boolean = false,
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val fullName: String get() = "$firstName $lastName".trim().ifBlank { username.ifBlank { "Member" } }
}

@Keep
@IgnoreExtraProperties
data class UserPrivateInfo(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val dateOfBirth: String = "",
    val twoStepEnabled: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val privateMessagesFrom: String = "everyone",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FollowEdge(
    @DocumentId val id: String = "",
    val followerId: String = "",
    val targetId: String = "",
    val status: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PostItem(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val authorName: String = "",
    val caption: String = "",
    val mediaUrl: String = "",
    val thumbnailBase64: String = "",
    val accentIndex: Long = 0L,
    val likesCount: Long = 0L,
    val commentsCount: Long = 0L,
    val status: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReelItem(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val authorName: String = "",
    val caption: String = "",
    val hashtags: String = "",
    val musicTrack: String = "",
    val musicSourceReelId: String = "",
    val filterName: String = "Original",
    val filterIntensity: Double = 1.0,
    val videoUrl: String = "",
    val localVideoPath: String = "",
    val thumbnailBase64: String = "",
    val mediaChunkCount: Long = 0L,
    val trimStartSec: Long = 0L,
    val trimEndSec: Long = 0L,
    val overlayText: String = "",
    val speedLabel: String = "1.0x",
    val durationSec: Long = 15L,
    val accentIndex: Long = 0L,
    val likesCount: Long = 0L,
    val commentsCount: Long = 0L,
    val bookmarksCount: Long = 0L,
    val sharesCount: Long = 0L,
    val viewsCount: Long = 0L,
    val status: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReelComment(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val body: String = "",
    val replyToAuthor: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatusStory(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val authorName: String = "",
    val kind: String = "text",
    val contentText: String = "",
    val thumbnailBase64: String = "",
    val musicTrack: String = "",
    val musicSourceReelId: String = "",
    val videoUrl: String = "",
    val localVideoPath: String = "",
    val accentIndex: Long = 0L,
    val privacy: String = "public",
    val viewsCount: Long = 0L,
    val commentsCount: Long = 0L,
    val status: String = "active",
    val expiresAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatusComment(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val authorName: String = "",
    val body: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedMusicTrack(
    @DocumentId val id: String = "",
    val title: String = "",
    val creatorId: String = "",
    val creatorUsername: String = "",
    val sourceReelId: String = "",
    val builtInTrackId: String = "",
    val usesCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatThread(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val memberUsernames: Map<String, String> = emptyMap(),
    val isGroup: Boolean = false,
    val groupName: String = "",
    val groupAdminId: String = "",
    val lastMessage: String = "",
    val lastSenderId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val memberUids: List<String> = emptyList(),
    val senderId: String = "",
    val senderName: String = "",
    val kind: String = "text",
    val body: String = "",
    val replyPreview: String = "",
    val thumbnailBase64: String = "",
    val audioBase64: String = "",
    val audioDurationSec: Long = 0L,
    val forwarded: Boolean = false,
    val seen: Boolean = false,
    val deleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val callerId: String = "",
    val callerName: String = "",
    val calleeId: String = "",
    val calleeName: String = "",
    val memberUids: List<String> = emptyList(),
    val callType: String = "voice",
    val status: String = "ringing",
    val offerSdp: String = "",
    val offerType: String = "",
    val answerSdp: String = "",
    val answerType: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class IceCandidatePayload(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val candidate: String = "",
    val sdpMid: String = "",
    val sdpMLineIndex: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LiveStream(
    @DocumentId val id: String = "",
    val hostId: String = "",
    val hostUsername: String = "",
    val hostName: String = "",
    val title: String = "",
    val category: String = "Lifestyle",
    val quality: String = "SD Adaptive",
    val status: String = "live",
    val viewerCount: Long = 0L,
    val reactionsCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LiveComment(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val body: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class NotificationItem(
    @DocumentId val id: String = "",
    val actorId: String = "",
    val actorName: String = "",
    val chatId: String = "",
    val kind: String = "info",
    val title: String = "",
    val body: String = "",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SponsorshipPackage(
    @DocumentId val id: String = "",
    val title: String = "",
    val targetViews: Long = 1000L,
    val priceInr: Long = 499L,
    val minDays: Long = 1L,
    val maxDays: Long = 30L,
    val available: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SponsorshipCampaign(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerUsername: String = "",
    val reelId: String = "",
    val reelCaption: String = "",
    val packageId: String = "",
    val packageTitle: String = "",
    val targetUniqueViews: Long = 1000L,
    val uniqueViewsCount: Long = 0L,
    val priceInr: Long = 499L,
    val startDateMs: Long = 0L,
    val endDateMs: Long = 0L,
    val status: String = "pending_payment",
    val paymentStatus: String = "pending",
    val razorpayOrderId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PaymentRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val campaignId: String = "",
    val packageId: String = "",
    val amountInr: Long = 0L,
    val currency: String = "INR",
    val status: String = "created",
    val razorpayOrderId: String = "",
    val razorpayPaymentId: String = "",
    val method: String = "razorpay",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReportItem(
    @DocumentId val id: String = "",
    val reporterId: String = "",
    val targetType: String = "support",
    val targetId: String = "",
    val reason: String = "",
    val details: String = "",
    val status: String = "open",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppSettings(
    @DocumentId val id: String = "",
    val sponsorshipsEnabled: Boolean = true,
    val liveStreamingEnabled: Boolean = true,
    val callingEnabled: Boolean = true,
    val minWatchSeconds: Long = 3L,
    val supportEmail: String = "saidull8011003074@gmail.com",
    val announcementBanner: String = "",
    val upiId: String = "",
    val upiPayeeName: String = "Friend Social",
    val razorpayKeyId: String = "",
    val upiEnabled: Boolean = true,
    val razorpayEnabled: Boolean = true,
    val bankDetails: String = "",
    val paymentInstructions: String = ""
)

@Keep
@IgnoreExtraProperties
data class AdminLogItem(
    @DocumentId val id: String = "",
    val adminId: String = "",
    val action: String = "",
    val targetId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class FeedReelEntry(
    val reel: ReelItem,
    val sponsoredCampaign: SponsorshipCampaign? = null
)
