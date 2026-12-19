package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdminLogItem
import com.example.data.AppSettings
import com.example.data.CallSession
import com.example.data.ChatThread
import com.example.data.FollowEdge
import com.example.data.FriendSocialRepository
import com.example.data.LiveStream
import com.example.data.NotificationItem
import com.example.data.PaymentRecord
import com.example.data.PostItem
import com.example.data.ReelItem
import com.example.data.ReportItem
import com.example.data.SharedMusicTrack
import com.example.data.SponsorshipAdminRepository
import com.example.data.SponsorshipCampaign
import com.example.data.SponsorshipPackage
import com.example.data.StatusStory
import com.example.data.UiState
import com.example.data.UserPrivateInfo
import com.example.data.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FriendSocialViewModel(
    val socialRepo: FriendSocialRepository,
    val sponsorRepo: SponsorshipAdminRepository,
    val currentUserId: String
) : ViewModel() {

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage = _toastMessage.asSharedFlow()

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    val myProfile: StateFlow<UiState<UserProfile?>> = socialRepo.observeMyProfile(currentUserId).toUiState("profile")
    val myPrivateInfo: StateFlow<UserPrivateInfo?> = socialRepo.observeMyPrivateInfo(currentUserId)
        .safeCatch(null, "privateInfo")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val activeUsers: StateFlow<List<UserProfile>> = socialRepo.observeActiveUsers()
        .safeCatch(emptyList(), "activeUsers")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val followingEdges: StateFlow<List<FollowEdge>> = socialRepo.observeMyFollowing(currentUserId)
        .safeCatch(emptyList(), "following")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val followerEdges: StateFlow<List<FollowEdge>> = socialRepo.observeMyFollowers(currentUserId)
        .safeCatch(emptyList(), "followers")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val blockedIds: StateFlow<Set<String>> = socialRepo.observeBlockedIds(currentUserId)
        .safeCatch(emptySet(), "blocked")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())

    val posts: StateFlow<UiState<List<PostItem>>> = socialRepo.observePosts().toUiState("posts")
    val reels: StateFlow<UiState<List<ReelItem>>> = socialRepo.observeReels().toUiState("reels")
    val likedReelIds: StateFlow<Set<String>> = socialRepo.observeLikedReelIds(currentUserId)
        .safeCatch(emptySet(), "likedReelIds")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())
    val savedReelIds: StateFlow<Set<String>> = socialRepo.observeSavedReelIds(currentUserId)
        .safeCatch(emptySet(), "savedReelIds")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())
    val sharedMusic: StateFlow<List<SharedMusicTrack>> = socialRepo.observeSharedMusic()
        .safeCatch(emptyList(), "sharedMusic")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())
    val statuses: StateFlow<List<StatusStory>> = socialRepo.observeActiveStatuses()
        .safeCatch(emptyList(), "statuses")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val chats: StateFlow<List<ChatThread>> = socialRepo.observeMyChats(currentUserId)
        .safeCatch(emptyList(), "chats")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val calls: StateFlow<List<CallSession>> = socialRepo.observeMyCalls(currentUserId)
        .safeCatch(emptyList(), "calls")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val liveStreams: StateFlow<List<LiveStream>> = socialRepo.observeLiveStreams()
        .safeCatch(emptyList(), "liveStreams")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val notifications: StateFlow<List<NotificationItem>> = socialRepo.observeNotifications(currentUserId)
        .safeCatch(emptyList(), "notifications")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val packages: StateFlow<List<SponsorshipPackage>> = sponsorRepo.observePackages()
        .safeCatch(emptyList(), "packages")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeCampaigns: StateFlow<List<SponsorshipCampaign>> = sponsorRepo.observeActiveCampaigns()
        .safeCatch(emptyList(), "activeCampaigns")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val myCampaigns: StateFlow<List<SponsorshipCampaign>> = sponsorRepo.observeMyCampaigns(currentUserId)
        .safeCatch(emptyList(), "myCampaigns")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val myPayments: StateFlow<List<PaymentRecord>> = sponsorRepo.observeMyPayments(currentUserId)
        .safeCatch(emptyList(), "myPayments")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val appSettings: StateFlow<AppSettings> = sponsorRepo.observeAppSettings()
        .safeCatch(AppSettings(), "appSettings")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppSettings())

    // Admin streams (loaded when verified admin)
    private val _adminCampaigns = MutableStateFlow<List<SponsorshipCampaign>>(emptyList())
    val adminCampaigns: StateFlow<List<SponsorshipCampaign>> = _adminCampaigns.asStateFlow()

    private val _adminPayments = MutableStateFlow<List<PaymentRecord>>(emptyList())
    val adminPayments: StateFlow<List<PaymentRecord>> = _adminPayments.asStateFlow()

    private val _adminReports = MutableStateFlow<List<ReportItem>>(emptyList())
    val adminReports: StateFlow<List<ReportItem>> = _adminReports.asStateFlow()

    private val _adminLogs = MutableStateFlow<List<AdminLogItem>>(emptyList())
    val adminLogs: StateFlow<List<AdminLogItem>> = _adminLogs.asStateFlow()

    init {
        viewModelScope.launch {
            val admin = sponsorRepo.checkIsAdmin()
            _isAdmin.value = admin
            if (admin) {
                sponsorRepo.seedDefaultPackagesIfEmpty()
                launch {
                    sponsorRepo.observeAllCampaignsAdmin().safeCatch(emptyList(), "adminCampaigns")
                        .collect { _adminCampaigns.value = it }
                }
                launch {
                    sponsorRepo.observeAllPaymentsAdmin().safeCatch(emptyList(), "adminPayments")
                        .collect { _adminPayments.value = it }
                }
                launch {
                    sponsorRepo.observeReportsAdmin().safeCatch(emptyList(), "adminReports")
                        .collect { _adminReports.value = it }
                }
                launch {
                    sponsorRepo.observeAdminLogs().safeCatch(emptyList(), "adminLogs")
                        .collect { _adminLogs.value = it }
                }
            }
        }
    }

    fun emitMessage(msg: String) {
        _toastMessage.tryEmit(msg)
    }

    private fun <T> Flow<T>.toUiState(tag: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                val root = fsErr ?: error
                Log.w("FriendSocialVM", "Stream error in $tag", root)
                emit(UiState.Error(root.message ?: "Unable to load $tag"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private fun <T> Flow<T>.safeCatch(fallback: T, tag: String): Flow<T> =
        catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w("FriendSocialVM", "Safe fallback in $tag: ${(fsErr ?: error).message}")
            emit(fallback)
        }
}
