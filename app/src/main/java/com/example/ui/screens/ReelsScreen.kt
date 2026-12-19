package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReelsScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    onOpenCamera: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reelsState by vm.reels.collectAsStateWithLifecycle()
    val activeCampaigns by vm.activeCampaigns.collectAsStateWithLifecycle()
    val appSettings by vm.appSettings.collectAsStateWithLifecycle()

    var commentsForReel by remember { mutableStateOf<ReelItem?>(null) }
    var reportForReel by remember { mutableStateOf<ReelItem?>(null) }

    when (val state = reelsState) {
        UiState.Loading -> CenteredLoading("Loading Reels…")
        is UiState.Error -> ErrorBanner(state.message, Modifier.padding(16.dp))
        is UiState.Success -> {
            val reels = state.data
            // Interleave active Sponsored Campaigns clearly labeled between normal Reels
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
                        description = "Record your first vertical Reel with our in-app CameraX studio.",
                        action = {
                            Button(onClick = onOpenCamera, modifier = Modifier.testTag("reels_create_button")) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Record Reel")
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
                var speedIndex by remember(reel.id) { mutableStateOf(1) }
                val speeds = listOf("0.5x", "1.0x", "1.5x", "2.0x")
                var bookmarked by remember(reel.id) { mutableStateOf(false) }
                var liked by remember(reel.id) { mutableStateOf(false) }
                var uniqueViewLogged by remember(campaign?.id) { mutableStateOf(false) }

                // Qualified Unique View Tracker: waits configurable minWatchSeconds (default 3s)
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

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(gradientForIndex(reel.accentIndex))
                ) {
                    Image(
                        painter = painterResource(R.drawable.img_reel_stage_1797664127404),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.55f,
                        modifier = Modifier.fillMaxSize()
                    )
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
                        IconButton(onClick = onOpenCamera) {
                            Icon(Icons.Default.CameraAlt, contentDescription = "Create Reel", tint = Color.White)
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
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = {
                            liked = !liked
                            scope.launch { vm.socialRepo.toggleReelLike(reel, myProfile) }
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
                            bookmarked = !bookmarked
                            scope.launch { vm.socialRepo.incrementReelMetric(reel.id, "bookmarksCount") }
                        }) {
                            Icon(
                                if (bookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = "Bookmark Reel",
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

                        IconButton(onClick = { reportForReel = reel }) {
                            Icon(Icons.Default.Flag, contentDescription = "Report Reel", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(22.dp))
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
                            LuxuryAvatar(name = reel.authorName.ifBlank { reel.authorUsername }, size = 38.dp, ringActive = true)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "@${reel.authorUsername}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            if (campaign != null) {
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Default.Verified, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(16.dp))
                            }
                        }
                        Text(reel.caption, style = MaterialTheme.typography.bodyLarge, color = Color.White, maxLines = 3)
                        if (reel.hashtags.isNotBlank()) {
                            Text(reel.hashtags, style = MaterialTheme.typography.bodyMedium, color = ChampagneGold)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "${reel.musicTrack.ifBlank { "Original Sound" }} • ${reel.filterName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReelCommentsSheet(
    vm: FriendSocialViewModel,
    reel: ReelItem,
    myProfile: UserProfile,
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            LuxuryAvatar(name = c.authorUsername, size = 32.dp)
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
