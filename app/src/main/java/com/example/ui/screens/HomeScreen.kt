package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.SharedMusicTrack
import com.example.data.StatusComment
import com.example.data.StatusStory
import com.example.data.UserProfile
import com.example.media.BuiltInMusicLibrary
import com.example.media.BuiltInMusicPicker
import com.example.media.BuiltInMusicPlayer
import com.example.media.VideoPlayerSurface
import com.example.media.compressImageUriToBase64
import com.example.media.rememberBase64Image
import com.example.ui.components.EmptyLuxuryState
import com.example.ui.components.LuxuryAvatar
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.gradientForIndex
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldOnline
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    onOpenCamera: () -> Unit,
    onOpenCameraForStatus: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenChatWith: (String) -> Unit,
    onOpenLive: () -> Unit,
    onOpenReels: () -> Unit,
    onStartCall: (UserProfile, String) -> Unit = { _, _ -> },
    onOpenUserProfile: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val blockedIds by vm.blockedIds.collectAsStateWithLifecycle()
    val appSettings by vm.appSettings.collectAsStateWithLifecycle()
    val liveStreams by vm.liveStreams.collectAsStateWithLifecycle()
    val activeUsers by vm.activeUsers.collectAsStateWithLifecycle()
    val chats by vm.chats.collectAsStateWithLifecycle()
    val sharedMusic by vm.sharedMusic.collectAsStateWithLifecycle()
    val usersById = remember(activeUsers) { activeUsers.associateBy { it.userId } }

    var searchQuery by remember { mutableStateOf("") }
    var showStatusSourceSheet by remember { mutableStateOf(false) }
    var pendingStatusImageBase64 by remember { mutableStateOf<String?>(null) }
    var activeStatusViewer by remember { mutableStateOf<StatusStory?>(null) }

    // Zero-permission Photo Picker for Status -> Gallery
    val galleryStatusPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val b64 = compressImageUriToBase64(context, uri, maxDim = 720)
                    pendingStatusImageBase64 = b64
                } catch (_: Exception) {
                    vm.emitMessage("Could not load selected image")
                }
            }
        }
    }

    // Build unified chat list: existing conversations sorted by recency + other active users
    val existingDirectChatByOtherId = remember(chats, myProfile.userId) {
        chats.filter { !it.isGroup }
            .mapNotNull { thread ->
                val otherId = thread.memberUids.firstOrNull { it != myProfile.userId } ?: return@mapNotNull null
                otherId to thread
            }
            .toMap()
    }

    val filteredUsers = remember(activeUsers, existingDirectChatByOtherId, blockedIds, searchQuery, myProfile.userId) {
        val q = searchQuery.trim().lowercase()
        activeUsers
            .filter { it.userId != myProfile.userId && it.userId !in blockedIds }
            .filter { u ->
                if (q.isBlank()) true
                else u.fullName.lowercase().contains(q) || u.username.lowercase().contains(q)
            }
            .sortedWith(
                compareByDescending<UserProfile> { u ->
                    existingDirectChatByOtherId[u.userId]?.updatedAt?.toDate()?.time ?: 0L
                }.thenByDescending { it.online }
                    .thenBy { it.fullName.lowercase() }
            )
    }

    val filteredGroupChats = remember(chats, searchQuery) {
        val q = searchQuery.trim().lowercase()
        chats.filter { it.isGroup }
            .filter { if (q.isBlank()) true else it.groupName.lowercase().contains(q) }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // Top Brand Bar
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_app_logo_1797664103489),
                        contentDescription = "Friend Social logo",
                        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "FRIEND SOCIAL",
                            style = MaterialTheme.typography.titleLarge.copy(
                                color = MaterialTheme.colorScheme.primary,
                                letterSpacing = 1.6.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    IconButton(onClick = onOpenCamera, modifier = Modifier.testTag("home_camera_button")) {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Open Camera")
                    }
                    IconButton(onClick = onOpenLive, modifier = Modifier.testTag("home_live_button")) {
                        Box {
                            Icon(Icons.Default.LiveTv, contentDescription = "Live Streaming")
                            if (liveStreams.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .align(Alignment.TopEnd)
                                        .clip(CircleShape)
                                        .background(CrimsonAlert)
                                )
                            }
                        }
                    }
                    IconButton(onClick = onOpenMessages, modifier = Modifier.testTag("home_messages_button")) {
                        Icon(Icons.Default.ChatBubbleOutline, contentDescription = "All Chats & Groups")
                    }
                }
            }

            // Optional Admin Announcement Banner
            if (appSettings.announcementBanner.isNotBlank()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Text(
                            appSettings.announcementBanner,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            // Top Search Bar (replaces bottom Search tab)
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search friends or chats…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("home_top_search_input")
                )
            }

            // Status / Stories Row
            item {
                Column(modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(72.dp)
                                    .clickable { showStatusSourceSheet = true }
                                    .testTag("add_status_button")
                            ) {
                                Box(contentAlignment = Alignment.BottomEnd) {
                                    LuxuryAvatar(
                                        name = myProfile.fullName,
                                        imageUrl = myProfile.avatarUrl,
                                        avatarBase64 = myProfile.avatarBase64,
                                        size = 58.dp
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.Add,
                                            contentDescription = "Add Status",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Your Story",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        items(statuses.filterNot { it.authorId in blockedIds }, key = { it.id }) { story ->
                            val storyAuthor = usersById[story.authorId]
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(72.dp)
                                    .clickable { activeStatusViewer = story }
                            ) {
                                LuxuryAvatar(
                                    name = story.authorName.ifBlank { story.authorUsername },
                                    imageUrl = storyAuthor?.avatarUrl.orEmpty(),
                                    avatarBase64 = storyAuthor?.avatarBase64.orEmpty(),
                                    size = 58.dp,
                                    ringActive = true
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    story.authorUsername,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Section Header for Chats
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Messages",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "${filteredUsers.size + filteredGroupChats.size} available",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Group Chats (if any)
            items(filteredGroupChats, key = { "grp_${it.id}" }) { group ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clickable { onOpenChatWith(group.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LuxuryAvatar(name = group.groupName.ifBlank { "Group" }, size = 50.dp, ringActive = true)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(group.groupName.ifBlank { "Group Chat" }, style = MaterialTheme.typography.titleMedium)
                            Text(
                                group.lastMessage.ifBlank { "${group.memberUids.size} members" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            formatRelativeTime(group.updatedAt?.toDate()?.time ?: 0L),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Direct Chat User List (tapping user name opens direct message screen immediately)
            if (filteredUsers.isEmpty() && filteredGroupChats.isEmpty()) {
                item {
                    EmptyLuxuryState(
                        icon = Icons.Default.PersonSearch,
                        title = if (searchQuery.isBlank()) "No friends found yet" else "No matches for \"$searchQuery\"",
                        description = "Friends who join Friend Social will appear here ready for instant chat and voice/video calls."
                    )
                }
            } else {
                items(filteredUsers, key = { it.userId }) { user ->
                    val existingThread = existingDirectChatByOtherId[user.userId]
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clickable {
                                if (existingThread != null) {
                                    onOpenChatWith(existingThread.id)
                                } else {
                                    scope.launch {
                                        vm.socialRepo.openOrCreateChat(myProfile, user)
                                            .onSuccess { chatId -> onOpenChatWith(chatId) }
                                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Could not open chat") }
                                    }
                                }
                            }
                            .testTag("home_chat_user_${user.username}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box {
                                LuxuryAvatar(
                                    name = user.fullName,
                                    imageUrl = user.avatarUrl,
                                    avatarBase64 = user.avatarBase64,
                                    size = 52.dp
                                )
                                if (user.online) {
                                    Box(
                                        modifier = Modifier
                                            .size(13.dp)
                                            .align(Alignment.BottomEnd)
                                            .clip(CircleShape)
                                            .background(EmeraldOnline)
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    user.fullName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = existingThread?.lastMessage?.takeIf { it.isNotBlank() }
                                        ?: "@${user.username} • Tap to message",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onStartCall(user, "voice") },
                                modifier = Modifier.testTag("home_audio_call_${user.username}")
                            ) {
                                Icon(Icons.Default.Call, contentDescription = "Audio Call", tint = ChampagneGold)
                            }
                            IconButton(
                                onClick = { onStartCall(user, "video") },
                                modifier = Modifier.testTag("home_video_call_${user.username}")
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = "Video Call", tint = ChampagneGold)
                            }
                        }
                    }
                }
            }
        }
    }

    // 2-Option Status Source Chooser: 1. Gallery, 2. Camera
    if (showStatusSourceSheet) {
        ModalBottomSheet(onDismissRequest = { showStatusSourceSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Add to Your Status", style = MaterialTheme.typography.headlineSmall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(112.dp)
                            .clickable {
                                showStatusSourceSheet = false
                                galleryStatusPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            .testTag("status_source_gallery")
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("Gallery", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(112.dp)
                            .clickable {
                                showStatusSourceSheet = false
                                onOpenCameraForStatus()
                            }
                            .testTag("status_source_camera")
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("Camera", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        }
                    }
                }
                TextButton(
                    onClick = {
                        showStatusSourceSheet = false
                        pendingStatusImageBase64 = ""
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Or write a Text Status")
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    // Status Composer Sheet (pre-filled with Gallery photo if selected, supports shared app sounds)
    pendingStatusImageBase64?.let { initialB64 ->
        CreateStatusSheet(
            vm = vm,
            sharedMusic = sharedMusic,
            initialImageBase64 = initialB64,
            onDismiss = { pendingStatusImageBase64 = null },
            onPublishStory = { text, accent, privacy, thumbB64, musicTrack, sourceReelId ->
                scope.launch {
                    vm.socialRepo.createStatus(
                        author = myProfile,
                        kind = if (thumbB64.isNotBlank()) "photo" else "text",
                        text = text,
                        accentIndex = accent,
                        privacy = privacy,
                        thumbnailBase64 = thumbB64,
                        musicTrack = musicTrack,
                        musicSourceReelId = sourceReelId
                    ).onSuccess {
                        pendingStatusImageBase64 = null
                        vm.emitMessage("24h Status posted")
                    }.onFailure {
                        vm.emitMessage(it.localizedMessage ?: "Failed to post status")
                    }
                }
            }
        )
    }

    // Full-screen Status Viewer with Music + Video + Live Comments
    activeStatusViewer?.let { story ->
        val storyAuthor = usersById[story.authorId]
        StatusViewerDialog(
            vm = vm,
            myProfile = myProfile,
            story = story,
            authorAvatarUrl = storyAuthor?.avatarUrl.orEmpty(),
            authorAvatarBase64 = storyAuthor?.avatarBase64.orEmpty(),
            isMine = story.authorId == myProfile.userId,
            onViewed = {
                scope.launch { vm.socialRepo.recordStatusView(story.id, myProfile.username) }
            },
            onOpenAuthor = {
                if (story.authorId != myProfile.userId) {
                    activeStatusViewer = null
                    onOpenUserProfile(story.authorId)
                }
            },
            onDelete = {
                scope.launch {
                    vm.socialRepo.deleteStatus(story.id)
                        .onSuccess {
                            activeStatusViewer = null
                            vm.emitMessage("Status deleted")
                        }
                }
            },
            onDismiss = { activeStatusViewer = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateStatusSheet(
    vm: FriendSocialViewModel,
    sharedMusic: List<SharedMusicTrack>,
    initialImageBase64: String,
    onDismiss: () -> Unit,
    onPublishStory: (String, Long, String, String, String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var accent by remember { mutableLongStateOf(0L) }
    var privacy by remember { mutableStateOf("public") }
    var selectedImageBase64 by remember { mutableStateOf(initialImageBase64) }
    var selectedMusic by remember { mutableStateOf(BuiltInMusicLibrary.ORIGINAL_SOUND) }
    var selectedSourceReelId by remember { mutableStateOf("") }
    var previewingTrack by remember { mutableStateOf<String?>(null) }
    val musicPlayer = remember { BuiltInMusicPlayer(context) }
    val previewBitmap = rememberBase64Image(selectedImageBase64)

    DisposableEffect(Unit) {
        onDispose { musicPlayer.stop() }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    selectedImageBase64 = compressImageUriToBase64(context, uri, maxDim = 720)
                } catch (_: Exception) {
                }
            }
        }
    }

    ModalBottomSheet(onDismissRequest = {
        musicPlayer.stop()
        onDismiss()
    }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Post 24h Status", style = MaterialTheme.typography.headlineSmall)
                if (previewBitmap != null) {
                    Box(modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(14.dp))) {
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = "Selected status photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        IconButton(
                            onClick = { selectedImageBase64 = "" },
                            modifier = Modifier.align(Alignment.TopEnd)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Remove photo", tint = Color.White)
                        }
                    }
                }
                TextButton(onClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (selectedImageBase64.isBlank()) "Pick Photo from Gallery" else "Change Gallery Photo")
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(300) },
                    label = { Text("Add caption or status text…") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("create_status_input")
                )
                Text("Backdrop Mood", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    (0L..4L).forEach { idx ->
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(gradientForIndex(idx))
                                .clickable { accent = idx },
                            contentAlignment = Alignment.Center
                        ) {
                            if (accent == idx) {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(ChampagneGold))
                            }
                        }
                    }
                }
                BuiltInMusicPicker(
                    selectedTrack = selectedMusic,
                    previewingTrack = previewingTrack,
                    sharedTracks = sharedMusic,
                    selectedSourceReelId = selectedSourceReelId,
                    onSelect = {
                        selectedMusic = it
                        selectedSourceReelId = ""
                    },
                    onTogglePreview = { trackId ->
                        if (trackId == BuiltInMusicLibrary.ORIGINAL_SOUND || previewingTrack == trackId) {
                            musicPlayer.stop()
                            previewingTrack = null
                        } else {
                            previewingTrack = trackId
                            scope.launch { musicPlayer.playTrack(trackId, volume = 0.65f, muted = false) }
                        }
                    },
                    onSelectShared = { sTrack ->
                        val key = if (sTrack.sourceReelId.isNotBlank()) "reel:${sTrack.sourceReelId}" else sTrack.builtInTrackId.ifBlank { sTrack.id }
                        selectedMusic = sTrack.title
                        selectedSourceReelId = sTrack.sourceReelId
                        if (previewingTrack == key) {
                            musicPlayer.stop()
                            previewingTrack = null
                        } else {
                            previewingTrack = key
                            scope.launch {
                                if (sTrack.sourceReelId.isNotBlank()) {
                                    val file = vm.socialRepo.downloadReelVideoById(context, sTrack.sourceReelId)
                                    if (file != null) musicPlayer.playFile(file, key, volume = 0.65f, muted = false)
                                } else if (sTrack.builtInTrackId.isNotBlank()) {
                                    musicPlayer.playTrack(sTrack.builtInTrackId, volume = 0.65f, muted = false)
                                }
                            }
                        }
                    }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(selected = privacy == "public", onClick = { privacy = "public" }, label = { Text("Public") })
                    FilterChip(selected = privacy == "followers", onClick = { privacy = "followers" }, label = { Text("Followers Only") })
                }
                Spacer(Modifier.height(6.dp))
            }

            Button(
                onClick = {
                    val caption = text.ifBlank { if (selectedImageBase64.isNotBlank()) "Shared a photo" else "" }
                    if (caption.isBlank()) return@Button
                    musicPlayer.stop()
                    onPublishStory(caption, accent, privacy, selectedImageBase64, selectedMusic, selectedSourceReelId)
                },
                enabled = text.isNotBlank() || selectedImageBase64.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 18.dp)
                    .height(50.dp)
                    .testTag("publish_status_button")
            ) {
                Text("Post 24h Status")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatusViewerDialog(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    story: StatusStory,
    authorAvatarUrl: String,
    authorAvatarBase64: String,
    isMine: Boolean,
    onViewed: () -> Unit,
    onOpenAuthor: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val musicPlayer = remember { BuiltInMusicPlayer(context) }
    var muted by remember { mutableStateOf(false) }
    var holdPaused by remember { mutableStateOf(false) }
    var showCommentsSheet by remember { mutableStateOf(false) }
    var commentDraft by remember { mutableStateOf("") }
    var progress by remember(story.id) { mutableFloatStateOf(0f) }

    val comments by remember(story.id) { vm.socialRepo.observeStatusComments(story.id) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val paused = holdPaused || showCommentsSheet
    val hasMusic = story.musicSourceReelId.isNotBlank() ||
        (story.musicTrack.isNotBlank() && story.musicTrack != BuiltInMusicLibrary.ORIGINAL_SOUND)
    val localVideoSource = remember(story.localVideoPath, story.videoUrl) {
        when {
            story.localVideoPath.isNotBlank() && File(story.localVideoPath).exists() -> story.localVideoPath
            story.videoUrl.startsWith("http") -> story.videoUrl
            else -> ""
        }
    }

    LaunchedEffect(story.id) { onViewed() }

    LaunchedEffect(story.id, story.musicTrack, story.musicSourceReelId, muted, paused) {
        if (hasMusic && !paused) {
            if (story.musicSourceReelId.isNotBlank()) {
                val file = vm.socialRepo.downloadReelVideoById(context, story.musicSourceReelId)
                if (file != null) {
                    musicPlayer.playFile(file, "reel:${story.musicSourceReelId}", volume = 0.65f, muted = muted)
                }
            } else {
                musicPlayer.playTrack(story.musicTrack, volume = 0.65f, muted = muted)
            }
        } else {
            musicPlayer.setMuted(true)
        }
    }

    LaunchedEffect(story.id, paused) {
        val totalMs = 7000f
        val stepMs = 50L
        while (progress < 1f) {
            if (!paused) {
                delay(stepMs)
                progress = (progress + (stepMs / totalMs)).coerceAtMost(1f)
            } else {
                delay(80L)
            }
        }
        musicPlayer.stop()
        onDismiss()
    }

    DisposableEffect(story.id) {
        onDispose { musicPlayer.stop() }
    }

    val storyImg = rememberBase64Image(story.thumbnailBase64)

    Dialog(
        onDismissRequest = {
            musicPlayer.stop()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(gradientForIndex(story.accentIndex))
                .pointerInput(story.id) {
                    detectTapGestures(
                        onPress = {
                            holdPaused = true
                            tryAwaitRelease()
                            holdPaused = false
                        }
                    )
                }
        ) {
            when {
                localVideoSource.isNotBlank() -> {
                    VideoPlayerSurface(
                        source = localVideoSource,
                        playing = !paused,
                        muted = muted || hasMusic,
                        speed = 1f,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
                }
                storyImg != null -> {
                    Image(
                        bitmap = storyImg,
                        contentDescription = story.contentText,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = ChampagneGold,
                    trackColor = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp))
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).clickable {
                            musicPlayer.stop()
                            onOpenAuthor()
                        }
                    ) {
                        LuxuryAvatar(
                            name = story.authorName.ifBlank { story.authorUsername },
                            imageUrl = authorAvatarUrl,
                            avatarBase64 = authorAvatarBase64,
                            size = 40.dp,
                            ringActive = true
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("@${story.authorUsername}", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text(
                                "${story.privacy.replaceFirstChar { it.uppercase() }} • ${formatRelativeTime(story.createdAt?.toDate()?.time ?: 0L)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                        }
                    }
                    if (hasMusic || localVideoSource.isNotBlank()) {
                        IconButton(onClick = { muted = !muted }) {
                            Icon(
                                if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                contentDescription = "Toggle status audio",
                                tint = ChampagneGold
                            )
                        }
                    }
                    if (isMine) {
                        IconButton(onClick = {
                            musicPlayer.stop()
                            onDelete()
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete status", tint = Color.White)
                        }
                    }
                    IconButton(onClick = {
                        musicPlayer.stop()
                        onDismiss()
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Close status", tint = Color.White)
                    }
                }
            }

            if ((storyImg == null && localVideoSource.isBlank()) || story.contentText.isNotBlank()) {
                Text(
                    text = story.contentText.ifBlank { "Shared a moment" },
                    style = if (storyImg != null || localVideoSource.isNotBlank()) {
                        MaterialTheme.typography.headlineSmall.copy(color = Color.White)
                    } else {
                        MaterialTheme.typography.displayMedium.copy(color = Color.White)
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(if (storyImg != null || localVideoSource.isNotBlank()) Alignment.BottomCenter else Alignment.Center)
                        .padding(horizontal = 24.dp, vertical = if (storyImg != null || localVideoSource.isNotBlank()) 112.dp else 24.dp)
                )
            }

            // Bottom bar: Music pill + Views + Comment button
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hasMusic) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.48f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(14.dp))
                            Text(story.musicTrack.ifBlank { "Saved App Sound" }, color = ChampagneGold, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Visibility, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "${story.viewsCount} views • ${if (paused) "Paused" else "Live"}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .clickable { showCommentsSheet = true }
                            .testTag("status_comment_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Comments", tint = ChampagneGold, modifier = Modifier.size(16.dp))
                            Text("Comment (${comments.size})", color = Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // Live Status Comments Sheet Overlay
            if (showCommentsSheet) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .imePadding()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Status Comments (${comments.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { showCommentsSheet = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Close comments")
                            }
                        }
                        HorizontalDivider()
                        if (comments.isEmpty()) {
                            Text(
                                "No comments yet. Say something!",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().height(180.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(comments, key = { it.id }) { item ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            "@${item.authorUsername}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = ChampagneGold
                                        )
                                        Text(item.body, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = commentDraft,
                                onValueChange = { commentDraft = it.take(400) },
                                placeholder = { Text("Write a comment…") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("status_comment_input")
                            )
                            IconButton(
                                onClick = {
                                    val body = commentDraft.trim()
                                    if (body.isNotEmpty()) {
                                        scope.launch {
                                            vm.socialRepo.addStatusComment(story, myProfile, body)
                                                .onSuccess { commentDraft = "" }
                                                .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to comment") }
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("status_comment_send")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send comment", tint = ChampagneGold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReportReasonDialog(
    title: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var reason by remember { mutableStateOf("Inappropriate content") }
    val presets = listOf("Spam or scam", "Inappropriate content", "Harassment", "Impersonation")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { preset ->
                    FilterChip(
                        selected = reason == preset,
                        onClick = { reason = preset },
                        label = { Text(preset) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(reason) }) { Text("Submit Report") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
