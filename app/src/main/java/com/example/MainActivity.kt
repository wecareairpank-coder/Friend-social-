package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthScreen
import com.example.auth.LuxurySplashScreen
import com.example.auth.ProfileOnboardingScreen
import com.example.auth.signOutUser
import com.example.data.FriendSocialRepository
import com.example.data.SponsorshipAdminRepository
import com.example.data.ThemePreferences
import com.example.data.UiState
import com.example.media.AppSoundPlayer
import com.example.media.LocalNotificationHelper
import com.example.media.NotificationDeduper
import com.example.service.FriendSocialBackgroundService
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateChecker
import com.example.ui.components.CenteredLoading
import com.example.ui.screens.ActiveCallOverlay
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.CameraScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LiveStreamingScreen
import com.example.ui.screens.MessagesScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ReelsScreen
import com.example.ui.screens.SettingsSupportScreen
import com.example.ui.screens.SponsorshipScreen
import com.example.ui.screens.UserProfileScreen
import com.example.ui.theme.FriendSocialTheme
import com.example.ui.viewmodel.FriendSocialViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME("Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    REELS("Reels", Icons.Filled.Movie, Icons.Outlined.Movie, "nav_reels"),
    ALERTS("Alerts", Icons.Filled.Notifications, Icons.Outlined.Notifications, "nav_alerts"),
    PROFILE("Profile", Icons.Filled.Person, Icons.Outlined.Person, "nav_profile")
}

private sealed interface SubRoute {
    data object None : SubRoute
    data class Camera(
        val openGallery: Boolean = false,
        val forStatus: Boolean = false,
        val initialMusicTrack: String = "",
        val initialMusicSourceReelId: String = ""
    ) : SubRoute
    data class Messages(val initialChatId: String? = null) : SubRoute
    data class UserProfile(val userId: String) : SubRoute
    data object Live : SubRoute
    data object Sponsorship : SubRoute
    data object SettingsSupport : SubRoute
    data object AdminPanel : SubRoute
}

private data class NotificationDeepLink(
    val chatId: String = "",
    val userId: String = "",
    val acceptCallId: String = "",
    val token: Long = System.nanoTime()
)

