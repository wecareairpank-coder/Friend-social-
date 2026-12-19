package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.example.R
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
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isAdmin by vm.isAdmin.collectAsStateWithLifecycle()
    val followerEdges by vm.followerEdges.collectAsStateWithLifecycle()
    val followingEdges by vm.followingEdges.collectAsStateWithLifecycle()
    val activeUsers by vm.activeUsers.collectAsStateWithLifecycle()
    val reelsState by vm.reels.collectAsStateWithLifecycle()

    val usersById = remember(activeUsers) { activeUsers.associateBy { it.userId } }
    val pendingRequests = remember(followerEdges) { followerEdges.filter { it.status == "requested" } }
    val myReels = remember(reelsState, myProfile.userId) {
        (reelsState as? UiState.Success)?.data?.filter { it.authorId == myProfile.userId } ?: emptyList()
    }

    var showEditDialog by remember { mutableStateOf(false) }
    var connectionsSheetMode by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        item {
            Box(modifier = Modifier.fillMaxWidth().height(185.dp)) {
                Image(
                    painter = painterResource(R.drawable.img_luxury_cover_1797664105421),
                    contentDescription = "Profile cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background))
                    )
                )
                Row(
                    modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LuxuryAvatar(
                        name = myProfile.fullName,
                        imageUrl = myProfile.avatarUrl,
                        avatarBase64 = myProfile.avatarBase64,
                        size = 78.dp,
                        ringActive = true
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(myProfile.fullName, style = MaterialTheme.typography.headlineSmall)
                            if (myProfile.verified) {
                                Spacer(Modifier.width(6.dp))
                                VerifiedBadge()
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("@${myProfile.username}", style = MaterialTheme.typography.bodyMedium, color = ChampagneGold)
                            if (myProfile.accountPrivacy == "private") {
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Default.Lock, contentDescription = "Private account", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                if (myProfile.bio.isNotBlank()) {
                    Text(myProfile.bio, style = MaterialTheme.typography.bodyLarge)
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
                        ProfileStat("Reels", myReels.size.toString()) {}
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
                                color = ChampagneGold,
                                modifier = Modifier.weight(1f)
                            )
                            Text("Review", style = MaterialTheme.typography.labelLarge, color = ChampagneGold)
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

                // My Uploaded Reels Strip
                if (myReels.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Text("My Reels (${myReels.size})", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(myReels, key = { it.id }) { reel ->
                            val thumb = rememberBase64Image(reel.thumbnailBase64)
                            Box(
                                modifier = Modifier
                                    .width(104.dp)
                                    .height(148.dp)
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
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            vm.socialRepo.deleteReel(reel)
                                                .onSuccess { vm.emitMessage("Reel deleted") }
                                        }
                                    },
                                    modifier = Modifier.align(Alignment.TopEnd)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete Reel", tint = CrimsonAlert, modifier = Modifier.size(18.dp))
                                }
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
            profile = myProfile,
            onDismiss = { showEditDialog = false },
            onSave = { username, first, last, bio, privacy, avatarB64 ->
                scope.launch {
                    vm.socialRepo.updateProfile(myProfile, username, first, last, bio, privacy, avatarBase64 = avatarB64)
                        .onSuccess {
                            showEditDialog = false
                            vm.emitMessage("Profile updated")
                        }
                        .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to update profile") }
                }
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
                                    LuxuryAvatar(name = reqUser?.fullName ?: "Member", avatarBase64 = reqUser?.avatarBase64.orEmpty(), size = 40.dp)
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
                                LuxuryAvatar(name = u?.fullName ?: "Member", avatarBase64 = u?.avatarBase64.orEmpty(), size = 38.dp)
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
                                LuxuryAvatar(name = u?.fullName ?: "Member", avatarBase64 = u?.avatarBase64.orEmpty(), size = 38.dp)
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
            Icon(Icons.Default.HelpOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0f), modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun EditProfileDialog(
    profile: UserProfile,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var username by remember { mutableStateOf(profile.username) }
    var firstName by remember { mutableStateOf(profile.firstName) }
    var lastName by remember { mutableStateOf(profile.lastName) }
    var bio by remember { mutableStateOf(profile.bio) }
    var privacy by remember { mutableStateOf(profile.accountPrivacy) }
    var newAvatarBase64 by remember { mutableStateOf<String?>(null) }

    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    newAvatarBase64 = compressImageUriToBase64(context, uri, maxDim = 320, maxBase64Len = MediaLimits.MAX_AVATAR_BASE64_LEN)
                } catch (_: Exception) {
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LuxuryAvatar(
                        name = "$firstName $lastName",
                        imageUrl = profile.avatarUrl,
                        avatarBase64 = newAvatarBase64 ?: profile.avatarBase64,
                        size = 52.dp,
                        ringActive = true
                    )
                    Spacer(Modifier.width(12.dp))
                    TextButton(onClick = {
                        avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Change Photo")
                    }
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(24) },
                    label = { Text("Username") },
                    singleLine = true
                )
                OutlinedTextField(value = firstName, onValueChange = { firstName = it.take(40) }, label = { Text("First Name") }, singleLine = true)
                OutlinedTextField(value = lastName, onValueChange = { lastName = it.take(40) }, label = { Text("Last Name") }, singleLine = true)
                OutlinedTextField(value = bio, onValueChange = { bio = it.take(280) }, label = { Text("Bio") }, maxLines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = privacy == "public", onClick = { privacy = "public" }, label = { Text("Public") })
                    FilterChip(selected = privacy == "private", onClick = { privacy = "private" }, label = { Text("Private") })
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(username, firstName, lastName, bio, privacy, newAvatarBase64) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
