package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppSettings
import com.example.data.UiState
import com.example.ui.components.EmptyLuxuryState
import com.example.ui.components.ScreenBackHeader
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.EmeraldOnline
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.launch

@Composable
fun AdminPanelScreen(
    vm: FriendSocialViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val scope = rememberCoroutineScope()
    val isAdmin by vm.isAdmin.collectAsStateWithLifecycle()
    if (!isAdmin) {
        Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            ScreenBackHeader(title = "Admin Panel", onBack = onBack)
            EmptyLuxuryState(
                icon = Icons.Default.AdminPanelSettings,
                title = "Restricted Access",
                description = "Admin access requires server-verified RBAC authorization in Firestore /admins/{uid}."
            )
        }
        return
    }

    val users by vm.activeUsers.collectAsStateWithLifecycle()
    val reelsState by vm.reels.collectAsStateWithLifecycle()
    val reels = (reelsState as? UiState.Success)?.data.orEmpty()
    val reports by vm.adminReports.collectAsStateWithLifecycle()
    val campaigns by vm.adminCampaigns.collectAsStateWithLifecycle()
    val packages by vm.packages.collectAsStateWithLifecycle()
    val payments by vm.adminPayments.collectAsStateWithLifecycle()
    val appSettings by vm.appSettings.collectAsStateWithLifecycle()
    val logs by vm.adminLogs.collectAsStateWithLifecycle()

    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Overview", "Users", "Reels", "Reports", "Sponsors", "Packages", "Settings")

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ScreenBackHeader(title = "Admin Dashboard", subtitle = "RBAC Verified • Full Platform Control", onBack = onBack)

        ScrollableTabRow(selectedTabIndex = tab) {
            tabs.forEachIndexed { idx, label ->
                Tab(selected = tab == idx, onClick = { tab = idx }, text = { Text(label) })
            }
        }

        when (tab) {
            0 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        AdminMetricCard("Active Users", "${users.size}", Modifier.weight(1f))
                        AdminMetricCard("Reels", "${reels.size}", Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        AdminMetricCard("Open Reports", "${reports.count { it.status == "open" }}", Modifier.weight(1f))
                        AdminMetricCard("Campaigns", "${campaigns.size}", Modifier.weight(1f))
                    }
                }
                item {
                    AdminMetricCard("Verified INR Revenue", "₹${payments.filter { it.status == "verified" }.sumOf { it.amountInr }}", Modifier.fillMaxWidth())
                }
                item { Text("Recent Audit Logs (${logs.size})", style = MaterialTheme.typography.titleMedium) }
                items(logs.take(15), key = { it.id }) { log ->
                    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("${log.action} • target ${log.targetId.take(12)}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            1 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(users, key = { it.userId }) { u ->
                    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${u.fullName} (@${u.username})", style = MaterialTheme.typography.titleMedium)
                            Text("Status: ${u.accountStatus} • Verified: ${u.verified}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        vm.sponsorRepo.setUserVerifiedAdmin(u.userId, !u.verified)
                                            .onSuccess { vm.emitMessage("Updated verification") }
                                    }
                                }) { Text(if (u.verified) "Unverify" else "Verify") }
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        val next = if (u.accountStatus == "suspended") "active" else "suspended"
                                        vm.sponsorRepo.setUserAccountStatusAdmin(u.userId, next)
                                            .onSuccess { vm.emitMessage("User status: $next") }
                                    }
                                }) { Text(if (u.accountStatus == "suspended") "Restore" else "Suspend") }
                            }
                        }
                    }
                }
            }

            2 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(reels, key = { it.id }) { r ->
                    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("@${r.authorUsername}", style = MaterialTheme.typography.labelLarge, color = ChampagneGold)
                                Text(r.caption, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    vm.sponsorRepo.moderateContentAdmin("reels", r.id, "removed")
                                        .onSuccess { vm.emitMessage("Reel removed") }
                                }
                            }) { Text("Remove") }
                        }
                    }
                }
            }

            3 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(reports, key = { it.id }) { rep ->
                    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${rep.targetType.uppercase()} • ${rep.reason}", style = MaterialTheme.typography.titleMedium)
                            Text(rep.details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Status: ${rep.status}", modifier = Modifier.weight(1f), color = ChampagneGold)
                                if (rep.status == "open") {
                                    Button(onClick = {
                                        scope.launch { vm.sponsorRepo.resolveReportAdmin(rep.id, "resolved") }
                                    }) { Text("Resolve") }
                                }
                            }
                        }
                    }
                }
            }

            4 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(campaigns, key = { it.id }) { c ->
                    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${c.packageTitle} • @${c.ownerUsername}", style = MaterialTheme.typography.titleMedium)
                            Text("${c.uniqueViewsCount}/${c.targetUniqueViews} unique views • ₹${c.priceInr} • ${c.status}", style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (c.status != "active") {
                                    Button(onClick = {
                                        scope.launch { vm.sponsorRepo.updateCampaignStatusAdmin(c.id, "active", "verified") }
                                    }) { Text("Activate") }
                                } else {
                                    OutlinedButton(onClick = {
                                        scope.launch { vm.sponsorRepo.updateCampaignStatusAdmin(c.id, "paused") }
                                    }) { Text("Pause") }
                                }
                                OutlinedButton(onClick = {
                                    scope.launch { vm.sponsorRepo.updateCampaignStatusAdmin(c.id, "cancelled") }
                                }) { Text("Cancel") }
                            }
                        }
                    }
                }
            }

            5 -> {
                var pkgTitle by remember { mutableStateOf("") }
                var pkgViews by remember { mutableStateOf("2500") }
                var pkgPrice by remember { mutableStateOf("599") }

                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Add / Update Package (INR)", style = MaterialTheme.typography.titleMedium)
                                OutlinedTextField(value = pkgTitle, onValueChange = { pkgTitle = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = pkgViews, onValueChange = { pkgViews = it.filter(Char::isDigit) }, label = { Text("Target Views") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = pkgPrice, onValueChange = { pkgPrice = it.filter(Char::isDigit) }, label = { Text("Price INR") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                Button(onClick = {
                                    scope.launch {
                                        vm.sponsorRepo.upsertPackage(
                                            packageId = null,
                                            title = pkgTitle.ifBlank { "Custom ${pkgViews} Views" },
                                            targetViews = pkgViews.toLongOrNull() ?: 1000L,
                                            priceInr = pkgPrice.toLongOrNull() ?: 499L,
                                            minDays = 1L,
                                            maxDays = 30L,
                                            available = true
                                        ).onSuccess {
                                            pkgTitle = ""
                                            vm.emitMessage("Package saved")
                                        }
                                    }
                                }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Save Package") }
                            }
                        }
                    }
                    items(packages, key = { it.id }) { p ->
                        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(p.title, style = MaterialTheme.typography.titleMedium)
                                    Text("${p.targetViews} views • ₹${p.priceInr}", color = ChampagneGold)
                                }
                                Text(if (p.available) "ACTIVE" else "HIDDEN", color = EmeraldOnline, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            6 -> {
                var sponsorOn by remember(appSettings) { mutableStateOf(appSettings.sponsorshipsEnabled) }
                var liveOn by remember(appSettings) { mutableStateOf(appSettings.liveStreamingEnabled) }
                var callOn by remember(appSettings) { mutableStateOf(appSettings.callingEnabled) }
                var supportEmail by remember(appSettings) { mutableStateOf(appSettings.supportEmail) }
                var banner by remember(appSettings) { mutableStateOf(appSettings.announcementBanner) }

                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sponsorships Enabled", modifier = Modifier.weight(1f))
                        Switch(checked = sponsorOn, onCheckedChange = { sponsorOn = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Live Streaming Enabled", modifier = Modifier.weight(1f))
                        Switch(checked = liveOn, onCheckedChange = { liveOn = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Voice & Video Calling", modifier = Modifier.weight(1f))
                        Switch(checked = callOn, onCheckedChange = { callOn = it })
                    }
                    OutlinedTextField(value = supportEmail, onValueChange = { supportEmail = it }, label = { Text("Customer Support Email") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = banner, onValueChange = { banner = it }, label = { Text("Announcement Banner") }, modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        scope.launch {
                            vm.sponsorRepo.updateAppSettingsAdmin(
                                AppSettings(
                                    sponsorshipsEnabled = sponsorOn,
                                    liveStreamingEnabled = liveOn,
                                    callingEnabled = callOn,
                                    minWatchSeconds = appSettings.minWatchSeconds,
                                    supportEmail = supportEmail,
                                    announcementBanner = banner
                                )
                            ).onSuccess { vm.emitMessage("App settings updated") }
                        }
                    }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                        Text("Save Global Settings")
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminMetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = ChampagneGold)
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
