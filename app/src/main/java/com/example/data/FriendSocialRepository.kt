package com.example.data

import android.content.Context
import android.util.Base64
import com.example.media.MediaLimits
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class FriendSocialRepository(private val db: FirebaseFirestore) {

    private val auth get() = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to continue.")

    private fun estimate() = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

    private fun normalizeUsername(raw: String): String =
        raw.trim().lowercase().replace(Regex("[^a-z0-9_]"), "")

    // --- Profile & Unique Username ---
    fun observeMyProfile(userId: String): Flow<UserProfile?> =
        db.collection("users").document(userId).snapshots()
            .map { snap -> if (snap.exists()) snap.toObject(UserProfile::class.java, estimate()) else null }

    fun observeMyPrivateInfo(userId: String): Flow<UserPrivateInfo?> =
        db.collection("users").document(userId).collection("private").document("info").snapshots()
            .map { snap -> if (snap.exists()) snap.toObject(UserPrivateInfo::class.java, estimate()) else null }

    fun observeActiveUsers(): Flow<List<UserProfile>> =
        db.collection("users")
            .whereEqualTo("accountStatus", "active")
            .snapshots()
            .map { it.toObjects(UserProfile::class.java, estimate()) }

    suspend fun checkUsernameAvailable(rawUsername: String): Result<Boolean> {
        val clean = normalizeUsername(rawUsername)
        if (clean.length !in 3..24) {
            return Result.success(false)
        }
        return try {
            requireUserId()
            val snap = db.collection("usernames").document(clean).get().await()
            val uid = auth.currentUser?.uid
            Result.success(!snap.exists() || snap.getString("userId") == uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "usernames/$clean")
            Result.failure(e)
        }
    }

    suspend fun createProfileWithUniqueUsername(
        rawUsername: String,
        firstName: String,
        lastName: String,
        dateOfBirth: String,
        bio: String,
        privacy: String
    ): Result<Unit> {
        val clean = normalizeUsername(rawUsername)
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val email = auth.currentUser?.email ?: ""
        return try {
            require(clean.length in 3..24) { "Username must be 3-24 letters, numbers, or underscores." }
            require(firstName.trim().isNotEmpty()) { "First name is required." }

            val usernameRef = db.collection("usernames").document(clean)
            val userRef = db.collection("users").document(uid)
            val privateRef = userRef.collection("private").document("info")

            db.runTransaction { tx ->
                val claimSnap = tx.get(usernameRef)
                if (claimSnap.exists() && claimSnap.getString("userId") != uid) {
                    throw IllegalStateException("Username @$clean is already taken.")
                }
                if (!claimSnap.exists()) {
                    tx.set(
                        usernameRef,
                        mapOf(
                            "userId" to uid,
                            "username" to clean,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                tx.set(
                    userRef,
                    mapOf(
                        "userId" to uid,
                        "username" to clean,
                        "firstName" to firstName.trim().take(40),
                        "lastName" to lastName.trim().take(40),
                        "bio" to bio.trim().take(280),
                        "avatarUrl" to (auth.currentUser?.photoUrl?.toString() ?: "").take(500),
                        "coverUrl" to "",
                        "accountPrivacy" to if (privacy == "private") "private" else "public",
                        "accountStatus" to "active",
                        "followersCount" to 0L,
                        "followingCount" to 0L,
                        "reelsCount" to 0L,
                        "verified" to false,
                        "online" to true,
                        "lastSeenAt" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    privateRef,
                    mapOf(
                        "userId" to uid,
                        "email" to email.take(160),
                        "dateOfBirth" to dateOfBirth.trim().take(20),
                        "twoStepEnabled" to false,
                        "notificationsEnabled" to true,
                        "soundEnabled" to true,
                        "privateMessagesFrom" to "everyone",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        currentProfile: UserProfile,
        newUsernameRaw: String,
        firstName: String,
        lastName: String,
        bio: String,
        privacy: String,
        avatarBase64: String? = null,
        coverBase64: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val newUsername = normalizeUsername(newUsernameRaw)
        return try {
            require(newUsername.length in 3..24) { "Username must be 3-24 characters (a-z, 0-9, _)." }
            require(firstName.trim().isNotEmpty()) { "First name is required." }

            val updates = mutableMapOf<String, Any>(
                "firstName" to firstName.trim().take(40),
                "lastName" to lastName.trim().take(40),
                "bio" to bio.trim().take(280),
                "accountPrivacy" to if (privacy == "private") "private" else "public",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (avatarBase64 != null) {
                updates["avatarBase64"] = avatarBase64.take(MediaLimits.MAX_AVATAR_BASE64_LEN)
            }
            if (coverBase64 != null) {
                updates["coverBase64"] = coverBase64.take(MediaLimits.MAX_COVER_BASE64_LEN)
            }

            val userRef = db.collection("users").document(uid)
            if (newUsername != currentProfile.username) {
                val newRef = db.collection("usernames").document(newUsername)
                val oldRef = if (currentProfile.username.isNotBlank()) db.collection("usernames").document(currentProfile.username) else null
                updates["username"] = newUsername
                db.runTransaction { tx ->
                    val existing = tx.get(newRef)
                    val oldSnap = if (oldRef != null) tx.get(oldRef) else null
                    if (existing.exists() && existing.getString("userId") != uid) {
                        throw IllegalStateException("Username @$newUsername is already taken.")
                    }
                    if (!existing.exists()) {
                        tx.set(
                            newRef,
                            mapOf(
                                "userId" to uid,
                                "username" to newUsername,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    if (oldRef != null && oldSnap != null && oldSnap.exists() && oldSnap.getString("userId") == uid) {
                        tx.delete(oldRef)
                    }
                    tx.update(userRef, updates)
                }.await()
            } else {
                userRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun updatePrivateSettings(
        twoStep: Boolean,
        notificationsEnabled: Boolean,
        soundEnabled: Boolean,
        privateMessagesFrom: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val ref = db.collection("users").document(uid).collection("private").document("info")
        return try {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "email" to (auth.currentUser?.email ?: ""),
                    "twoStepEnabled" to twoStep,
                    "notificationsEnabled" to notificationsEnabled,
                    "soundEnabled" to soundEnabled,
                    "privateMessagesFrom" to privateMessagesFrom,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deactivateAccount(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            db.collection("users").document(uid).update(
                mapOf("accountStatus" to "deactivated", "online" to false, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    // --- Follow Graph & Blocking ---
    fun observeMyFollowing(userId: String): Flow<List<FollowEdge>> =
        db.collection("follows")
            .whereEqualTo("followerId", userId)
            .snapshots()
            .map { it.toObjects(FollowEdge::class.java, estimate()) }

    fun observeMyFollowers(userId: String): Flow<List<FollowEdge>> =
        db.collection("follows")
            .whereEqualTo("targetId", userId)
            .snapshots()
            .map { it.toObjects(FollowEdge::class.java, estimate()) }

    suspend fun followOrRequestUser(target: UserProfile, myProfile: UserProfile): Result<String> {
        val uid = requireUserId()
        if (uid == target.userId) return Result.failure(IllegalArgumentException("Cannot follow yourself."))
        val edgeId = "${uid}_${target.userId}"
        val status = if (target.accountPrivacy == "private") "requested" else "active"
        return try {
            val batch = db.batch()
            batch.set(
                db.collection("follows").document(edgeId),
                mapOf(
                    "followerId" to uid,
                    "targetId" to target.userId,
                    "status" to status,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (status == "active") {
                batch.update(
                    db.collection("users").document(uid),
                    mapOf("followingCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())
                )
                batch.update(
                    db.collection("users").document(target.userId),
                    mapOf("followersCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            val notifRef = db.collection("users").document(target.userId).collection("notifications").document()
            batch.set(
                notifRef,
                mapOf(
                    "actorId" to uid,
                    "actorName" to myProfile.fullName,
                    "kind" to if (status == "requested") "follow_request" else "follow",
                    "title" to if (status == "requested") "Follow Request" else "New Follower",
                    "body" to if (status == "requested") "@${myProfile.username} requested to follow you" else "@${myProfile.username} started following you",
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(status)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "follows/$edgeId")
            Result.failure(e)
        }
    }

    suspend fun unfollowUser(targetId: String, wasActive: Boolean): Result<Unit> {
        val uid = requireUserId()
        val edgeId = "${uid}_${targetId}"
        return try {
            val batch = db.batch()
            batch.delete(db.collection("follows").document(edgeId))
            if (wasActive) {
                batch.update(
                    db.collection("users").document(uid),
                    mapOf("followingCount" to FieldValue.increment(-1L), "updatedAt" to FieldValue.serverTimestamp())
                )
                batch.update(
                    db.collection("users").document(targetId),
                    mapOf("followersCount" to FieldValue.increment(-1L), "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "follows/$edgeId")
            Result.failure(e)
        }
    }

    suspend fun acceptFollowRequest(edge: FollowEdge): Result<Unit> {
        val uid = requireUserId()
        return try {
            val batch = db.batch()
            batch.update(
                db.collection("follows").document(edge.id),
                mapOf("status" to "active", "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.update(
                db.collection("users").document(uid),
                mapOf("followersCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "follows/${edge.id}")
            Result.failure(e)
        }
    }

    suspend fun rejectFollowRequest(edge: FollowEdge): Result<Unit> {
        return try {
            requireUserId()
            db.collection("follows").document(edge.id).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "follows/${edge.id}")
            Result.failure(e)
        }
    }

    fun observeBlockedIds(userId: String): Flow<Set<String>> =
        db.collection("users").document(userId).collection("blocked").snapshots()
            .map { snap -> snap.documents.map { it.id }.toSet() }

    suspend fun blockUser(blockedUserId: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            db.collection("users").document(uid).collection("blocked").document(blockedUserId).set(
                mapOf("blockedUserId" to blockedUserId, "createdAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid/blocked/$blockedUserId")
            Result.failure(e)
        }
    }

    suspend fun unblockUser(blockedUserId: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            db.collection("users").document(uid).collection("blocked").document(blockedUserId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/blocked/$blockedUserId")
            Result.failure(e)
        }
    }

    // --- Posts ---
    fun observePosts(): Flow<List<PostItem>> =
        db.collection("posts")
            .whereEqualTo("status", "active")
            .snapshots()
            .map { snap ->
                snap.toObjects(PostItem::class.java, estimate())
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun createPost(
        author: UserProfile,
        caption: String,
        accentIndex: Long,
        thumbnailBase64: String = "",
        mediaUrl: String = ""
    ): Result<Unit> {
        val uid = requireUserId()
        return try {
            require(caption.trim().isNotEmpty()) { "Write something before sharing." }
            val ref = db.collection("posts").document()
            ref.set(
                mapOf(
                    "authorId" to uid,
                    "authorUsername" to author.username,
                    "authorName" to author.fullName,
                    "caption" to caption.trim().take(1000),
                    "mediaUrl" to mediaUrl.trim().take(1000),
                    "thumbnailBase64" to thumbnailBase64.take(210_000),
                    "accentIndex" to accentIndex.coerceIn(0L, 10L),
                    "likesCount" to 0L,
                    "commentsCount" to 0L,
                    "status" to "active",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "posts")
            Result.failure(e)
        }
    }

    suspend fun deletePost(postId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("posts").document(postId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "posts/$postId")
            Result.failure(e)
        }
    }

    suspend fun likePost(post: PostItem, myProfile: UserProfile): Result<Unit> {
        val uid = requireUserId()
        return try {
            db.collection("posts").document(post.id).update(
                mapOf("likesCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            if (post.authorId != uid) {
                sendNotification(post.authorId, myProfile, "like", "Post Liked", "@${myProfile.username} liked your post")
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "posts/${post.id}")
            Result.failure(e)
        }
    }

    // --- Reels ---
    fun observeReels(): Flow<List<ReelItem>> =
        db.collection("reels")
            .whereEqualTo("status", "active")
            .snapshots()
            .map { snap ->
                snap.toObjects(ReelItem::class.java, estimate())
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun createReel(
        author: UserProfile,
        caption: String,
        hashtags: String,
        musicTrack: String,
        musicSourceReelId: String = "",
        filterName: String,
        filterIntensity: Double = 1.0,
        overlayText: String,
        speedLabel: String,
        durationSec: Long,
        accentIndex: Long,
        videoUrl: String = "",
        localVideoPath: String = "",
        thumbnailBase64: String = "",
        trimStartSec: Long = 0L,
        trimEndSec: Long = 0L,
        videoFile: File? = null,
        onUploadProgress: (Float) -> Unit = {}
    ): Result<String> {
        val uid = requireUserId()
        return try {
            require(caption.trim().isNotEmpty()) { "Add a caption before publishing your Reel." }
            val ref = db.collection("reels").document()

            // Upload real MP4 bytes in safe Firestore chunks when file fits cross-device sync cap
            var chunkCount = 0L
            if (videoFile != null && videoFile.exists() && videoFile.length() in 1L..MediaLimits.MAX_SYNC_VIDEO_BYTES.toLong()) {
                val bytes = withContext(Dispatchers.IO) { videoFile.readBytes() }
                val totalChunks = ((bytes.size + MediaLimits.CHUNK_RAW_BYTES - 1) / MediaLimits.CHUNK_RAW_BYTES)
                    .coerceAtMost(MediaLimits.MAX_CHUNKS)
                for (i in 0 until totalChunks) {
                    val start = i * MediaLimits.CHUNK_RAW_BYTES
                    val end = minOf(bytes.size, start + MediaLimits.CHUNK_RAW_BYTES)
                    val encoded = Base64.encodeToString(bytes.copyOfRange(start, end), Base64.NO_WRAP)
                    ref.collection("chunks").document("chunk_${i.toString().padStart(2, '0')}").set(
                        mapOf(
                            "authorId" to uid,
                            "index" to i,
                            "data" to encoded,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    onUploadProgress((i + 1).toFloat() / totalChunks.toFloat())
                }
                chunkCount = totalChunks.toLong()
            }

            val cleanMusic = musicTrack.trim().ifBlank { "Original Sound" }.take(120)
            val batch = db.batch()
            batch.set(
                ref,
                mapOf(
                    "authorId" to uid,
                    "authorUsername" to author.username,
                    "authorName" to author.fullName,
                    "caption" to caption.trim().take(500),
                    "hashtags" to hashtags.trim().take(200),
                    "musicTrack" to cleanMusic,
                    "musicSourceReelId" to musicSourceReelId.trim().take(128),
                    "filterName" to filterName.take(40),
                    "filterIntensity" to filterIntensity.coerceIn(0.0, 1.0),
                    "videoUrl" to videoUrl.trim().take(1000),
                    "localVideoPath" to localVideoPath.take(500),
                    "thumbnailBase64" to thumbnailBase64.take(210_000),
                    "mediaChunkCount" to chunkCount,
                    "trimStartSec" to trimStartSec.coerceIn(0L, 180L),
                    "trimEndSec" to trimEndSec.coerceIn(0L, 180L),
                    "overlayText" to overlayText.trim().take(120),
                    "speedLabel" to speedLabel.take(16),
                    "durationSec" to durationSec.coerceIn(1L, 180L),
                    "accentIndex" to accentIndex.coerceIn(0L, 10L),
                    "likesCount" to 0L,
                    "commentsCount" to 0L,
                    "bookmarksCount" to 0L,
                    "sharesCount" to 0L,
                    "viewsCount" to 0L,
                    "status" to "active",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("users").document(uid),
                mapOf("reelsCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.commit().await()

            // Save uploaded Reel's sound into the shared app music library so anyone can reuse it in Status or Reels
            if (musicSourceReelId.isBlank() && (chunkCount > 0L || cleanMusic != "Original Sound")) {
                val trackTitle = if (cleanMusic == "Original Sound") {
                    "${author.firstName.ifBlank { author.username }}'s Sound"
                } else {
                    cleanMusic
                }
                val isBuiltIn = com.example.media.BuiltInMusicLibrary.findById(cleanMusic) != null &&
                    cleanMusic != com.example.media.BuiltInMusicLibrary.ORIGINAL_SOUND
                saveSharedMusicTrack(
                    title = trackTitle,
                    creator = author,
                    sourceReelId = if (chunkCount > 0L) ref.id else "",
                    builtInTrackId = if (isBuiltIn) cleanMusic else ""
                )
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "reels")
            Result.failure(e)
        }
    }

    // --- Shared Community Music Library ---
    fun observeSharedMusic(): Flow<List<SharedMusicTrack>> =
        db.collection("shared_music").snapshots()
            .map { snap ->
                snap.toObjects(SharedMusicTrack::class.java, estimate())
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    private suspend fun saveSharedMusicTrack(
        title: String,
        creator: UserProfile,
        sourceReelId: String,
        builtInTrackId: String
    ) {
        try {
            val uid = auth.currentUser?.uid ?: return
            val docId = if (sourceReelId.isNotBlank()) "reel_$sourceReelId" else null
            val ref = if (docId != null) db.collection("shared_music").document(docId)
            else db.collection("shared_music").document()
            ref.set(
                mapOf(
                    "title" to title.trim().take(120).ifBlank { "Community Sound" },
                    "creatorId" to uid,
                    "creatorUsername" to creator.username.take(40),
                    "sourceReelId" to sourceReelId.take(128),
                    "builtInTrackId" to builtInTrackId.take(120),
                    "usesCount" to 1L,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
            // Non-blocking sound indexing
        }
    }

    suspend fun incrementSharedMusicUses(trackId: String) {
        if (trackId.isBlank()) return
        try {
            requireUserId()
            db.collection("shared_music").document(trackId).update(
                mapOf("usesCount" to FieldValue.increment(1L))
            ).await()
        } catch (_: Exception) {
        }
    }

    suspend fun downloadReelVideoById(context: Context, reelId: String): File? {
        if (reelId.isBlank()) return null
        val cacheDir = File(context.cacheDir, "reels").apply { mkdirs() }
        val cachedFile = File(cacheDir, "$reelId.mp4")
        if (cachedFile.exists() && cachedFile.length() > 0L) return cachedFile
        return try {
            val snap = db.collection("reels").document(reelId).collection("chunks").get().await()
            val sorted = snap.documents.sortedBy { it.getLong("index") ?: 0L }
            if (sorted.isEmpty()) return null
            withContext(Dispatchers.IO) {
                FileOutputStream(cachedFile).use { out ->
                    for (doc in sorted) {
                        val b64 = doc.getString("data") ?: continue
                        out.write(Base64.decode(b64, Base64.NO_WRAP))
                    }
                }
            }
            if (cachedFile.exists() && cachedFile.length() > 0L) cachedFile else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun downloadReelVideoIfChunked(context: Context, reel: ReelItem): File? {
        if (reel.mediaChunkCount <= 0L) return null
        val cacheDir = File(context.cacheDir, "reels").apply { mkdirs() }
        val cachedFile = File(cacheDir, "${reel.id}.mp4")
        if (cachedFile.exists() && cachedFile.length() > 0L) return cachedFile
        return try {
            val snap = db.collection("reels").document(reel.id).collection("chunks").get().await()
            val sorted = snap.documents.sortedBy { it.getLong("index") ?: 0L }
            if (sorted.isEmpty()) return null
            withContext(Dispatchers.IO) {
                FileOutputStream(cachedFile).use { out ->
                    for (doc in sorted) {
                        val b64 = doc.getString("data") ?: continue
                        out.write(Base64.decode(b64, Base64.NO_WRAP))
                    }
                }
            }
            if (cachedFile.exists() && cachedFile.length() > 0L) cachedFile else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun deleteReel(reel: ReelItem): Result<Unit> {
        val uid = requireUserId()
        return try {
            val batch = db.batch()
            batch.delete(db.collection("reels").document(reel.id))
            if (reel.authorId == uid) {
                batch.update(
                    db.collection("users").document(uid),
                    mapOf("reelsCount" to FieldValue.increment(-1L), "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "reels/${reel.id}")
            Result.failure(e)
        }
    }

    fun observeLikedReelIds(userId: String): Flow<Set<String>> =
        db.collection("users").document(userId).collection("liked_reels").snapshots()
            .map { snap -> snap.documents.map { it.id }.toSet() }

    fun observeSavedReelIds(userId: String): Flow<Set<String>> =
        db.collection("users").document(userId).collection("saved_reels").snapshots()
            .map { snap -> snap.documents.map { it.id }.toSet() }

    suspend fun toggleReelLike(reel: ReelItem, myProfile: UserProfile): Result<Boolean> {
        val uid = requireUserId()
        val likeRef = db.collection("reels").document(reel.id).collection("likes").document(uid)
        val userLikedRef = db.collection("users").document(uid).collection("liked_reels").document(reel.id)
        val reelRef = db.collection("reels").document(reel.id)
        return try {
            val likedNow = db.runTransaction { tx ->
                val exists = tx.get(likeRef).exists()
                if (exists) {
                    tx.delete(likeRef)
                    tx.delete(userLikedRef)
                    tx.update(reelRef, mapOf("likesCount" to FieldValue.increment(-1L), "updatedAt" to FieldValue.serverTimestamp()))
                    false
                } else {
                    tx.set(likeRef, mapOf("userId" to uid, "createdAt" to FieldValue.serverTimestamp()))
                    tx.set(userLikedRef, mapOf("reelId" to reel.id, "createdAt" to FieldValue.serverTimestamp()))
                    tx.update(reelRef, mapOf("likesCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp()))
                    true
                }
            }.await()
            if (likedNow && reel.authorId != uid) {
                sendNotification(reel.authorId, myProfile, "reel_like", "Reel Liked", "@${myProfile.username} liked your Reel")
            }
            Result.success(likedNow)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "reels/${reel.id}/likes/$uid")
            Result.failure(e)
        }
    }

    suspend fun toggleReelBookmark(reel: ReelItem): Result<Boolean> {
        val uid = requireUserId()
        val savedRef = db.collection("users").document(uid).collection("saved_reels").document(reel.id)
        val reelRef = db.collection("reels").document(reel.id)
        return try {
            val savedNow = db.runTransaction { tx ->
                val exists = tx.get(savedRef).exists()
                if (exists) {
                    tx.delete(savedRef)
                    tx.update(reelRef, mapOf("bookmarksCount" to FieldValue.increment(-1L), "updatedAt" to FieldValue.serverTimestamp()))
                    false
                } else {
                    tx.set(savedRef, mapOf("reelId" to reel.id, "createdAt" to FieldValue.serverTimestamp()))
                    tx.update(reelRef, mapOf("bookmarksCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp()))
                    true
                }
            }.await()
            Result.success(savedNow)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/saved_reels/${reel.id}")
            Result.failure(e)
        }
    }

    suspend fun incrementReelMetric(reelId: String, field: String): Result<Unit> {
        if (field !in setOf("bookmarksCount", "sharesCount", "viewsCount")) return Result.success(Unit)
        return try {
            requireUserId()
            db.collection("reels").document(reelId).update(
                mapOf(field to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "reels/$reelId")
            Result.failure(e)
        }
    }

    fun observeReelComments(reelId: String): Flow<List<ReelComment>> =
        db.collection("reels").document(reelId).collection("comments").snapshots()
            .map { snap ->
                snap.toObjects(ReelComment::class.java, estimate())
                    .sortedBy { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun addReelComment(reel: ReelItem, author: UserProfile, body: String, replyToAuthor: String = ""): Result<Unit> {
        val uid = requireUserId()
        return try {
            require(body.trim().isNotEmpty()) { "Comment cannot be empty." }
            val batch = db.batch()
            val commentRef = db.collection("reels").document(reel.id).collection("comments").document()
            batch.set(
                commentRef,
                mapOf(
                    "authorId" to uid,
                    "authorUsername" to author.username,
                    "body" to body.trim().take(500),
                    "replyToAuthor" to replyToAuthor.take(40),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("reels").document(reel.id),
                mapOf("commentsCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.commit().await()
            if (reel.authorId != uid) {
                sendNotification(reel.authorId, author, "comment", "New Comment", "@${author.username}: ${body.trim().take(60)}")
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "reels/${reel.id}/comments")
            Result.failure(e)
        }
    }

    // --- Status / Stories (24h expiring) ---
    fun observeActiveStatuses(): Flow<List<StatusStory>> =
        db.collection("statuses")
            .whereEqualTo("status", "active")
            .snapshots()
            .map { snap ->
                val nowMs = System.currentTimeMillis()
                snap.toObjects(StatusStory::class.java, estimate())
                    .filter { it.expiresAtMs > nowMs }
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun createStatus(
        author: UserProfile,
        kind: String,
        text: String,
        accentIndex: Long,
        privacy: String,
        thumbnailBase64: String = "",
        musicTrack: String = "",
        musicSourceReelId: String = "",
        videoUrl: String = "",
        localVideoPath: String = ""
    ): Result<Unit> {
        val uid = requireUserId()
        return try {
            val expires = System.currentTimeMillis() + 86_400_000L
            db.collection("statuses").document().set(
                mapOf(
                    "authorId" to uid,
                    "authorUsername" to author.username,
                    "authorName" to author.fullName,
                    "kind" to if (kind in setOf("text", "photo", "video")) kind else "text",
                    "contentText" to text.trim().take(300),
                    "thumbnailBase64" to thumbnailBase64.take(210_000),
                    "musicTrack" to musicTrack.trim().take(120),
                    "musicSourceReelId" to musicSourceReelId.trim().take(128),
                    "videoUrl" to videoUrl.trim().take(1000),
                    "localVideoPath" to localVideoPath.trim().take(500),
                    "accentIndex" to accentIndex.coerceIn(0L, 10L),
                    "privacy" to privacy,
                    "viewsCount" to 0L,
                    "commentsCount" to 0L,
                    "status" to "active",
                    "expiresAtMs" to expires,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "statuses")
            Result.failure(e)
        }
    }

    fun observeStatusComments(statusId: String): Flow<List<StatusComment>> =
        db.collection("statuses").document(statusId).collection("comments").snapshots()
            .map { snap ->
                snap.toObjects(StatusComment::class.java, estimate())
                    .sortedBy { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun addStatusComment(status: StatusStory, author: UserProfile, body: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            val clean = body.trim()
            require(clean.isNotEmpty()) { "Write a comment first." }
            val batch = db.batch()
            val commentRef = db.collection("statuses").document(status.id).collection("comments").document()
            batch.set(
                commentRef,
                mapOf(
                    "authorId" to uid,
                    "authorUsername" to author.username.take(40),
                    "authorName" to author.fullName.take(80),
                    "body" to clean.take(400),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("statuses").document(status.id),
                mapOf("commentsCount" to FieldValue.increment(1L))
            )
            batch.commit().await()
            if (status.authorId != uid) {
                sendNotification(
                    status.authorId,
                    author,
                    "status_comment",
                    "Status Comment",
                    "@${author.username} commented on your status: ${clean.take(60)}"
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "statuses/${status.id}/comments")
            Result.failure(e)
        }
    }

    suspend fun recordStatusView(statusId: String, viewerUsername: String): Result<Unit> {
        val uid = requireUserId()
        val viewerRef = db.collection("statuses").document(statusId).collection("viewers").document(uid)
        return try {
            val snap = viewerRef.get().await()
            if (!snap.exists()) {
                val batch = db.batch()
                batch.set(
                    viewerRef,
                    mapOf(
                        "viewerId" to uid,
                        "viewerUsername" to viewerUsername.take(40),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    db.collection("statuses").document(statusId),
                    mapOf("viewsCount" to FieldValue.increment(1L))
                )
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "statuses/$statusId/viewers/$uid")
            Result.failure(e)
        }
    }

    suspend fun deleteStatus(statusId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("statuses").document(statusId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "statuses/$statusId")
            Result.failure(e)
        }
    }

    // --- Real-time Messaging ---
    fun observeMyChats(userId: String): Flow<List<ChatThread>> =
        db.collection("chats")
            .whereArrayContains("memberUids", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(ChatThread::class.java, estimate())
                    .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
            }

    fun observeMessages(chatId: String, userId: String): Flow<List<ChatMessage>> =
        db.collection("chats").document(chatId).collection("messages")
            .whereArrayContains("memberUids", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(ChatMessage::class.java, estimate())
                    .sortedBy { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun openOrCreateChat(me: UserProfile, other: UserProfile): Result<String> {
        val uid = requireUserId()
        if (uid == other.userId) return Result.failure(IllegalArgumentException("You cannot message yourself."))
        val sorted = listOf(uid, other.userId).sorted()
        val chatId = "${sorted[0]}_${sorted[1]}"
        return try {
            val ref = db.collection("chats").document(chatId)
            val snap = ref.get().await()
            if (!snap.exists()) {
                ref.set(
                    mapOf(
                        "memberUids" to sorted,
                        "memberNames" to mapOf(uid to me.fullName, other.userId to other.fullName),
                        "memberUsernames" to mapOf(uid to me.username, other.userId to other.username),
                        "lastMessage" to "Started a conversation",
                        "lastSenderId" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun createGroupChat(
        me: UserProfile,
        groupName: String,
        selectedMembers: List<UserProfile>
    ): Result<String> {
        val uid = requireUserId()
        return try {
            val cleanName = groupName.trim().take(80)
            require(cleanName.length >= 2) { "Enter a group name (at least 2 characters)." }
            val distinctMembers = selectedMembers.filter { it.userId != uid }.distinctBy { it.userId }.take(49)
            require(distinctMembers.isNotEmpty()) { "Select at least 1 member for the group." }

            val allMembers = listOf(me) + distinctMembers
            val memberUids = allMembers.map { it.userId }
            val memberNames = allMembers.associate { it.userId to it.fullName }
            val memberUsernames = allMembers.associate { it.userId to it.username }

            val ref = db.collection("chats").document()
            ref.set(
                mapOf(
                    "memberUids" to memberUids,
                    "memberNames" to memberNames,
                    "memberUsernames" to memberUsernames,
                    "isGroup" to true,
                    "groupName" to cleanName,
                    "groupAdminId" to uid,
                    "lastMessage" to "${me.firstName.ifBlank { me.username }} created group \"$cleanName\"",
                    "lastSenderId" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            distinctMembers.take(10).forEach { member ->
                sendNotification(
                    member.userId,
                    me,
                    "group",
                    "Added to Group",
                    "${me.fullName} added you to \"$cleanName\"",
                    chatId = ref.id
                )
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats/group")
            Result.failure(e)
        }
    }

    suspend fun addMembersToGroup(
        chat: ChatThread,
        me: UserProfile,
        newMembers: List<UserProfile>
    ): Result<Unit> {
        val uid = requireUserId()
        return try {
            require(chat.isGroup && chat.groupAdminId == uid) { "Only the group admin can add members." }
            val mergedUids = (chat.memberUids + newMembers.map { it.userId }).distinct().take(50)
            val mergedNames = chat.memberNames.toMutableMap()
            val mergedUsernames = chat.memberUsernames.toMutableMap()
            newMembers.forEach {
                mergedNames[it.userId] = it.fullName
                mergedUsernames[it.userId] = it.username
            }
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "memberUids" to mergedUids,
                    "memberNames" to mergedNames,
                    "memberUsernames" to mergedUsernames,
                    "lastMessage" to "${me.firstName.ifBlank { me.username }} added ${newMembers.size} member(s)",
                    "lastSenderId" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun renameGroup(chat: ChatThread, newName: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            val clean = newName.trim().take(80)
            require(clean.length >= 2) { "Group name must be at least 2 characters." }
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "groupName" to clean,
                    "lastMessage" to "Group renamed to \"$clean\"",
                    "lastSenderId" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        chat: ChatThread,
        me: UserProfile,
        body: String,
        kind: String = "text",
        replyPreview: String = "",
        forwarded: Boolean = false,
        thumbnailBase64: String = "",
        audioBase64: String = "",
        audioDurationSec: Long = 0L
    ): Result<Unit> {
        val uid = requireUserId()
        return try {
            val trimmed = body.trim()
            require(trimmed.isNotEmpty()) { "Message cannot be empty." }
            val msgRef = db.collection("chats").document(chat.id).collection("messages").document()
            val batch = db.batch()
            batch.set(
                msgRef,
                mapOf(
                    "chatId" to chat.id,
                    "memberUids" to chat.memberUids,
                    "senderId" to uid,
                    "senderName" to me.fullName.take(80),
                    "kind" to kind,
                    "body" to trimmed.take(1500),
                    "replyPreview" to replyPreview.take(200),
                    "thumbnailBase64" to thumbnailBase64.take(210_000),
                    "audioBase64" to audioBase64.take(580_000),
                    "audioDurationSec" to audioDurationSec.coerceIn(0L, 120L),
                    "forwarded" to forwarded,
                    "seen" to false,
                    "deleted" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("chats").document(chat.id),
                mapOf(
                    "lastMessage" to if (chat.isGroup) "${me.firstName.ifBlank { me.username }}: ${trimmed.take(100)}" else trimmed.take(120),
                    "lastSenderId" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            chat.memberUids.filter { it != uid }.take(10).forEach { recipientId ->
                sendNotification(
                    recipientId,
                    me,
                    if (chat.isGroup) "group_message" else "message",
                    if (chat.isGroup) chat.groupName.ifBlank { "Group Message" } else me.fullName,
                    trimmed.take(120),
                    chatId = chat.id
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "chats/${chat.id}/messages")
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(chatId: String, messageId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("chats").document(chatId).collection("messages").document(messageId).update(
                mapOf("deleted" to true, "body" to "This message was deleted")
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/$messageId")
            Result.failure(e)
        }
    }

    // --- Voice & Video Call Signaling ---
    fun observeMyCalls(userId: String): Flow<List<CallSession>> =
        db.collection("calls")
            .whereArrayContains("memberUids", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(CallSession::class.java, estimate())
                    .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
            }

    suspend fun startCall(me: UserProfile, target: UserProfile, callType: String): Result<String> {
        val uid = requireUserId()
        if (uid == target.userId) return Result.failure(IllegalArgumentException("You cannot call yourself."))
        return try {
            val ref = db.collection("calls").document()
            ref.set(
                mapOf(
                    "callerId" to uid,
                    "callerName" to me.fullName,
                    "calleeId" to target.userId,
                    "calleeName" to target.fullName,
                    "memberUids" to listOf(uid, target.userId),
                    "callType" to if (callType == "video") "video" else "voice",
                    "status" to "ringing",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            sendNotification(
                target.userId,
                me,
                "call",
                if (callType == "video") "Incoming Video Call" else "Incoming Voice Call",
                "${me.fullName} is calling you"
            )
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "calls")
            Result.failure(e)
        }
    }

    suspend fun updateCallStatus(callId: String, status: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("calls").document(callId).update(
                mapOf("status" to status, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "calls/$callId")
            Result.failure(e)
        }
    }

    suspend fun saveCallOffer(callId: String, sdp: String, type: String): Result<Unit> = runCatching {
        requireUserId()
        db.collection("calls").document(callId).update(
            mapOf(
                "offerSdp" to sdp.take(23_500),
                "offerType" to type.take(20),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun saveCallAnswer(callId: String, sdp: String, type: String): Result<Unit> = runCatching {
        requireUserId()
        db.collection("calls").document(callId).update(
            mapOf(
                "answerSdp" to sdp.take(23_500),
                "answerType" to type.take(20),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun addIceCandidate(
        callId: String,
        candidate: String,
        sdpMid: String,
        sdpMLineIndex: Int
    ): Result<Unit> = runCatching {
        val uid = requireUserId()
        db.collection("calls").document(callId).collection("candidates").document().set(
            mapOf(
                "senderId" to uid,
                "candidate" to candidate.take(1950),
                "sdpMid" to sdpMid.take(64),
                "sdpMLineIndex" to sdpMLineIndex,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    fun observeIceCandidates(callId: String): Flow<List<IceCandidatePayload>> =
        db.collection("calls").document(callId).collection("candidates").snapshots()
            .map { snap -> snap.toObjects(IceCandidatePayload::class.java, estimate()) }

    fun observeCallSession(callId: String): Flow<CallSession?> =
        db.collection("calls").document(callId).snapshots()
            .map { snap -> if (snap.exists()) snap.toObject(CallSession::class.java, estimate()) else null }

    // --- Live Streaming ---
    fun observeLiveStreams(): Flow<List<LiveStream>> =
        db.collection("live_streams")
            .whereEqualTo("status", "live")
            .snapshots()
            .map { snap ->
                snap.toObjects(LiveStream::class.java, estimate())
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun startLiveStream(host: UserProfile, title: String, category: String): Result<String> {
        val uid = requireUserId()
        return try {
            val ref = db.collection("live_streams").document()
            ref.set(
                mapOf(
                    "hostId" to uid,
                    "hostUsername" to host.username,
                    "hostName" to host.fullName,
                    "title" to title.trim().ifBlank { "${host.firstName} Live" }.take(120),
                    "category" to category.take(40),
                    "quality" to "SD Adaptive",
                    "status" to "live",
                    "viewerCount" to 1L,
                    "reactionsCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "live_streams")
            Result.failure(e)
        }
    }

    suspend fun endLiveStream(streamId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("live_streams").document(streamId).update(
                mapOf("status" to "ended", "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "live_streams/$streamId")
            Result.failure(e)
        }
    }

    suspend fun reactToLiveStream(streamId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("live_streams").document(streamId).update(
                mapOf("reactionsCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "live_streams/$streamId")
            Result.failure(e)
        }
    }

    fun observeLiveComments(streamId: String): Flow<List<LiveComment>> =
        db.collection("live_streams").document(streamId).collection("comments").snapshots()
            .map { snap ->
                snap.toObjects(LiveComment::class.java, estimate())
                    .sortedBy { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun sendLiveComment(streamId: String, author: UserProfile, body: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            db.collection("live_streams").document(streamId).collection("comments").document().set(
                mapOf(
                    "authorId" to uid,
                    "authorUsername" to author.username,
                    "body" to body.trim().take(300),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "live_streams/$streamId/comments")
            Result.failure(e)
        }
    }

    // --- Notifications ---
    fun observeNotifications(userId: String): Flow<List<NotificationItem>> =
        db.collection("users").document(userId).collection("notifications").snapshots()
            .map { snap ->
                snap.toObjects(NotificationItem::class.java, estimate())
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun markNotificationRead(userId: String, notifId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("users").document(userId).collection("notifications").document(notifId)
                .update(mapOf("read" to true)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId/notifications/$notifId")
            Result.failure(e)
        }
    }

    suspend fun clearNotifications(userId: String, items: List<NotificationItem>): Result<Unit> {
        return try {
            requireUserId()
            val batch = db.batch()
            items.take(40).forEach {
                batch.delete(db.collection("users").document(userId).collection("notifications").document(it.id))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$userId/notifications")
            Result.failure(e)
        }
    }

    private suspend fun sendNotification(
        targetUserId: String,
        actor: UserProfile,
        kind: String,
        title: String,
        body: String,
        chatId: String = ""
    ) {
        try {
            val payload = mutableMapOf<String, Any>(
                "actorId" to actor.userId,
                "actorName" to actor.fullName,
                "kind" to kind,
                "title" to title.take(100),
                "body" to body.take(300),
                "read" to false,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (chatId.isNotBlank()) {
                payload["chatId"] = chatId.take(128)
            }
            db.collection("users").document(targetUserId).collection("notifications").document().set(
                payload
            ).await()
        } catch (_: Exception) {
            // Best-effort notification delivery
        }
    }
}
