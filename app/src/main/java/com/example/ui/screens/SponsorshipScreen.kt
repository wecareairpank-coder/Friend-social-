package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.ReelItem
import com.example.data.SponsorshipPackage
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.ui.components.EmptyLuxuryState
import com.example.ui.components.ScreenBackHeader
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.ObsidianBg
import com.example.ui.viewmodel.FriendSocialViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SponsorshipScreen(
    vm: FriendSocialViewModel,
    myProfile: UserProfile,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val scope = rememberCoroutineScope()
    val reelsState by vm.reels.collectAsStateWithLifecycle()
    val packages by vm.packages.collectAsStateWithLifecycle()
    val myCampaigns by vm.myCampaigns.collectAsStateWithLifecycle()
    val myPayments by vm.myPayments.collectAsStateWithLifecycle()
    val appSettings by vm.appSettings.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    val myReels = (reelsState as? UiState.Success)?.data?.filter { it.authorId == myProfile.userId }.orEmpty()

    var selectedReel by remember(myReels) { mutableStateOf<ReelItem?>(myReels.firstOrNull()) }
    var selectedPkg by remember(packages) { mutableStateOf<SponsorshipPackage?>(packages.firstOrNull { it.available }) }
    var durationDays by remember { mutableLongStateOf(7L) }
    var showRazorpayInfoDialog by remember { mutableStateOf(false) }
    var lastOrderCampaignId by remember { mutableStateOf("") }

    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ScreenBackHeader(
            title = "Reels Sponsorship",
            subtitle = "1 unique verified view per user • INR",
            onBack = onBack
        )

        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Create") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Campaigns (${myCampaigns.size})") })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Payments") })
        }

        when (selectedTab) {
            0 -> {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp)
                                .clip(RoundedCornerShape(20.dp))
                        ) {
                            Image(
                                painter = painterResource(R.drawable.img_sponsor_banner_1797664127906),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier.fillMaxSize().background(
                                    Brush.horizontalGradient(listOf(ObsidianBg.copy(alpha = 0.92f), Color.Transparent))
                                )
                            )
                            Column(
                                modifier = Modifier.align(Alignment.CenterStart).padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("Boost Eligible Reels", style = MaterialTheme.typography.headlineSmall, color = ChampagneGold)
                                Text(
                                    "Each registered viewer counts at most once.\nCampaigns auto-stop at target views or end date.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }

                    item {
                        Text("1. Select Your Reel", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        if (myReels.isEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "Publish a Reel from the Camera studio first to sponsor it.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        } else {
                            myReels.forEach { reel ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(
                                        1.5.dp,
                                        if (selectedReel?.id == reel.id) ChampagneGold else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable { selectedReel = reel }
                                ) {
                                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Campaign, contentDescription = null, tint = ChampagneGold)
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(reel.caption, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                            Text("${reel.durationSec}s • ${reel.filterName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        if (selectedReel?.id == reel.id) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = ChampagneGold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text("2. Choose Sponsorship Package (INR)", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        val availablePkgs = packages.filter { it.available }
                        if (availablePkgs.isEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "No sponsorship packages published yet. An Admin can configure INR packages in the Admin Dashboard.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        } else {
                            availablePkgs.forEach { pkg ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(
                                        1.5.dp,
                                        if (selectedPkg?.id == pkg.id) ChampagneGold else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable { selectedPkg = pkg }
                                ) {
                                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(pkg.title, style = MaterialTheme.typography.titleMedium)
                                            Text("${pkg.targetViews} unique views • ${pkg.minDays}-${pkg.maxDays} days", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Text(
                                            "₹${pkg.priceInr}",
                                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                            color = ChampagneGold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text("3. Campaign Duration", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(3L, 7L, 14L, 30L).forEach { days ->
                                FilterChip(
                                    selected = durationDays == days,
                                    onClick = { durationDays = days },
                                    label = { Text("$days days") }
                                )
                            }
                        }
                    }

                    item {
                        val pkg = selectedPkg
                        val reel = selectedReel
                        Button(
                            onClick = {
                                if (reel == null || pkg == null) {
                                    vm.emitMessage("Select a Reel and sponsorship package first.")
                                    return@Button
                                }
                                val start = System.currentTimeMillis()
                                val end = start + durationDays * 86_400_000L
                                scope.launch {
                                    vm.sponsorRepo.createPendingCampaignWithPayment(myProfile, reel, pkg, start, end)
                                        .onSuccess { (campId, _) ->
                                            lastOrderCampaignId = campId
                                            showRazorpayInfoDialog = true
                                            selectedTab = 1
                                        }
                                        .onFailure { vm.emitMessage(it.localizedMessage ?: "Failed to create campaign") }
                                }
                            },
                            enabled = reel != null && pkg != null,
                            colors = ButtonDefaults.buttonColors(containerColor = ChampagneGold, contentColor = ObsidianBg),
                            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("create_sponsorship_order_button")
                        ) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (pkg != null) "Create Order • ₹${pkg.priceInr} INR (Razorpay)" else "Create Sponsorship Order",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }

            1 -> {
                if (myCampaigns.isEmpty()) {
                    EmptyLuxuryState(
                        icon = Icons.Default.Campaign,
                        title = "No campaigns yet",
                        description = "Create a Reel sponsorship order to track verified unique views in real time."
                    )
                } else {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(myCampaigns, key = { it.id }) { c ->
                            val progress = (c.uniqueViewsCount.toFloat() / c.targetUniqueViews.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(c.packageTitle.ifBlank { "Sponsorship" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                        Text(
                                            c.status.replace('_', ' ').uppercase(),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (c.status == "active" || c.status == "completed") EmeraldOnline else ChampagneGold
                                        )
                                    }
                                    Text(c.reelCaption, style = MaterialTheme.typography.bodyMedium, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                                        color = ChampagneGold
                                    )
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${c.uniqueViewsCount} / ${c.targetUniqueViews} unique views", style = MaterialTheme.typography.labelMedium)
                                        Text("₹${c.priceInr} • ${c.paymentStatus}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Text(
                                        "Ends ${dateFmt.format(Date(c.endDateMs))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                if (myPayments.isEmpty()) {
                    EmptyLuxuryState(
                        icon = Icons.Default.Payments,
                        title = "No payment history",
                        description = "UPI, Card, Net Banking, and Wallet transactions appear here with server verification status."
                    )
                } else {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(myPayments, key = { it.id }) { pay ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("₹${pay.amountInr} ${pay.currency}", style = MaterialTheme.typography.titleMedium)
                                        Text("Campaign: ${pay.campaignId.take(10)} • ${pay.method.uppercase()}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        pay.status.uppercase(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (pay.status == "verified") EmeraldOnline else ChampagneGold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRazorpayInfoDialog) {
        AlertDialog(
            onDismissRequest = { showRazorpayInfoDialog = false },
            title = { Text("Order Created — Pending Verification") },
            text = {
                Text(
                    buildString {
                        append("Campaign $lastOrderCampaignId created as pending_payment.\n\n")
                        if (appSettings.upiEnabled && appSettings.upiId.isNotBlank()) {
                            append("UPI ID: ${appSettings.upiId}\n")
                            append("Payee: ${appSettings.upiPayeeName.ifBlank { "Friend Social" }}\n\n")
                        }
                        if (appSettings.razorpayEnabled && appSettings.razorpayKeyId.isNotBlank()) {
                            append("Razorpay Key ID: ${appSettings.razorpayKeyId}\n\n")
                        }
                        if (appSettings.bankDetails.isNotBlank()) {
                            append("Bank Details:\n${appSettings.bankDetails}\n\n")
                        }
                        if (appSettings.paymentInstructions.isNotBlank()) {
                            append("${appSettings.paymentInstructions}\n\n")
                        }
                        append("For security, campaigns activate only after server/admin payment verification.")
                    }
                )
            },
            confirmButton = {
                Button(onClick = { showRazorpayInfoDialog = false }) { Text("Got It") }
            },
            dismissButton = {
                TextButton(onClick = { showRazorpayInfoDialog = false }) { Text("Close") }
            }
        )
    }
}
