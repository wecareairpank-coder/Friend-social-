package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ChatMessage
import com.example.data.ChatThread
import com.example.data.UserProfile
import com.example.media.AppSoundPlayer
import com.example.media.VoiceLimits
import com.example.media.VoiceNotePlayer
import com.example.media.VoiceNoteRecorder
import com.example.media.compressImageUriToBase64
import com.example.media.rememberBase64Image
import com.example.ui.components.CenteredLoading
import com.example.ui.components.EmptyLuxuryState
import com.example.ui.components.LuxuryAvatar
import com.example.ui.components.ScreenBackHeader
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ObsidianBg
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MessagesScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    initialChatId: String?,
    soundEnabled: Boolean = true,
    onBack: () -> Unit,
    onStartCall: (UserProfile, String) -> Unit,
    onOpenUserProfile: (String) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val chats by vm.chats.collectAsStateWithLifecycle()
    val users by vm.activeUsers.collectAsStateWithLifecycle()
    val blockedIds by vm.blockedIds.collectAsStateWithLifecycle()
    var activeChatId by remember(initialChatId) { mutableStateOf(initialChatId) }
    var searchQuery by remember { mutableStateOf("") }
    var showCreateGroupSheet by remember { mutableStateOf(false) }
    var showNewDmSheet by remember { mutableStateOf(false) }

    val activeChat = chats.firstOrNull { it.id == activeChatId }

    // Wait briefly if navigating straight from Search after creating a brand-new chat doc
    if (activeChatId != null && activeChat == null) {
        var timedOut by remember(activeChatId) { mutableStateOf(false) }
        LaunchedEffect(activeChatId) {
            delay(3500L)
            timedOut = true
        }
        BackHandler { activeChatId = null }
        if (!timedOut) {
            Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                ScreenBackHeader(title = "Opening Chat…", onBack = { activeChatId = null })
                CenteredLoading("Syncing conversation…")
            }
            return
        }
    }

    if (activeChat != null) {
        val otherUid = activeChat.memberUids.firstOrNull { it != myProfile.userId } ?: ""
        ChatConversationScreen(
            vm = vm,
            chat = activeChat,
            myProfile = myProfile,
            allUsers = users.filter { it.userId !in blockedIds },
            otherProfile = if (activeChat.isGroup) null else users.firstOrNull { it.userId == otherUid },
            isOtherBlocked = !activeChat.isGroup && otherUid in blockedIds,
            soundEnabled = soundEnabled,
            onBack = { activeChatId = null },
            onStartCall = onStartCall,
            onOpenUserProfile = onOpenUserProfile
        )
        return
    }

    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        ScreenBackHeader(
            title = "Messages",
            subtitle = "Real-time 1-to-1, Voice & Group chat",
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = { showNewDmSheet = true },
                    modifier = Modifier.testTag("new_dm_button")
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = "New Direct Message", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(
                    onClick = { showCreateGroupSheet = true },
                    modifier = Modifier.testTag("create_group_button")
                ) {
                    Icon(Icons.Default.GroupAdd, contentDescription = "Create Group", tint = ChampagneGold)
                }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search chats or groups…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = { showCreateGroupSheet = true },
                modifier = Modifier.height(52.dp).testTag("messages_new_group_button")
            ) {
                Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Group")
            }
        }
        Spacer(Modifier.height(10.dp))

        val filtered = remember(chats, searchQuery, myProfile.userId) {
            val q = searchQuery.trim().lowercase()
            chats.filter { c ->
                val otherId = c.memberUids.firstOrNull { it != myProfile.userId } ?: ""
                val title = if (c.isGroup) c.groupName else (c.memberNames[otherId] ?: "")
                val handle = c.memberUsernames[otherId] ?: ""
                q.isBlank() || title.lowercase().contains(q) || handle.lowercase().contains(q) || c.lastMessage.lowercase().contains(q)
            }
        }

        if (filtered.isEmpty()) {
            EmptyLuxuryState(
                icon = Icons.Default.ChatBubbleOutline,
                title = "No conversations yet",
                description = "Start a 1-to-1 chat with any friend or create a group chat right here.",
                action = {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { showNewDmSheet = true }) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Chat")
                        }
                        OutlinedButton(onClick = { showCreateGroupSheet = true }) {
                            Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Group")
                        }
                    }
                }
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { thread ->
                    val isGroup = thread.isGroup
                    val otherId = thread.memberUids.firstOrNull { it != myProfile.userId } ?: ""
                    val title = if (isGroup) {
                        thread.groupName.ifBlank { "Group Chat" }
                    } else {
                        thread.memberNames[otherId] ?: "Friend Social Member"
                    }
                    val subtitle = if (isGroup) {
                        "${thread.memberUids.size} members"
                    } else {
                        val h = thread.memberUsernames[otherId] ?: ""
                        if (h.isNotBlank()) "@$h" else ""
                    }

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
                            if (isGroup) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Group, contentDescription = "Group", tint = MaterialTheme.colorScheme.primary)
                                }
                            } else {
                                val u = users.firstOrNull { it.userId == otherId }
                                LuxuryAvatar(
                                    name = title,
                                    imageUrl = u?.avatarUrl.orEmpty(),
                                    avatarBase64 = u?.avatarBase64.orEmpty(),
                                    size = 48.dp
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (isGroup) {
                                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewDmSheet) {
        NewDirectMessageSheet(
            availableUsers = users.filter { it.userId != myProfile.userId && it.userId !in blockedIds },
            onDismiss = { showNewDmSheet = false },
            onSelectUser = { target ->
                scope.launch {
                    vm.socialRepo.openOrCreateChat(myProfile, target)
                        .onSuccess { newChatId ->
                            showNewDmSheet = false
                            activeChatId = newChatId
                        }
                        .onFailure {
                            vm.emitMessage(it.localizedMessage ?: "Failed to start chat")
                        }
                }
            }
        )
    }

    if (showCreateGroupSheet) {
        CreateGroupSheet(
            vm = vm,
            myProfile = myProfile,
            availableUsers = users.filter { it.userId != myProfile.userId && it.userId !in blockedIds },
            onDismiss = { showCreateGroupSheet = false },
            onCreated = { newChatId ->
                showCreateGroupSheet = false
                activeChatId = newChatId
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewDirectMessageSheet(
    availableUsers: List<UserProfile>,
    onDismiss: () -> Unit,
    onSelectUser: (UserProfile) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(availableUsers, query) {
        val q = query.trim().lowercase()
        if (q.isBlank()) availableUsers
        else availableUsers.filter { it.fullName.lowercase().contains(q) || it.username.lowercase().contains(q) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Start a New Chat", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search friend by name or @username") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (filtered.isEmpty()) {
                Text("No users found.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            } else {
                LazyColumn(
                    modifier = Modifier.height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.userId }) { u ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectUser(u) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LuxuryAvatar(name = u.fullName, imageUrl = u.avatarUrl, avatarBase64 = u.avatarBase64, size = 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(u.fullName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateGroupSheet(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    availableUsers: List<UserProfile>,
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var groupName by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var creating by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Create Group Chat", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = groupName,
                onValueChange = { groupName = it.take(80) },
                label = { Text("Group Name") },
                placeholder = { Text("e.g. Weekend Squad") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("group_name_input")
            )
            Text("Select Members (${selectedIds.size} selected)", style = MaterialTheme.typography.titleMedium)

            if (availableUsers.isEmpty()) {
                Text(
                    "No other registered users found yet. Invite friends to join Friend Social first.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier.height(240.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(availableUsers, key = { it.userId }) { user ->
                        val checked = user.userId in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedIds = if (checked) selectedIds - user.userId else selectedIds + user.userId
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selectedIds = if (it) selectedIds + user.userId else selectedIds - user.userId
                                }
                            )
                            LuxuryAvatar(name = user.fullName, imageUrl = user.avatarUrl, avatarBase64 = user.avatarBase64, size = 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(user.fullName, style = MaterialTheme.typography.titleSmall)
                                Text("@${user.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val chosen = availableUsers.filter { it.userId in selectedIds }
                    creating = true
                    scope.launch {
                        vm.socialRepo.createGroupChat(myProfile, groupName, chosen)
                            .onSuccess { chatId ->
                                creating = false
                                vm.emitMessage("Group \"$groupName\" created!")
                                onCreated(chatId)
                            }
                            .onFailure {
                                creating = false
                                vm.emitMessage(it.localizedMessage ?: "Failed to create group")
                            }
                    }
                },
                enabled = !creating && groupName.trim().length >= 2 && selectedIds.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("confirm_create_group_button")
            ) {
                Text(if (creating) "Creating…" else "Create Group")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatConversationScreen(
    vm: FriendSocialViewModel,
    chat: ChatThread,
    myProfile: UserProfile,
    allUsers: List<UserProfile>,
    otherProfile: UserProfile?,
    isOtherBlocked: Boolean,
    soundEnabled: Boolean,
    onBack: () -> Unit,
    onStartCall: (UserProfile, String) -> Unit,
    onOpenUserProfile: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val usersById = remember(allUsers) { allUsers.associateBy { it.userId } }
    val otherId = chat.memberUids.firstOrNull { it != myProfile.userId } ?: ""
    val headerTitle = if (chat.isGroup) chat.groupName.ifBlank { "Group Chat" } else (otherProfile?.fullName ?: chat.memberNames[otherId] ?: "Member")
    val headerSubtitle = if (chat.isGroup) {
        "${chat.memberUids.size} members • Group"
    } else {
        when {
            isOtherBlocked -> "Blocked"
            otherProfile?.online == true -> "Online now"
            else -> "@${chat.memberUsernames[otherId] ?: ""}"
        }
    }
    val messages by remember(chat.id) { vm.socialRepo.observeMessages(chat.id, myProfile.userId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var draft by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var showGroupInfo by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showBlockConfirm by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }

    // Real High-Clarity Voice Note Recorder, Player & Send Sound
    val voiceRecorder = remember { VoiceNoteRecorder(context) }
    val voicePlayer = remember { VoiceNotePlayer(context) }
    val soundPlayer = remember { AppSoundPlayer(context) }
    val listState = rememberLazyListState()
    var isRecordingVoice by remember { mutableStateOf(false) }
    var voiceSeconds by remember { mutableLongStateOf(0L) }
    var sendingVoice by remember { mutableStateOf(false) }
    val voiceBars = remember { mutableStateListOf<Float>().apply { repeat(18) { add(0.18f) } } }

    var playingMsgId by remember { mutableStateOf<String?>(null) }
    var playProgress by remember { mutableFloatStateOf(0f) }

    // Always scroll latest message cleanly into view above composer
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            voiceRecorder.cancel()
            voicePlayer.stop()
            soundPlayer.release()
        }
    }

    // Track real live audio waveform & timer while recording
    LaunchedEffect(isRecordingVoice) {
        if (isRecordingVoice) {
            voiceSeconds = 0L
            var ticks = 0
            while (isRecordingVoice && voiceSeconds < VoiceLimits.MAX_DURATION_SEC) {
                delay(180L)
                ticks++
                val amp = voiceRecorder.getNormalizedAmplitude()
                if (voiceBars.size >= 18) voiceBars.removeAt(0)
                voiceBars.add(amp)
                if (ticks % 5 == 0) {
                    voiceSeconds++
                }
            }
            if (isRecordingVoice && voiceSeconds >= VoiceLimits.MAX_DURATION_SEC) {
                isRecordingVoice = false
                sendingVoice = true
                voiceRecorder.stopAndEncode()
                    .onSuccess { note ->
                        vm.socialRepo.sendMessage(
                            chat = chat,
                            me = myProfile,
                            body = "Voice message (${note.durationSec}s)",
                            kind = "voice",
                            audioBase64 = note.base64,
                            audioDurationSec = note.durationSec
                        )
                            .onSuccess { if (soundEnabled) soundPlayer.playMessageSent() }
                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to send voice message") }
                    }
                    .onFailure { vm.emitMessage(it.localizedMessage ?: "Voice note failed") }
                sendingVoice = false
            }
        }
    }

    // Update active voice playback progress bar
    LaunchedEffect(playingMsgId) {
        while (playingMsgId != null) {
            playProgress = voicePlayer.progress()
            delay(150L)
        }
        playProgress = 0f
    }

    fun startVoiceRecording() {
        voicePlayer.stop()
        playingMsgId = null
        voiceRecorder.start()
            .onSuccess { isRecordingVoice = true }
            .onFailure { vm.emitMessage(it.localizedMessage ?: "Could not start microphone recording") }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceRecording()
        } else {
            vm.emitMessage("Microphone permission is required to record voice messages.")
        }
    }

    val photoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val b64 = compressImageUriToBase64(context, uri, maxDim = 640)
                    vm.socialRepo.sendMessage(
                        chat = chat,
                        me = myProfile,
                        body = "Shared a photo",
                        kind = "photo",
                        thumbnailBase64 = b64
                    )
                        .onSuccess { if (soundEnabled) soundPlayer.playMessageSent() }
                        .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to send photo") }
                } catch (e: Exception) {
                    vm.emitMessage(e.localizedMessage ?: "Could not load photo")
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        ScreenBackHeader(
            title = headerTitle,
            subtitle = headerSubtitle,
            onBack = onBack,
            onTitleClick = if (!chat.isGroup && otherId.isNotBlank()) {
                { onOpenUserProfile(otherId) }
            } else {
                { showGroupInfo = true }
            },
            actions = {
                if (chat.isGroup) {
                    IconButton(onClick = { showGroupInfo = true }) {
                        Icon(Icons.Default.Group, contentDescription = "Group Info")
                    }
                } else if (otherProfile != null && !isOtherBlocked) {
                    IconButton(onClick = { onStartCall(otherProfile, "voice") }) {
                        Icon(Icons.Default.Call, contentDescription = "Voice Call")
                    }
                    IconButton(onClick = { onStartCall(otherProfile, "video") }) {
                        Icon(Icons.Default.Videocam, contentDescription = "Video Call")
                    }
                }
                Box {
                    IconButton(
                        onClick = { showMoreMenu = true },
                        modifier = Modifier.testTag("chat_more_menu_button")
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false }
                    ) {
                        if (chat.isGroup) {
                            DropdownMenuItem(
                                text = { Text("Group Info & Members") },
                                leadingIcon = { Icon(Icons.Default.Group, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    showGroupInfo = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Report Group") },
                                leadingIcon = { Icon(Icons.Default.Flag, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    showReportDialog = true
                                }
                            )
                        } else {
                            if (otherId.isNotBlank()) {
                                DropdownMenuItem(
                                    text = { Text("View Profile") },
                                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        onOpenUserProfile(otherId)
                                    }
                                )
                            }
                            if (otherProfile != null && !isOtherBlocked) {
                                DropdownMenuItem(
                                    text = { Text("Voice Call") },
                                    leadingIcon = { Icon(Icons.Default.Call, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        onStartCall(otherProfile, "voice")
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Video Call") },
                                    leadingIcon = { Icon(Icons.Default.Videocam, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        onStartCall(otherProfile, "video")
                                    }
                                )
                            }
                            if (otherId.isNotBlank()) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (isOtherBlocked) "Unblock User" else "Block User",
                                            color = if (isOtherBlocked) MaterialTheme.colorScheme.primary else CrimsonAlert
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Block,
                                            contentDescription = null,
                                            tint = if (isOtherBlocked) MaterialTheme.colorScheme.primary else CrimsonAlert
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        if (isOtherBlocked) {
                                            scope.launch {
                                                vm.socialRepo.unblockUser(otherId)
                                                    .onSuccess { vm.emitMessage("User unblocked") }
                                                    .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to unblock") }
                                            }
                                        } else {
                                            showBlockConfirm = true
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Report User") },
                                    leadingIcon = { Icon(Icons.Default.Flag, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        showReportDialog = true
                                    }
                                )
                            }
                        }
                    }
                }
            }
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isMine = msg.senderId == myProfile.userId
                val msgImage = rememberBase64Image(msg.thumbnailBase64)
                val senderLabel = msg.senderName.ifBlank { chat.memberNames[msg.senderId] ?: "Member" }
                val isVoice = msg.kind == "voice" && !msg.deleted
                val isThisPlaying = playingMsgId == msg.id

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
                        modifier = Modifier.widthIn(max = 286.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            if (chat.isGroup && !isMine) {
                                Text(
                                    senderLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = ChampagneGold
                                )
                            }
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
                            if (msgImage != null && !msg.deleted) {
                                Image(
                                    bitmap = msgImage,
                                    contentDescription = "Shared photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(170.dp)
                                        .padding(bottom = 6.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            }
                            if (isVoice && msg.audioBase64.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.widthIn(min = 190.dp).padding(vertical = 2.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            if (isThisPlaying) {
                                                voicePlayer.stop()
                                                playingMsgId = null
                                            } else {
                                                playingMsgId = msg.id
                                                voicePlayer.playBase64(
                                                    messageId = msg.id,
                                                    base64 = msg.audioBase64,
                                                    onCompletion = { playingMsgId = null },
                                                    onError = { err ->
                                                        playingMsgId = null
                                                        vm.emitMessage(err)
                                                    }
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(if (isMine) ObsidianBg.copy(alpha = 0.25f) else ChampagneGold.copy(alpha = 0.22f))
                                    ) {
                                        Icon(
                                            if (isThisPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (isThisPlaying) "Pause voice note" else "Play voice note",
                                            tint = if (isMine) MaterialTheme.colorScheme.onPrimary else ChampagneGold
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        LinearProgressIndicator(
                                            progress = { if (isThisPlaying) playProgress else 0f },
                                            color = if (isMine) MaterialTheme.colorScheme.onPrimary else ChampagneGold,
                                            trackColor = if (isMine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.28f) else MaterialTheme.colorScheme.outline,
                                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp))
                                        )
                                        Text(
                                            "Voice • ${msg.audioDurationSec.coerceAtLeast(1L)}s • HD AAC",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            } else if (isVoice) {
                                Text(
                                    "Older voice note (re-record to play)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isMine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Text(msg.body, style = MaterialTheme.typography.bodyMedium)
                            }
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
                                            if (isThisPlaying) {
                                                voicePlayer.stop()
                                                playingMsgId = null
                                            }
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

        // Composer OR Live Voice Recording Bar
        if (isRecordingVoice || sendingVoice) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        enabled = !sendingVoice,
                        onClick = {
                            isRecordingVoice = false
                            voiceRecorder.cancel()
                        }
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel voice note", tint = CrimsonAlert)
                    }
                    Icon(Icons.Default.GraphicEq, contentDescription = null, tint = CrimsonAlert, modifier = Modifier.size(20.dp))
                    Text(
                        if (sendingVoice) "Sending…" else "0:${voiceSeconds.toString().padStart(2, '0')}",
                        style = MaterialTheme.typography.labelLarge,
                        color = CrimsonAlert
                    )
                    Row(
                        modifier = Modifier.weight(1f).height(26.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        voiceBars.forEach { level ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height((level * 24f).coerceAtLeast(4f).dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(ChampagneGold)
                            )
                        }
                    }
                    IconButton(
                        enabled = !sendingVoice,
                        onClick = {
                            isRecordingVoice = false
                            sendingVoice = true
                            scope.launch {
                                voiceRecorder.stopAndEncode()
                                    .onSuccess { note ->
                                        vm.socialRepo.sendMessage(
                                            chat = chat,
                                            me = myProfile,
                                            body = "Voice message (${note.durationSec}s)",
                                            kind = "voice",
                                            audioBase64 = note.base64,
                                            audioDurationSec = note.durationSec
                                        )
                                            .onSuccess { if (soundEnabled) soundPlayer.playMessageSent() }
                                            .onFailure {
                                                vm.emitMessage(it.localizedMessage ?: "Failed to send voice note")
                                            }
                                    }
                                    .onFailure {
                                        vm.emitMessage(it.localizedMessage ?: "Voice note was too short")
                                    }
                                sendingVoice = false
                            }
                        },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(ChampagneGold)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop and send voice note", tint = ObsidianBg)
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    photoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = "Send photo", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (granted) startVoiceRecording()
                        else audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    modifier = Modifier.testTag("chat_voice_record_button")
                ) {
                    Icon(Icons.Default.Mic, contentDescription = "Record voice message", tint = ChampagneGold)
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
                            .onSuccess { if (soundEnabled) soundPlayer.playMessageSent() }
                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to send") }
                    }
                }, modifier = Modifier.testTag("chat_send_button")) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    if (showGroupInfo && chat.isGroup) {
        val isAdmin = chat.groupAdminId == myProfile.userId
        var renameText by remember(chat.groupName) { mutableStateOf(chat.groupName) }
        val nonMembers = allUsers.filter { it.userId !in chat.memberUids }

        ModalBottomSheet(onDismissRequest = { showGroupInfo = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Group Info (${chat.memberUids.size} members)", style = MaterialTheme.typography.headlineSmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it.take(80) },
                        label = { Text("Group Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                vm.socialRepo.renameGroup(chat, renameText)
                                    .onSuccess { vm.emitMessage("Group renamed") }
                                    .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to rename") }
                            }
                        },
                        enabled = renameText.trim().length >= 2 && renameText.trim() != chat.groupName
                    ) { Text("Save") }
                }

                Text("Members", style = MaterialTheme.typography.titleMedium)
                LazyColumn(modifier = Modifier.height(160.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(chat.memberUids, key = { it }) { uid ->
                        val profile = usersById[uid]
                        val name = profile?.fullName ?: chat.memberNames[uid] ?: "Member"
                        val handle = profile?.username ?: chat.memberUsernames[uid] ?: ""
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (uid != myProfile.userId) {
                                        showGroupInfo = false
                                        onOpenUserProfile(uid)
                                    }
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            LuxuryAvatar(
                                name = name,
                                imageUrl = profile?.avatarUrl.orEmpty(),
                                avatarBase64 = profile?.avatarBase64.orEmpty(),
                                size = 34.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.titleSmall)
                                if (handle.isNotBlank()) Text("@$handle", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (uid == chat.groupAdminId) {
                                Text("Admin", style = MaterialTheme.typography.labelSmall, color = ChampagneGold)
                            }
                        }
                    }
                }

                if (isAdmin && nonMembers.isNotEmpty()) {
                    Text("Add Member", style = MaterialTheme.typography.titleMedium)
                    LazyColumn(modifier = Modifier.height(120.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(nonMembers, key = { it.userId }) { u ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${u.fullName} (@${u.username})", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                IconButton(onClick = {
                                    scope.launch {
                                        vm.socialRepo.addMembersToGroup(chat, myProfile, listOf(u))
                                            .onSuccess { vm.emitMessage("Added @${u.username}") }
                                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to add member") }
                                    }
                                }) {
                                    Icon(Icons.Default.PersonAdd, contentDescription = "Add member", tint = ChampagneGold)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showBlockConfirm && otherId.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { showBlockConfirm = false },
            title = { Text("Block $headerTitle?") },
            text = { Text("You won't see their posts or receive messages from them until you unblock them.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                    onClick = {
                        showBlockConfirm = false
                        scope.launch {
                            vm.socialRepo.blockUser(otherId)
                                .onSuccess { vm.emitMessage("Blocked $headerTitle") }
                                .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to block") }
                        }
                    }
                ) {
                    Text("Block")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBlockConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showReportDialog) {
        ReportReasonDialog(
            title = "Report $headerTitle",
            onDismiss = { showReportDialog = false },
            onSubmit = { reason ->
                scope.launch {
                    val targetType = if (chat.isGroup) "message" else "user"
                    val targetId = if (chat.isGroup) chat.id else otherId
                    vm.sponsorRepo.submitReport(targetType, targetId, reason, "Reported from chat")
                        .onSuccess { vm.emitMessage("Report submitted to moderation") }
                        .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to report") }
                    showReportDialog = false
                }
            }
        )
    }
}
