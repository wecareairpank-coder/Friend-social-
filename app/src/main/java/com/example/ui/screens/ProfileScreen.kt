package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ReelItem
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.media.MediaLimits
import com.example.media.compressImageUriToBase64
import com.example.media.rememberBase64Image
import com.example.ui.components.LuxuryAvatar
import com.example.ui.components.VerifiedBadge
import com.example.ui.components.gradientForIndex
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.ObsidianBg
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    darkMode: Boolean,
    onToggleDarkMode: (Boolean) -> Unit,
    onOpenSponsorship: () -> Unit,
    onOpenSettingsSupport: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onOpenReels: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isAdmin by vm.isAdmin.collectAsStateWithLifecycle()
    val followerEdges by vm.followerEdges.collectAsStateWithLifecycle()
    val followingEdges by vm.followingEdges.collectAsStateWithLifecycle()
    val activeUsers by vm.activeUsers.collectAsStateWithLifecycle()
    val reelsState by vm.reels.collectAsStateWithLifecycle()
    val likedReelIds by vm.likedReelIds.collectAsStateWithLifecycle()
    val savedReelIds by vm.savedReelIds.collectAsStateWithLifecycle()

    val usersById = remember(activeUsers) { activeUsers.associateBy { it.userId } }
    val pendingRequests = remember(followerEdges) { followerEdges.filter { it.status == "requested" } }
    val allReels = remember(reelsState) { (reelsState as? UiState.Success)?.data ?: emptyList() }
    val myReels = remember(allReels, myProfile.userId) {
        allReels.filter { it.authorId == myProfile.userId }
    }
    val likedReels = remember(allReels, likedReelIds) {
        allReels.filter { it.id in likedReelIds }
    }
    val savedReels = remember(allReels, savedReelIds) {
        allReels.filter { it.id in savedReelIds }
    }

    val coverBitmap = rememberBase64Image(myProfile.coverBase64)

    var selectedVideoTab by remember { mutableIntStateOf(0) }
    var showEditDialog by remember { mutableStateOf(false) }
    var connectionsSheetMode by remember { mutableStateOf<String?>(null) }
    var deleteConfirmReel by remember { mutableStateOf<ReelItem?>(null) }
    var uploadingMedia by remember { mutableStateOf(false) }

    // One-tap quick Profile Photo picker
    val quickAvatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            uploadingMedia = true
            scope.launch {
                try {
                    val b64 = compressImageUriToBase64(context, uri, maxDim = 360, maxBase64Len = MediaLimits.MAX_AVATAR_BASE64_LEN)
                    if (b64.isBlank()) {
                        vm.emitMessage("Selected image is too large. Please try another photo.")
                    } else {
                        vm.socialRepo.updateProfile(
                            myProfile,
                            myProfile.username,
                            myProfile.firstName,
                            myProfile.lastName,
                            myProfile.bio,
                            myProfile.accountPrivacy,
                            avatarBase64 = b64
                        ).onSuccess { vm.emitMessage("Profile photo updated!") }
                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to update photo") }
                    }
                } catch (e: Exception) {
                    vm.emitMessage(e.localizedMessage ?: "Could not load selected photo")
                } finally {
                    uploadingMedia = false
                }
            }
        }
    }

    // One-tap quick Cover / Background Photo picker
    val quickCoverPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            uploadingMedia = true
            scope.launch {
                try {
                    val b64 = compressImageUriToBase64(context, uri, maxDim = 820, maxBase64Len = MediaLimits.MAX_COVER_BASE64_LEN)
                    if (b64.isBlank()) {
                        vm.emitMessage("Selected cover image is too large. Please try another photo.")
                    } else {
                        vm.socialRepo.updateProfile(
                            myProfile,
                            myProfile.username,
                            myProfile.firstName,
                            myProfile.lastName,
                            myProfile.bio,
                            myProfile.accountPrivacy,
                            coverBase64 = b64
                        ).onSuccess { vm.emitMessage("Background cover photo updated!") }
                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to update cover photo") }
                    }
                } catch (e: Exception) {
                    vm.emitMessage(e.localizedMessage ?: "Could not load cover photo")
                } finally {
                    uploadingMedia = false
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        // Framed Cover Photo Banner + Quick Change Cover button
        item {
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    when {
                        coverBitmap != null -> {
                            Image(
                                bitmap = coverBitmap,
                                contentDescription = "Profile background cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        myProfile.coverUrl.isNotBlank() -> {
                            AsyncImage(
                                model = myProfile.coverUrl,
                                contentDescription = "Profile background cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        else -> {
                            Image(
                                painter = painterResource(R.drawable.img_luxury_cover_1797664105421),
                                contentDescription = "Default profile cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    // Soft dark scrim at bottom for depth
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent, Color.Black.copy(alpha = 0.38f))
                                )
                            )
                    )

                    // Change Cover Photo button (top-right)
                    Surface(
                        color = Color.Black.copy(alpha = 0.58f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .clickable(enabled = !uploadingMedia) {
                                quickCoverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                            .testTag("change_cover_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = "Change background cover", tint = ChampagneGold, modifier = Modifier.size(16.dp))
                            Text("Change Cover", style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                    }

                    if (uploadingMedia) {
                        Box(
                            modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = ChampagneGold, strokeWidth = 2.dp)
                        }
                    }
                }

                // Overlapping Profile Avatar with camera badge
                Box(
                    modifier = Modifier
                        .padding(start = 20.dp, top = 126.dp)
                        .clickable(enabled = !uploadingMedia) {
                            quickAvatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        .testTag("change_avatar_button")
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.background)
                            .padding(3.dp)
                    ) {
                        LuxuryAvatar(
                            name = myProfile.fullName,
                            imageUrl = myProfile.avatarUrl,
                            avatarBase64 = myProfile.avatarBase64,
                            size = 82.dp,
                            ringActive = true
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = (-2).dp, y = (-2).dp)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(ChampagneGold)
                            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Change profile photo", tint = ObsidianBg, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Crisp high-contrast Identity & Actions section (readable in both Light & Dark themes!)
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        myProfile.fullName,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (myProfile.verified) {
                        Spacer(Modifier.width(6.dp))
                        VerifiedBadge()
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "@${myProfile.username}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (myProfile.accountPrivacy == "private") {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Default.Lock, contentDescription = "Private account", modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.clickable { showEditDialog = true }
                    ) {
                        Text(
                            "Change @username",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                if (myProfile.bio.isNotBlank()) {
                    Text(myProfile.bio, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
                    Spacer(Modifier.height(12.dp))
                }

                // Interactive Stats Row
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        ProfileStat("Followers", myProfile.followersCount.toString()) {
                            connectionsSheetMode = "followers"
                        }
                        ProfileStat("Following", myProfile.followingCount.toString()) {
                            connectionsSheetMode = "following"
                        }
                        ProfileStat("Reels", myReels.size.toString()) {
                            vm.emitMessage("${myReels.size} uploaded Reel(s)")
                        }
                    }
                }

                if (pendingRequests.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        color = ChampagneGold.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { connectionsSheetMode = "requests" }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${pendingRequests.size} Pending Follow Request(s)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Text("Review", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { showEditDialog = true },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("edit_profile_button")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit Profile")
                    }
                    OutlinedButton(
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "Connect with me on Friend Social: @${myProfile.username}")
                            }
                            context.startActivity(Intent.createChooser(send, "Share Profile"))
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share")
                    }
                }

                // 3 Video Tabs: 1. Your Video  2. Like Video  3. Save Video
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val tabItems = listOf(
                        Triple(0, "Your Video", Icons.Default.Movie to myReels.size),
                        Triple(1, "Like Video", Icons.Default.Favorite to likedReels.size),
                        Triple(2, "Save Video", Icons.Default.Bookmark to savedReels.size)
                    )
                    tabItems.forEach { (idx, label, iconCount) ->
                        val selected = selectedVideoTab == idx
                        Surface(
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                if (selected) 1.5.dp else 1.dp,
                                if (selected) ChampagneGold else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedVideoTab = idx }
                                .testTag("profile_video_tab_$idx")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    iconCount.first,
                                    contentDescription = label,
                                    tint = if (selected) ChampagneGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "$label (${iconCount.second})",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) ChampagneGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                val shownVideos = when (selectedVideoTab) {
                    0 -> myReels
                    1 -> likedReels
                    else -> savedReels
                }
                if (shownVideos.isEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = when (selectedVideoTab) {
                                0 -> "No uploaded videos yet. Create your first Reel!"
                                1 -> "No liked videos yet. Tap heart on any Reel to see it here."
                                else -> "No saved videos yet. Tap bookmark on any Reel to save it here."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(shownVideos, key = { "${selectedVideoTab}_${it.id}" }) { reel ->
                            val thumb = rememberBase64Image(reel.thumbnailBase64)
                            Box(
                                modifier = Modifier
                                    .width(114.dp)
                                    .height(160.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(gradientForIndex(reel.accentIndex))
                                    .clickable { onOpenReels() }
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
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Black.copy(alpha = 0.2f), Color.Transparent, Color.Black.copy(alpha = 0.8f))
                                            )
                                        )
                                )
                                if (selectedVideoTab == 0 && reel.authorId == myProfile.userId) {
                                    IconButton(
                                        onClick = { deleteConfirmReel = reel },
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.55f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete Reel", tint = CrimsonAlert, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                                Column(
                                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                                ) {
                                    Text(
                                        reel.caption,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "♥ ${reel.likesCount}",
                                        color = ChampagneGold,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))
                Text("Creator & Studio", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))

                ProfileMenuRow(
                    icon = Icons.Default.Campaign,
                    title = "Reels Sponsorship & Razorpay",
                    subtitle = "Promote Reels with verified unique-view caps (INR)",
                    accent = ChampagneGold,
                    onClick = onOpenSponsorship,
                    tag = "open_sponsorship_row"
                )
                ProfileMenuRow(
                    icon = Icons.Default.Security,
                    title = "Privacy, Security & Support",
                    subtitle = "2-Step, Blocked Users, Official Support Email",
                    onClick = onOpenSettingsSupport,
                    tag = "open_support_row"
                )

                if (isAdmin) {
                    ProfileMenuRow(
                        icon = Icons.Default.AdminPanelSettings,
                        title = "Admin Dashboard",
                        subtitle = "RBAC verified • Manage users, Reels, packages & payments",
                        accent = ChampagneGold,
                        onClick = onOpenAdminPanel,
                        tag = "open_admin_panel_row"
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text("Luxury Dark Theme", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Switch(checked = darkMode, onCheckedChange = onToggleDarkMode)
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sign Out")
                }
            }
        }
    }

    if (showEditDialog) {
        EditProfileDialog(
            vm = vm,
            profile = myProfile,
            onDismiss = { showEditDialog = false },
            onSave = { username, first, last, bio, privacy, avatarB64, coverB64 ->
                scope.launch {
                    vm.socialRepo.updateProfile(
                        myProfile,
                        username,
                        first,
                        last,
                        bio,
                        privacy,
                        avatarBase64 = avatarB64,
                        coverBase64 = coverB64
                    ).onSuccess {
                        showEditDialog = false
                        vm.emitMessage("Profile updated!")
                    }.onFailure {
                        vm.emitMessage(it.localizedMessage ?: "Failed to update profile")
                    }
                }
            }
        )
    }

    deleteConfirmReel?.let { reel ->
        AlertDialog(
            onDismissRequest = { deleteConfirmReel = null },
            title = { Text("Delete Reel?") },
            text = { Text("This will permanently remove \"${reel.caption.take(40)}\" from Friend Social.") },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        vm.socialRepo.deleteReel(reel)
                            .onSuccess { vm.emitMessage("Reel deleted") }
                            .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to delete Reel") }
                        deleteConfirmReel = null
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmReel = null }) { Text("Cancel") }
            }
        )
    }

    connectionsSheetMode?.let { mode ->
        ModalBottomSheet(onDismissRequest = { connectionsSheetMode = null }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val title = when (mode) {
                    "followers" -> "Followers"
                    "following" -> "Following"
                    else -> "Follow Requests"
                }
                Text(title, style = MaterialTheme.typography.headlineSmall)

                when (mode) {
                    "requests" -> {
                        if (pendingRequests.isEmpty()) {
                            Text("No pending follow requests.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            pendingRequests.forEach { edge ->
                                val reqUser = usersById[edge.followerId]
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    LuxuryAvatar(name = reqUser?.fullName ?: "Member", imageUrl = reqUser?.avatarUrl.orEmpty(), avatarBase64 = reqUser?.avatarBase64.orEmpty(), size = 40.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(reqUser?.let { "${it.fullName} (@${it.username})" } ?: edge.followerId, modifier = Modifier.weight(1f))
                                    TextButton(onClick = {
                                        scope.launch { vm.socialRepo.rejectFollowRequest(edge) }
                                    }) { Text("Decline") }
                                    Button(onClick = {
                                        scope.launch {
                                            vm.socialRepo.acceptFollowRequest(edge)
                                                .onSuccess { vm.emitMessage("Follow request accepted") }
                                        }
                                    }) { Text("Accept") }
                                }
                            }
                        }
                    }
                    "followers" -> {
                        val list = followerEdges.filter { it.status == "active" }
                        if (list.isEmpty()) Text("No followers yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        list.forEach { edge ->
                            val u = usersById[edge.followerId]
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                LuxuryAvatar(name = u?.fullName ?: "Member", imageUrl = u?.avatarUrl.orEmpty(), avatarBase64 = u?.avatarBase64.orEmpty(), size = 38.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(u?.let { "${it.fullName} (@${it.username})" } ?: edge.followerId)
                            }
                        }
                    }
                    else -> {
                        val list = followingEdges.filter { it.status == "active" }
                        if (list.isEmpty()) Text("You aren't following anyone yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        list.forEach { edge ->
                            val u = usersById[edge.targetId]
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                LuxuryAvatar(name = u?.fullName ?: "Member", imageUrl = u?.avatarUrl.orEmpty(), avatarBase64 = u?.avatarBase64.orEmpty(), size = 38.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(u?.let { "${it.fullName} (@${it.username})" } ?: edge.targetId, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    scope.launch { vm.socialRepo.unfollowUser(edge.targetId, true) }
                                }) { Text("Unfollow") }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun ProfileStat(label: String, value: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ProfileMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color = MaterialTheme.colorScheme.primary,
    tag: String = "",
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clickable(onClick = onClick)
            .let { if (tag.isNotBlank()) it.testTag(tag) else it }
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = accent)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun EditProfileDialog(
    vm: FriendSocialViewModel,
    profile: UserProfile,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String?, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var username by remember { mutableStateOf(profile.username) }
    var firstName by remember { mutableStateOf(profile.firstName) }
    var lastName by remember { mutableStateOf(profile.lastName) }
    var bio by remember { mutableStateOf(profile.bio) }
    var privacy by remember { mutableStateOf(profile.accountPrivacy) }
    var newAvatarBase64 by remember { mutableStateOf<String?>(null) }
    var newCoverBase64 by remember { mutableStateOf<String?>(null) }

    var checkingUsername by remember { mutableStateOf(false) }
    var usernameAvailable by remember { mutableStateOf<Boolean?>(null) }
    var usernameStatus by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val coverPreview = rememberBase64Image(newCoverBase64 ?: profile.coverBase64)

    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val b64 = compressImageUriToBase64(context, uri, maxDim = 360, maxBase64Len = MediaLimits.MAX_AVATAR_BASE64_LEN)
                    if (b64.isNotBlank()) newAvatarBase64 = b64 else vm.emitMessage("Image too large. Pick another photo.")
                } catch (e: Exception) {
                    vm.emitMessage(e.localizedMessage ?: "Failed to load profile photo")
                }
            }
        }
    }

    val coverPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val b64 = compressImageUriToBase64(context, uri, maxDim = 820, maxBase64Len = MediaLimits.MAX_COVER_BASE64_LEN)
                    if (b64.isNotBlank()) newCoverBase64 = b64 else vm.emitMessage("Cover too large. Pick another photo.")
                } catch (e: Exception) {
                    vm.emitMessage(e.localizedMessage ?: "Failed to load cover photo")
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Profile") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Background Cover Photo Picker with preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(94.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable {
                            coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                ) {
                    when {
                        coverPreview != null -> Image(bitmap = coverPreview, contentDescription = "Cover preview", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        profile.coverUrl.isNotBlank() -> AsyncImage(model = profile.coverUrl, contentDescription = "Cover preview", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else -> Image(painter = painterResource(R.drawable.img_luxury_cover_1797664105421), contentDescription = "Cover preview", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.58f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Change Background Photo", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                }

                // Profile Photo Picker
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LuxuryAvatar(
                        name = "$firstName $lastName",
                        imageUrl = profile.avatarUrl,
                        avatarBase64 = newAvatarBase64 ?: profile.avatarBase64,
                        size = 54.dp,
                        ringActive = true
                    )
                    Spacer(Modifier.width(12.dp))
                    OutlinedButton(onClick = {
                        avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Change Photo")
                    }
                }

                // Unique Username with live Check Availability button
                OutlinedTextField(
                    value = username,
                    onValueChange = {
                        username = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(24)
                        usernameAvailable = null
                        usernameStatus = null
                    },
                    label = { Text("Username") },
                    leadingIcon = { Icon(Icons.Default.AlternateEmail, contentDescription = null) },
                    trailingIcon = {
                        when (usernameAvailable) {
                            true -> Icon(Icons.Default.CheckCircle, contentDescription = "Available", tint = EmeraldOnline)
                            false -> Icon(Icons.Default.ErrorOutline, contentDescription = "Unavailable", tint = MaterialTheme.colorScheme.error)
                            null -> Unit
                        }
                    },
                    supportingText = {
                        Text(usernameStatus ?: "3–24 chars: lowercase letters, numbers, or _")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (username != profile.username) {
                    OutlinedButton(
                        enabled = !checkingUsername && username.length >= 3,
                        onClick = {
                            checkingUsername = true
                            scope.launch {
                                vm.socialRepo.checkUsernameAvailable(username)
                                    .onSuccess { ok ->
                                        usernameAvailable = ok
                                        usernameStatus = if (ok) "@$username is available!" else "@$username is already taken."
                                    }
                                    .onFailure {
                                        usernameAvailable = false
                                        usernameStatus = it.localizedMessage ?: "Check failed"
                                    }
                                checkingUsername = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        if (checkingUsername) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Text("Check @$username Availability")
                    }
                }

                OutlinedTextField(value = firstName, onValueChange = { firstName = it.take(40) }, label = { Text("First Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = lastName, onValueChange = { lastName = it.take(40) }, label = { Text("Last Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = bio, onValueChange = { bio = it.take(280) }, label = { Text("Bio") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = privacy == "public", onClick = { privacy = "public" }, label = { Text("Public") })
                    FilterChip(selected = privacy == "private", onClick = { privacy = "private" }, label = { Text("Private") })
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving && username.length >= 3 && firstName.isNotBlank(),
                onClick = {
                    saving = true
                    onSave(username, firstName, lastName, bio, privacy, newAvatarBase64, newCoverBase64)
                }
            ) {
                Text(if (saving) "Saving…" else "Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
