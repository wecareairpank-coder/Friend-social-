package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UserProfile
import com.example.ui.components.EmptyLuxuryState
import com.example.ui.components.LuxuryAvatar
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.launch

@Composable
fun NotificationsScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    onOpenUserProfile: (String) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val items by vm.notifications.collectAsStateWithLifecycle()
    val followerEdges by vm.followerEdges.collectAsStateWithLifecycle()
    val activeUsers by vm.activeUsers.collectAsStateWithLifecycle()
    val usersById = remember(activeUsers) { activeUsers.associateBy { it.userId } }
    val pendingRequests = followerEdges.filter { it.status == "requested" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Notifications", style = MaterialTheme.typography.headlineMedium)
                Text("${items.count { !it.read }} unread alerts", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (items.isNotEmpty()) {
                IconButton(onClick = {
                    scope.launch {
                        vm.socialRepo.clearNotifications(myProfile.userId, items)
                            .onSuccess { vm.emitMessage("Notifications cleared") }
                    }
                }) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear all notifications")
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (pendingRequests.isNotEmpty()) {
            Text("Follow Requests (${pendingRequests.size})", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            pendingRequests.forEach { edge ->
                val requester = usersById[edge.followerId]
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).clickable {
                                if (edge.followerId.isNotBlank()) onOpenUserProfile(edge.followerId)
                            }
                        ) {
                            LuxuryAvatar(
                                name = requester?.fullName ?: "Member",
                                imageUrl = requester?.avatarUrl.orEmpty(),
                                avatarBase64 = requester?.avatarBase64.orEmpty(),
                                size = 40.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(requester?.fullName ?: "New follow request", style = MaterialTheme.typography.titleSmall)
                                if (requester != null) {
                                    Text("@${requester.username}", style = MaterialTheme.typography.labelSmall, color = ChampagneGold)
                                }
                            }
                        }
                        TextButton(onClick = {
                            scope.launch {
                                vm.socialRepo.rejectFollowRequest(edge)
                                    .onSuccess { vm.emitMessage("Follow request declined") }
                            }
                        }) {
                            Text("Decline")
                        }
                        Button(onClick = {
                            scope.launch {
                                vm.socialRepo.acceptFollowRequest(edge)
                                    .onSuccess { vm.emitMessage("Follow request accepted") }
                            }
                        }, modifier = Modifier.height(48.dp)) {
                            Text("Accept")
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (items.isEmpty()) {
            EmptyLuxuryState(
                icon = Icons.Default.Notifications,
                title = "You're all caught up",
                description = "Follows, likes, comments, messages, call alerts, and sponsorship updates appear here in real time."
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items, key = { it.id }) { notif ->
                    val icon = when (notif.kind) {
                        "like", "reel_like" -> Icons.Default.Favorite
                        "message", "group_message", "group" -> Icons.Default.ChatBubble
                        "call" -> Icons.Default.Call
                        "sponsorship" -> Icons.Default.Campaign
                        "follow", "follow_request" -> Icons.Default.PersonAdd
                        else -> Icons.Default.Notifications
                    }
                    Surface(
                        color = if (notif.read) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            1.dp,
                            if (notif.read) MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (!notif.read) {
                                    scope.launch { vm.socialRepo.markNotificationRead(myProfile.userId, notif.id) }
                                }
                            }
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = null,
                                    tint = if (notif.kind == "like" || notif.kind == "reel_like") CrimsonAlert else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(notif.title, style = MaterialTheme.typography.titleMedium)
                                Text(notif.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                formatRelativeTime(notif.createdAt?.toDate()?.time ?: 0L),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
