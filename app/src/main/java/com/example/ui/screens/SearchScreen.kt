package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UserProfile
import com.example.ui.components.EmptyLuxuryState
import com.example.ui.components.LuxuryAvatar
import com.example.ui.components.VerifiedBadge
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    onOpenChatWith: (String) -> Unit,
    onStartCall: (UserProfile, String) -> Unit,
    onOpenUserProfile: (String) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val users by vm.activeUsers.collectAsStateWithLifecycle()
    val following by vm.followingEdges.collectAsStateWithLifecycle()
    val blockedIds by vm.blockedIds.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }
    var reportTarget by remember { mutableStateOf<UserProfile?>(null) }

    val followMap = remember(following) { following.associateBy { it.targetId } }
    val filtered = remember(users, query, blockedIds, myProfile.userId) {
        val q = query.trim().lowercase()
        users.filter { it.userId != myProfile.userId && it.userId !in blockedIds }
            .filter { u ->
                q.isBlank() ||
                    u.username.lowercase().contains(q) ||
                    u.fullName.lowercase().contains(q) ||
                    u.bio.lowercase().contains(q)
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Text("Discover Creators", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search by @username or name") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("search_users_input")
        )

        Spacer(Modifier.height(12.dp))

        if (filtered.isEmpty()) {
            EmptyLuxuryState(
                icon = Icons.Default.Search,
                title = "No matching members",
                description = "Try a different @username or invite friends to join Friend Social."
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.userId }) { user ->
                    val edge = followMap[user.userId]
                    val isFollowing = edge?.status == "active"
                    val isRequested = edge?.status == "requested"

                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onOpenUserProfile(user.userId) }
                                        .testTag("open_profile_${user.username}")
                                ) {
                                    LuxuryAvatar(
                                        name = user.fullName,
                                        imageUrl = user.avatarUrl,
                                        avatarBase64 = user.avatarBase64,
                                        size = 48.dp,
                                        ringActive = user.verified
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(user.fullName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (user.verified) {
                                                Spacer(Modifier.width(4.dp))
                                                VerifiedBadge()
                                            }
                                            if (user.accountPrivacy == "private") {
                                                Spacer(Modifier.width(4.dp))
                                                Icon(Icons.Default.Lock, contentDescription = "Private", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Text("@${user.username} • ${user.followersCount} followers", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }

                                if (isFollowing || isRequested) {
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                vm.socialRepo.unfollowUser(user.userId, isFollowing)
                                                    .onSuccess { vm.emitMessage(if (isRequested) "Request cancelled" else "Unfollowed @${user.username}") }
                                                    .onFailure { vm.emitMessage(it.localizedMessage ?: "Action failed") }
                                            }
                                        },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text(if (isRequested) "Requested" else "Following")
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                vm.socialRepo.followOrRequestUser(user, myProfile)
                                                    .onSuccess { st ->
                                                        vm.emitMessage(if (st == "requested") "Follow request sent" else "Following @${user.username}")
                                                    }
                                                    .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to follow user") }
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text(if (user.accountPrivacy == "private") "Request" else "Follow")
                                    }
                                }
                            }

                            if (user.bio.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(user.bio, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }

                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            vm.socialRepo.openOrCreateChat(myProfile, user)
                                                .onSuccess { chatId -> onOpenChatWith(chatId) }
                                                .onFailure { vm.emitMessage(it.localizedMessage ?: "Unable to open chat right now") }
                                        }
                                    },
                                    modifier = Modifier.testTag("message_user_${user.username}")
                                ) {
                                    Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Message user")
                                }
                                IconButton(onClick = { onStartCall(user, "voice") }) {
                                    Icon(Icons.Default.Call, contentDescription = "Voice call")
                                }
                                IconButton(onClick = { onStartCall(user, "video") }) {
                                    Icon(Icons.Default.Videocam, contentDescription = "Video call")
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { reportTarget = user }) {
                                    Icon(Icons.Default.Flag, contentDescription = "Report user", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        vm.socialRepo.blockUser(user.userId)
                                            .onSuccess { vm.emitMessage("Blocked @${user.username}") }
                                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to block user") }
                                    }
                                }) {
                                    Icon(Icons.Default.Block, contentDescription = "Block user", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    reportTarget?.let { target ->
        ReportReasonDialog(
            title = "Report @${target.username}",
            onDismiss = { reportTarget = null },
            onSubmit = { reason ->
                scope.launch {
                    vm.sponsorRepo.submitReport("user", target.userId, reason, "User profile report")
                        .onSuccess { vm.emitMessage("User reported to moderation") }
                    reportTarget = null
                }
            }
        )
    }
}
