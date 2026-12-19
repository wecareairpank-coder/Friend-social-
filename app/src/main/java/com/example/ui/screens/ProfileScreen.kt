package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.UserProfile
import com.example.ui.components.LuxuryAvatar
import com.example.ui.components.VerifiedBadge
import com.example.ui.theme.ChampagneGold
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.launch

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
    var showEditDialog by remember { mutableStateOf(false) }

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
                    LuxuryAvatar(name = myProfile.fullName, imageUrl = myProfile.avatarUrl, size = 78.dp, ringActive = true)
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

                // Stats Row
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
                        ProfileStat("Followers", myProfile.followersCount.toString())
                        ProfileStat("Following", myProfile.followingCount.toString())
                        ProfileStat("Reels", myProfile.reelsCount.toString())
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
            onSave = { username, first, last, bio, privacy ->
                scope.launch {
                    vm.socialRepo.updateProfile(myProfile, username, first, last, bio, privacy)
                        .onSuccess {
                            showEditDialog = false
                            vm.emitMessage("Profile updated")
                        }
                        .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to update profile") }
                }
            }
        )
    }
}

@Composable
private fun ProfileStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
    onSave: (String, String, String, String, String) -> Unit
) {
    var username by remember { mutableStateOf(profile.username) }
    var firstName by remember { mutableStateOf(profile.firstName) }
    var lastName by remember { mutableStateOf(profile.lastName) }
    var bio by remember { mutableStateOf(profile.bio) }
    var privacy by remember { mutableStateOf(profile.accountPrivacy) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
        confirmButton = { Button(onClick = { onSave(username, firstName, lastName, bio, privacy) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
