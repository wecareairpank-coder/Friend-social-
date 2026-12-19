package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val PRIMARY_ADMIN_EMAIL = "wecareairpank@gmail.com"

class SponsorshipAdminRepository(private val db: FirebaseFirestore) {

    private val auth get() = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Sign in with Google required.")

    private fun estimate() = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

    // --- Admin RBAC ---
    suspend fun checkIsAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        if (user.isEmailVerified && user.email.equals(PRIMARY_ADMIN_EMAIL, ignoreCase = true)) {
            return true
        }
        return try {
            db.collection("admins").document(user.uid).get().await().exists()
        } catch (_: Exception) {
            false
        }
    }

    // --- Sponsorship Packages ---
    fun observePackages(): Flow<List<SponsorshipPackage>> =
        db.collection("sponsorship_packages").snapshots()
            .map { snap ->
                snap.toObjects(SponsorshipPackage::class.java, estimate())
                    .sortedBy { it.priceInr }
            }

    suspend fun upsertPackage(
        packageId: String?,
        title: String,
        targetViews: Long,
        priceInr: Long,
        minDays: Long,
        maxDays: Long,
        available: Boolean
    ): Result<Unit> {
        val uid = requireUserId()
        return try {
            val ref = if (packageId.isNullOrBlank()) db.collection("sponsorship_packages").document()
            else db.collection("sponsorship_packages").document(packageId)
            ref.set(
                mapOf(
                    "title" to title.trim().take(80),
                    "targetViews" to targetViews.coerceIn(100L, 10_000_000L),
                    "priceInr" to priceInr.coerceIn(1L, 10_000_000L),
                    "minDays" to minDays.coerceIn(1L, 365L),
                    "maxDays" to maxDays.coerceIn(minDays.coerceIn(1L, 365L), 365L),
                    "available" to available,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAdminAction(uid, "upsert_package:${title.take(40)}", ref.id)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "sponsorship_packages")
            Result.failure(e)
        }
    }

    suspend fun seedDefaultPackagesIfEmpty(): Result<Unit> {
        return try {
            if (!checkIsAdmin()) return Result.success(Unit)
            val existing = db.collection("sponsorship_packages").get().await()
            if (existing.isEmpty) {
                val defaults = listOf(
                    Triple("pkg_1k", "Starter 1,000 Unique Views", Pair(1000L, 299L)),
                    Triple("pkg_5k", "Growth 5,000 Unique Views", Pair(5000L, 1199L)),
                    Triple("pkg_10k", "Signature 10,000 Unique Views", Pair(10000L, 2199L)),
                    Triple("pkg_50k", "Premiere 50,000 Unique Views", Pair(50000L, 8999L))
                )
                val batch = db.batch()
                defaults.forEach { (id, title, metrics) ->
                    batch.set(
                        db.collection("sponsorship_packages").document(id),
                        mapOf(
                            "title" to title,
                            "targetViews" to metrics.first,
                            "priceInr" to metrics.second,
                            "minDays" to 1L,
                            "maxDays" to 30L,
                            "available" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "sponsorship_packages")
            Result.failure(e)
        }
    }

    // --- Sponsorship Campaigns ---
    fun observeActiveCampaigns(): Flow<List<SponsorshipCampaign>> =
        db.collection("sponsorship_campaigns")
            .whereEqualTo("status", "active")
            .snapshots()
            .map { snap ->
                val nowMs = System.currentTimeMillis()
                snap.toObjects(SponsorshipCampaign::class.java, estimate())
                    .filter { it.endDateMs > nowMs && it.uniqueViewsCount < it.targetUniqueViews }
            }

    fun observeMyCampaigns(userId: String): Flow<List<SponsorshipCampaign>> =
        db.collection("sponsorship_campaigns")
            .whereEqualTo("ownerId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(SponsorshipCampaign::class.java, estimate())
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeAllCampaignsAdmin(): Flow<List<SponsorshipCampaign>> =
        db.collection("sponsorship_campaigns").snapshots()
            .map { snap ->
                snap.toObjects(SponsorshipCampaign::class.java, estimate())
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    /**
     * Creates a pending sponsorship campaign and pending INR payment intent.
     * IMPORTANT: Never marks paymentStatus = "verified" or status = "active" from client.
     * Activation is performed exclusively by the server-side Razorpay webhook/verification backend
     * (or an authorized admin after settlement verification).
     */
    suspend fun createPendingCampaignWithPayment(
        owner: UserProfile,
        reel: ReelItem,
        pkg: SponsorshipPackage,
        startDateMs: Long,
        endDateMs: Long
    ): Result<Pair<String, String>> {
        val uid = requireUserId()
        return try {
            require(endDateMs > startDateMs) { "End date must be after start date." }
            val campaignRef = db.collection("sponsorship_campaigns").document()
            val paymentRef = db.collection("payments").document()
            val batch = db.batch()
            batch.set(
                campaignRef,
                mapOf(
                    "ownerId" to uid,
                    "ownerUsername" to owner.username,
                    "reelId" to reel.id,
                    "reelCaption" to reel.caption.take(200),
                    "packageId" to pkg.id,
                    "packageTitle" to pkg.title.take(80),
                    "targetUniqueViews" to pkg.targetViews,
                    "uniqueViewsCount" to 0L,
                    "priceInr" to pkg.priceInr,
                    "startDateMs" to startDateMs,
                    "endDateMs" to endDateMs,
                    "status" to "pending_payment",
                    "paymentStatus" to "pending",
                    "razorpayOrderId" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                paymentRef,
                mapOf(
                    "userId" to uid,
                    "campaignId" to campaignRef.id,
                    "packageId" to pkg.id,
                    "amountInr" to pkg.priceInr,
                    "currency" to "INR",
                    "status" to "pending",
                    "razorpayOrderId" to "",
                    "razorpayPaymentId" to "",
                    "method" to "razorpay",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(campaignRef.id to paymentRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "sponsorship_campaigns")
            Result.failure(e)
        }
    }

    /**
     * Mandatory rule: One unique registered user contributes at most ONE qualified view per campaign.
     * Watching the same sponsored Reel 100 times still counts as 1 unique view.
     * Enforced both client-side and atomically in Firestore security rules via !exists + existsAfter.
     */
    suspend fun recordUniqueSponsoredView(campaign: SponsorshipCampaign, watchSeconds: Long): Result<Boolean> {
        val uid = requireUserId()
        if (watchSeconds < 3L) return Result.success(false)
        if (campaign.status != "active") return Result.success(false)
        if (System.currentTimeMillis() >= campaign.endDateMs) return Result.success(false)

        val viewRef = db.collection("sponsorship_campaigns")
            .document(campaign.id)
            .collection("unique_views")
            .document(uid)
        val campRef = db.collection("sponsorship_campaigns").document(campaign.id)

        return try {
            val existing = viewRef.get().await()
            if (existing.exists()) return Result.success(false)

            val newCount = campaign.uniqueViewsCount + 1L
            val nextStatus = if (newCount >= campaign.targetUniqueViews) "completed" else "active"

            val batch = db.batch()
            batch.set(
                viewRef,
                mapOf(
                    "campaignId" to campaign.id,
                    "viewerId" to uid,
                    "watchSeconds" to watchSeconds.coerceAtLeast(3L),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                campRef,
                mapOf(
                    "uniqueViewsCount" to newCount,
                    "status" to nextStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "sponsorship_campaigns/${campaign.id}/unique_views/$uid")
            Result.failure(e)
        }
    }

    suspend fun updateCampaignStatusAdmin(campaignId: String, status: String, paymentStatus: String? = null): Result<Unit> {
        val uid = requireUserId()
        return try {
            val updates = mutableMapOf<String, Any>(
                "status" to status,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (paymentStatus != null) updates["paymentStatus"] = paymentStatus
            db.collection("sponsorship_campaigns").document(campaignId).update(updates).await()
            logAdminAction(uid, "campaign_status:$status", campaignId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "sponsorship_campaigns/$campaignId")
            Result.failure(e)
        }
    }

    // --- Payments ---
    fun observeMyPayments(userId: String): Flow<List<PaymentRecord>> =
        db.collection("payments")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(PaymentRecord::class.java, estimate())
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeAllPaymentsAdmin(): Flow<List<PaymentRecord>> =
        db.collection("payments").snapshots()
            .map { snap ->
                snap.toObjects(PaymentRecord::class.java, estimate())
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun updatePaymentStatusAdmin(paymentId: String, status: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            db.collection("payments").document(paymentId).update(
                mapOf("status" to status, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            logAdminAction(uid, "payment_status:$status", paymentId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "payments/$paymentId")
            Result.failure(e)
        }
    }

    // --- Moderation & Support Reports ---
    suspend fun submitReport(targetType: String, targetId: String, reason: String, details: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            require(reason.trim().isNotEmpty()) { "Please enter a reason." }
            db.collection("reports").document().set(
                mapOf(
                    "reporterId" to uid,
                    "targetType" to targetType,
                    "targetId" to targetId.take(128).ifBlank { "general" },
                    "reason" to reason.trim().take(120),
                    "details" to details.trim().take(1000),
                    "status" to "open",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "reports")
            Result.failure(e)
        }
    }

    fun observeReportsAdmin(): Flow<List<ReportItem>> =
        db.collection("reports").snapshots()
            .map { snap ->
                snap.toObjects(ReportItem::class.java, estimate())
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun resolveReportAdmin(reportId: String, status: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            db.collection("reports").document(reportId).update(mapOf("status" to status)).await()
            logAdminAction(uid, "report:$status", reportId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "reports/$reportId")
            Result.failure(e)
        }
    }

    // --- Admin User & Content Actions ---
    suspend fun setUserAccountStatusAdmin(targetUserId: String, status: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            db.collection("users").document(targetUserId).update(
                mapOf("accountStatus" to status, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            logAdminAction(uid, "user_status:$status", targetUserId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$targetUserId")
            Result.failure(e)
        }
    }

    suspend fun setUserVerifiedAdmin(targetUserId: String, verified: Boolean): Result<Unit> {
        val uid = requireUserId()
        return try {
            db.collection("users").document(targetUserId).update(
                mapOf("verified" to verified, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            logAdminAction(uid, "user_verified:$verified", targetUserId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$targetUserId")
            Result.failure(e)
        }
    }

    suspend fun moderateContentAdmin(collection: String, docId: String, status: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            db.collection(collection).document(docId).update(
                mapOf("status" to status, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            logAdminAction(uid, "moderate_${collection}:$status", docId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "$collection/$docId")
            Result.failure(e)
        }
    }

    // --- App Settings & Audit Logs ---
    fun observeAppSettings(): Flow<AppSettings> =
        db.collection("app_settings").document("global").snapshots()
            .map { snap ->
                snap.toObject(AppSettings::class.java, estimate()) ?: AppSettings()
            }

    suspend fun updateAppSettingsAdmin(settings: AppSettings): Result<Unit> {
        val uid = requireUserId()
        return try {
            db.collection("app_settings").document("global").set(
                mapOf(
                    "sponsorshipsEnabled" to settings.sponsorshipsEnabled,
                    "liveStreamingEnabled" to settings.liveStreamingEnabled,
                    "callingEnabled" to settings.callingEnabled,
                    "minWatchSeconds" to settings.minWatchSeconds.coerceIn(1L, 30L),
                    "supportEmail" to settings.supportEmail.take(160),
                    "announcementBanner" to settings.announcementBanner.take(200),
                    "upiId" to settings.upiId.trim().take(120),
                    "upiPayeeName" to settings.upiPayeeName.trim().take(80),
                    "razorpayKeyId" to settings.razorpayKeyId.trim().take(120),
                    "upiEnabled" to settings.upiEnabled,
                    "razorpayEnabled" to settings.razorpayEnabled,
                    "bankDetails" to settings.bankDetails.trim().take(400),
                    "paymentInstructions" to settings.paymentInstructions.trim().take(400)
                )
            ).await()
            logAdminAction(uid, "update_app_settings", "global")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "app_settings/global")
            Result.failure(e)
        }
    }

    suspend fun sendAdminNotificationToUser(
        targetUserId: String,
        title: String,
        body: String,
        kind: String = "admin_message"
    ): Result<Unit> {
        val uid = requireUserId()
        return try {
            require(title.trim().isNotEmpty() && body.trim().isNotEmpty()) { "Title and message are required." }
            db.collection("users").document(targetUserId).collection("notifications").document().set(
                mapOf(
                    "actorId" to uid,
                    "actorName" to "Friend Social Admin",
                    "kind" to kind.take(40),
                    "title" to title.trim().take(100),
                    "body" to body.trim().take(300),
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAdminAction(uid, "admin_notify:${title.take(40)}", targetUserId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$targetUserId/notifications")
            Result.failure(e)
        }
    }

    suspend fun broadcastAdminNotificationToAll(
        userIds: List<String>,
        title: String,
        body: String,
        kind: String = "admin_offer"
    ): Result<Int> {
        val uid = requireUserId()
        return try {
            require(title.trim().isNotEmpty() && body.trim().isNotEmpty()) { "Title and message are required." }
            val targets = userIds.distinct().filter { it.isNotBlank() }
            if (targets.isEmpty()) return Result.success(0)
            var sent = 0
            targets.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { targetUid ->
                    val ref = db.collection("users").document(targetUid).collection("notifications").document()
                    batch.set(
                        ref,
                        mapOf(
                            "actorId" to uid,
                            "actorName" to "Friend Social Official",
                            "kind" to kind.take(40),
                            "title" to title.trim().take(100),
                            "body" to body.trim().take(300),
                            "read" to false,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                    sent++
                }
                batch.commit().await()
            }
            logAdminAction(uid, "broadcast_notify:$sent:${title.take(40)}", "all_users")
            Result.success(sent)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "broadcast_notifications")
            Result.failure(e)
        }
    }

    fun observeAdminLogs(): Flow<List<AdminLogItem>> =
        db.collection("admin_logs").snapshots()
            .map { snap ->
                snap.toObjects(AdminLogItem::class.java, estimate())
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    private suspend fun logAdminAction(adminId: String, action: String, targetId: String) {
        try {
            db.collection("admin_logs").document().set(
                mapOf(
                    "adminId" to adminId,
                    "action" to action.take(120),
                    "targetId" to targetId.take(128),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
            // Non-blocking audit log
        }
    }
}
