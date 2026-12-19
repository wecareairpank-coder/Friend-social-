package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import com.example.data.PostItem
import com.example.data.StatusStory
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.media.BuiltInMusicLibrary
import com.example.media.BuiltInMusicPicker
import com.example.media.BuiltInMusicPlayer
import com.example.media.compressImageUriToBase64
import com.example.media.rememberBase64Image
import com.example.ui.components.CenteredLoading
import com.example.ui.components.EmptyLuxuryState
import com.example.ui.components.ErrorBanner
import com.example.ui.components.LuxuryAvatar
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.gradientForIndex
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    onOpenCamera: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenLive: () -> Unit,
    onOpenReels: () -> Unit,
    onOpenUserProfile: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val postsState by vm.posts.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val blockedIds by vm.blockedIds.collectAsStateWithLifecycle()
    val appSettings by vm.appSettings.collectAsStateWithLifecycle()
    val liveStreams by vm.liveStreams.collectAsStateWithLifecycle()
    val activeUsers by vm.activeUsers.collectAsStateWithLifecycle()
    val usersById = remember(activeUsers) { activeUsers.associateBy { it.userId } }

    var showCreateSheet by remember { mutableStateOf(false) }
    var activeStatusViewer by remember { mutableStateOf<StatusStory?>(null) }
    var reportTargetPost by remember { mutableStateOf<PostItem?>(null) }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp)
        ) {
            // Top Brand Bar
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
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
                        Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Messages")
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

            // Status / Stories Row
            item {
                Column(modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(72.dp)
                                    .clickable { showCreateSheet = true }
                                    .testTag("add_status_button")
                            ) {
                                Box(contentAlignment = Alignment.BottomEnd) {
                                    LuxuryAvatar(name = myProfile.fullName, imageUrl = myProfile.avatarUrl, avatarBase64 = myProfile.avatarBase64, size = 58.dp)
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
                                Text("Your Story", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

            // Quick Action Pills (Reels / Live / Camera)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp).clickable { onOpenReels() }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            Icon(Icons.Default.Movie, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reels", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp).clickable { onOpenLive() }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            Icon(Icons.Default.LiveTv, contentDescription = null, tint = CrimsonAlert, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Live (${liveStreams.size})", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            // Posts Feed
            when (val state = postsState) {
                UiState.Loading -> item { CenteredLoading("Loading feed…") }
                is UiState.Error -> item {
                    ErrorBanner(state.message, Modifier.padding(16.dp))
                }
                is UiState.Success -> {
                    val visiblePosts = state.data.filterNot { it.authorId in blockedIds }
                    if (visiblePosts.isEmpty()) {
                        item {
                            EmptyLuxuryState(
                                icon = Icons.Default.DynamicFeed,
                                title = "Your feed is quiet",
                                description = "Share the first moment with Friend Social or follow creators in Search.",
                                action = {
                                    Button(onClick = { showCreateSheet = true }) {
                                        Text("Create First Post")
                                    }
                                }
                            )
                        }
                    } else {
                        items(visiblePosts, key = { it.id }) { post ->
                            val postAuthor = usersById[post.authorId]
                            LuxuryPostCard(
                                post = post,
                                authorAvatarUrl = postAuthor?.avatarUrl.orEmpty(),
                                authorAvatarBase64 = postAuthor?.avatarBase64.orEmpty(),
                                isMine = post.authorId == myProfile.userId,
                                onLike = {
                                    scope.launch {
                                        vm.socialRepo.likePost(post, myProfile)
                                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to like post") }
                                    }
                                },
                                onShare = {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, "@${post.authorUsername} on Friend Social: ${post.caption}")
                                    }
                                    context.startActivity(Intent.createChooser(send, "Share Post"))
                                },
                                onDelete = {
                                    scope.launch {
                                        vm.socialRepo.deletePost(post.id)
                                            .onSuccess { vm.emitMessage("Post deleted") }
                                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to delete post") }
                                    }
                                },
                                onReport = { reportTargetPost = post },
                                onOpenAuthor = {
                                    if (post.authorId != myProfile.userId) {
                                        onOpenUserProfile(post.authorId)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateSheet = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("home_create_fab")
        ) {
            Icon(Icons.Default.Add, contentDescription = "Create post or story")
        }
    }

    if (showCreateSheet) {
        CreatePostOrStorySheet(
            onDismiss = { showCreateSheet = false },
            onPublishPost = { caption, accent, thumbB64 ->
                scope.launch {
                    vm.socialRepo.createPost(myProfile, caption, accent, thumbnailBase64 = thumbB64)
                        .onSuccess {
                            showCreateSheet = false
                            vm.emitMessage("Post shared to feed")
                        }
                        .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to publish post") }
                }
            },
            onPublishStory = { text, accent, privacy, thumbB64, musicTrack ->
                scope.launch {
                    vm.socialRepo.createStatus(
                        myProfile,
                        kind = if (thumbB64.isNotBlank()) "photo" else "text",
                        text = text,
                        accentIndex = accent,
                        privacy = privacy,
                        thumbnailBase64 = thumbB64,
                        musicTrack = musicTrack
                    )
                        .onSuccess {
                            showCreateSheet = false
                            vm.emitMessage("24h Status posted")
                        }
                        .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to post status") }
                }
            }
        )
    }

    activeStatusViewer?.let { story ->
        val storyAuthor = usersById[story.authorId]
        StatusViewerDialog(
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

    reportTargetPost?.let { post ->
        ReportReasonDialog(
            title = "Report Post",
            onDismiss = { reportTargetPost = null },
            onSubmit = { reason ->
                scope.launch {
                    vm.sponsorRepo.submitReport("post", post.id, reason, post.caption.take(160))
                        .onSuccess { vm.emitMessage("Report submitted for moderation") }
                        .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to submit report") }
                    reportTargetPost = null
                }
            }
        )
    }
}

@Composable
private fun LuxuryPostCard(
    post: PostItem,
    authorAvatarUrl: String,
    authorAvatarBase64: String,
    isMine: Boolean,
    onLike: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit,
    onOpenAuthor: () -> Unit = {}
) {
    var likedLocal by remember(post.id) { mutableStateOf(false) }
    val postImage = rememberBase64Image(post.thumbnailBase64)

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).clickable { onOpenAuthor() }
                ) {
                    LuxuryAvatar(
                        name = post.authorName.ifBlank { post.authorUsername },
                        imageUrl = authorAvatarUrl,
                        avatarBase64 = authorAvatarBase64,
                        size = 40.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(post.authorName.ifBlank { post.authorUsername }, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "@${post.authorUsername} • ${formatRelativeTime(post.createdAt?.toDate()?.time ?: 0L)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (isMine) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete post", tint = CrimsonAlert, modifier = Modifier.size(18.dp))
                    }
                } else {
                    IconButton(onClick = onReport) {
                        Icon(Icons.Default.Flag, contentDescription = "Report post", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (postImage != null) {
                Image(
                    bitmap = postImage,
                    contentDescription = post.caption,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .clip(RoundedCornerShape(16.dp))
                )
                Spacer(Modifier.height(10.dp))
                Text(post.caption, style = MaterialTheme.typography.bodyLarge)
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(188.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(gradientForIndex(post.accentIndex))
                ) {
                    if (post.accentIndex % 2L == 0L) {
                        Image(
                            painter = painterResource(R.drawable.img_luxury_cover_1797664105421),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.35f,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Text(
                        text = post.caption,
                        style = MaterialTheme.typography.headlineSmall.copy(color = Color.White),
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.Center).padding(20.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    likedLocal = true
                    onLike()
                }) {
                    Icon(
                        if (likedLocal) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Like post",
                        tint = if (likedLocal) CrimsonAlert else MaterialTheme.colorScheme.onSurface
                    )
                }
                Text("${post.likesCount}", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(12.dp))
                TextButton(onClick = onShare) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreatePostOrStorySheet(
    onDismiss: () -> Unit,
    onPublishPost: (String, Long, String) -> Unit,
    onPublishStory: (String, Long, String, String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf("post") }
    var text by remember { mutableStateOf("") }
    var accent by remember { mutableLongStateOf(0L) }
    var privacy by remember { mutableStateOf("public") }
    var selectedImageBase64 by remember { mutableStateOf("") }
    var selectedMusic by remember { mutableStateOf(BuiltInMusicLibrary.ORIGINAL_SOUND) }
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
                Text("Create Moment", style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(selected = mode == "post", onClick = {
                        mode = "post"
                        musicPlayer.stop()
                        previewingTrack = null
                    }, label = { Text("Home Post") })
                    FilterChip(selected = mode == "story", onClick = { mode = "story" }, label = { Text("24h Story") })
                }
                if (previewBitmap != null) {
                    Box(modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(14.dp))) {
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = "Selected photo",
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
                    Text(if (selectedImageBase64.isBlank()) "Attach Photo from Gallery" else "Change Gallery Photo")
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(if (mode == "post") 1000 else 300) },
                    label = { Text(if (mode == "post") "Write your post…" else "Write your status…") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("create_moment_input")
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
                if (mode == "story") {
                    BuiltInMusicPicker(
                        selectedTrack = selectedMusic,
                        previewingTrack = previewingTrack,
                        onSelect = { selectedMusic = it },
                        onTogglePreview = { trackId ->
                            if (trackId == BuiltInMusicLibrary.ORIGINAL_SOUND || previewingTrack == trackId) {
                                musicPlayer.stop()
                                previewingTrack = null
                            } else {
                                previewingTrack = trackId
                                scope.launch { musicPlayer.playTrack(trackId, volume = 0.65f, muted = false) }
                            }
                        }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(selected = privacy == "public", onClick = { privacy = "public" }, label = { Text("Public") })
                        FilterChip(selected = privacy == "followers", onClick = { privacy = "followers" }, label = { Text("Followers Only") })
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            // Pinned Publish Button — always visible on screen regardless of music picker or photo height
            Button(
                onClick = {
                    val caption = text.ifBlank { if (selectedImageBase64.isNotBlank()) "Shared a photo" else "" }
                    if (caption.isBlank()) return@Button
                    musicPlayer.stop()
                    if (mode == "post") onPublishPost(caption, accent, selectedImageBase64)
                    else onPublishStory(caption, accent, privacy, selectedImageBase64, selectedMusic)
                },
                enabled = text.isNotBlank() || selectedImageBase64.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 18.dp)
                    .height(50.dp)
                    .testTag("publish_moment_button")
            ) {
                Text(if (mode == "post") "Publish Post" else "Post 24h Status")
            }
        }
    }
}

@Composable
private fun StatusViewerDialog(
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
    val musicPlayer = remember { BuiltInMusicPlayer(context) }
    var muted by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var progress by remember(story.id) { mutableFloatStateOf(0f) }
    val hasMusic = story.musicTrack.isNotBlank() && story.musicTrack != BuiltInMusicLibrary.ORIGINAL_SOUND

    LaunchedEffect(story.id) { onViewed() }

    // Play built-in status music automatically if attached
    LaunchedEffect(story.id, story.musicTrack, muted, paused) {
        if (hasMusic && !paused) {
            musicPlayer.playTrack(story.musicTrack, volume = 0.65f, muted = muted)
        } else {
            musicPlayer.setMuted(true)
        }
    }

    // Auto-close story cleanly after 7 seconds (hold anywhere on screen to pause)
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
                            paused = true
                            tryAwaitRelease()
                            paused = false
                        }
                    )
                }
        ) {
            if (storyImg != null) {
                Image(
                    bitmap = storyImg,
                    contentDescription = story.contentText,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            }

            Column(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Auto-close progress bar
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
                    if (hasMusic) {
                        IconButton(onClick = { muted = !muted }) {
                            Icon(
                                if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                contentDescription = "Toggle status music",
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

            if (storyImg == null || story.contentText.isNotBlank()) {
                Text(
                    text = story.contentText.ifBlank { "Shared a moment" },
                    style = if (storyImg != null) MaterialTheme.typography.headlineSmall.copy(color = Color.White) else MaterialTheme.typography.displayMedium.copy(color = Color.White),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(if (storyImg != null) Alignment.BottomCenter else Alignment.Center)
                        .padding(horizontal = 24.dp, vertical = if (storyImg != null) 88.dp else 24.dp)
                )
            }

            Column(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (hasMusic) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(14.dp))
                            Text(story.musicTrack, color = ChampagneGold, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Visibility, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${story.viewsCount} views • ${if (paused) "Paused" else "Auto-closing"}", color = Color.White, style = MaterialTheme.typography.labelLarge)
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
