package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.media.rememberBase64Image
import com.example.ui.components.EmptyLuxuryState
import com.example.ui.components.LuxuryAvatar
import com.example.ui.components.ScreenBackHeader
import com.example.ui.components.VerifiedBadge
import com.example.ui.components.gradientForIndex
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldOnline
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.launch

@Composable
fun UserProfileScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    targetUserId: String,
    onBack: () -> Unit,
    onOpenChatWith: (String) -> Unit,
    onStartCall: (UserProfile, String) -> Unit
) {
    BackHandler { onBack() }

    val scope = rememberCoroutineScope()
    val users by vm.activeUsers.collectAsStateWithLifecycle()
    val followingEdges by vm.followingEdges.collectAsStateWithLifecycle()
    val blockedIds by vm.blockedIds.collectAsStateWithLifecycle()
    val reelsState by vm.reels.collectAsStateWithLifecycle()
    val postsState by vm.posts.collectAsStateWithLifecycle()

    val target = users.firstOrNull { it.userId == targetUserId }
    val isBlocked = targetUserId in blockedIds
    val followEdge = followingEdges.firstOrNull { it.targetId == targetUserId }
    val isFollowing = followEdge?.status == "active"
    val isRequested = followEdge?.status == "requested"

    var showBlockDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }

    val userReels = when (val s = reelsState) {
        is UiState.Success -> s.data.filter { it.authorId == targetUserId }
        else -> emptyList()
    }
    val userPosts = when (val s = postsState) {
        is UiState.Success -> s.data.filter { it.authorId == targetUserId }
        else -> emptyList()
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ScreenBackHeader(
            title = target?.fullName ?: "Member Profile",
            subtitle = target?.let { "@${it.username}" },
            onBack = onBack,
            actions = {
                if (target != null) {
                    IconButton(onClick = { showReportDialog = true }) {
                        Icon(Icons.Default.Flag, contentDescription = "Report user")
                    }
                }
            }
        )

        if (target == null) {
            EmptyLuxuryState(
                icon = Icons.Default.Block,
                title = "Profile unavailable",
                description = "This account may be deactivated or temporarily unavailable."
            )
            return@Column
        }

        val coverBitmap = rememberBase64Image(target.coverBase64)

        LazyColumn(
            contentPadding = PaddingValues(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Cover + Avatar + Bio Header
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                        when {
                            coverBitmap != null -> Image(
                                bitmap = coverBitmap,
                                contentDescription = "Cover photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            target.coverUrl.isNotBlank() -> AsyncImage(
                                model = target.coverUrl,
                                contentDescription = "Cover photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            else -> Image(
                                painter = painterResource(R.drawable.img_luxury_cover_1797664105421),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                                    )
                                )
                        )
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            LuxuryAvatar(
                                name = target.fullName,
                                imageUrl = target.avatarUrl,
                                avatarBase64 = target.avatarBase64,
                                size = 76.dp,
                                ringActive = target.verified
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        target.fullName,
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (target.verified) {
                                        Spacer(Modifier.width(6.dp))
                                        VerifiedBadge()
                                    }
                                    if (target.accountPrivacy == "private") {
                                        Spacer(Modifier.width(6.dp))
                                        Icon(Icons.Default.Lock, contentDescription = "Private", tint = ChampagneGold, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Text(
                                    "@${target.username}" + if (target.online) " • Online" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (target.online) EmeraldOnline else ChampagneGold
                                )
                            }
                        }
                    }

                    if (target.bio.isNotBlank()) {
                        Text(
                            target.bio,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            // Blocked Status Banner (prominent Unblock action!)
            if (isBlocked) {
                item {
                    Surface(
                        color = CrimsonAlert.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Block, contentDescription = null, tint = CrimsonAlert)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("You blocked @${target.username}", style = MaterialTheme.typography.titleSmall, color = CrimsonAlert)
                                Text("Unblock them to message, call, or see their posts again.", style = MaterialTheme.typography.labelSmall)
                            }
                            Button(
                                onClick = {
                                    scope.launch {
                                        vm.socialRepo.unblockUser(target.userId)
                                            .onSuccess { vm.emitMessage("Unblocked @${target.username}") }
                                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to unblock") }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldOnline),
                                modifier = Modifier.height(48.dp).testTag("profile_unblock_button")
                            ) {
                                Text("Unblock")
                            }
                        }
                    }
                }
            }

            // Stats Strip
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        ProfileStatColumn("${target.followersCount}", "Followers")
                        ProfileStatColumn("${target.followingCount}", "Following")
                        ProfileStatColumn("${userReels.size}", "Reels")
                    }
                }
            }

            // Action Buttons (Follow, Message, Voice Call, Video Call, Block/Unblock)
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isBlocked) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            if (isFollowing || isRequested) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            vm.socialRepo.unfollowUser(target.userId, isFollowing)
                                                .onSuccess { vm.emitMessage(if (isRequested) "Request cancelled" else "Unfollowed @${target.username}") }
                                                .onFailure { vm.emitMessage(it.localizedMessage ?: "Action failed") }
                                        }
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Text(if (isRequested) "Requested" else "Following")
                                }
                            } else {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            vm.socialRepo.followOrRequestUser(target, myProfile)
                                                .onSuccess { st ->
                                                    vm.emitMessage(if (st == "requested") "Follow request sent" else "Following @${target.username}")
                                                }
                                                .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to follow") }
                                        }
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("user_profile_follow_button")
                                ) {
                                    Text(if (target.accountPrivacy == "private") "Request Follow" else "Follow")
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        vm.socialRepo.openOrCreateChat(myProfile, target)
                                            .onSuccess { chatId -> onOpenChatWith(chatId) }
                                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Could not open chat") }
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("user_profile_message_button")
                            ) {
                                Icon(Icons.Default.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Message")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { onStartCall(target, "voice") },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Voice Call")
                            }
                            OutlinedButton(
                                onClick = { onStartCall(target, "video") },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Video Call")
                            }
                        }
                    }

                    // Dedicated Block / Unblock Button right on the Profile Page
                    if (isBlocked) {
                        Button(
                            onClick = {
                                scope.launch {
                                    vm.socialRepo.unblockUser(target.userId)
                                        .onSuccess { vm.emitMessage("Unblocked @${target.username}") }
                                        .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to unblock") }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldOnline),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("user_profile_unblock_full_button")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Unblock @${target.username}")
                        }
                    } else {
                        OutlinedButton(
                            onClick = { showBlockDialog = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonAlert),
                            border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("user_profile_block_button")
                        ) {
                            Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Block @${target.username}")
                        }
                    }
                }
            }

            // Reels Strip
            if (!isBlocked && userReels.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Movie, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reels (${userReels.size})", style = MaterialTheme.typography.titleMedium)
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(userReels, key = { it.id }) { reel ->
                                val thumb = rememberBase64Image(reel.thumbnailBase64)
                                Box(
                                    modifier = Modifier
                                        .size(width = 116.dp, height = 164.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(gradientForIndex(reel.accentIndex))
                                ) {
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb,
                                            contentDescription = reel.caption,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                                    )
                                    Text(
                                        reel.caption,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Posts List
            if (!isBlocked && userPosts.isNotEmpty()) {
                item {
                    Text(
                        "Posts (${userPosts.size})",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                items(userPosts, key = { it.id }) { post ->
                    val postImg = rememberBase64Image(post.thumbnailBase64)
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (postImg != null) {
                                Image(
                                    bitmap = postImg,
                                    contentDescription = post.caption,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(12.dp))
                                )
                            }
                            Text(post.caption, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${post.likesCount} likes",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBlockDialog && target != null) {
        AlertDialog(
            onDismissRequest = { showBlockDialog = false },
            title = { Text("Block @${target.username}?") },
            text = { Text("They will be hidden from your feed, search, and chats. You can unblock them anytime from this profile or Settings.") },
            confirmButton = {
                Button(
                    onClick = {
                        showBlockDialog = false
                        scope.launch {
                            vm.socialRepo.blockUser(target.userId)
                                .onSuccess { vm.emitMessage("Blocked @${target.username}") }
                                .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to block user") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                ) {
                    Text("Block User")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBlockDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showReportDialog && target != null) {
        ReportReasonDialog(
            title = "Report @${target.username}",
            onDismiss = { showReportDialog = false },
            onSubmit = { reason ->
                scope.launch {
                    vm.sponsorRepo.submitReport("user", target.userId, reason, "User profile report")
                        .onSuccess { vm.emitMessage("User reported to moderation") }
                    showReportDialog = false
                }
            }
        )
    }
}

@Composable
private fun ProfileStatColumn(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
