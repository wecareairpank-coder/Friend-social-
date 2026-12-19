package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.UserProfile
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateChecker
import com.example.media.LocalNotificationHelper
import com.example.ui.components.ScreenBackHeader
import com.example.ui.theme.ChampagneGold
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.launch

@Composable
fun SettingsSupportScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    onBack: () -> Unit,
    onDeactivated: () -> Unit,
    onOpenUserProfile: (String) -> Unit = {}
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val privateInfo by vm.myPrivateInfo.collectAsStateWithLifecycle()
    val blockedIds by vm.blockedIds.collectAsStateWithLifecycle()
    val activeUsers by vm.activeUsers.collectAsStateWithLifecycle()
    val usersById = remember(activeUsers) { activeUsers.associateBy { it.userId } }
    val appSettings by vm.appSettings.collectAsStateWithLifecycle()

    var twoStep by remember(privateInfo) { mutableStateOf(privateInfo?.twoStepEnabled ?: false) }
    var notifs by remember(privateInfo) { mutableStateOf(privateInfo?.notificationsEnabled ?: true) }
    var sounds by remember(privateInfo) { mutableStateOf(privateInfo?.soundEnabled ?: true) }
    var dmPolicy by remember(privateInfo) { mutableStateOf(privateInfo?.privateMessagesFrom ?: "everyone") }

    var ticketReason by remember { mutableStateOf("") }
    var ticketDetails by remember { mutableStateOf("") }
    var showDeactivateConfirm by remember { mutableStateOf(false) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var manualUpdateRelease by remember { mutableStateOf<AppReleaseInfo?>(null) }

    val supportEmail = appSettings.supportEmail.ifBlank { "saidull8011003074@gmail.com" }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ScreenBackHeader(title = "Privacy & Support", subtitle = "Security controls & official help center", onBack = onBack)

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = ChampagneGold)
                            Spacer(Modifier.width(8.dp))
                            Text("Privacy & Security", style = MaterialTheme.typography.titleLarge)
                        }
                        SettingToggleRow("Two-Step Verification", twoStep) { twoStep = it }
                        SettingToggleRow("Push & In-App Alerts", notifs) { notifs = it }
                        SettingToggleRow("Notification & Call Sounds", sounds) { sounds = it }

                        Text("Who can message you", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("everyone", "followers", "none").forEach { opt ->
                                FilterChip(
                                    selected = dmPolicy == opt,
                                    onClick = { dmPolicy = opt },
                                    label = { Text(opt.replaceFirstChar { it.uppercase() }) }
                                )
                            }
                        }

                        Button(onClick = {
                            scope.launch {
                                vm.socialRepo.updatePrivateSettings(twoStep, notifs, sounds, dmPolicy)
                                    .onSuccess { vm.emitMessage("Security preferences saved") }
                                    .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to save") }
                            }
                        }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Text("Save Security Settings")
                        }

                        val fullScreenAllowed = remember { LocalNotificationHelper.canUseFullScreenIntent(context) }
                        OutlinedButton(
                            onClick = { LocalNotificationHelper.openFullScreenIntentSettings(context) },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("fullscreen_call_settings_button")
                        ) {
                            Text(
                                if (fullScreenAllowed) "Full-Screen Calls: Enabled (Manage)"
                                else "Enable Full-Screen Incoming Calls"
                            )
                        }
                    }
                }
            }

            // Blocked users
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Blocked Users (${blockedIds.size})", style = MaterialTheme.typography.titleMedium)
                        if (blockedIds.isEmpty()) {
                            Text("You have not blocked any users.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            blockedIds.forEach { id ->
                                val blockedUser = usersById[id]
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenUserProfile(id) }
                                ) {
                                    Text(
                                        blockedUser?.let { "${it.fullName} (@${it.username})" } ?: id.take(18),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    TextButton(onClick = {
                                        scope.launch {
                                            vm.socialRepo.unblockUser(id)
                                                .onSuccess { vm.emitMessage("User unblocked") }
                                        }
                                    }) { Text("Unblock") }
                                }
                            }
                        }
                    }
                }
            }

            // Customer Support
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Email, contentDescription = null, tint = ChampagneGold)
                            Spacer(Modifier.width(8.dp))
                            Text("Official Customer Support", style = MaterialTheme.typography.titleLarge)
                        }
                        Text(supportEmail, style = MaterialTheme.typography.titleMedium, color = ChampagneGold)
                        OutlinedButton(
                            onClick = {
                                val mail = Intent(Intent.ACTION_SENDTO).apply {
                                    data = Uri.parse("mailto:$supportEmail")
                                    putExtra(Intent.EXTRA_SUBJECT, "Friend Social Support Request (@${myProfile.username})")
                                }
                                try {
                                    context.startActivity(mail)
                                } catch (_: Exception) {
                                    vm.emitMessage("Email support at $supportEmail")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("email_support_button")
                        ) {
                            Text("Email Customer Support")
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ReportProblem, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Submit Support Ticket / Report", style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedTextField(
                            value = ticketReason,
                            onValueChange = { ticketReason = it.take(120) },
                            label = { Text("Subject") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = ticketDetails,
                            onValueChange = { ticketDetails = it.take(1000) },
                            label = { Text("Describe the issue or report") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    vm.sponsorRepo.submitReport("support", myProfile.userId, ticketReason, ticketDetails)
                                        .onSuccess {
                                            ticketReason = ""
                                            ticketDetails = ""
                                            vm.emitMessage("Support ticket submitted!")
                                        }
                                        .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to submit ticket") }
                                }
                            },
                            enabled = ticketReason.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Submit Ticket")
                        }
                    }
                }
            }

            // App Updates (GitHub Releases)
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = ChampagneGold)
                            Spacer(Modifier.width(8.dp))
                            Text("App Updates", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "Installed: v${BuildConfig.VERSION_NAME} (Build #${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            enabled = !checkingUpdate,
                            onClick = {
                                checkingUpdate = true
                                scope.launch {
                                    val found = AppUpdateChecker.checkForUpdate()
                                    checkingUpdate = false
                                    if (found != null) {
                                        manualUpdateRelease = found
                                    } else {
                                        vm.emitMessage("You are already on the latest version!")
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text(if (checkingUpdate) "Checking GitHub Releases…" else "Check for Updates")
                        }
                    }
                }
            }

            // Account deactivation
            item {
                OutlinedButton(
                    onClick = { showDeactivateConfirm = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Deactivate Account")
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showDeactivateConfirm) {
        AlertDialog(
            onDismissRequest = { showDeactivateConfirm = false },
            title = { Text("Deactivate Account?") },
            text = { Text("Your profile will be hidden from discovery and search. You can contact support to restore it.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeactivateConfirm = false
                        scope.launch {
                            vm.socialRepo.deactivateAccount()
                                .onSuccess { onDeactivated() }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Deactivate") }
            },
            dismissButton = {
                TextButton(onClick = { showDeactivateConfirm = false }) { Text("Cancel") }
            }
        )
    }

    manualUpdateRelease?.let { release ->
        AlertDialog(
            onDismissRequest = { manualUpdateRelease = null },
            title = { Text("New Update Available") },
            text = {
                val notes = release.releaseNotes.ifBlank {
                    "A newer build (${release.versionLabel}) is ready to download and install."
                }
                Text("Version ${release.versionLabel} (Build #${release.versionCode}) is available.\n\n$notes")
            },
            confirmButton = {
                Button(
                    onClick = {
                        manualUpdateRelease = null
                        AppUpdateChecker.openDownload(context, release)
                    },
                    modifier = Modifier.testTag("settings_update_now_button")
                ) {
                    Text("Update Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { manualUpdateRelease = null }) {
                    Text("Later")
                }
            }
        )
    }
}

@Composable
private fun SettingToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
