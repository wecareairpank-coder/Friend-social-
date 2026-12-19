package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.FeedReelEntry
import com.example.data.ReelItem
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.media.BuiltInMusicLibrary
import com.example.media.BuiltInMusicPlayer
import com.example.media.CameraFilters
import com.example.media.VideoPlayerSurface
import com.example.media.rememberBase64Image
import com.example.ui.components.CenteredLoading
import com.example.ui.components.EmptyLuxuryState
import com.example.ui.components.ErrorBanner
import com.example.ui.components.LuxuryAvatar
import com.example.ui.components.SponsoredBadge
import com.example.ui.components.gradientForIndex
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ObsidianBg
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReelsScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    onOpenCamera: () -> Unit,
    onOpenGallery: () -> Unit = onOpenCamera,
    onUseMusic: (String, String) -> Unit = { _, _ -> onOpenCamera() },
    onOpenUserProfile: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val reelsState by vm.reels.collectAsStateWithLifecycle()
    val likedReelIds by vm.likedReelIds.collectAsStateWithLifecycle()
    val savedReelIds by vm.savedReelIds.collectAsStateWithLifecycle()
    val activeCampaigns by vm.activeCampaigns.collectAsStateWithLifecycle()
    val appSettings by vm.appSettings.collectAsStateWithLifecycle()
    val followingEdges by vm.followingEdges.collectAsStateWithLifecycle()
    val activeUsers by vm.activeUsers.collectAsStateWithLifecycle()

    // Keep phone screen awake while watching Reels
    DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }

    var commentsForReel by remember { mutableStateOf<ReelItem?>(null) }
    var reportForReel by remember { mutableStateOf<ReelItem?>(null) }
    var deleteForReel by remember { mutableStateOf<ReelItem?>(null) }
    var globalMuted by remember { mutableStateOf(false) }

    val followingIds = remember(followingEdges) {
        followingEdges.filter { it.status == "active" || it.status == "requested" }.map { it.targetId }.toSet()
    }
    val usersById = remember(activeUsers) { activeUsers.associateBy { it.userId } }

    when (val state = reelsState) {
        UiState.Loading -> CenteredLoading("Loading Reels…")
        is UiState.Error -> ErrorBanner(state.message, Modifier.padding(16.dp))
        is UiState.Success -> {
            val reels = state.data
            val feedEntries = remember(reels, activeCampaigns) {
                val reelById = reels.associateBy { it.id }
                val list = mutableListOf<FeedReelEntry>()
                var sponsorIdx = 0
                reels.forEachIndexed { idx, r ->
                    list.add(FeedReelEntry(reel = r, sponsoredCampaign = null))
                    if ((idx + 1) % 2 == 0 && sponsorIdx < activeCampaigns.size) {
                        val camp = activeCampaigns[sponsorIdx++]
                        val sponsoredReel = reelById[camp.reelId] ?: ReelItem(
                            id = camp.reelId,
                            authorId = camp.ownerId,
                            authorUsername = camp.ownerUsername,
                            authorName = camp.ownerUsername,
                            caption = camp.reelCaption,
                            musicTrack = "Sponsored Audio",
                            accentIndex = 0L
                        )
                        list.add(FeedReelEntry(reel = sponsoredReel, sponsoredCampaign = camp))
                    }
                }
                if (reels.isEmpty() && activeCampaigns.isNotEmpty()) {
                    activeCampaigns.forEach { camp ->
                        list.add(
                            FeedReelEntry(
                                reel = ReelItem(
                                    id = camp.reelId,
                                    authorId = camp.ownerId,
                                    authorUsername = camp.ownerUsername,
                                    caption = camp.reelCaption
                                ),
                                sponsoredCampaign = camp
                            )
                        )
                    }
                }
                list
            }

            if (feedEntries.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyLuxuryState(
                        icon = Icons.Default.Movie,
                        title = "No Reels yet",
                        description = "Record a real vertical Reel or upload directly from your phone Gallery.",
                        action = {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = onOpenCamera, modifier = Modifier.testTag("reels_create_button")) {
                                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Record")
                                }
                                OutlinedButton(onClick = onOpenGallery, modifier = Modifier.testTag("reels_gallery_button")) {
                                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Gallery")
                                }
                            }
                        }
                    )
                }
                return
            }

            val pagerState = rememberPagerState(pageCount = { feedEntries.size })

            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize().background(ObsidianBg)
            ) { page ->
                val entry = feedEntries[page]
                val reel = entry.reel
                val campaign = entry.sponsoredCampaign
                val isCurrentPage = pagerState.currentPage == page
                var speedIndex by remember(reel.id) { mutableIntStateOf(1) }
                val speeds = listOf("0.5x", "1.0x", "1.5x", "2.0x")
                val speedFloat = speeds[speedIndex].removeSuffix("x").toFloatOrNull() ?: 1.0f
                val bookmarked = reel.id in savedReelIds
                val liked = reel.id in likedReelIds
                var paused by remember(reel.id) { mutableStateOf(false) }
                var uniqueViewLogged by remember(campaign?.id) { mutableStateOf(false) }
                var resolvedVideoSource by remember(reel.id, reel.videoUrl, reel.localVideoPath, reel.mediaChunkCount) {
                    mutableStateOf<String?>(null)
                }
                var loadingVideo by remember(reel.id) { mutableStateOf(false) }
                var videoReady by remember(reel.id) { mutableStateOf(false) }

                val thumbBitmap = rememberBase64Image(reel.thumbnailBase64)
                val creatorProfile = usersById[reel.authorId]
                val isOwnReel = reel.authorId == myProfile.userId
                val isFollowingCreator = reel.authorId in followingIds

                // Resolve real video source: remote URL -> local file on uploader phone -> Firestore chunked MP4
                LaunchedEffect(reel.id, reel.videoUrl, reel.localVideoPath, reel.mediaChunkCount, isCurrentPage) {
                    if (!isCurrentPage && resolvedVideoSource != null) return@LaunchedEffect
                    val remote = reel.videoUrl.trim()
                    if (remote.startsWith("http://") || remote.startsWith("https://")) {
                        resolvedVideoSource = remote
                        return@LaunchedEffect
                    }
                    if (reel.localVideoPath.isNotBlank() && File(reel.localVideoPath).exists()) {
                        resolvedVideoSource = reel.localVideoPath
                        return@LaunchedEffect
                    }
                    if (reel.mediaChunkCount > 0L && isCurrentPage) {
                        loadingVideo = true
                        val file = vm.socialRepo.downloadReelVideoIfChunked(context, reel)
                        resolvedVideoSource = file?.absolutePath
                        loadingVideo = false
                    }
                }

                // Play selected built-in or reused Reel community sound when Reel is active
                val reelMusicPlayer = remember(reel.id) { BuiltInMusicPlayer(context) }
                val hasSourceAudio = reel.musicSourceReelId.isNotBlank() && reel.musicSourceReelId != reel.id
                val hasBuiltInMusic = reel.musicTrack.isNotBlank() &&
                    reel.musicTrack != BuiltInMusicLibrary.ORIGINAL_SOUND &&
                    BuiltInMusicLibrary.findById(reel.musicTrack) != null

                LaunchedEffect(isCurrentPage, paused, globalMuted, reel.musicTrack, reel.musicSourceReelId) {
                    if (isCurrentPage && !paused && (hasSourceAudio || hasBuiltInMusic)) {
                        if (hasSourceAudio) {
                            val file = vm.socialRepo.downloadReelVideoById(context, reel.musicSourceReelId)
                            if (file != null) {
                                reelMusicPlayer.playFile(file, "reel:${reel.musicSourceReelId}", volume = 0.55f, muted = globalMuted)
                            }
                        } else {
                            reelMusicPlayer.playTrack(reel.musicTrack, volume = 0.50f, muted = globalMuted)
                        }
                    } else {
                        reelMusicPlayer.setMuted(true)
                    }
                }
                DisposableEffect(reel.id) {
                    onDispose { reelMusicPlayer.stop() }
                }

                // Qualified Unique View Tracker for Sponsored Reels
                LaunchedEffect(pagerState.currentPage, campaign?.id) {
                    if (pagerState.currentPage == page && campaign != null && !uniqueViewLogged) {
                        val thresholdSec = appSettings.minWatchSeconds.coerceAtLeast(3L)
                        delay(thresholdSec * 1000L)
                        vm.sponsorRepo.recordUniqueSponsoredView(campaign, thresholdSec)
                            .onSuccess { counted ->
                                if (counted) uniqueViewLogged = true
                            }
                    }
                }

                val activeFilter = remember(reel.filterName) { CameraFilters.byId(reel.filterName) }
                val filterIntensity = reel.filterIntensity.toFloat().coerceIn(0f, 1f)
                val filterOverlay = remember(activeFilter, filterIntensity) {
                    CameraFilters.overlayBrush(activeFilter, filterIntensity)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(gradientForIndex(reel.accentIndex))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { paused = !paused }
                ) {
                    // Base real thumbnail or fallback stage image while loading
                    if (thumbBitmap != null) {
                        Image(
                            bitmap = thumbBitmap,
                            contentDescription = reel.caption,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Image(
                            painter = painterResource(R.drawable.img_reel_stage_1797664127404),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.55f,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // REAL Video Playback Layer
                    val src = resolvedVideoSource
                    if (!src.isNullOrBlank() && isCurrentPage) {
                        VideoPlayerSurface(
                            source = src,
                            playing = !paused && isCurrentPage,
                            muted = globalMuted || hasSourceAudio,
                            speed = speedFloat,
                            trimStartSec = reel.trimStartSec,
                            trimEndSec = reel.trimEndSec,
                            filterName = reel.filterName,
                            filterIntensity = filterIntensity,
                            modifier = Modifier.fillMaxSize(),
                            onReady = { videoReady = true },
                            onError = { videoReady = false }
                        )
                    }

                    // Filter & scrim overlays
                    Box(modifier = Modifier.fillMaxSize().background(filterOverlay))
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.35f),
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.85f)
                                    )
                                )
                            )
                    )

                    if (loadingVideo && !videoReady) {
                        CircularProgressIndicator(
                            color = ChampagneGold,
                            strokeWidth = 2.dp,
                            modifier = Modifier.align(Alignment.Center).size(36.dp)
                        )
                    } else if (paused && !src.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Paused", tint = Color.White, modifier = Modifier.size(40.dp))
                        }
                    }

                    // Top bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Reels", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        if (campaign != null) {
                            Spacer(Modifier.width(10.dp))
                            SponsoredBadge()
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { globalMuted = !globalMuted }) {
                            Icon(
                                if (globalMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                contentDescription = "Mute or unmute",
                                tint = Color.White
                            )
                        }
                        IconButton(onClick = onOpenGallery, modifier = Modifier.testTag("reels_top_gallery_button")) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = "Upload from Gallery", tint = ChampagneGold)
                        }
                        IconButton(onClick = onOpenCamera, modifier = Modifier.testTag("reels_top_camera_button")) {
                            Icon(Icons.Default.CameraAlt, contentDescription = "Record Reel", tint = Color.White)
                        }
                    }

                    // Center Overlay Text from Creator
                    if (reel.overlayText.isNotBlank()) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp)
                        ) {
                            Text(
                                text = reel.overlayText,
                                style = MaterialTheme.typography.headlineSmall.copy(color = ChampagneGold),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }

                    // Right Action Rail
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(onClick = {
                            scope.launch {
                                vm.socialRepo.toggleReelLike(reel, myProfile)
                                    .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to like Reel") }
                            }
                        }) {
                            Icon(
                                if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Like Reel",
                                tint = if (liked) CrimsonAlert else Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text("${reel.likesCount}", color = Color.White, style = MaterialTheme.typography.labelMedium)

                        IconButton(onClick = { commentsForReel = reel }) {
                            Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Comments", tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                        Text("${reel.commentsCount}", color = Color.White, style = MaterialTheme.typography.labelMedium)

                        IconButton(onClick = {
                            scope.launch {
                                vm.socialRepo.toggleReelBookmark(reel)
                                    .onSuccess { saved -> vm.emitMessage(if (saved) "Saved to Profile" else "Removed from Saved") }
                                    .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to save Reel") }
                            }
                        }) {
                            Icon(
                                if (bookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = "Save Reel",
                                tint = if (bookmarked) ChampagneGold else Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        IconButton(onClick = {
                            scope.launch { vm.socialRepo.incrementReelMetric(reel.id, "sharesCount") }
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "Watch @${reel.authorUsername} on Friend Social: ${reel.caption}")
                            }
                            context.startActivity(Intent.createChooser(share, "Share Reel"))
                        }) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Share Reel", tint = Color.White, modifier = Modifier.size(26.dp))
                        }

                        IconButton(onClick = { speedIndex = (speedIndex + 1) % speeds.size }) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.Speed, contentDescription = "Speed", tint = Color.White, modifier = Modifier.size(22.dp))
                                Text(speeds[speedIndex], color = ChampagneGold, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        if (isOwnReel) {
                            IconButton(onClick = { deleteForReel = reel }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Reel", tint = CrimsonAlert, modifier = Modifier.size(22.dp))
                            }
                        } else {
                            IconButton(onClick = { reportForReel = reel }) {
                                Icon(Icons.Default.Flag, contentDescription = "Report Reel", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(22.dp))
                            }
                        }
                    }

                    // Bottom Creator Metadata
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(0.78f)
                            .padding(start = 16.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable {
                                    if (!isOwnReel) onOpenUserProfile(reel.authorId)
                                }
                            ) {
                                LuxuryAvatar(
                                    name = reel.authorName.ifBlank { reel.authorUsername },
                                    imageUrl = creatorProfile?.avatarUrl.orEmpty(),
                                    avatarBase64 = creatorProfile?.avatarBase64.orEmpty(),
                                    size = 38.dp,
                                    ringActive = true
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "@${reel.authorUsername}",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                            if (campaign != null) {
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Default.Verified, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(16.dp))
                            }
                            if (!isOwnReel && creatorProfile != null && !isFollowingCreator) {
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    color = ChampagneGold.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, ChampagneGold),
                                    modifier = Modifier.clickable {
                                        scope.launch {
                                            vm.socialRepo.followOrRequestUser(creatorProfile, myProfile)
                                                .onSuccess { vm.emitMessage("Following @${creatorProfile.username}") }
                                        }
                                    }
                                ) {
                                    Text(
                                        "Follow",
                                        color = ChampagneGold,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        Text(reel.caption, style = MaterialTheme.typography.bodyLarge, color = Color.White, maxLines = 3)
                        if (reel.hashtags.isNotBlank()) {
                            Text(reel.hashtags, style = MaterialTheme.typography.bodyMedium, color = ChampagneGold)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    "${reel.musicTrack.ifBlank { "Original Sound" }} • ${reel.filterName}" +
                                        if (src.isNullOrBlank()) " • No video file" else "",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.85f),
                                    maxLines = 1
                                )
                            }
                            Surface(
                                color = ChampagneGold.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.8f)),
                                modifier = Modifier
                                    .clickable {
                                        val sourceId = when {
                                            reel.musicSourceReelId.isNotBlank() -> reel.musicSourceReelId
                                            reel.mediaChunkCount > 0L -> reel.id
                                            else -> ""
                                        }
                                        val label = if (reel.musicTrack.isBlank() || reel.musicTrack == BuiltInMusicLibrary.ORIGINAL_SOUND) {
                                            "@${reel.authorUsername}'s Sound"
                                        } else {
                                            reel.musicTrack
                                        }
                                        reelMusicPlayer.stop()
                                        onUseMusic(label, sourceId)
                                    }
                                    .testTag("use_reel_music_button")
                            ) {
                                Text(
                                    "Use Music",
                                    color = ChampagneGold,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (campaign != null) {
                            Text(
                                "${campaign.uniqueViewsCount} / ${campaign.targetUniqueViews} verified unique views",
                                style = MaterialTheme.typography.labelSmall,
                                color = ChampagneGold
                            )
                        }
                    }
                }
            }
        }
    }

    commentsForReel?.let { reel ->
        ReelCommentsSheet(
            vm = vm,
            reel = reel,
            myProfile = myProfile,
            usersById = usersById,
            onDismiss = { commentsForReel = null }
        )
    }

    reportForReel?.let { reel ->
        ReportReasonDialog(
            title = "Report Reel",
            onDismiss = { reportForReel = null },
            onSubmit = { reason ->
                scope.launch {
                    vm.sponsorRepo.submitReport("reel", reel.id, reason, reel.caption.take(150))
                        .onSuccess { vm.emitMessage("Reel reported for review") }
                    reportForReel = null
                }
            }
        )
    }

    deleteForReel?.let { reel ->
        AlertDialog(
            onDismissRequest = { deleteForReel = null },
            title = { Text("Delete Reel?") },
            text = { Text("This will permanently remove your Reel from Friend Social.") },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        vm.socialRepo.deleteReel(reel)
                            .onSuccess { vm.emitMessage("Reel deleted") }
                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to delete Reel") }
                        deleteForReel = null
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteForReel = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReelCommentsSheet(
    vm: FriendSocialViewModel,
    reel: ReelItem,
    myProfile: UserProfile,
    usersById: Map<String, UserProfile>,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val comments by remember(reel.id) { vm.socialRepo.observeReelComments(reel.id) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var draft by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Comments (${comments.size})", style = MaterialTheme.typography.headlineSmall)
            if (comments.isEmpty()) {
                Text("Be the first to comment on this Reel.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            } else {
                LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(comments, key = { it.id }) { c ->
                        val commenter = usersById[c.authorId]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            LuxuryAvatar(
                                name = commenter?.fullName ?: c.authorUsername,
                                imageUrl = commenter?.avatarUrl.orEmpty(),
                                avatarBase64 = commenter?.avatarBase64.orEmpty(),
                                size = 32.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("@${c.authorUsername}", style = MaterialTheme.typography.labelLarge)
                                if (c.replyToAuthor.isNotBlank()) {
                                    Text("Replying to @${c.replyToAuthor}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(c.body, style = MaterialTheme.typography.bodyMedium)
                            }
                            IconButton(onClick = { replyTo = c.authorUsername }) {
                                Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "Reply", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            if (replyTo.isNotBlank()) {
                Text(
                    "Replying to @$replyTo (tap to cancel)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { replyTo = "" }
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(500) },
                    placeholder = { Text("Add a comment…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = {
                    if (draft.isBlank()) return@IconButton
                    val body = draft
                    val target = replyTo
                    draft = ""
                    replyTo = ""
                    scope.launch { vm.socialRepo.addReelComment(reel, myProfile, body, target) }
                }) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send comment", tint = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