class MainActivity : ComponentActivity() {
    private val pendingDeepLink = MutableStateFlow<NotificationDeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        captureDeepLink(intent)
        setContent {
            val context = LocalContext.current
            val prefs = remember { ThemePreferences(context.applicationContext) }
            val darkMode by prefs.darkModeFlow.collectAsStateWithLifecycle(initialValue = true)
            val deepLink by pendingDeepLink.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()

            FriendSocialTheme(darkTheme = darkMode) {
                FriendSocialRoot(
                    darkMode = darkMode,
                    deepLink = deepLink,
                    onConsumeDeepLink = { pendingDeepLink.value = null },
                    onToggleDarkMode = { enabled ->
                        scope.launch { prefs.setDarkMode(enabled) }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureDeepLink(intent)
    }

    override fun onResume() {
        super.onResume()
        NotificationDeduper.isAppInForeground = true
    }

    override fun onPause() {
        NotificationDeduper.isAppInForeground = false
        super.onPause()
    }

    private fun captureDeepLink(intent: Intent?) {
        val chatId = intent?.getStringExtra(LocalNotificationHelper.EXTRA_OPEN_CHAT_ID).orEmpty()
        val userId = intent?.getStringExtra(LocalNotificationHelper.EXTRA_OPEN_USER_ID).orEmpty()
        val acceptCallId = intent?.getStringExtra(LocalNotificationHelper.EXTRA_ACCEPT_CALL_ID).orEmpty()
        if (chatId.isNotBlank() || userId.isNotBlank() || acceptCallId.isNotBlank()) {
            pendingDeepLink.value = NotificationDeepLink(
                chatId = chatId,
                userId = userId,
                acceptCallId = acceptCallId
            )
            intent?.removeExtra(LocalNotificationHelper.EXTRA_OPEN_CHAT_ID)
            intent?.removeExtra(LocalNotificationHelper.EXTRA_OPEN_USER_ID)
            intent?.removeExtra(LocalNotificationHelper.EXTRA_ACCEPT_CALL_ID)
        }
    }
}

@Composable
private fun FriendSocialRoot(
    darkMode: Boolean,
    deepLink: NotificationDeepLink?,
    onConsumeDeepLink: () -> Unit,
    onToggleDarkMode: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var showSplash by remember { mutableStateOf(true) }
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var availableUpdate by remember { mutableStateOf<AppReleaseInfo?>(null) }

    LaunchedEffect(Unit) {
        delay(900L)
        showSplash = false
        // Automatically check GitHub Releases for newer APK builds pushed to main
        availableUpdate = AppUpdateChecker.checkForUpdate()
    }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    if (showSplash) {
        LuxurySplashScreen()
        return
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedFriendSocialShell(
                currentUserId = user.uid,
                email = user.email.orEmpty(),
                displayName = user.displayName.orEmpty(),
                darkMode = darkMode,
                deepLink = deepLink,
                onConsumeDeepLink = onConsumeDeepLink,
                onToggleDarkMode = onToggleDarkMode
            )
        }
    }

    availableUpdate?.let { release ->
        AlertDialog(
            onDismissRequest = { availableUpdate = null },
            title = { Text("New Update Available (${release.versionLabel})") },
            text = {
                Text(
                    buildString {
                        append("A newer version of Friend Social is ready (Build #${release.versionCode}). ")
                        append("Tap Update Now to download it directly inside the app — then tap the finished download notification to install without losing your login.")
                        if (release.releaseNotes.isNotBlank()) {
                            append("\n\n")
                            append(release.releaseNotes)
                        }
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    AppUpdateChecker.openDownload(context, release)
                    availableUpdate = null
                }) {
                    Text("Update Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { availableUpdate = null }) {
                    Text("Later")
                }
            }
        )
    }
}

@Composable
private fun AuthenticatedFriendSocialShell(
    currentUserId: String,
    email: String,
    displayName: String,
    darkMode: Boolean,
    deepLink: NotificationDeepLink?,
    onConsumeDeepLink: () -> Unit,
    onToggleDarkMode: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val vm: FriendSocialViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                FriendSocialViewModel(
                    socialRepo = FriendSocialRepository(db),
                    sponsorRepo = SponsorshipAdminRepository(db),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val profileState by vm.myProfile.collectAsStateWithLifecycle()
    val privateInfo by vm.myPrivateInfo.collectAsStateWithLifecycle()
    val notifications by vm.notifications.collectAsStateWithLifecycle()
    val calls by vm.calls.collectAsStateWithLifecycle()
    val activeUsers by vm.activeUsers.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val soundPlayer = remember { AppSoundPlayer(context) }

    val notificationsEnabled = privateInfo?.notificationsEnabled ?: true
    val soundEnabled = privateInfo?.soundEnabled ?: true

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    var showFullScreenPrompt by remember { mutableStateOf(false) }

    // Create notification channels and ask permission once on Android 13+ / 14+
    LaunchedEffect(Unit) {
        LocalNotificationHelper.ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            !LocalNotificationHelper.canUseFullScreenIntent(context)
        ) {
            showFullScreenPrompt = true
        }
    }

    if (showFullScreenPrompt) {
        AlertDialog(
            onDismissRequest = { showFullScreenPrompt = false },
            title = { Text("Enable Full-Screen Calls") },
            text = {
                Text("Allow Friend Social to show incoming voice and video calls in full screen on your display, even when your phone is locked.")
            },
            confirmButton = {
                Button(onClick = {
                    showFullScreenPrompt = false
                    LocalNotificationHelper.openFullScreenIntentSettings(context)
                }) {
                    Text("Allow Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFullScreenPrompt = false }) {
                    Text("Later")
                }
            }
        )
    }

    DisposableEffect(Unit) {
        onDispose { soundPlayer.release() }
    }

    // Keep background sync service alive while signed in so alerts & calls fire even when app is minimized
    LaunchedEffect(currentUserId, notificationsEnabled) {
        NotificationDeduper.resetForUser(currentUserId)
        if (notificationsEnabled) {
            FriendSocialBackgroundService.start(context.applicationContext)
        } else {
            FriendSocialBackgroundService.stop(context.applicationContext)
        }
    }

    // Track already-seen notifications so only newly arriving alerts pop sound + OS notification (deduped with service)
    var initializedNotifs by remember(currentUserId) { mutableStateOf(false) }
    LaunchedEffect(notifications, notificationsEnabled, soundEnabled) {
        if (!initializedNotifs) {
            notifications.forEach { NotificationDeduper.markSeen(it.id) }
            initializedNotifs = true
            return@LaunchedEffect
        }
        val fresh = notifications.filter { !it.read && NotificationDeduper.markSeen(it.id) }
        for (item in fresh) {
            if (item.actorId == currentUserId) continue
            if (item.kind == "call") continue // Call overlay handles ringing + call notification
            if (soundEnabled) {
                soundPlayer.playMessageReceived()
            }
            if (notificationsEnabled) {
                val resolvedChatId = when {
                    item.chatId.isNotBlank() -> item.chatId
                    item.kind == "message" && item.actorId.isNotBlank() -> {
                        val pair = listOf(currentUserId, item.actorId).sorted()
                        "${pair[0]}_${pair[1]}"
                    }
                    else -> ""
                }
                val targetUserId = if (resolvedChatId.isBlank() && item.actorId.isNotBlank()) item.actorId else ""
                LocalNotificationHelper.showActivityNotification(
                    context = context,
                    id = item.id.hashCode(),
                    title = item.title.ifBlank { "Friend Social" },
                    body = item.body,
                    playSound = soundEnabled,
                    chatId = resolvedChatId,
                    userId = targetUserId
                )
            }
        }
    }

    // Default start screen = Reels as requested
    var selectedTab by remember { mutableStateOf(MainTab.REELS) }
    var subRoute by remember { mutableStateOf<SubRoute>(SubRoute.None) }

    // Automatically open exact chat, profile, or accept incoming call from notification
    LaunchedEffect(deepLink) {
        val link = deepLink ?: return@LaunchedEffect
        when {
            link.acceptCallId.isNotBlank() -> {
                FriendSocialBackgroundService.stopRinging(context.applicationContext)
                LocalNotificationHelper.cancelCallNotification(context.applicationContext)
                scope.launch { vm.socialRepo.updateCallStatus(link.acceptCallId, "accepted") }
            }
            link.chatId.isNotBlank() -> {
                subRoute = SubRoute.Messages(initialChatId = link.chatId)
            }
            link.userId.isNotBlank() -> {
                subRoute = SubRoute.UserProfile(userId = link.userId)
            }
        }
        onConsumeDeepLink()
    }

    LaunchedEffect(vm) {
        vm.toastMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val signOutAction = {
        FriendSocialBackgroundService.stop(context.applicationContext)
        NotificationDeduper.resetForUser(null)
        signOutUser(credentialManager, scope)
    }

    when (val pState = profileState) {
        UiState.Loading -> Box(Modifier.fillMaxSize()) { CenteredLoading("Loading your luxury profile…") }
        is UiState.Error -> {
            val parts = displayName.split(" ")
            ProfileOnboardingScreen(
                repository = vm.socialRepo,
                defaultFirstName = parts.firstOrNull().orEmpty(),
                defaultLastName = parts.drop(1).joinToString(" "),
                email = email,
                onCompleted = { vm.emitMessage("Welcome to Friend Social!") },
                onSignOut = signOutAction
            )
        }
        is UiState.Success -> {
            val myProfile = pState.data
            if (myProfile == null) {
                val parts = displayName.split(" ")
                ProfileOnboardingScreen(
                    repository = vm.socialRepo,
                    defaultFirstName = parts.firstOrNull().orEmpty(),
                    defaultLastName = parts.drop(1).joinToString(" "),
                    email = email,
                    onCompleted = { vm.emitMessage("Welcome to Friend Social!") },
                    onSignOut = signOutAction
                )
            } else {
                val activeCall = calls.firstOrNull { it.status == "ringing" || it.status == "accepted" }
                val unreadCount = notifications.count { !it.read }

                Box(modifier = Modifier.fillMaxSize()) {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        contentWindowInsets = WindowInsets.safeDrawing,
                        bottomBar = {
                            if (subRoute == SubRoute.None) {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface
                                ) {
                                    MainTab.entries.forEach { tab ->
                                        val isSelected = selectedTab == tab
                                        NavigationBarItem(
                                            selected = isSelected,
                                            onClick = { selectedTab = tab },
                                            label = { Text(tab.label) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                            ),
                                            modifier = Modifier.testTag(tab.testTag),
                                            icon = {
                                                if (tab == MainTab.ALERTS && unreadCount > 0) {
                                                    BadgedBox(badge = { Badge { Text("$unreadCount") } }) {
                                                        Icon(if (isSelected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label)
                                                    }
                                                } else {
                                                    Icon(if (isSelected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            when (val sr = subRoute) {
                                is SubRoute.Camera -> CameraScreen(
                                    vm = vm,
                                    myProfile = myProfile,
                                    openGalleryInitially = sr.openGallery,
                                    forStatus = sr.forStatus,
                                    initialMusicTrack = sr.initialMusicTrack,
                                    initialMusicSourceReelId = sr.initialMusicSourceReelId,
                                    onBack = { subRoute = SubRoute.None },
                                    onPublished = {
                                        subRoute = SubRoute.None
                                        selectedTab = if (sr.forStatus) MainTab.HOME else MainTab.REELS
                                    }
                                )
                                is SubRoute.Messages -> MessagesScreen(
                                    vm = vm,
                                    myProfile = myProfile,
                                    initialChatId = sr.initialChatId,
                                    soundEnabled = soundEnabled,
                                    onBack = { subRoute = SubRoute.None },
                                    onStartCall = { target, type ->
                                        scope.launch {
                                            vm.socialRepo.startCall(myProfile, target, type)
                                                .onFailure { vm.emitMessage(it.localizedMessage ?: "Call failed") }
                                        }
                                    },
                                    onOpenUserProfile = { uid -> subRoute = SubRoute.UserProfile(uid) }
                                )
                                is SubRoute.UserProfile -> UserProfileScreen(
                                    vm = vm,
                                    myProfile = myProfile,
                                    targetUserId = sr.userId,
                                    onBack = { subRoute = SubRoute.None },
                                    onOpenChatWith = { chatId -> subRoute = SubRoute.Messages(chatId) },
                                    onStartCall = { target, type ->
                                        scope.launch {
                                            vm.socialRepo.startCall(myProfile, target, type)
                                                .onFailure { vm.emitMessage(it.localizedMessage ?: "Call failed") }
                                        }
                                    }
                                )
                                SubRoute.Live -> LiveStreamingScreen(
                                    vm = vm,
                                    myProfile = myProfile,
                                    onBack = { subRoute = SubRoute.None }
                                )
                                SubRoute.Sponsorship -> SponsorshipScreen(
                                    vm = vm,
                                    myProfile = myProfile,
                                    onBack = { subRoute = SubRoute.None }
                                )
                                SubRoute.SettingsSupport -> SettingsSupportScreen(
                                    vm = vm,
                                    myProfile = myProfile,
                                    onBack = { subRoute = SubRoute.None },
                                    onDeactivated = signOutAction,
                                    onOpenUserProfile = { uid -> subRoute = SubRoute.UserProfile(uid) }
                                )
                                SubRoute.AdminPanel -> AdminPanelScreen(
                                    vm = vm,
                                    onBack = { subRoute = SubRoute.None }
                                )
                                SubRoute.None -> when (selectedTab) {
                                    MainTab.HOME -> HomeScreen(
                                        vm = vm,
                                        myProfile = myProfile,
                                        onOpenCamera = { subRoute = SubRoute.Camera(openGallery = false) },
                                        onOpenCameraForStatus = { subRoute = SubRoute.Camera(openGallery = false, forStatus = true) },
                                        onOpenMessages = { subRoute = SubRoute.Messages() },
                                        onOpenChatWith = { chatId -> subRoute = SubRoute.Messages(chatId) },
                                        onOpenLive = { subRoute = SubRoute.Live },
                                        onOpenReels = { selectedTab = MainTab.REELS },
                                        onStartCall = { target, type ->
                                            scope.launch {
                                                vm.socialRepo.startCall(myProfile, target, type)
                                                    .onFailure { vm.emitMessage(it.localizedMessage ?: "Call failed") }
                                            }
                                        },
                                        onOpenUserProfile = { uid -> subRoute = SubRoute.UserProfile(uid) }
                                    )
                                    MainTab.REELS -> ReelsScreen(
                                        vm = vm,
                                        myProfile = myProfile,
                                        onOpenCamera = { subRoute = SubRoute.Camera(openGallery = false) },
                                        onOpenGallery = { subRoute = SubRoute.Camera(openGallery = true) },
                                        onUseMusic = { trackName, sourceReelId ->
                                            subRoute = SubRoute.Camera(
                                                openGallery = false,
                                                initialMusicTrack = trackName,
                                                initialMusicSourceReelId = sourceReelId
                                            )
                                        },
                                        onOpenUserProfile = { uid -> subRoute = SubRoute.UserProfile(uid) }
                                    )
                                    MainTab.ALERTS -> NotificationsScreen(
                                        vm = vm,
                                        myProfile = myProfile,
                                        onOpenUserProfile = { uid -> subRoute = SubRoute.UserProfile(uid) }
                                    )
                                    MainTab.PROFILE -> ProfileScreen(
                                        vm = vm,
                                        myProfile = myProfile,
                                        darkMode = darkMode,
                                        onToggleDarkMode = onToggleDarkMode,
                                        onOpenSponsorship = { subRoute = SubRoute.Sponsorship },
                                        onOpenSettingsSupport = { subRoute = SubRoute.SettingsSupport },
                                        onOpenAdminPanel = { subRoute = SubRoute.AdminPanel },
                                        onOpenReels = { selectedTab = MainTab.REELS },
                                        onSignOut = signOutAction
                                    )
                                }
                            }
                        }
                    }

                    // Global Real-time WebRTC Voice & Video Call Overlay
                    if (activeCall != null) {
                        val otherUid = if (activeCall.callerId == currentUserId) activeCall.calleeId else activeCall.callerId
                        val otherUser = activeUsers.firstOrNull { it.userId == otherUid }
                        Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                            ActiveCallOverlay(
                                call = activeCall,
                                myUserId = currentUserId,
                                repository = vm.socialRepo,
                                soundEnabled = soundEnabled,
                                otherAvatarUrl = otherUser?.avatarUrl.orEmpty(),
                                otherAvatarBase64 = otherUser?.avatarBase64.orEmpty(),
                                onAccept = { scope.launch { vm.socialRepo.updateCallStatus(activeCall.id, "accepted") } },
                                onReject = { scope.launch { vm.socialRepo.updateCallStatus(activeCall.id, "rejected") } },
                                onEnd = { scope.launch { vm.socialRepo.updateCallStatus(activeCall.id, "ended") } }
                            )
                        }
                    }
                }
            }
        }
    }
}
