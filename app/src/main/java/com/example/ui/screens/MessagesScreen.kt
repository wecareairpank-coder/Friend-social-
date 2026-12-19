package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ChatMessage
import com.example.data.ChatThread
import com.example.data.UserProfile
import com.example.ui.components.EmptyLuxuryState
import com.example.ui.components.LuxuryAvatar
import com.example.ui.components.ScreenBackHeader
import com.example.ui.components.formatRelativeTime
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.launch

@Composable
fun MessagesScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    initialChatId: String?,
    onBack: () -> Unit,
    onStartCall: (UserProfile, String) -> Unit
) {
    val chats by vm.chats.collectAsStateWithLifecycle()
    val users by vm.activeUsers.collectAsStateWithLifecycle()
    var activeChatId by remember(initialChatId) { mutableStateOf(initialChatId) }
    var searchQuery by remember { mutableStateOf("") }

    val activeChat = chats.firstOrNull { it.id == activeChatId }

    if (activeChat != null) {
        ChatConversationScreen(
            vm = vm,
            chat = activeChat,
            myProfile = myProfile,
            otherProfile = users.firstOrNull { it.userId != myProfile.userId && it.userId in activeChat.memberUids },
            onBack = { activeChatId = null },
            onStartCall = onStartCall
        )
        return
    }

    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        ScreenBackHeader(title = "Messages", subtitle = "Real-time encrypted chat sync", onBack = onBack)

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search conversations…") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(10.dp))

        val filtered = remember(chats, searchQuery, myProfile.userId) {
            val q = searchQuery.trim().lowercase()
            chats.filter { c ->
                val otherId = c.memberUids.firstOrNull { it != myProfile.userId } ?: ""
                val name = c.memberNames[otherId] ?: ""
                val handle = c.memberUsernames[otherId] ?: ""
                q.isBlank() || name.lowercase().contains(q) || handle.lowercase().contains(q) || c.lastMessage.lowercase().contains(q)
            }
        }

        if (filtered.isEmpty()) {
            EmptyLuxuryState(
                icon = Icons.Default.ChatBubbleOutline,
                title = "No conversations yet",
                description = "Visit Search to message a creator or start a voice or video call."
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { thread ->
                    val otherId = thread.memberUids.firstOrNull { it != myProfile.userId } ?: ""
                    val otherName = thread.memberNames[otherId] ?: "Friend Social Member"
                    val otherHandle = thread.memberUsernames[otherId] ?: ""

                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { activeChatId = thread.id }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LuxuryAvatar(name = otherName, size = 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(otherName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (otherHandle.isNotBlank()) {
                                    Text("@$otherHandle", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(
                                    thread.lastMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                formatRelativeTime(thread.updatedAt?.toDate()?.time ?: 0L),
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

@Composable
private fun ChatConversationScreen(
    vm: FriendSocialViewModel,
    chat: ChatThread,
    myProfile: UserProfile,
    otherProfile: UserProfile?,
    onBack: () -> Unit,
    onStartCall: (UserProfile, String) -> Unit
) {
    BackHandler { onBack() }

    val scope = rememberCoroutineScope()
    val otherId = chat.memberUids.firstOrNull { it != myProfile.userId } ?: ""
    val otherName = otherProfile?.fullName ?: chat.memberNames[otherId] ?: "Member"
    val messages by remember(chat.id) { vm.socialRepo.observeMessages(chat.id, myProfile.userId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var draft by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<ChatMessage?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        ScreenBackHeader(
            title = otherName,
            subtitle = if (otherProfile?.online == true) "Online now" else "@${chat.memberUsernames[otherId] ?: ""}",
            onBack = onBack,
            actions = {
                if (otherProfile != null) {
                    IconButton(onClick = { onStartCall(otherProfile, "voice") }) {
                        Icon(Icons.Default.Call, contentDescription = "Voice Call")
                    }
                    IconButton(onClick = { onStartCall(otherProfile, "video") }) {
                        Icon(Icons.Default.Videocam, contentDescription = "Video Call")
                    }
                }
            }
        )

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isMine = msg.senderId == myProfile.userId
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = if (isMine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Surface(
                        color = if (isMine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (isMine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(
                            topStart = 18.dp,
                            topEnd = 18.dp,
                            bottomStart = if (isMine) 18.dp else 4.dp,
                            bottomEnd = if (isMine) 4.dp else 18.dp
                        ),
                        modifier = Modifier.widthIn(max = 280.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            if (msg.replyPreview.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.padding(bottom = 4.dp)
                                ) {
                                    Text(
                                        msg.replyPreview,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Text(msg.body, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    formatRelativeTime(msg.createdAt?.toDate()?.time ?: 0L),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Light)
                                )
                                if (!msg.deleted) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Reply,
                                        contentDescription = "Reply",
                                        modifier = Modifier.size(14.dp).clickable { replyTarget = msg }
                                    )
                                }
                                if (isMine && !msg.deleted) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete message",
                                        modifier = Modifier.size(14.dp).clickable {
                                            scope.launch { vm.socialRepo.deleteMessage(chat.id, msg.id) }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        replyTarget?.let { rep ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Replying to: ${rep.body}",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Cancel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { replyTarget = null }.padding(4.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                scope.launch {
                    vm.socialRepo.sendMessage(chat, myProfile, "Voice note recorded", kind = "voice")
                }
            }) {
                Icon(Icons.Default.Mic, contentDescription = "Send voice message", tint = MaterialTheme.colorScheme.primary)
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(1500) },
                placeholder = { Text("Write a message…") },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.weight(1f).testTag("chat_message_input")
            )
            IconButton(onClick = {
                if (draft.isBlank()) return@IconButton
                val text = draft
                val preview = replyTarget?.body ?: ""
                draft = ""
                replyTarget = null
                scope.launch {
                    vm.socialRepo.sendMessage(chat, myProfile, text, replyPreview = preview)
                        .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to send") }
                }
            }, modifier = Modifier.testTag("chat_send_button")) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
