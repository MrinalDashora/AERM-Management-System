package com.example.ui.workspace

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import android.provider.OpenableColumns
import com.example.core.AermBackupManager
import com.example.core.AermFirebaseMessagingService
import com.example.core.AermNotificationManager
import com.example.core.BackupExportResult
import com.example.core.BackupRestorePreview
import com.example.core.BackupRestoreReport
import com.example.core.CryptoUtils
import com.example.core.MandatoryUpdateInfo
import com.example.core.OtaUpdateManager
import com.example.core.SessionPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.data.model.AccountStatus
import com.example.data.model.AttendanceRecord
import com.example.data.model.AttendanceStatus
import com.example.data.model.DepartmentInfo
import com.example.data.model.EmailOutboxRecord
import com.example.data.model.FeedPost
import com.example.data.model.LeaveRequest
import com.example.data.model.LeaveRequestStatus
import com.example.data.model.MeetingPlatform
import com.example.data.model.MeetingRequest
import com.example.data.model.MemberJoinRequest
import com.example.data.model.MemberPrivatePii
import com.example.data.model.MemberRole
import com.example.data.model.MemberSlot
import com.example.data.model.SystemConfig
import com.example.data.model.TaskStatus
import com.example.data.model.UserAccount
import com.example.data.model.WorkspaceAnnouncement
import com.example.data.model.WorkspaceId
import com.example.data.model.WorkspaceMeeting
import com.example.data.model.WorkspaceMembership
import com.example.data.model.WorkspaceMeta
import com.example.data.model.WorkspaceNotification
import com.example.data.model.WorkspaceTask
import com.example.data.remote.DriveAuthState
import com.example.data.remote.GeminiEmailDrafter
import com.example.data.remote.GoogleDriveUploader
import com.example.data.remote.SmtpDeliveryResult
import com.example.data.remote.SmtpMailer
import com.example.data.repository.AermRepository
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface DriveUploadState {
    data object Idle : DriveUploadState
    data class Uploading(val progress: Float, val fileName: String) : DriveUploadState
    data class NeedsConsent(val resolution: AuthorizationResult, val pendingUri: Uri, val caption: String, val linkedTaskId: String?) : DriveUploadState
    data class Error(val message: String, val pendingUri: Uri?, val caption: String, val linkedTaskId: String?) : DriveUploadState
}

data class BannerMessage(
    val text: String,
    val isError: Boolean = false,
    val id: Long = System.nanoTime()
)

enum class FeedSubTab(val label: String) {
    WORK_FEED("Stream"),
    ANNOUNCEMENTS("Announce"),
    NOTICES("Notices"),
    ATTENDANCE("Leave")
}

enum class HomeTaskFilter {
    ALL,
    PENDING,
    COMPLETED
}

@OptIn(ExperimentalCoroutinesApi::class)
class WorkspaceViewModel(
    private val repository: AermRepository,
    private val geminiDrafter: GeminiEmailDrafter,
    private val smtpMailer: SmtpMailer,
    private val driveUploader: GoogleDriveUploader,
    private val currentUserId: String,
    private val userEmail: String,
    private val sessionPreferences: SessionPreferences? = null,
    private val appContext: Context? = null
) : ViewModel() {

    private val _activeWorkspaceId = MutableStateFlow(WorkspaceId.AERM_MAIN)
    val activeWorkspaceId: StateFlow<WorkspaceId> = _activeWorkspaceId.asStateFlow()

    private val _mandatoryUpdateInfo = MutableStateFlow<MandatoryUpdateInfo?>(null)
    val mandatoryUpdateInfo: StateFlow<MandatoryUpdateInfo?> = _mandatoryUpdateInfo.asStateFlow()

    private val _isPublishingOta = MutableStateFlow(false)
    val isPublishingOta: StateFlow<Boolean> = _isPublishingOta.asStateFlow()

    val isSmtpConfigured: Boolean
        get() = smtpMailer.isConfigured()

    val configuredSmtpEmail: String
        get() = smtpMailer.configuredSenderEmail()

    private val _banner = MutableStateFlow<BannerMessage?>(null)
    val banner: StateFlow<BannerMessage?> = _banner.asStateFlow()

    private val _uploadState = MutableStateFlow<DriveUploadState>(DriveUploadState.Idle)
    val uploadState: StateFlow<DriveUploadState> = _uploadState.asStateFlow()

    private val _backupExportResult = MutableStateFlow<BackupExportResult?>(null)
    val backupExportResult: StateFlow<BackupExportResult?> = _backupExportResult.asStateFlow()

    private val _isExportingBackup = MutableStateFlow(false)
    val isExportingBackup: StateFlow<Boolean> = _isExportingBackup.asStateFlow()

    private val _backupRestorePreview = MutableStateFlow<BackupRestorePreview?>(null)
    val backupRestorePreview: StateFlow<BackupRestorePreview?> = _backupRestorePreview.asStateFlow()

    private val _isRestoringBackup = MutableStateFlow(false)
    val isRestoringBackup: StateFlow<Boolean> = _isRestoringBackup.asStateFlow()

    private val _backupRestoreReport = MutableStateFlow<BackupRestoreReport?>(null)
    val backupRestoreReport: StateFlow<BackupRestoreReport?> = _backupRestoreReport.asStateFlow()

    private val _backupProgressLabel = MutableStateFlow<String?>(null)
    val backupProgressLabel: StateFlow<String?> = _backupProgressLabel.asStateFlow()

    private val _myPrivatePii = MutableStateFlow<MemberPrivatePii?>(null)
    val myPrivatePii: StateFlow<MemberPrivatePii?> = _myPrivatePii.asStateFlow()

    private val _inspectedMemberPii = MutableStateFlow<MemberPrivatePii?>(null)
    val inspectedMemberPii: StateFlow<MemberPrivatePii?> = _inspectedMemberPii.asStateFlow()

    private val _isLoadingInspectedPii = MutableStateFlow(false)
    val isLoadingInspectedPii: StateFlow<Boolean> = _isLoadingInspectedPii.asStateFlow()

    private val _userAccount = MutableStateFlow<UserAccount?>(null)
    val userAccount: StateFlow<UserAccount?> = _userAccount.asStateFlow()

    private val _isAiPolishing = MutableStateFlow(false)
    val isAiPolishing: StateFlow<Boolean> = _isAiPolishing.asStateFlow()

    private val _isUpdatingProfile = MutableStateFlow(false)
    val isUpdatingProfile: StateFlow<Boolean> = _isUpdatingProfile.asStateFlow()

    private val _pendingOpenTaskId = MutableStateFlow<String?>(null)
    val pendingOpenTaskId: StateFlow<String?> = _pendingOpenTaskId.asStateFlow()

    private val _pendingTaskFilter = MutableStateFlow<HomeTaskFilter?>(null)
    val pendingTaskFilter: StateFlow<HomeTaskFilter?> = _pendingTaskFilter.asStateFlow()

    private val _pendingOpenMeetingId = MutableStateFlow<String?>(null)
    val pendingOpenMeetingId: StateFlow<String?> = _pendingOpenMeetingId.asStateFlow()

    private val _pendingOpenAnnouncementId = MutableStateFlow<String?>(null)
    val pendingOpenAnnouncementId: StateFlow<String?> = _pendingOpenAnnouncementId.asStateFlow()

    private val _pendingFeedSubTab = MutableStateFlow<FeedSubTab?>(null)
    val pendingFeedSubTab: StateFlow<FeedSubTab?> = _pendingFeedSubTab.asStateFlow()

    private val _pendingOpenLeaveId = MutableStateFlow<String?>(null)
    val pendingOpenLeaveId: StateFlow<String?> = _pendingOpenLeaveId.asStateFlow()

    private val _leaveRefreshTrigger = MutableStateFlow(0)
    private val _directlyFetchedLeave = MutableStateFlow<LeaveRequest?>(null)

    private val _leaveNavigationNotice = MutableStateFlow<String?>(null)
    val leaveNavigationNotice: StateFlow<String?> = _leaveNavigationNotice.asStateFlow()

    private val _pendingAdminFocus = MutableStateFlow<String?>(null)
    val pendingAdminFocus: StateFlow<String?> = _pendingAdminFocus.asStateFlow()

    val systemConfig: StateFlow<SystemConfig?> = repository.observeSystemConfig()
        .catch { e -> Log.w(TAG, "System config stream error", unwrapFirestore(e)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val aermMembership: StateFlow<WorkspaceMembership?> =
        repository.observeMyMembership(WorkspaceId.AERM_MAIN.id, currentUserId)
            .catch { e -> Log.w(TAG, "AERM membership error", unwrapFirestore(e)) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val userId: String get() = currentUserId

    val myMembership: StateFlow<WorkspaceMembership?> = aermMembership

    val isGlobalOwner: StateFlow<Boolean> = combine(
        systemConfig,
        _userAccount,
        myMembership
    ) { sys, account, membership ->
        val resolvedEmail = listOf(
            userEmail,
            account?.email.orEmpty(),
            membership?.email.orEmpty()
        ).firstOrNull { it.isNotBlank() }.orEmpty().trim()
        val isDesignatedEmail = resolvedEmail.equals(AermRepository.DESIGNATED_OWNER_EMAIL, ignoreCase = true)
        (currentUserId.isNotBlank() && sys?.ownerUid == currentUserId) ||
            account?.isGlobalOwner == true ||
            membership?.role == MemberRole.OWNER.key ||
            isDesignatedEmail
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val isTechMember: StateFlow<Boolean> = combine(
        systemConfig,
        myMembership
    ) { sys, membership ->
        sys?.techMemberUids?.contains(currentUserId) == true ||
            membership?.isTechMember == true
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val canControlMaintenanceMode: StateFlow<Boolean> = combine(
        isGlobalOwner,
        isTechMember,
        myMembership
    ) { isOwner, techListed, membership ->
        isOwner || techListed || membership?.isTechTeamMember() == true
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val canManageOtaReleases: StateFlow<Boolean> = combine(
        isGlobalOwner,
        myMembership
    ) { isOwner, membership ->
        isOwner || membership?.isAdminOrOwner() == true
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // Stable subscription scope derived from membership/owner state so non-access fields
    // (like lastSeenAt, updatedAt, displayName) NEVER tear down & re-read Firestore streams.
    // Also pauses all workspace collection listeners when Maintenance Mode locks out a non-Tech user.
    private val accessScopeKey: StateFlow<AccessScopeKey> = combine(
        myMembership,
        isGlobalOwner,
        systemConfig
    ) { membership, isOwner, sys ->
        val effectiveOwner = isOwner || (currentUserId.isNotBlank() && sys?.ownerUid == currentUserId)
        val isTechListed = sys?.techMemberUids?.contains(currentUserId) == true || membership?.isTechMember == true
        val canBypassMaintenance = effectiveOwner || isTechListed || membership?.isTechTeamMember() == true
        val maintenanceLocked = (sys?.maintenanceMode == true) && !canBypassMaintenance
        val isSuspended = membership?.isSuspendedAccount() == true && !effectiveOwner
        val isInactive = membership?.isInactiveAccount() == true && !effectiveOwner
        val blocked = maintenanceLocked || isSuspended || isInactive
        val role = if (effectiveOwner) MemberRole.OWNER else (membership?.roleEnum() ?: MemberRole.MEMBER)
        AccessScopeKey(
            hasMembership = (membership != null) && !blocked,
            isOwner = effectiveOwner && !blocked,
            role = role,
            isAdminOrOwner = !blocked && (effectiveOwner || membership?.isAdminOrOwner() == true),
            isCore = !blocked && (membership?.isCore() == true),
            isTeamHead = !blocked && (membership?.isTeamHead() == true),
            isSuspended = isSuspended,
            allTeamIds = membership?.allTeamIds().orEmpty().sorted(),
            headTeamIds = membership?.headTeamIds().orEmpty().sorted(),
            announcementTeams = membership?.announcementReadableTeamIds().orEmpty().sorted(),
            taskManagingTeams = membership?.taskManagingTeamIds().orEmpty().sorted()
        )
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, AccessScopeKey())

    val workspaceMeta: StateFlow<WorkspaceMeta?> = combine(
        _activeWorkspaceId,
        accessScopeKey
    ) { ws, scope ->
        ws to (scope.hasMembership || scope.isOwner)
    }
        .distinctUntilChanged()
        .flatMapLatest { (ws, canRead) ->
            if (!canRead) {
                flowOf(null)
            } else {
                repository.observeWorkspaceMeta(ws.id)
            }
        }
        .catch { e -> Log.w(TAG, "WorkspaceMeta error", unwrapFirestore(e)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val memberships: StateFlow<List<WorkspaceMembership>> = combine(
        _activeWorkspaceId,
        accessScopeKey
    ) { ws, scope ->
        ws to (scope.hasMembership || scope.isOwner)
    }
        .distinctUntilChanged()
        .flatMapLatest { (ws, canRead) ->
            if (!canRead) {
                flowOf(emptyList())
            } else {
                repository.observeWorkspaceMemberships(ws.id, currentUserId)
            }
        }
        .catch { e -> Log.w(TAG, "Memberships error", unwrapFirestore(e)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val effectiveRole: StateFlow<MemberRole> = combine(
        isGlobalOwner,
        myMembership
    ) { isOwner, membership ->
        if (isOwner) MemberRole.OWNER else (membership?.roleEnum() ?: MemberRole.MEMBER)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, MemberRole.MEMBER)

    val isAdminOrOwner: StateFlow<Boolean> = combine(
        isGlobalOwner,
        myMembership,
        workspaceMeta
    ) { isOwner, membership, meta ->
        isOwner ||
            membership?.isAdminOrOwner() == true ||
            (currentUserId.isNotBlank() && meta?.adminUids?.contains(currentUserId) == true)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val memberSlots: StateFlow<List<MemberSlot>> = combine(
        _activeWorkspaceId,
        accessScopeKey
    ) { ws, scope ->
        Triple(ws, scope.hasMembership, scope.isAdminOrOwner || scope.isCore)
    }
        .distinctUntilChanged()
        .flatMapLatest { (ws, hasMembership, canListSlots) ->
            if (!canListSlots && !hasMembership) {
                flowOf(emptyList())
            } else {
                repository.observeMemberSlots(ws.id, currentUserId, isAdminOrOwner = canListSlots)
            }
        }
        .catch { e -> Log.w(TAG, "MemberSlots error", unwrapFirestore(e)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val tasksUiState: StateFlow<UiState<List<WorkspaceTask>>> = combine(
        _activeWorkspaceId,
        accessScopeKey
    ) { ws, scope ->
        ws to scope
    }
        .distinctUntilChanged { old, new ->
            old.first == new.first &&
                old.second.hasMembership == new.second.hasMembership &&
                old.second.isOwner == new.second.isOwner &&
                old.second.isAdminOrOwner == new.second.isAdminOrOwner &&
                old.second.allTeamIds == new.second.allTeamIds
        }
        .flatMapLatest { (ws, scope) ->
            if (!scope.hasMembership && !scope.isOwner) {
                flowOf(UiState.Loading)
            } else {
                repository.observeTasks(
                    workspaceId = ws.id,
                    viewerUid = currentUserId,
                    isAdminOrOwner = scope.isAdminOrOwner,
                    teamIds = scope.allTeamIds
                ).asUiState("tasks")
            }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, UiState.Loading)

    val feedUiState: StateFlow<UiState<List<FeedPost>>> = combine(
        _activeWorkspaceId,
        accessScopeKey
    ) { ws, scope ->
        ws to (scope.hasMembership || scope.isOwner)
    }
        .distinctUntilChanged()
        .flatMapLatest { (ws, canRead) ->
            if (!canRead) {
                flowOf(UiState.Loading)
            } else {
                repository.observeFeedPosts(ws.id, currentUserId).asUiState("activity feed")
            }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, UiState.Loading)

    val meetingsUiState: StateFlow<UiState<List<WorkspaceMeeting>>> = combine(
        _activeWorkspaceId,
        accessScopeKey
    ) { ws, scope ->
        ws to scope
    }
        .distinctUntilChanged { old, new ->
            old.first == new.first &&
                old.second.hasMembership == new.second.hasMembership &&
                old.second.isOwner == new.second.isOwner &&
                old.second.isAdminOrOwner == new.second.isAdminOrOwner &&
                old.second.allTeamIds == new.second.allTeamIds
        }
        .flatMapLatest { (ws, scope) ->
            if (!scope.hasMembership && !scope.isOwner) {
                flowOf(UiState.Loading)
            } else {
                repository.observeMeetings(
                    workspaceId = ws.id,
                    viewerUid = currentUserId,
                    isAdminOrOwner = scope.isAdminOrOwner,
                    teamIds = scope.allTeamIds
                ).asUiState("meetings")
            }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, UiState.Loading)

    val meetingRequests: StateFlow<List<MeetingRequest>> = combine(
        _activeWorkspaceId,
        accessScopeKey
    ) { ws, scope ->
        ws to scope
    }
        .distinctUntilChanged { old, new ->
            old.first == new.first &&
                old.second.hasMembership == new.second.hasMembership &&
                old.second.isOwner == new.second.isOwner &&
                old.second.isAdminOrOwner == new.second.isAdminOrOwner &&
                old.second.role == new.second.role &&
                old.second.allTeamIds == new.second.allTeamIds &&
                old.second.headTeamIds == new.second.headTeamIds
        }
        .flatMapLatest { (ws, scope) ->
            if (!scope.hasMembership && !scope.isOwner) {
                flowOf(emptyList())
            } else {
                val scopedHeadTeams = if (scope.isAdminOrOwner) scope.allTeamIds else scope.headTeamIds
                repository.observeMeetingRequests(
                    workspaceId = ws.id,
                    viewerUid = currentUserId,
                    role = scope.role,
                    teamIds = scopedHeadTeams
                )
            }
        }
        .catch { e -> Log.w(TAG, "MeetingRequests error", unwrapFirestore(e)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val announcementsUiState: StateFlow<UiState<List<WorkspaceAnnouncement>>> = combine(
        _activeWorkspaceId,
        accessScopeKey
    ) { ws, scope ->
        ws to scope
    }
        .distinctUntilChanged { old, new ->
            old.first == new.first &&
                old.second.hasMembership == new.second.hasMembership &&
                old.second.isOwner == new.second.isOwner &&
                old.second.isAdminOrOwner == new.second.isAdminOrOwner &&
                old.second.isCore == new.second.isCore &&
                old.second.role == new.second.role &&
                old.second.allTeamIds == new.second.allTeamIds &&
                old.second.announcementTeams == new.second.announcementTeams
        }
        .flatMapLatest { (ws, scope) ->
            if (!scope.hasMembership && !scope.isOwner) {
                flowOf(UiState.Loading)
            } else {
                val scopedTeams = if (scope.isAdminOrOwner || scope.isCore) scope.allTeamIds else scope.announcementTeams
                repository.observeAnnouncements(
                    workspaceId = ws.id,
                    viewerUid = currentUserId,
                    role = scope.role,
                    teamIds = scopedTeams
                ).asUiState("announcements")
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UiState.Loading)

    val unseenPriorityNotices: StateFlow<List<WorkspaceAnnouncement>> = combine(
        announcementsUiState,
        myMembership,
        isGlobalOwner
    ) { annState, membership, isOwner ->
        if (membership?.isInactiveAccount() == true || membership?.isSuspendedAccount() == true) {
            return@combine emptyList()
        }
        val list = (annState as? UiState.Success)?.data ?: return@combine emptyList()
        list.filter { ann ->
            ann.isPriorityNotice &&
                ann.authorUid != currentUserId &&
                !ann.isSeenBy(currentUserId) &&
                (currentUserId in ann.targetMemberUids || ann.isTargetedTo(currentUserId, membership) || isOwner)
        }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val attendanceUiState: StateFlow<UiState<List<AttendanceRecord>>> = combine(
        _activeWorkspaceId,
        accessScopeKey
    ) { ws, scope ->
        ws to scope
    }
        .distinctUntilChanged { old, new ->
            old.first == new.first &&
                old.second.hasMembership == new.second.hasMembership &&
                old.second.isOwner == new.second.isOwner &&
                old.second.isAdminOrOwner == new.second.isAdminOrOwner &&
                old.second.isCore == new.second.isCore &&
                old.second.role == new.second.role &&
                old.second.allTeamIds == new.second.allTeamIds &&
                old.second.taskManagingTeams == new.second.taskManagingTeams
        }
        .flatMapLatest { (ws, scope) ->
            if (!scope.hasMembership && !scope.isOwner) {
                flowOf(UiState.Loading)
            } else {
                val scopedTeams = if (scope.isAdminOrOwner || scope.isCore) scope.allTeamIds else scope.taskManagingTeams
                repository.observeAttendance(
                    workspaceId = ws.id,
                    viewerUid = currentUserId,
                    role = scope.role,
                    teamIds = scopedTeams
                ).asUiState("attendance")
            }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, UiState.Loading)

    val leaveRequestsUiState: StateFlow<UiState<List<LeaveRequest>>> = combine(
        _activeWorkspaceId,
        accessScopeKey,
        isAdminOrOwner,
        _leaveRefreshTrigger
    ) { ws, scope, adminOrOwner, refreshTick ->
        QuadrupleLeaveKey(ws, scope.hasMembership, adminOrOwner, refreshTick)
    }
        .distinctUntilChanged()
        .flatMapLatest { (ws, hasMembership, adminOrOwner, _) ->
            if (!hasMembership && !adminOrOwner) {
                flowOf(UiState.Loading)
            } else {
                combine(
                    repository.observeLeaveRequests(
                        workspaceId = ws.id,
                        viewerUid = currentUserId,
                        isAdminOrOwner = adminOrOwner
                    ).asUiState("leaveRequests"),
                    _directlyFetchedLeave
                ) { state, directLeave ->
                    if (directLeave != null && state is UiState.Success && state.data.none { it.id == directLeave.id }) {
                        val merged = (listOf(directLeave) + state.data)
                            .distinctBy { it.id }
                            .sortedWith(
                                compareBy<LeaveRequest> { if (it.statusEnum() == LeaveRequestStatus.PENDING) 0 else 1 }
                                    .thenByDescending { it.startDateKey }
                                    .thenByDescending { it.createdAt ?: com.google.firebase.Timestamp(0, 0) }
                            )
                        UiState.Success(merged)
                    } else {
                        state
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UiState.Loading)

    val approvedLeaveRequests: StateFlow<List<LeaveRequest>> = leaveRequestsUiState
        .map { state ->
            (state as? UiState.Success)?.data
                ?.filter { it.status == LeaveRequestStatus.APPROVED.key }
                ?: emptyList()
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val onLeaveTodayUids: StateFlow<Set<String>> = leaveRequestsUiState
        .map { state ->
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            (state as? UiState.Success)?.data
                ?.filter { it.isActiveOn(today) }
                ?.map { it.uid }
                ?.toSet()
                ?: emptySet()
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val pendingLeaveCount: StateFlow<Int> = leaveRequestsUiState
        .map { state ->
            (state as? UiState.Success)?.data
                ?.count { it.status == LeaveRequestStatus.PENDING.key }
                ?: 0
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val departmentInfos: StateFlow<List<DepartmentInfo>> = combine(
        _activeWorkspaceId,
        accessScopeKey
    ) { ws, scope ->
        ws to (scope.hasMembership || scope.isOwner)
    }
        .distinctUntilChanged()
        .flatMapLatest { (ws, canRead) ->
            if (!canRead) {
                flowOf(emptyList())
            } else {
                repository.observeDepartmentInfos(ws.id, currentUserId)
            }
        }
        .catch { e -> Log.w(TAG, "DepartmentInfos error", unwrapFirestore(e)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val memberJoinRequests: StateFlow<List<MemberJoinRequest>> = combine(
        _activeWorkspaceId,
        accessScopeKey
    ) { ws, scope ->
        Triple(ws, scope.isAdminOrOwner, scope.isAdminOrOwner || scope.isTeamHead)
    }
        .distinctUntilChanged()
        .flatMapLatest { (ws, isAdmin, canSeeRequests) ->
            if (!canSeeRequests) {
                flowOf(emptyList())
            } else {
                repository.observeMemberJoinRequests(ws.id, currentUserId, isAdmin)
            }
        }
        .catch { e -> Log.w(TAG, "MemberJoinRequests error", unwrapFirestore(e)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val notificationsUiState: StateFlow<UiState<List<WorkspaceNotification>>> = combine(
        _activeWorkspaceId,
        accessScopeKey.map { it.hasMembership || it.isOwner }.distinctUntilChanged()
    ) { ws, canRead ->
        ws to canRead
    }
        .distinctUntilChanged()
        .flatMapLatest { (ws, canRead) ->
            if (!canRead) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeNotifications(ws.id, currentUserId).asUiState("notifications")
            }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, UiState.Loading)

    val emailOutbox: StateFlow<List<EmailOutboxRecord>> =
        repository.observeEmailOutbox(currentUserId)
            .catch { e -> Log.w(TAG, "Outbox error", unwrapFirestore(e)) }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private var ownerRoleSyncAttempted = false

    init {
        refreshUserAccount()
        loadPrivatePii(WorkspaceId.AERM_MAIN)
        viewModelScope.launch {
            sessionPreferences?.saveSession(currentUserId, WorkspaceId.AERM_MAIN.id)
        }
        viewModelScope.launch {
            combine(isGlobalOwner, myMembership) { isOwner, membership ->
                isOwner to membership
            }.collect { (isOwner, membership) ->
                if (!ownerRoleSyncAttempted && isOwner && membership != null && membership.role != MemberRole.OWNER.key) {
                    ownerRoleSyncAttempted = true
                    repository.ensureOwnerMembershipRoleSynced(WorkspaceId.AERM_MAIN.id)
                }
            }
        }
        // Check OTA mandatory update whenever SystemConfig updates
        viewModelScope.launch {
            systemConfig.collect { sys ->
                _mandatoryUpdateInfo.value = OtaUpdateManager.checkForMandatoryUpdate(sys)
            }
        }
        // Enforce Suspended vs Active/Inactive background notification & FCM push rules
        if (appContext != null) {
            AermNotificationManager.ensureChannels(appContext)
            viewModelScope.launch {
                accessScopeKey
                    .map { Triple(it.hasMembership, it.isOwner, it.isSuspended) }
                    .distinctUntilChanged()
                    .collect { (hasMembership, isOwner, isSuspended) ->
                        if (isSuspended && !isOwner) {
                            AermNotificationManager.cancelAllBackgroundWork(appContext)
                            AermFirebaseMessagingService.unregisterCurrentFcmToken(appContext)
                        } else if (hasMembership || isOwner) {
                            AermNotificationManager.ensureBackgroundNotificationSync(appContext)
                            AermFirebaseMessagingService.syncCurrentFcmToken(appContext)
                        }
                    }
            }
            // Keep 24h & 12h task deadline WorkManager reminders synced (Owner receives ALL org task deadlines)
            viewModelScope.launch {
                combine(tasksUiState, isGlobalOwner, myMembership) { state, isOwner, membership ->
                    Triple(state, isOwner || membership?.role == MemberRole.OWNER.key, membership)
                }.collect { (state, isOwnerUser, membership) ->
                    if (state is UiState.Success && (isOwnerUser || membership?.isSuspendedAccount() != true)) {
                        AermNotificationManager.syncTaskDeadlineReminders(
                            context = appContext,
                            tasks = state.data,
                            currentUid = currentUserId,
                            includeAllTasksForOwner = isOwnerUser
                        )
                    }
                }
            }
            // Keep 30-min meeting WorkManager reminders synced (Owner receives ALL org meeting reminders)
            viewModelScope.launch {
                combine(meetingsUiState, isGlobalOwner, myMembership) { state, isOwner, membership ->
                    Triple(state, isOwner || membership?.role == MemberRole.OWNER.key, membership)
                }.collect { (state, isOwnerUser, membership) ->
                    if (state is UiState.Success && (isOwnerUser || membership?.isSuspendedAccount() != true)) {
                        AermNotificationManager.syncMeetingReminders(
                            context = appContext,
                            meetings = state.data,
                            currentUid = currentUserId,
                            includeAllMeetingsForOwner = isOwnerUser
                        )
                    }
                }
            }
            // Post real Android system notifications with ringtone sound for new unread workspace alerts
            viewModelScope.launch {
                val deliveredLocal = mutableSetOf<String>()
                val attemptedOtaReadIds = mutableSetOf<String>()
                var initializedFromStore = false
                notificationsUiState.collect { state ->
                    if (myMembership.value?.isSuspendedAccount() == true) return@collect
                    if (state is UiState.Success) {
                        val unread = state.data.filter { !it.isRead && it.id.isNotBlank() }
                        if (!initializedFromStore) {
                            initializedFromStore = true
                            val persisted = sessionPreferences?.getDeliveredNotificationIds().orEmpty()
                            deliveredLocal.addAll(persisted)
                            val cutoffMs = System.currentTimeMillis() - 2L * 60L * 60L * 1000L
                            val staleIds = unread
                                .filter { (it.createdAt?.toDate()?.time ?: 0L) < cutoffMs }
                                .map { it.id }
                            deliveredLocal.addAll(staleIds)
                            if (staleIds.isNotEmpty()) {
                                sessionPreferences?.markNotificationsDelivered(staleIds)
                            }
                        }
                        val staleOtaNotifs = unread.filter { notif ->
                            notif.id !in attemptedOtaReadIds &&
                                OtaUpdateManager.isNotificationForInstalledOrOlderVersion(
                                    type = notif.type,
                                    referenceId = notif.referenceId,
                                    title = notif.title,
                                    body = notif.body
                                )
                        }
                        if (staleOtaNotifs.isNotEmpty()) {
                            val wsId = _activeWorkspaceId.value.id
                            val staleOtaIds = staleOtaNotifs.map { it.id }
                            attemptedOtaReadIds.addAll(staleOtaIds)
                            deliveredLocal.addAll(staleOtaIds)
                            sessionPreferences?.markNotificationsDelivered(staleOtaIds)
                            staleOtaNotifs.forEach { notif ->
                                launch {
                                    repository.markNotificationRead(wsId, notif.id)
                                }
                            }
                        }
                        val unseen = unread.filter { notif ->
                            notif.id !in deliveredLocal &&
                                !OtaUpdateManager.isNotificationForInstalledOrOlderVersion(
                                    type = notif.type,
                                    referenceId = notif.referenceId,
                                    title = notif.title,
                                    body = notif.body
                                )
                        }
                        if (unseen.isNotEmpty()) {
                            unseen.forEach { notif ->
                                val channelId = when (notif.type) {
                                    "notice" -> AermNotificationManager.CHANNEL_PRIORITY_NOTICES
                                    "meeting", "meeting_request" -> AermNotificationManager.CHANNEL_MEETING_REMINDERS
                                    else -> AermNotificationManager.CHANNEL_ALERTS
                                }
                                AermNotificationManager.postSystemNotification(
                                    context = appContext,
                                    channelId = channelId,
                                    notificationKey = "ws_notif_${notif.id}",
                                    title = notif.title,
                                    body = notif.body,
                                    notifType = notif.type,
                                    referenceId = notif.referenceId
                                )
                            }
                            val newIds = unseen.map { it.id }
                            deliveredLocal.addAll(newIds)
                            sessionPreferences?.markNotificationsDelivered(newIds)
                        }
                    }
                }
            }
        }
    }

    private var lastSeenTouchEpochMs: Long = 0L

    fun touchLastSeen(force: Boolean = false) {
        val membership = myMembership.value ?: return
        if (!membership.isActiveAccount()) return
        val now = System.currentTimeMillis()
        // Strictly cap lastSeen writes to once per 30 min so memberships listeners across
        // all online devices don't get flooded with N^2 broadcast reads.
        if (lastSeenTouchEpochMs > 0L && now - lastSeenTouchEpochMs < 1_800_000L) return
        if (!force && now - lastSeenTouchEpochMs < 1_800_000L) return
        lastSeenTouchEpochMs = now
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            repository.touchMemberLastSeen(ws.id)
        }
    }

    fun recheckForUpdates() {
        viewModelScope.launch {
            _mandatoryUpdateInfo.value = OtaUpdateManager.checkForMandatoryUpdate(systemConfig.value)
        }
    }

    fun loadInspectedMemberPii(memberUid: String) {
        if (!hasAdminAccess() && memberUid != currentUserId) {
            _inspectedMemberPii.value = null
            _isLoadingInspectedPii.value = false
            return
        }
        _inspectedMemberPii.value = null
        _isLoadingInspectedPii.value = true
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.getMemberPrivatePii(ws.id, memberUid)
            _inspectedMemberPii.value = res.getOrNull()
            _isLoadingInspectedPii.value = false
        }
    }

    fun clearInspectedMemberPii() {
        _inspectedMemberPii.value = null
        _isLoadingInspectedPii.value = false
    }

    fun refreshProfileData() {
        refreshUserAccount()
        loadPrivatePii(_activeWorkspaceId.value)
    }

    private fun hasOwnerAccess(): Boolean {
        val resolvedEmail = listOf(
            userEmail,
            _userAccount.value?.email.orEmpty(),
            myMembership.value?.email.orEmpty()
        ).firstOrNull { it.isNotBlank() }.orEmpty().trim()
        val isDesignatedEmail = resolvedEmail.equals(AermRepository.DESIGNATED_OWNER_EMAIL, ignoreCase = true)
        return isGlobalOwner.value ||
            (currentUserId.isNotBlank() && systemConfig.value?.ownerUid == currentUserId) ||
            _userAccount.value?.isGlobalOwner == true ||
            myMembership.value?.role == MemberRole.OWNER.key ||
            isDesignatedEmail
    }

    private fun hasAdminAccess(): Boolean =
        isAdminOrOwner.value || hasOwnerAccess() || myMembership.value?.isAdminOrOwner() == true

    private fun refreshUserAccount() {
        viewModelScope.launch {
            _userAccount.value = repository.getUserAccount(currentUserId).getOrNull()
        }
    }

    private fun loadPrivatePii(ws: WorkspaceId) {
        viewModelScope.launch {
            _myPrivatePii.value = repository.getMemberPrivatePii(ws.id, currentUserId).getOrNull()
        }
    }

    fun dismissBanner() {
        _banner.value = null
    }

    fun clearBackupPreview() {
        _backupExportResult.value = null
    }

    fun clearRestorePreview() {
        _backupRestorePreview.value = null
    }

    fun clearRestoreReport() {
        _backupRestoreReport.value = null
    }

    private fun postBanner(text: String, isError: Boolean = false) {
        _banner.value = BannerMessage(text = text, isError = isError, id = System.nanoTime())
    }

    fun consumePendingTask() {
        _pendingOpenTaskId.value = null
    }

    fun consumePendingTaskFilter() {
        _pendingTaskFilter.value = null
    }

    fun consumePendingMeeting() {
        _pendingOpenMeetingId.value = null
    }

    fun consumePendingFeedNavigation() {
        _pendingFeedSubTab.value = null
        _pendingOpenAnnouncementId.value = null
        _pendingOpenLeaveId.value = null
    }

    fun dismissLeaveNavigationNotice() {
        _leaveNavigationNotice.value = null
    }

    fun refreshLeaveRequests() {
        _leaveRefreshTrigger.value += 1
    }

    fun consumePendingAdminFocus() {
        _pendingAdminFocus.value = null
    }

    fun openTasksWithFilter(
        filter: HomeTaskFilter,
        onNavigateTab: (WorkspaceTab) -> Unit
    ) {
        _pendingTaskFilter.value = filter
        onNavigateTab(WorkspaceTab.TASKS)
    }

    fun openTaskById(
        taskId: String,
        onNavigateTab: (WorkspaceTab) -> Unit
    ) {
        _pendingOpenTaskId.value = taskId
        onNavigateTab(WorkspaceTab.TASKS)
    }

    fun openAdminFocus(
        focus: String,
        onNavigateTab: (WorkspaceTab) -> Unit
    ) {
        _pendingAdminFocus.value = focus
        onNavigateTab(WorkspaceTab.ADMIN)
    }

    fun openNotificationTarget(
        notification: WorkspaceNotification,
        onNavigateTab: (WorkspaceTab) -> Unit
    ) {
        if (!notification.isRead) {
            markNotificationRead(notification.id)
        }
        val refId = notification.referenceId.trim()
        when (notification.type) {
            "task" -> {
                if (refId.isNotEmpty()) {
                    _pendingOpenTaskId.value = refId
                }
                onNavigateTab(WorkspaceTab.TASKS)
            }
            "meeting", "meeting_request" -> {
                if (notification.type == "meeting" && refId.isNotEmpty()) {
                    _pendingOpenMeetingId.value = refId
                }
                onNavigateTab(WorkspaceTab.MEETINGS)
            }
            "announcement" -> {
                if (effectiveRole.value == MemberRole.LEADER) {
                    postBanner("Announcements are unavailable for Leader role.", isError = true)
                    return
                }
                _pendingFeedSubTab.value = FeedSubTab.ANNOUNCEMENTS
                if (refId.isNotEmpty()) {
                    _pendingOpenAnnouncementId.value = refId
                }
                onNavigateTab(WorkspaceTab.FEED)
            }
            "notice" -> {
                _pendingFeedSubTab.value = FeedSubTab.NOTICES
                if (refId.isNotEmpty()) {
                    _pendingOpenAnnouncementId.value = refId
                }
                onNavigateTab(WorkspaceTab.FEED)
            }
            "member_request" -> {
                _pendingAdminFocus.value = refId.ifEmpty { "requests" }
                onNavigateTab(WorkspaceTab.ADMIN)
            }
            "leave_request" -> {
                _pendingFeedSubTab.value = FeedSubTab.ATTENDANCE
                _pendingOpenLeaveId.value = refId.ifEmpty { null }
                _leaveNavigationNotice.value = null
                _leaveRefreshTrigger.value += 1
                if (refId.isNotEmpty()) {
                    val wsId = _activeWorkspaceId.value.id
                    viewModelScope.launch {
                        val res = repository.getLeaveRequestById(wsId, refId)
                        val fetched = res.getOrNull()
                        if (fetched != null) {
                            _directlyFetchedLeave.value = fetched
                        } else if (res.isSuccess) {
                            _leaveNavigationNotice.value = "This leave request was already withdrawn or removed by the applicant."
                        }
                    }
                }
                onNavigateTab(WorkspaceTab.FEED)
            }
            "system" -> onNavigateTab(WorkspaceTab.HOME)
            else -> onNavigateTab(WorkspaceTab.PROFILE)
        }
    }

    fun openAttendanceTab(onNavigateTab: (WorkspaceTab) -> Unit) {
        _pendingFeedSubTab.value = FeedSubTab.ATTENDANCE
        onNavigateTab(WorkspaceTab.FEED)
    }

    fun openFeedSubTab(subTab: FeedSubTab, onNavigateTab: (WorkspaceTab) -> Unit) {
        _pendingFeedSubTab.value = subTab
        onNavigateTab(WorkspaceTab.FEED)
    }

    // -------------------------------------------------------------------------
    // Task & Checkpoint Actions
    // -------------------------------------------------------------------------
    fun createTask(
        title: String,
        description: String,
        teamId: String,
        teamName: String,
        assigneeUids: List<String>,
        deadlineEpochMs: Long,
        requiredHours: Long,
        checkpoints: List<String>
    ) {
        val ws = _activeWorkspaceId.value
        val membership = myMembership.value
        val ownerActive = isGlobalOwner.value
        val isAdmin = ownerActive || membership?.isAdminOrOwner() == true
        val canCreate = isAdmin || membership?.canCreateOrAssignTasks() == true
        if (!canCreate || (membership == null && !ownerActive)) {
            postBanner("Only Admin, Core, Head, or Leader can create and assign tasks.", isError = true)
            return
        }
        if (teamId.isBlank() || teamId == "executive") {
            postBanner("Create a team in Admin first before assigning tasks.", isError = true)
            return
        }
        if (!isAdmin && (membership == null || !membership.canManageTasksInTeam(teamId))) {
            postBanner("You do not have task-creation authority in $teamName.", isError = true)
            return
        }
        if (title.isBlank()) {
            postBanner("Task title is required.", isError = true)
            return
        }

        val actorName = (membership?.displayName ?: _userAccount.value?.displayName ?: "Owner").ifBlank { "Owner" }
        val allMembers = memberships.value
        val teamMembers = allMembers.filter { it.belongsToTeam(teamId) }.distinctBy { it.uid }
        val adminUids = allMembers.filter { it.isAdminOrOwner() }.map { it.uid }
        val allowedViewers = (teamMembers.map { it.uid } + adminUids + currentUserId).distinct()
        val chosenAssignees = assigneeUids.ifEmpty { teamMembers.map { it.uid } }.distinct()
        val chosenNames = chosenAssignees.map { uid ->
            allMembers.firstOrNull { it.uid == uid }?.displayName ?: "Member"
        }

        viewModelScope.launch {
            val res = repository.createTask(
                workspaceId = ws.id,
                title = title,
                description = description,
                teamId = teamId,
                teamName = teamName,
                assigneeUids = chosenAssignees,
                assigneeNames = chosenNames,
                allowedViewerUids = allowedViewers,
                deadlineEpochMs = deadlineEpochMs,
                requiredHours = requiredHours,
                checkpointTitles = checkpoints,
                createdByName = actorName,
                notifyTeamMembers = teamMembers,
                isPriority = isAdmin
            )
            if (res.isFailure) {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to create task.", isError = true)
                return@launch
            }
            postBanner(
                if (isAdmin) "Priority task '$title' assigned & auto-accepted in Ongoing ($teamName)."
                else "Task '$title' assigned to $teamName."
            )

            // Draft & send task email asynchronously so UI confirms immediately
            val recipientEmails = teamMembers
                .filter { it.canReceiveNotificationsAndEmails() }
                .map { it.email }
                .filter { it.contains("@") }
                .distinct()
            val deadlineStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                .format(Date(deadlineEpochMs))
            viewModelScope.launch {
                runCatching {
                    val aiDraft = withTimeoutOrNull(12_000L) {
                        geminiDrafter.draftTaskAssignmentEmail(
                            workspaceName = ws.displayName,
                            teamName = teamName,
                            taskTitle = title,
                            taskDescription = description,
                            deadlineFormatted = deadlineStr,
                            requiredHours = requiredHours,
                            assignedByName = actorName,
                            checkpoints = checkpoints
                        )
                    }
                    val subject = aiDraft?.getOrNull()?.subject ?: "[$teamName] New Task Assigned: $title"
                    val body = aiDraft?.getOrNull()?.body ?: """
                        Team $teamName,

                        A new task has been assigned by $actorName:
                        Title: $title
                        Description: $description
                        Deadline: $deadlineStr
                        Estimated Hours: $requiredHours
                        Checkpoints: ${checkpoints.joinToString(" -> ")}
                    """.trimIndent()

                    val delivery = if (recipientEmails.isNotEmpty()) {
                        smtpMailer.sendEmail(recipientEmails, subject, body)
                    } else {
                        SmtpDeliveryResult.Unconfigured("No member email addresses in $teamName yet.")
                    }
                    val statusStr = when (delivery) {
                        is SmtpDeliveryResult.Sent -> "sent"
                        is SmtpDeliveryResult.Unconfigured -> "preview_only"
                        is SmtpDeliveryResult.Failed -> "failed"
                    }
                    repository.recordEmailOutbox(
                        workspaceId = ws.id,
                        recipientEmails = recipientEmails,
                        subject = subject,
                        body = body,
                        category = "task",
                        deliveryStatus = statusStr,
                        errorDetail = (delivery as? SmtpDeliveryResult.Failed)?.error
                            ?: aiDraft?.exceptionOrNull()?.localizedMessage
                    )
                }
            }
        }
    }

    fun updateTaskAssignees(task: WorkspaceTask, newAssigneeUids: List<String>) {
        val isAdmin = hasAdminAccess()
        val membership = myMembership.value
        val canManage = isAdmin || membership?.canManageTasksInTeam(task.teamId) == true
        if (!canManage) {
            postBanner("Only Admin, Core, or a Team Head/Leader of ${task.teamName} can update assignees.", isError = true)
            return
        }
        val allMembers = memberships.value
        val teamMembers = allMembers.filter { it.belongsToTeam(task.teamId) }
        val cleanUids = newAssigneeUids.distinct()
        val cleanNames = cleanUids.map { uid ->
            allMembers.firstOrNull { it.uid == uid }?.displayName ?: "Member"
        }
        val updaterName = myMembership.value?.displayName?.ifBlank { null } ?: "Team Lead"
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.updateTaskAssignees(
                workspaceId = ws.id,
                task = task,
                newAssigneeUids = cleanUids,
                newAssigneeNames = cleanNames,
                updatedByName = updaterName
            )
            if (res.isSuccess) {
                postBanner(
                    if (cleanNames.isEmpty()) "Assigned '${task.title}' to entire ${task.teamName}."
                    else "Updated assignees for '${task.title}'."
                )
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not update task assignees.", isError = true)
            }
        }
    }

    fun toggleTaskCheckpoint(task: WorkspaceTask, index: Int, isDone: Boolean) {
        val membership = myMembership.value
        val canEditAnyTeamTask = hasAdminAccess() || membership?.canManageTasksInTeam(task.teamId) == true
        val isOwnAssigned = task.assigneeUids.isEmpty() || task.assigneeUids.contains(currentUserId)
        if (!canEditAnyTeamTask && !isOwnAssigned) {
            postBanner("Members can update checkpoints only on tasks assigned to them.", isError = true)
            return
        }
        if (!canEditAnyTeamTask && task.needsAcceptanceFrom(currentUserId)) {
            postBanner("Tap 'Accept Task' first before working on checkpoints.", isError = true)
            return
        }
        if (!canEditAnyTeamTask && task.statusEnum() == TaskStatus.COMPLETED) {
            postBanner("Completed tasks in ${task.teamName} can only be reopened by Admin, Core, Head, or Leader of that team.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        val actorName = (membership?.displayName ?: _userAccount.value?.displayName ?: "Member")
            .trim()
            .ifBlank { "Member" }
        viewModelScope.launch {
            val res = repository.toggleTaskCheckpoint(ws.id, task.id, index, isDone, actorName)
            if (res.isFailure) {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not update checkpoint.", isError = true)
            }
        }
    }

    fun acceptTask(task: WorkspaceTask) {
        if (!task.needsAcceptanceFrom(currentUserId)) return
        val ws = _activeWorkspaceId.value
        val actorName = (myMembership.value?.displayName ?: _userAccount.value?.displayName ?: "Member")
            .ifBlank { "Member" }
        viewModelScope.launch {
            val res = repository.acceptTask(ws.id, task, actorName)
            if (res.isSuccess) {
                postBanner("Accepted '${task.title}'. Added to your active task workflow.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not accept task.", isError = true)
            }
        }
    }

    fun deleteTask(task: WorkspaceTask) {
        val isAdmin = hasAdminAccess()
        val membership = myMembership.value
        val canManage = isAdmin || membership?.canManageTasksInTeam(task.teamId) == true
        if (!canManage) {
            postBanner("You do not have permission to delete tasks in ${task.teamName}.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.deleteTask(ws.id, task.id)
            if (res.isSuccess) {
                postBanner("Deleted task '${task.title}'.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to delete task.", isError = true)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Live Stream Work Submissions: In-App Upload, Drive Link & Drive API
    // -------------------------------------------------------------------------
    fun submitWorkWithInAppUpload(uri: Uri, caption: String, linkedTaskId: String?) {
        val cleanCaption = caption.trim()
        if (cleanCaption.isBlank()) {
            postBanner("Please write a brief caption for your work submission.", isError = true)
            return
        }
        viewModelScope.launch {
            val meta = driveUploader.extractDocumentMeta(uri)
            _uploadState.value = DriveUploadState.Uploading(0.25f, meta.fileName)
            val preparedRes = driveUploader.prepareInlineAttachment(uri)
            if (preparedRes.isFailure) {
                _uploadState.value = DriveUploadState.Error(
                    message = preparedRes.exceptionOrNull()?.localizedMessage
                        ?: "Could not prepare file for in-app upload. Try 'Attach Drive Link'.",
                    pendingUri = uri,
                    caption = cleanCaption,
                    linkedTaskId = linkedTaskId
                )
                return@launch
            }
            val prepared = preparedRes.getOrThrow()
            _uploadState.value = DriveUploadState.Uploading(0.75f, prepared.fileName)

            val ws = _activeWorkspaceId.value
            val membership = myMembership.value
            val defaultTeam = workspaceMeta.value?.teams()?.firstOrNull()
            val authorName = (membership?.displayName ?: _userAccount.value?.displayName ?: "Member").ifBlank { "Member" }
            val teamId = membership?.allTeamIds()?.firstOrNull() ?: defaultTeam?.id ?: "executive"
            val teamName = membership?.allTeamNames()?.firstOrNull() ?: defaultTeam?.name ?: "Organization"
            val workspaceMemberUids = memberships.value.map { it.uid }

            val postRes = repository.publishFeedPostWithInlineAttachment(
                workspaceId = ws.id,
                authorName = authorName,
                teamId = teamId,
                teamName = teamName,
                caption = cleanCaption,
                linkedTaskId = linkedTaskId,
                fileName = prepared.fileName,
                mimeType = prepared.mimeType,
                sizeBytes = prepared.sizeBytes,
                dataBase64 = prepared.base64,
                storageOwnerEmail = (membership?.email ?: userEmail).ifBlank { "member@aerm.local" },
                workspaceMemberUids = workspaceMemberUids
            )
            if (postRes.isSuccess) {
                _uploadState.value = DriveUploadState.Idle
                postBanner("Uploaded '${prepared.fileName}' to AERM Live Stream.")
            } else {
                _uploadState.value = DriveUploadState.Error(
                    message = postRes.exceptionOrNull()?.localizedMessage ?: "Failed to upload attachment to Live Stream.",
                    pendingUri = uri,
                    caption = cleanCaption,
                    linkedTaskId = linkedTaskId
                )
            }
        }
    }

    fun openInlineAttachment(post: FeedPost, onReadyToOpen: (File, String) -> Unit) {
        viewModelScope.launch {
            val res = repository.getInlineAttachment(post.workspaceId, post.id)
            val attachment = res.getOrNull()
            if (attachment == null || attachment.dataBase64.isBlank()) {
                postBanner(
                    res.exceptionOrNull()?.localizedMessage ?: "Attachment data is unavailable.",
                    isError = true
                )
                return@launch
            }
            val fileRes = driveUploader.writeAttachmentToCache(post.id, attachment.fileName, attachment.dataBase64)
            if (fileRes.isSuccess) {
                onReadyToOpen(fileRes.getOrThrow(), attachment.mimeType.ifBlank { post.mimeType })
            } else {
                postBanner("Could not open attachment file.", isError = true)
            }
        }
    }

    fun submitWorkWithDriveUpload(uri: Uri, caption: String, linkedTaskId: String?) {
        if (caption.isBlank()) {
            postBanner("Please write a brief caption for your work submission.", isError = true)
            return
        }
        viewModelScope.launch {
            val meta = driveUploader.extractDocumentMeta(uri)
            _uploadState.value = DriveUploadState.Uploading(0.05f, meta.fileName)
            when (val authRes = driveUploader.authorizeDriveScope().getOrElse { err ->
                _uploadState.value = DriveUploadState.Error(
                    message = err.localizedMessage ?: "Google Drive authorization unavailable.",
                    pendingUri = uri,
                    caption = caption,
                    linkedTaskId = linkedTaskId
                )
                return@launch
            }) {
                is DriveAuthState.NeedsResolution -> {
                    _uploadState.value = DriveUploadState.NeedsConsent(
                        resolution = authRes.result,
                        pendingUri = uri,
                        caption = caption,
                        linkedTaskId = linkedTaskId
                    )
                }
                is DriveAuthState.Ready -> {
                    executeDriveUploadAndPublish(authRes.accessToken, uri, caption, linkedTaskId)
                }
            }
        }
    }

    fun onDriveConsentResult(accessToken: String?, uri: Uri, caption: String, linkedTaskId: String?) {
        if (accessToken.isNullOrBlank()) {
            _uploadState.value = DriveUploadState.Error(
                message = "Google Drive consent was blocked or cancelled. Tap 'In-App Upload' or 'Drive Link' instead.",
                pendingUri = uri,
                caption = caption,
                linkedTaskId = linkedTaskId
            )
            return
        }
        viewModelScope.launch {
            executeDriveUploadAndPublish(accessToken, uri, caption, linkedTaskId)
        }
    }

    fun submitWorkWithDriveLink(
        driveUrl: String,
        fileTitle: String,
        caption: String,
        linkedTaskId: String?
    ) {
        val cleanCaption = caption.trim()
        val cleanUrl = driveUrl.trim()
        if (cleanCaption.isBlank()) {
            postBanner("Please write a brief caption for your work submission.", isError = true)
            return
        }
        if (!cleanUrl.startsWith("https://", ignoreCase = true) && !cleanUrl.startsWith("http://", ignoreCase = true)) {
            postBanner("Enter a valid Google Drive or document link starting with https://", isError = true)
            return
        }
        viewModelScope.launch {
            val resolvedTitle = fileTitle.trim().ifBlank {
                if (cleanUrl.contains("docs.google.com", ignoreCase = true)) "Google Docs Attachment"
                else "Google Drive Attachment"
            }.take(200)
            val extractedId = GoogleDriveUploader.extractDriveFileIdFromUrl(cleanUrl)
                ?: "link_${java.util.UUID.randomUUID().toString().take(12)}"
            _uploadState.value = DriveUploadState.Uploading(0.6f, resolvedTitle)

            val ws = _activeWorkspaceId.value
            val membership = myMembership.value
            val defaultTeam = workspaceMeta.value?.teams()?.firstOrNull()
            val authorName = (membership?.displayName ?: _userAccount.value?.displayName ?: "Member").ifBlank { "Member" }
            val teamId = membership?.allTeamIds()?.firstOrNull() ?: defaultTeam?.id ?: "executive"
            val teamName = membership?.allTeamNames()?.firstOrNull() ?: defaultTeam?.name ?: "Organization"
            val workspaceMemberUids = memberships.value.map { it.uid }

            val postRes = repository.publishFeedPost(
                workspaceId = ws.id,
                authorName = authorName,
                teamId = teamId,
                teamName = teamName,
                caption = cleanCaption,
                linkedTaskId = linkedTaskId,
                fileName = resolvedTitle,
                mimeType = "text/uri-list",
                sizeBytes = 0L,
                driveFileId = extractedId.take(200),
                driveWebUrl = cleanUrl.take(500),
                storageOwnerEmail = (membership?.email ?: userEmail).ifBlank { "member@aerm.local" },
                workspaceMemberUids = workspaceMemberUids
            )
            if (postRes.isSuccess) {
                _uploadState.value = DriveUploadState.Idle
                postBanner("Posted '$resolvedTitle' link to AERM Live Stream.")
            } else {
                _uploadState.value = DriveUploadState.Error(
                    message = postRes.exceptionOrNull()?.localizedMessage ?: "Failed to publish Drive link.",
                    pendingUri = null,
                    caption = cleanCaption,
                    linkedTaskId = linkedTaskId
                )
            }
        }
    }

    fun clearDriveUploadState() {
        _uploadState.value = DriveUploadState.Idle
    }

    private suspend fun executeDriveUploadAndPublish(
        accessToken: String,
        uri: Uri,
        caption: String,
        linkedTaskId: String?
    ) {
        val meta = driveUploader.extractDocumentMeta(uri)
        _uploadState.value = DriveUploadState.Uploading(0.1f, meta.fileName)

        val uploadRes = driveUploader.uploadToPersonalDrive(accessToken, meta) { progress ->
            _uploadState.value = DriveUploadState.Uploading(progress, meta.fileName)
        }
        if (uploadRes.isFailure) {
            _uploadState.value = DriveUploadState.Error(
                message = uploadRes.exceptionOrNull()?.localizedMessage ?: "Upload failed due to network interruption.",
                pendingUri = uri,
                caption = caption,
                linkedTaskId = linkedTaskId
            )
            return
        }

        val uploaded = uploadRes.getOrThrow()
        val ws = _activeWorkspaceId.value
        val membership = myMembership.value
        val defaultTeam = workspaceMeta.value?.teams()?.firstOrNull()
        val authorName = (membership?.displayName ?: _userAccount.value?.displayName ?: "Member").ifBlank { "Member" }
        val teamId = membership?.allTeamIds()?.firstOrNull() ?: defaultTeam?.id ?: "executive"
        val teamName = membership?.allTeamNames()?.firstOrNull() ?: defaultTeam?.name ?: "Organization"
        val workspaceMemberUids = memberships.value.map { it.uid }

        val postRes = repository.publishFeedPost(
            workspaceId = ws.id,
            authorName = authorName,
            teamId = teamId,
            teamName = teamName,
            caption = caption,
            linkedTaskId = linkedTaskId,
            fileName = uploaded.fileName,
            mimeType = uploaded.mimeType,
            sizeBytes = uploaded.sizeBytes,
            driveFileId = uploaded.driveFileId,
            driveWebUrl = uploaded.driveWebUrl,
            storageOwnerEmail = (membership?.email ?: userEmail).ifBlank { "member@aerm.local" },
            workspaceMemberUids = workspaceMemberUids
        )
        if (postRes.isSuccess) {
            _uploadState.value = DriveUploadState.Idle
            postBanner("Uploaded '${uploaded.fileName}' to Google Drive and Live Stream.")
        } else {
            _uploadState.value = DriveUploadState.Error(
                message = postRes.exceptionOrNull()?.localizedMessage ?: "File uploaded to Drive, but failed to save post.",
                pendingUri = uri,
                caption = caption,
                linkedTaskId = linkedTaskId
            )
        }
    }

    // -------------------------------------------------------------------------
    // Meetings & Team Leader Meeting Requests
    // -------------------------------------------------------------------------
    fun scheduleMeeting(
        subject: String,
        description: String,
        platform: MeetingPlatform,
        meetingLink: String,
        scheduledAtEpochMs: Long,
        scope: String,
        targetTeamId: String,
        targetTeamName: String,
        targetTeamIds: List<String> = emptyList(),
        targetTeamNames: List<String> = emptyList(),
        invitedMemberUids: List<String> = emptyList(),
        invitedMemberNames: List<String> = emptyList()
    ) {
        val ws = _activeWorkspaceId.value
        val membership = myMembership.value
        val ownerActive = isGlobalOwner.value
        val isAdmin = ownerActive || membership?.isAdminOrOwner() == true
        val isCoreOrHead = membership?.isCore() == true || membership?.isTeamHead() == true
        if (membership == null && !ownerActive) {
            postBanner("You must be an active member to schedule meetings.", isError = true)
            return
        }
        if (subject.isBlank() || meetingLink.isBlank()) {
            postBanner("Meeting subject and link are required.", isError = true)
            return
        }

        val cleanMultiTeamIds = targetTeamIds.map { it.trim() }.filter { it.isNotBlank() && it != "all" && it != "executive" }.distinct()
        val cleanInvitedUids = invitedMemberUids.map { it.trim() }.filter { it.isNotBlank() }.distinct()

        if (!isAdmin) {
            if (scope == "all_teams" || scope == "multi_team") {
                postBanner("Only Admin and Owner can schedule meetings across all or multiple teams.", isError = true)
                return
            }
            if (scope == "specific_team") {
                if (membership == null || !membership.canScheduleMeetingForTeam(targetTeamId)) {
                    postBanner("You can only schedule team meetings for teams where you hold Head/Core authority.", isError = true)
                    return
                }
            } else if (scope == "individual") {
                if (!isCoreOrHead) {
                    postBanner("Only Admin, Core, or Team Heads can schedule direct individual meetings.", isError = true)
                    return
                }
                if (cleanInvitedUids.isEmpty()) {
                    postBanner("Select at least one member to invite.", isError = true)
                    return
                }
            }
        } else {
            if (scope == "multi_team" && cleanMultiTeamIds.isEmpty()) {
                postBanner("Select at least one team or switch to Individual invitees.", isError = true)
                return
            }
            if (scope == "individual" && cleanInvitedUids.isEmpty()) {
                postBanner("Select at least one member to invite.", isError = true)
                return
            }
        }

        val actorName = (membership?.displayName ?: _userAccount.value?.displayName ?: "Owner").ifBlank { "Owner" }
        val allMembers = memberships.value
        val adminUids = allMembers.filter { it.isAdminOrOwner() }.map { it.uid }
        val resolvedInvitedNames = if (invitedMemberNames.size == cleanInvitedUids.size && invitedMemberNames.isNotEmpty()) {
            invitedMemberNames
        } else {
            cleanInvitedUids.map { uid ->
                allMembers.firstOrNull { it.uid == uid }?.displayName?.ifBlank { "Member" } ?: "Member"
            }
        }

        val effectiveTeams = when (scope) {
            "multi_team" -> cleanMultiTeamIds
            "specific_team" -> listOf(targetTeamId).filter { it.isNotBlank() && it != "all" }
            else -> emptyList()
        }
        val recipients = when (scope) {
            "all_teams" -> allMembers
            "multi_team" -> allMembers.filter { m -> effectiveTeams.any { m.belongsToTeam(it) } || m.uid in cleanInvitedUids }
            "individual" -> allMembers.filter { it.uid in cleanInvitedUids }
            else -> allMembers.filter { it.belongsToTeam(targetTeamId) || it.uid in cleanInvitedUids }
        }.distinctBy { it.uid }

        val organizerTeamFallback = membership?.headTeamIds()?.firstOrNull()
            ?: membership?.allTeamIds()?.firstOrNull()
            ?: "executive"

        viewModelScope.launch {
            val res = repository.scheduleMeeting(
                workspaceId = ws.id,
                subject = subject,
                description = description,
                platform = platform,
                meetingLink = meetingLink,
                scheduledAtEpochMs = scheduledAtEpochMs,
                organizerName = actorName,
                scope = scope,
                targetTeamId = when (scope) {
                    "all_teams" -> "all"
                    "multi_team" -> "multi"
                    "individual" -> "individual"
                    else -> targetTeamId
                },
                targetTeamName = when (scope) {
                    "all_teams" -> "All Teams"
                    "multi_team" -> targetTeamNames.joinToString(", ").ifBlank { "Multiple Teams" }
                    "individual" -> resolvedInvitedNames.joinToString(", ").ifBlank { "Selected Members" }
                    else -> targetTeamName
                },
                recipients = allMembers,
                workspaceAdminUids = adminUids,
                targetTeamIds = cleanMultiTeamIds,
                targetTeamNames = targetTeamNames,
                invitedMemberUids = cleanInvitedUids,
                invitedMemberNames = resolvedInvitedNames,
                organizerTeamIdFallback = organizerTeamFallback
            )
            if (res.isFailure) {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to schedule meeting.", isError = true)
                return@launch
            }
            val teamsLabel = when (scope) {
                "all_teams" -> "All Teams"
                "multi_team" -> targetTeamNames.joinToString(", ").ifBlank { "Multiple Teams" }
                "individual" -> resolvedInvitedNames.joinToString(", ").ifBlank { "Selected Members" }
                else -> targetTeamName
            }
            val extraInviteSuffix = if (scope != "individual" && resolvedInvitedNames.isNotEmpty()) {
                " + ${resolvedInvitedNames.size} invited"
            } else ""
            postBanner("Meeting '$subject' scheduled for $teamsLabel$extraInviteSuffix.")

            val recipientEmails = recipients
                .filter { it.canReceiveNotificationsAndEmails() }
                .map { it.email }
                .filter { it.contains("@") }
                .distinct()
            val formattedTime = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                .format(Date(scheduledAtEpochMs))

            viewModelScope.launch {
                runCatching {
                    val aiDraft = withTimeoutOrNull(12_000L) {
                        geminiDrafter.draftMeetingInviteEmail(
                            workspaceName = ws.displayName,
                            subjectTitle = subject,
                            description = description,
                            platformLabel = platform.label,
                            meetingLink = meetingLink,
                            dateTimeFormatted = formattedTime,
                            organizerName = actorName,
                            participatingTeamsLabel = "$teamsLabel$extraInviteSuffix"
                        )
                    }
                    val mailSubject = aiDraft?.getOrNull()?.subject ?: "Meeting Invite: $subject ($formattedTime)"
                    val mailBody = aiDraft?.getOrNull()?.body ?: """
                        Meeting: $subject
                        Organizer: $actorName
                        Participants: $teamsLabel$extraInviteSuffix
                        Platform: ${platform.label}
                        Date & Time: $formattedTime
                        Join Link: $meetingLink
                    """.trimIndent()

                    val delivery = if (recipientEmails.isNotEmpty()) {
                        smtpMailer.sendEmail(recipientEmails, mailSubject, mailBody)
                    } else {
                        SmtpDeliveryResult.Unconfigured("No member emails found for $teamsLabel.")
                    }
                    repository.recordEmailOutbox(
                        workspaceId = ws.id,
                        recipientEmails = recipientEmails,
                        subject = mailSubject,
                        body = mailBody,
                        category = "meeting",
                        deliveryStatus = if (delivery is SmtpDeliveryResult.Sent) "sent" else "preview_only"
                    )
                }
            }
        }
    }

    fun submitMeetingRequest(
        subject: String,
        description: String,
        platform: MeetingPlatform,
        meetingLink: String,
        scheduledAtEpochMs: Long,
        teamId: String,
        teamName: String,
        invitedMemberUids: List<String> = emptyList(),
        invitedMemberNames: List<String> = emptyList()
    ) {
        val membership = myMembership.value
        val canRequest = isAdminOrOwner.value ||
            (membership != null && membership.belongsToTeam(teamId) &&
                membership.roleInTeam(teamId) in listOf(MemberRole.LEADER, MemberRole.TEAM_HEAD, MemberRole.CORE))
        if (!canRequest || membership == null) {
            postBanner("Only Team Leaders of $teamName can request meetings for $teamName.", isError = true)
            return
        }
        if (subject.isBlank() || meetingLink.isBlank()) {
            postBanner("Subject and meeting link are required.", isError = true)
            return
        }
        val actorName = (membership.displayName.ifBlank { _userAccount.value?.displayName ?: "Team Leader" })
        val approvers = memberships.value
        val cleanInvitedUids = invitedMemberUids.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val cleanInvitedNames = if (invitedMemberNames.size == cleanInvitedUids.size && invitedMemberNames.isNotEmpty()) {
            invitedMemberNames
        } else {
            cleanInvitedUids.map { uid ->
                approvers.firstOrNull { it.uid == uid }?.displayName?.ifBlank { "Member" } ?: "Member"
            }
        }
        viewModelScope.launch {
            val res = repository.submitMeetingRequest(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                teamId = teamId,
                teamName = teamName,
                subject = subject,
                description = description,
                platform = platform,
                meetingLink = meetingLink,
                scheduledAtEpochMs = scheduledAtEpochMs,
                requestedByName = actorName,
                approvers = approvers,
                invitedMemberUids = cleanInvitedUids,
                invitedMemberNames = cleanInvitedNames
            )
            if (res.isSuccess) {
                postBanner("Meeting request '$subject' sent to Team Head & Admin.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to submit meeting request.", isError = true)
            }
        }
    }

    fun resolveMeetingRequest(request: MeetingRequest, approve: Boolean) {
        val membership = myMembership.value
        val isAllowed = isAdminOrOwner.value ||
            membership?.isHeadOfTeam(request.teamId) == true
        if (!isAllowed) {
            postBanner("Only Admins or the Team Head of ${request.teamName} can review this meeting request.", isError = true)
            return
        }
        val reviewerName = (membership?.displayName ?: _userAccount.value?.displayName ?: "Reviewer").ifBlank { "Reviewer" }
        val allMembers = memberships.value
        val adminUids = allMembers.filter { it.isAdminOrOwner() }.map { it.uid }
        viewModelScope.launch {
            val res = repository.resolveMeetingRequest(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                request = request,
                approve = approve,
                reviewerName = reviewerName,
                recipients = allMembers,
                workspaceAdminUids = adminUids
            )
            if (res.isSuccess) {
                postBanner(
                    if (approve) "Approved & scheduled '${request.subject}' for ${request.teamName}."
                    else "Declined meeting request '${request.subject}'."
                )
                val formattedTime = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                    .format(Date(request.scheduledAtEpochMs))
                if (approve) {
                    val targetEmails = allMembers
                        .filter { it.canReceiveNotificationsAndEmails() && (it.belongsToTeam(request.teamId) || it.uid == request.requestedByUid || it.isAdminOrOwner()) }
                        .map { it.email }
                        .filter { it.contains("@") }
                        .distinct()
                    dispatchBackgroundEmail(
                        workspaceId = WorkspaceId.AERM_MAIN.id,
                        recipients = targetEmails,
                        subject = "Meeting Approved: ${request.subject} ($formattedTime)",
                        body = """
                            A meeting has been approved and scheduled in AERM:
                            - Subject: ${request.subject}
                            - Department: ${request.teamName}
                            - Requested by: ${request.requestedByName.ifBlank { "Leader" }}
                            - Approved by: $reviewerName
                            - Date & Time: $formattedTime
                            - Platform: ${MeetingPlatform.fromKey(request.platform).label}
                            - Join Link: ${request.meetingLink}
                        """.trimIndent(),
                        category = "meeting"
                    )
                } else {
                    val requesterEmail = allMembers.firstOrNull { it.uid == request.requestedByUid }?.email.orEmpty()
                    if (requesterEmail.contains("@")) {
                        dispatchBackgroundEmail(
                            workspaceId = WorkspaceId.AERM_MAIN.id,
                            recipients = listOf(requesterEmail),
                            subject = "Meeting Request Declined: ${request.subject}",
                            body = "Hello ${request.requestedByName.ifBlank { "Member" }},\n\nYour meeting request '${request.subject}' (${request.teamName}) was declined by $reviewerName.",
                            category = "meeting"
                        )
                    }
                }
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not process meeting request.", isError = true)
            }
        }
    }

    fun deleteMeeting(meeting: WorkspaceMeeting) {
        val canDelete = hasAdminAccess() || meeting.organizerUid == currentUserId
        if (!canDelete) {
            postBanner("Only Admins or the organizer can delete this meeting.", isError = true)
            return
        }
        val actorName = (myMembership.value?.displayName ?: _userAccount.value?.displayName ?: "Admin")
            .ifBlank { "Admin" }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.softDeleteMeeting(ws.id, meeting.id, actorName)
            if (res.isSuccess) {
                postBanner("Deleted meeting '${meeting.subject}'. Moved to Deleted tab.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to delete meeting.", isError = true)
            }
        }
    }

    fun deleteMeetingRequest(request: MeetingRequest) {
        val membership = myMembership.value
        val canDelete = hasAdminAccess() ||
            request.requestedByUid == currentUserId ||
            membership?.isHeadOfTeam(request.teamId) == true
        if (!canDelete) {
            postBanner("Only Admins, the Team Head, or the requester can delete this meeting request.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.deleteMeetingRequest(ws.id, request.id)
            if (res.isSuccess) {
                postBanner("Deleted meeting request '${request.subject}'.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to delete meeting request.", isError = true)
            }
        }
    }

    fun submitMeetingMomAndComplete(
        meeting: WorkspaceMeeting,
        momSummary: String,
        momFileUri: Uri?,
        onComplete: (String?) -> Unit = {}
    ) {
        val canComplete = hasAdminAccess() || meeting.organizerUid == currentUserId
        if (!canComplete) {
            val err = "Only the meeting organizer (or Admin/Owner) can submit MOM and mark it completed."
            postBanner(err, isError = true)
            onComplete(err)
            return
        }
        if (momSummary.isBlank() && momFileUri == null) {
            val err = "Attach a MOM file or enter MOM notes before marking completed."
            postBanner(err, isError = true)
            onComplete(err)
            return
        }
        val actorName = (myMembership.value?.displayName ?: _userAccount.value?.displayName ?: "Organizer")
            .ifBlank { "Organizer" }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            var fileName = ""
            var mimeType = ""
            var sizeBytes = 0L
            var dataChunks: List<String> = emptyList()
            if (momFileUri != null) {
                val preparedRes = driveUploader.prepareChunkedMomAttachment(momFileUri)
                if (preparedRes.isFailure) {
                    val err = preparedRes.exceptionOrNull()?.localizedMessage
                        ?: "Could not attach selected MOM file."
                    postBanner(err, isError = true)
                    onComplete(err)
                    return@launch
                }
                val prepared = preparedRes.getOrThrow()
                fileName = prepared.fileName
                mimeType = prepared.mimeType
                sizeBytes = prepared.sizeBytes
                dataChunks = prepared.base64Chunks
            }
            val res = repository.submitMeetingMomAndComplete(
                workspaceId = ws.id,
                meeting = meeting,
                momSummary = momSummary,
                momFileName = fileName,
                momMimeType = mimeType,
                momSizeBytes = sizeBytes,
                momBase64Chunks = dataChunks,
                submittedByName = actorName
            )
            if (res.isSuccess) {
                postBanner("MOM submitted! '${meeting.subject}' marked Completed.")
                onComplete(null)
            } else {
                val err = res.exceptionOrNull()?.localizedMessage ?: "Could not submit MOM."
                postBanner(err, isError = true)
                onComplete(err)
            }
        }
    }

    fun openMeetingMomAttachment(meeting: WorkspaceMeeting, onReadyToOpen: (File, String) -> Unit) {
        viewModelScope.launch {
            val res = repository.getMeetingMomAttachment(meeting.workspaceId, meeting.id)
            val attachment = res.getOrNull()
            if (attachment == null || attachment.base64Chunks.isEmpty()) {
                postBanner(
                    res.exceptionOrNull()?.localizedMessage ?: "MOM attachment is unavailable.",
                    isError = true
                )
                return@launch
            }
            val fileRes = driveUploader.writeChunkedAttachmentToCache(
                "mom_${meeting.id}",
                attachment.fileName.ifBlank { meeting.momFileName },
                attachment.base64Chunks
            )
            if (fileRes.isSuccess) {
                onReadyToOpen(fileRes.getOrThrow(), attachment.mimeType.ifBlank { meeting.momMimeType })
            } else {
                postBanner("Could not open MOM file.", isError = true)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Admin, Team Structure, Multi-Team, Maintenance Mode, Password & Backup
    // -------------------------------------------------------------------------
    fun createMemberSlot(
        rawMemberId: String,
        teamId: String,
        teamName: String,
        role: MemberRole,
        designation: String,
        isTechMember: Boolean,
        assignedEmail: String,
        onSuccess: () -> Unit = {}
    ) {
        val ws = _activeWorkspaceId.value
        val isAdmin = hasAdminAccess()
        val isCore = myMembership.value?.isCore() == true
        if (!isAdmin && !isCore) {
            postBanner("Only Admin or Core can invite new members directly.", isError = true)
            return
        }
        if (!isAdmin && (role == MemberRole.ADMIN || role == MemberRole.OWNER || role == MemberRole.CORE)) {
            postBanner("Core can only invite Member, Team Leader, or Team Head roles.", isError = true)
            return
        }
        if (teamId.isBlank() || teamId == "executive") {
            postBanner("Create and select a team first before inviting a member.", isError = true)
            return
        }
        val cleanEmail = assignedEmail.trim()
        if (!CryptoUtils.isValidFlexibleMemberId(rawMemberId)) {
            postBanner("ID may contain letters, numbers, and hyphens only (2–40 chars).", isError = true)
            return
        }
        if (cleanEmail.isNotBlank() && (!cleanEmail.contains("@") || cleanEmail.length < 5)) {
            postBanner("Enter a valid email address for the member.", isError = true)
            return
        }
        val effectiveDesignation = designation.trim().ifBlank { role.label }
        val appShareUrl = BuildConfig.APP_SHARE_URL.ifBlank {
            "https://ais-pre-lcgwoemocbd4qyfhgttyvr-416878915196.asia-east1.run.app"
        }

        viewModelScope.launch {
            val res = repository.createMemberSlot(
                workspaceId = ws.id,
                rawMemberId = rawMemberId,
                teamId = teamId,
                teamName = teamName,
                role = role,
                designation = effectiveDesignation,
                isTechMember = isTechMember,
                assignedEmail = cleanEmail
            )
            if (res.isFailure) {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not invite member.", isError = true)
                return@launch
            }
            val createdSlot = res.getOrThrow()
            onSuccess()

            if (cleanEmail.contains("@")) {
                postBanner("Invited '${createdSlot.memberIdDisplay}' ($teamName • $effectiveDesignation) for $cleanEmail.")
                viewModelScope.launch {
                    runCatching {
                        dispatchSlotInviteEmail(
                            workspace = ws,
                            recipientEmail = cleanEmail,
                            slot = createdSlot,
                            roleLabel = role.label,
                            appShareUrl = appShareUrl,
                            isResend = false
                        )
                    }
                }
            } else {
                postBanner("Saved ID '${createdSlot.memberIdDisplay}' ($teamName • $effectiveDesignation). Share it with your teammate to join.")
            }
        }
    }

    fun addExistingMemberToTeam(
        targetMember: WorkspaceMembership,
        teamId: String,
        teamRole: MemberRole = MemberRole.MEMBER,
        onSuccess: () -> Unit = {}
    ) {
        if (!hasAdminAccess()) {
            postBanner("Only Admins can assign members to additional teams.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = repository.addExistingMemberToTeam(WorkspaceId.AERM_MAIN.id, targetMember.uid, teamId, teamRole)
            if (res.isSuccess) {
                onSuccess()
                val roleLabel = if (targetMember.roleEnum().isOrgWide()) targetMember.roleEnum().label else teamRole.label
                val teamNameLabel = workspaceMeta.value?.teams()?.firstOrNull { it.id == teamId }?.name ?: teamId
                val actorName = (myMembership.value?.displayName ?: _userAccount.value?.displayName ?: "Admin").ifBlank { "Admin" }
                postBanner("Added ${targetMember.displayName} (${targetMember.memberIdDisplay}) to team as $roleLabel.")
                if (targetMember.canReceiveNotificationsAndEmails() && targetMember.email.contains("@")) {
                    dispatchBackgroundEmail(
                        workspaceId = WorkspaceId.AERM_MAIN.id,
                        recipients = listOf(targetMember.email),
                        subject = "AERM Team Allotment: Added to $teamNameLabel",
                        body = """
                            Hello ${targetMember.displayName},

                            $actorName allotted you to a new department in AERM:
                            - Department / Team: $teamNameLabel
                            - Role: $roleLabel
                            - AERM ID: ${targetMember.memberIdDisplay}

                            Open AERM to view your updated team tasks, meetings, and notices.
                        """.trimIndent(),
                        category = "team_update"
                    )
                }
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to add member to team.", isError = true)
            }
        }
    }

    fun removeMemberFromTeam(targetMember: WorkspaceMembership, teamId: String) {
        if (!hasAdminAccess()) {
            postBanner("Only Admins can remove a member from a team.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = repository.removeMemberFromTeam(WorkspaceId.AERM_MAIN.id, targetMember.uid, teamId)
            if (res.isSuccess) {
                postBanner("Updated team assignments for ${targetMember.displayName}.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not update team assignments.", isError = true)
            }
        }
    }

    fun resendMemberInvite(slot: MemberSlot) {
        val cleanEmail = slot.assignedEmail?.trim().orEmpty()
        if (!cleanEmail.contains("@")) {
            postBanner("No email was set for ${slot.memberIdDisplay}. Use Share Details to send the invite link.", isError = true)
            return
        }
        val ws = WorkspaceId.AERM_MAIN
        val appShareUrl = BuildConfig.APP_SHARE_URL.ifBlank {
            "https://ais-pre-lcgwoemocbd4qyfhgttyvr-416878915196.asia-east1.run.app"
        }
        val roleLabel = MemberRole.fromKey(slot.role).label
        viewModelScope.launch {
            dispatchSlotInviteEmail(
                workspace = ws,
                recipientEmail = cleanEmail,
                slot = slot,
                roleLabel = roleLabel,
                appShareUrl = appShareUrl,
                isResend = true
            )
        }
    }

    fun buildInviteShareText(slot: MemberSlot): String {
        val appShareUrl = BuildConfig.APP_SHARE_URL.ifBlank {
            "https://ais-pre-lcgwoemocbd4qyfhgttyvr-416878915196.asia-east1.run.app"
        }
        return buildString {
            appendLine("AERM Invitation")
            slot.assignedEmail?.takeIf { it.isNotBlank() }?.let {
                appendLine("Email: $it")
            }
            appendLine("AERM ID: ${slot.memberIdDisplay}")
            appendLine("Designation: ${slot.designation}")
            appendLine("Team: ${slot.teamName}")
            appendLine("Role: ${MemberRole.fromKey(slot.role).label}")
            appendLine()
            appendLine("Open App: $appShareUrl")
            append("Sign in with Google, enter your Email & AERM ID (${slot.memberIdDisplay}), complete your details, and set your password.")
        }
    }

    private fun dispatchBackgroundEmail(
        workspaceId: String,
        recipients: List<String>,
        subject: String,
        body: String,
        category: String
    ) {
        val cleanEmails = recipients
            .map { it.trim().lowercase() }
            .filter { it.contains("@") }
            .distinct()
        if (cleanEmails.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                val delivery = smtpMailer.sendEmail(cleanEmails, subject, body)
                val statusStr = when (delivery) {
                    is SmtpDeliveryResult.Sent -> "sent"
                    is SmtpDeliveryResult.Unconfigured -> "preview_only"
                    is SmtpDeliveryResult.Failed -> "failed"
                }
                repository.recordEmailOutbox(
                    workspaceId = workspaceId,
                    recipientEmails = cleanEmails,
                    subject = subject,
                    body = body,
                    category = category,
                    deliveryStatus = statusStr,
                    errorDetail = (delivery as? SmtpDeliveryResult.Failed)?.error
                        ?: (delivery as? SmtpDeliveryResult.Unconfigured)?.reason
                )
            }
        }
    }

    private suspend fun dispatchSlotInviteEmail(
        workspace: WorkspaceId,
        recipientEmail: String,
        slot: MemberSlot,
        roleLabel: String,
        appShareUrl: String,
        isResend: Boolean
    ) {
        val attributionBlock = when {
            slot.requestedByName.isNotBlank() && slot.approvedByName.isNotBlank() ->
                "- Requested by: ${slot.requestedByName}\n- Approved by: ${slot.approvedByName}"
            slot.createdByName.isNotBlank() ->
                "- Added by: ${slot.createdByName}"
            else -> ""
        }
        val aiInvite = withTimeoutOrNull(4_000L) {
            geminiDrafter.draftSlotInviteEmail(
                workspaceName = workspace.displayName,
                recipientEmail = recipientEmail,
                memberIdDisplay = slot.memberIdDisplay,
                designation = slot.designation,
                teamName = slot.teamName,
                roleLabel = roleLabel,
                appLink = appShareUrl
            )
        }
        val subject = aiInvite?.getOrNull()?.subject
            ?: "AERM Invitation: Your ID (${slot.memberIdDisplay}) & Designation"
        val baseBody = aiInvite?.getOrNull()?.body
            ?: """
            Welcome to AERM,

            Your profile has been pre-assigned in AERM:
            - Email: $recipientEmail
            - AERM ID: ${slot.memberIdDisplay}
            - Designation: ${slot.designation}
            - Team: ${slot.teamName}
            - Role: $roleLabel

            App Link:
            $appShareUrl

            Open the app, sign in with Google ($recipientEmail), enter your Email & AERM ID (${slot.memberIdDisplay}), complete your details, and set your password.
            """.trimIndent()
        val body = if (attributionBlock.isNotBlank()) "$baseBody\n\nApproval & Invite Details:\n$attributionBlock" else baseBody

        val delivery = smtpMailer.sendEmail(listOf(recipientEmail), subject, body)
        val statusStr = when (delivery) {
            is SmtpDeliveryResult.Sent -> "sent"
            is SmtpDeliveryResult.Unconfigured -> "preview_only"
            is SmtpDeliveryResult.Failed -> "failed"
        }
        repository.recordEmailOutbox(
            workspaceId = workspace.id,
            recipientEmails = listOf(recipientEmail),
            subject = subject,
            body = body,
            category = "invite",
            deliveryStatus = statusStr,
            errorDetail = (delivery as? SmtpDeliveryResult.Failed)?.error
                ?: (delivery as? SmtpDeliveryResult.Unconfigured)?.reason
                ?: aiInvite?.exceptionOrNull()?.localizedMessage
        )
        val actionWord = if (isResend) "Resent" else "Invited '${slot.memberIdDisplay}' (${slot.designation}) &"
        val bannerText = when (delivery) {
            is SmtpDeliveryResult.Sent ->
                if (isResend) "Re-sent invite email to $recipientEmail."
                else "Invited '${slot.memberIdDisplay}' (${slot.designation}) and sent email to $recipientEmail."
            is SmtpDeliveryResult.Unconfigured ->
                "$actionWord saved invite in Outbox for $recipientEmail (configure SMTP_EMAIL & SMTP_APP_PASSWORD on Vercel backend for live email)."
            is SmtpDeliveryResult.Failed ->
                "Invite for '${slot.memberIdDisplay}' saved to Outbox, but email failed (${delivery.error})."
        }
        postBanner(bannerText)
    }

    fun promoteMember(targetUid: String, newRole: MemberRole, isTechMember: Boolean) {
        if (!hasAdminAccess()) {
            postBanner("Only Admins can edit member roles.", isError = true)
            return
        }
        if (!hasOwnerAccess() && targetUid == currentUserId) {
            postBanner("You cannot change your own role.", isError = true)
            return
        }
        if (newRole == MemberRole.OWNER) {
            postBanner("Owner role is locked exclusively to ${AermRepository.DESIGNATED_OWNER_EMAIL}.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.promoteMemberRole(ws.id, targetUid, newRole, isTechMember)
            if (res.isSuccess) {
                postBanner("Updated member role to ${newRole.label}.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to update role.", isError = true)
            }
        }
    }

    fun updateMemberAccountStatus(targetUid: String, newStatus: AccountStatus) {
        if (!hasAdminAccess()) {
            postBanner("Only Admins or the Owner can change member account status.", isError = true)
            return
        }
        val isOwner = hasOwnerAccess()
        if (!isOwner && newStatus == AccountStatus.SUSPENDED) {
            postBanner("Only the Organization Owner can suspend accounts.", isError = true)
            return
        }
        val targetMember = memberships.value.firstOrNull { it.uid == targetUid }
        if (!isOwner && targetMember?.isSuspendedAccount() == true) {
            postBanner("Only the Organization Owner can reactivate a suspended account.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.updateMemberAccountStatus(ws.id, targetUid, newStatus)
            if (res.isSuccess) {
                val targetName = targetMember?.displayName?.ifBlank { "Member" } ?: "Member"
                val detail = when (newStatus) {
                    AccountStatus.ACTIVE -> "$targetName is now Active (full app access restored)."
                    AccountStatus.INACTIVE -> "$targetName is now Inactive (app locked; still receives alerts & emails)."
                    AccountStatus.SUSPENDED -> "$targetName is now Suspended (no access, no alerts, no emails)."
                }
                postBanner(detail)
                val actorName = (myMembership.value?.displayName ?: _userAccount.value?.displayName ?: "Admin").ifBlank { "Admin" }
                if (newStatus != AccountStatus.SUSPENDED && targetMember != null && targetMember.email.contains("@")) {
                    val statusVerb = if (newStatus == AccountStatus.ACTIVE) "Activated" else "Marked Inactive"
                    dispatchBackgroundEmail(
                        workspaceId = ws.id,
                        recipients = listOf(targetMember.email),
                        subject = "AERM Account Status Updated: $statusVerb",
                        body = "Hello $targetName,\n\nYour AERM account status has been updated to ${newStatus.label} by $actorName.\n$detail",
                        category = "account_status"
                    )
                }
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to update account status.", isError = true)
            }
        }
    }

    fun addTeam(teamName: String, onSuccess: () -> Unit = {}) {
        if (!hasAdminAccess()) {
            postBanner("Only Admins can add departments or teams.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.addTeamToWorkspace(ws.id, teamName)
            if (res.isSuccess) {
                onSuccess()
                postBanner("Created team '${teamName.trim()}' in AERM.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to add team.", isError = true)
            }
        }
    }

    fun deleteTeam(teamId: String, teamName: String) {
        if (!hasAdminAccess()) {
            postBanner("Only Admins can delete departments or teams.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.deleteTeamFromWorkspace(ws.id, teamId)
            if (res.isSuccess) {
                postBanner("Removed team '$teamName' from AERM.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to delete team.", isError = true)
            }
        }
    }

    fun deleteMember(member: WorkspaceMembership) {
        if (!hasAdminAccess()) {
            postBanner("Only Admins can remove members.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.deleteMemberFromWorkspace(
                workspaceId = ws.id,
                targetUid = member.uid,
                memberIdNormalized = member.memberIdNormalized
            )
            if (res.isSuccess) {
                postBanner("Removed ${member.displayName} (${member.memberIdDisplay}) from AERM.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to delete member.", isError = true)
            }
        }
    }

    fun deleteMemberSlot(slot: MemberSlot) {
        val canDelete = hasAdminAccess() || (myMembership.value?.isCore() == true && slot.createdByUid == currentUserId)
        if (!canDelete) {
            postBanner("You do not have permission to cancel this invite.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.deleteMemberSlot(ws.id, slot.memberIdNormalized)
            if (res.isSuccess) {
                postBanner("Deleted provisioned ID '${slot.memberIdDisplay}'.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to delete ID slot.", isError = true)
            }
        }
    }

    fun saveDepartmentInfo(
        teamId: String,
        teamName: String,
        description: String,
        guidelines: String,
        onSuccess: () -> Unit = {}
    ) {
        val membership = myMembership.value
        val canManage = hasAdminAccess() || membership?.isHeadOfTeam(teamId) == true
        if (!canManage) {
            postBanner("Only Admins or the Head of $teamName can update department settings.", isError = true)
            return
        }
        val actorName = (membership?.displayName ?: _userAccount.value?.displayName ?: "Admin").ifBlank { "Admin" }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.upsertDepartmentInfo(
                workspaceId = ws.id,
                teamId = teamId,
                teamName = teamName,
                description = description,
                guidelines = guidelines,
                updatedByName = actorName
            )
            if (res.isSuccess) {
                onSuccess()
                postBanner("Saved $teamName guidelines.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to save department details.", isError = true)
            }
        }
    }

    fun submitMemberJoinRequest(
        teamId: String,
        teamName: String,
        rawMemberId: String,
        assignedEmail: String,
        designation: String,
        requestedRole: MemberRole,
        onSuccess: () -> Unit = {}
    ) {
        val membership = myMembership.value
        val isAdmin = hasAdminAccess()
        if (!isAdmin && membership?.isHeadOfTeam(teamId) != true) {
            postBanner("Team Heads can request members only for teams they lead ($teamName denied).", isError = true)
            return
        }
        val actorName = (membership?.displayName ?: _userAccount.value?.displayName ?: "Department Head").ifBlank { "Department Head" }
        val ws = _activeWorkspaceId.value
        val adminMembers = memberships.value.filter { it.isAdminOrOwner() }
        viewModelScope.launch {
            val res = repository.submitMemberJoinRequest(
                workspaceId = ws.id,
                teamId = teamId,
                teamName = teamName,
                rawMemberId = rawMemberId,
                assignedEmail = assignedEmail,
                designation = designation,
                requestedRole = requestedRole,
                requestedByName = actorName,
                adminMembers = adminMembers
            )
            if (res.isSuccess) {
                onSuccess()
                postBanner("Submitted member request for $teamName to Admin for approval.")
                val adminEmails = adminMembers
                    .filter { it.canReceiveNotificationsAndEmails() && it.email.contains("@") }
                    .map { it.email }
                    .distinct()
                dispatchBackgroundEmail(
                    workspaceId = ws.id,
                    recipients = adminEmails,
                    subject = "New Member Request ($teamName): $rawMemberId",
                    body = """
                        A new member join request has been submitted in AERM:
                        - Requested by: $actorName
                        - Candidate Email: $assignedEmail
                        - AERM ID: $rawMemberId
                        - Department: $teamName
                        - Role: ${requestedRole.label}
                        - Designation: ${designation.ifBlank { requestedRole.label }}

                        Open AERM Admin Console to approve or decline this request.
                    """.trimIndent(),
                    category = "member_request"
                )
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not submit member request.", isError = true)
            }
        }
    }

    fun resolveMemberJoinRequest(request: MemberJoinRequest, approve: Boolean) {
        if (!hasAdminAccess()) {
            postBanner("Only Admins can approve or reject member requests.", isError = true)
            return
        }
        val ws = WorkspaceId.AERM_MAIN
        val appShareUrl = BuildConfig.APP_SHARE_URL.ifBlank {
            "https://ais-pre-lcgwoemocbd4qyfhgttyvr-416878915196.asia-east1.run.app"
        }
        val reviewerName = (myMembership.value?.displayName ?: _userAccount.value?.displayName ?: "Admin")
            .ifBlank { "Admin" }
        val allMembersSnapshot = memberships.value
        viewModelScope.launch {
            val res = repository.resolveMemberJoinRequest(ws.id, request, approve, reviewerName = reviewerName)
            if (res.isFailure) {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not process member request.", isError = true)
                return@launch
            }
            val slot = res.getOrNull()
            postBanner(
                if (approve) "Approved invite for ${request.memberIdDisplay} (Requested by ${request.requestedByName.ifBlank { "Team Head" }})."
                else "Declined member request for ${request.memberIdDisplay}."
            )
            if (approve && slot != null && !slot.assignedEmail.isNullOrBlank()) {
                viewModelScope.launch {
                    runCatching {
                        dispatchSlotInviteEmail(
                            workspace = ws,
                            recipientEmail = slot.assignedEmail,
                            slot = slot,
                            roleLabel = MemberRole.fromKey(slot.role).label,
                            appShareUrl = appShareUrl,
                            isResend = false
                        )
                    }
                }
            }
            val requesterEmail = allMembersSnapshot.firstOrNull { it.uid == request.requestedByUid }?.email.orEmpty()
            if (requesterEmail.contains("@")) {
                val reqStatus = if (approve) "Approved" else "Declined"
                dispatchBackgroundEmail(
                    workspaceId = ws.id,
                    recipients = listOf(requesterEmail),
                    subject = "Member Request $reqStatus: ${request.memberIdDisplay}",
                    body = """
                        Hello ${request.requestedByName.ifBlank { "Department Head" }},

                        Your member request for ${request.assignedEmail} (ID: ${request.memberIdDisplay}, ${request.teamName}) has been $reqStatus.
                        - Requested by: ${request.requestedByName.ifBlank { "Department Head" }}
                        - $reqStatus by: $reviewerName
                    """.trimIndent(),
                    category = "member_request"
                )
            }
        }
    }

    fun deleteMemberJoinRequest(request: MemberJoinRequest) {
        val canDelete = hasAdminAccess() || request.requestedByUid == currentUserId
        if (!canDelete) {
            postBanner("Only Admins or the requester can delete this member request.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = repository.deleteMemberJoinRequest(WorkspaceId.AERM_MAIN.id, request.id)
            if (res.isSuccess) {
                postBanner("Deleted member request for ${request.memberIdDisplay}.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not delete member request.", isError = true)
            }
        }
    }

    fun markAttendance(
        targetUid: String,
        targetName: String,
        teamId: String,
        teamName: String,
        dateKey: String,
        status: AttendanceStatus,
        note: String
    ) {
        val role = effectiveRole.value
        val membership = myMembership.value
        val allowed = when {
            role in listOf(MemberRole.OWNER, MemberRole.ADMIN, MemberRole.CORE) -> true
            membership?.canManageTasksInTeam(teamId) == true -> true
            else -> targetUid == currentUserId && (membership == null || teamId == "executive" || membership.belongsToTeam(teamId))
        }
        if (!allowed) {
            postBanner("You can mark attendance only within your authorized scope.", isError = true)
            return
        }
        val actorName = (membership?.displayName ?: _userAccount.value?.displayName ?: "Member").ifBlank { "Member" }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.markAttendance(
                workspaceId = ws.id,
                targetUid = targetUid,
                targetName = targetName,
                teamId = teamId,
                teamName = teamName,
                dateKey = dateKey,
                status = status,
                note = note,
                markedByName = actorName
            )
            if (res.isSuccess) {
                postBanner("Marked $targetName as ${status.label} ($dateKey).")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to record attendance.", isError = true)
            }
        }
    }

    fun submitLeaveRequest(
        startDateKey: String,
        endDateKey: String,
        reason: String,
        onComplete: (String?) -> Unit = {}
    ) {
        val cleanStart = startDateKey.trim()
        val cleanEnd = endDateKey.trim().ifBlank { cleanStart }
        if (cleanStart.length < 8 || cleanEnd < cleanStart) {
            val err = "End date must be on or after the start date."
            postBanner(err, isError = true)
            onComplete(err)
            return
        }
        val membership = myMembership.value
        val actorName = (membership?.displayName ?: _userAccount.value?.displayName ?: "Member").ifBlank { "Member" }
        val teamId = membership?.allTeamIds()?.firstOrNull() ?: "executive"
        val teamName = membership?.allTeamNames()?.firstOrNull() ?: "Organization"
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.submitLeaveRequest(
                workspaceId = ws.id,
                displayName = actorName,
                teamId = teamId,
                teamName = teamName,
                startDateKey = cleanStart,
                endDateKey = cleanEnd,
                reason = reason
            )
            if (res.isSuccess) {
                postBanner("Leave request sent to Admin & Owner for approval.")
                onComplete(null)
            } else {
                val err = res.exceptionOrNull()?.localizedMessage ?: "Could not submit leave request."
                postBanner(err, isError = true)
                onComplete(err)
            }
        }
    }

    fun resolveLeaveRequest(request: LeaveRequest, approve: Boolean) {
        if (!hasAdminAccess()) {
            postBanner("Access denied: Only Admin or Owner can approve or decline leave requests.", isError = true)
            return
        }
        val reviewerName = (myMembership.value?.displayName ?: _userAccount.value?.displayName ?: "Admin").ifBlank { "Admin" }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.resolveLeaveRequest(
                workspaceId = ws.id,
                request = request,
                approve = approve,
                reviewerName = reviewerName
            )
            if (res.isSuccess) {
                if (_directlyFetchedLeave.value?.id == request.id) _directlyFetchedLeave.value = null
                postBanner(
                    if (approve) "Approved leave for ${request.displayName} (${request.dateRangeLabel()})."
                    else "Declined leave request for ${request.displayName}."
                )
                val applicantEmail = memberships.value.firstOrNull { it.uid == request.uid }?.email.orEmpty()
                if (applicantEmail.contains("@")) {
                    val statusWord = if (approve) "Approved" else "Declined"
                    dispatchBackgroundEmail(
                        workspaceId = ws.id,
                        recipients = listOf(applicantEmail),
                        subject = "Leave Request $statusWord (${request.dateRangeLabel()})",
                        body = "Hello ${request.displayName},\n\nYour leave request for ${request.dateRangeLabel()} has been $statusWord by $reviewerName.",
                        category = "leave"
                    )
                }
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not update leave request.", isError = true)
            }
        }
    }

    fun cancelLeaveRequest(requestId: String) {
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.cancelLeaveRequest(ws.id, requestId)
            if (res.isSuccess) {
                if (_directlyFetchedLeave.value?.id == requestId) _directlyFetchedLeave.value = null
                postBanner("Leave request removed.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not remove leave request.", isError = true)
            }
        }
    }

    fun cancelApprovedLeave(request: LeaveRequest) {
        if (!hasAdminAccess()) {
            postBanner("Access denied: Only Owner or Admin can cancel an approved leave.", isError = true)
            return
        }
        val actorName = (myMembership.value?.displayName ?: _userAccount.value?.displayName ?: "Admin")
            .ifBlank { "Admin" }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.cancelApprovedLeaveRequest(
                workspaceId = ws.id,
                request = request,
                cancellerName = actorName
            )
            if (res.isSuccess) {
                if (_directlyFetchedLeave.value?.id == request.id) _directlyFetchedLeave.value = null
                postBanner("Cancelled approved leave for ${request.displayName}.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not cancel approved leave.", isError = true)
            }
        }
    }

    fun postAnnouncement(
        title: String,
        body: String,
        scope: String,
        targetTeamId: String,
        targetTeamName: String,
        attachmentUri: Uri? = null,
        isPriorityNotice: Boolean = false,
        targetMemberUids: List<String> = emptyList(),
        targetMemberNames: List<String> = emptyList()
    ) {
        val role = effectiveRole.value
        val membership = myMembership.value
        val canAll = role in listOf(MemberRole.OWNER, MemberRole.ADMIN, MemberRole.CORE)
        val isHeadOfTarget = membership?.isHeadOfTeam(targetTeamId) == true
        val headTeams = membership?.headTeamIds().orEmpty()
        if (!canAll && headTeams.isEmpty()) {
            postBanner("Only Admin, Core, or a Team Head can post announcements or notices.", isError = true)
            return
        }
        val effectiveScope = when {
            canAll -> scope
            isPriorityNotice && scope == "individual" -> "individual"
            else -> "specific_team"
        }
        if (!canAll && effectiveScope == "specific_team" && !isHeadOfTarget) {
            postBanner("You can post team updates only in departments where you are Team Head.", isError = true)
            return
        }
        if (effectiveScope == "individual" && targetMemberUids.isEmpty()) {
            postBanner("Select at least one member for an individual priority notice.", isError = true)
            return
        }
        val effectiveTeamId = targetTeamId
        val effectiveTeamName = targetTeamName
        if (title.isBlank() || body.isBlank()) {
            postBanner("Title and message are required.", isError = true)
            return
        }
        val actorName = (membership?.displayName ?: _userAccount.value?.displayName ?: "Admin").ifBlank { "Admin" }
        val ws = _activeWorkspaceId.value
        val allMembers = memberships.value
        viewModelScope.launch {
            var fileName = ""
            var mimeType = ""
            var sizeBytes = 0L
            var dataBase64 = ""
            if (attachmentUri != null) {
                val preparedRes = driveUploader.prepareInlineAttachment(attachmentUri)
                if (preparedRes.isFailure) {
                    postBanner(
                        preparedRes.exceptionOrNull()?.localizedMessage
                            ?: "Could not attach selected file (max 700 KB).",
                        isError = true
                    )
                    return@launch
                }
                val prepared = preparedRes.getOrThrow()
                fileName = prepared.fileName
                mimeType = prepared.mimeType
                sizeBytes = prepared.sizeBytes
                dataBase64 = prepared.base64
            }

            val res = repository.createAnnouncement(
                workspaceId = ws.id,
                title = title,
                body = body,
                scope = effectiveScope,
                targetTeamId = effectiveTeamId,
                targetTeamName = effectiveTeamName,
                authorName = actorName,
                authorRole = role,
                recipients = allMembers,
                isPriorityNotice = isPriorityNotice,
                targetMemberUids = targetMemberUids,
                targetMemberNames = targetMemberNames,
                attachmentFileName = fileName,
                attachmentMimeType = mimeType,
                attachmentSizeBytes = sizeBytes,
                attachmentBase64 = dataBase64
            )
            if (res.isSuccess) {
                val suffix = if (fileName.isNotBlank()) " with attachment '$fileName'" else ""
                val audienceLabel = when (effectiveScope) {
                    "all_teams" -> "All Members"
                    "individual" -> "${targetMemberUids.size} selected member(s)"
                    else -> effectiveTeamName
                }
                val label = if (isPriorityNotice) "priority notice" else "announcement"
                postBanner("Published $label$suffix to $audienceLabel.")
                val targetEmails = allMembers
                    .filter { member ->
                        member.canReceiveNotificationsAndEmails() && member.email.contains("@") && when (effectiveScope) {
                            "all_teams" -> true
                            "individual" -> targetMemberUids.contains(member.uid)
                            else -> member.belongsToTeam(effectiveTeamId) || member.isAdminOrOwner()
                        }
                    }
                    .map { it.email }
                    .distinct()
                val prefix = if (isPriorityNotice) "PRIORITY NOTICE" else "AERM Announcement"
                dispatchBackgroundEmail(
                    workspaceId = ws.id,
                    recipients = targetEmails,
                    subject = "$prefix: $title",
                    body = """
                        $title

                        $body

                        Posted by: $actorName (${role.label})
                        Audience: $audienceLabel
                    """.trimIndent(),
                    category = if (isPriorityNotice) "notice" else "announcement"
                )
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to publish.", isError = true)
            }
        }
    }

    fun acknowledgePriorityNotice(notice: WorkspaceAnnouncement) {
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            repository.acknowledgePriorityNotice(ws.id, notice.id)
            // Also mark any matching workspace notification read cleanly
            val notifs = (notificationsUiState.value as? UiState.Success)?.data.orEmpty()
            notifs.filter { !it.isRead && it.type == "notice" && it.referenceId == notice.id }
                .forEach { repository.markNotificationRead(ws.id, it.id) }
        }
    }

    fun openAnnouncementAttachment(announcement: WorkspaceAnnouncement, onReadyToOpen: (File, String) -> Unit) {
        viewModelScope.launch {
            val res = repository.getAnnouncementAttachment(announcement.workspaceId, announcement.id)
            val attachment = res.getOrNull()
            if (attachment == null || attachment.dataBase64.isBlank()) {
                postBanner(
                    res.exceptionOrNull()?.localizedMessage ?: "Announcement attachment is unavailable.",
                    isError = true
                )
                return@launch
            }
            val fileRes = driveUploader.writeAttachmentToCache(
                "ann_${announcement.id}",
                attachment.fileName.ifBlank { announcement.fileName },
                attachment.dataBase64
            )
            if (fileRes.isSuccess) {
                onReadyToOpen(fileRes.getOrThrow(), attachment.mimeType.ifBlank { announcement.mimeType })
            } else {
                postBanner("Could not open announcement attachment.", isError = true)
            }
        }
    }

    fun deleteAnnouncement(announcement: WorkspaceAnnouncement) {
        val canDelete = hasAdminAccess() || announcement.authorUid == currentUserId
        if (!canDelete) {
            postBanner("Only Admins or the author can delete this announcement.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.deleteAnnouncement(ws.id, announcement.id, hasInlineAttachment = announcement.hasInlineAttachment)
            if (res.isSuccess) {
                postBanner("Deleted announcement '${announcement.title}'.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to delete announcement.", isError = true)
            }
        }
    }

    fun toggleMaintenanceMode(enabled: Boolean, message: String) {
        if (!hasOwnerAccess() && !canControlMaintenanceMode.value) {
            postBanner("Access denied: Only Tech Team members (and Owner) can toggle Maintenance Mode.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = repository.toggleMaintenanceMode(
                enabled = enabled,
                message = message.ifBlank { "AERM is undergoing scheduled maintenance. Please check back shortly." }
            )
            if (res.isSuccess) {
                postBanner(if (enabled) "Maintenance Mode ENABLED." else "Maintenance Mode DISABLED.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Only Tech Team members (and Owner) can toggle Maintenance Mode.", isError = true)
            }
        }
    }

    fun savePushApiBaseUrl(url: String) {
        if (!hasOwnerAccess() && myMembership.value?.isAdminOrOwner() != true) {
            postBanner("Access denied: Only Owner and Admins can configure the Push API / Web App URL.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = repository.updatePushApiBaseUrl(url)
            if (res.isSuccess) {
                postBanner("Instant Push & iOS Web App URL saved! All Android devices will now dispatch live FCM pushes.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not save Push API URL.", isError = true)
            }
        }
    }

    fun saveOtaReleaseConfig(
        otaManifestUrl: String,
        latestVersionName: String,
        latestVersionCode: Long,
        minSupportedVersionCode: Long,
        mandatoryUpdate: Boolean,
        releaseNotes: String,
        apkDownloadUrl: String,
        apkSha256: String,
        sendUpdateEmail: Boolean = true
    ) {
        if (!hasOwnerAccess() && myMembership.value?.isAdminOrOwner() != true) {
            postBanner("Access denied: Only Owner and Admins can publish OTA app updates.", isError = true)
            return
        }
        if (_isPublishingOta.value) return
        viewModelScope.launch {
            _isPublishingOta.value = true
            try {
                val resolvedApkUrl = if (apkDownloadUrl.isNotBlank()) {
                    OtaUpdateManager.resolveDirectApkDownloadUrl(apkDownloadUrl)
                } else {
                    ""
                }
                val res = repository.updateOtaConfig(
                    otaManifestUrl = otaManifestUrl,
                    latestVersionName = latestVersionName,
                    latestVersionCode = latestVersionCode,
                    minSupportedVersionCode = minSupportedVersionCode,
                    mandatoryUpdate = mandatoryUpdate,
                    releaseNotes = releaseNotes,
                    apkDownloadUrl = resolvedApkUrl,
                    apkSha256 = apkSha256
                )
                if (res.isSuccess) {
                    recheckForUpdates()
                    val cleanUrl = resolvedApkUrl.trim()
                    val versionLabel = latestVersionName.trim()
                        .takeIf { it.isNotBlank() }
                        ?.let { if (it.startsWith("v", ignoreCase = true)) it else "v$it" }
                        ?: "v$latestVersionCode"

                    if (cleanUrl.isNotBlank()) {
                        val ws = _activeWorkspaceId.value
                        val memberUids = memberships.value.map { it.uid }.filter { it.isNotBlank() }.distinct()
                        repository.broadcastAppUpdateNotifications(
                            workspaceId = ws.id,
                            recipientUids = memberUids,
                            versionLabel = versionLabel,
                            apkDownloadUrl = cleanUrl,
                            versionCode = latestVersionCode
                        )
                    }

                    if (sendUpdateEmail && cleanUrl.isNotBlank()) {
                        val emailSummary = dispatchOtaUpdateEmails(
                            versionLabel = versionLabel,
                            versionCode = latestVersionCode,
                            apkDownloadUrl = cleanUrl,
                            releaseNotes = releaseNotes
                        )
                        postBanner("OTA $versionLabel published (direct APK auto-download)! $emailSummary")
                    } else {
                        postBanner("Saved OTA update settings with direct APK auto-download link.")
                    }
                } else {
                    postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not save OTA settings.", isError = true)
                }
            } finally {
                _isPublishingOta.value = false
            }
        }
    }

    fun sendOtaUpdateEmailNow(
        latestVersionName: String,
        latestVersionCode: Long,
        apkDownloadUrl: String,
        releaseNotes: String
    ) {
        if (!hasOwnerAccess() && myMembership.value?.isAdminOrOwner() != true) {
            postBanner("Access denied: Only Owner and Admins can send update emails.", isError = true)
            return
        }
        val cleanUrl = apkDownloadUrl.trim()
        if (cleanUrl.isBlank()) {
            postBanner("Please enter the Google Drive / APK download link first.", isError = true)
            return
        }
        if (_isPublishingOta.value) return
        viewModelScope.launch {
            _isPublishingOta.value = true
            try {
                val versionLabel = latestVersionName.trim()
                    .takeIf { it.isNotBlank() }
                    ?.let { if (it.startsWith("v", ignoreCase = true)) it else "v$it" }
                    ?: "v$latestVersionCode"
                val summary = dispatchOtaUpdateEmails(
                    versionLabel = versionLabel,
                    versionCode = latestVersionCode,
                    apkDownloadUrl = cleanUrl,
                    releaseNotes = releaseNotes
                )
                postBanner(summary)
            } finally {
                _isPublishingOta.value = false
            }
        }
    }

    fun buildOtaUpdateEmailDraft(
        latestVersionName: String,
        latestVersionCode: Long,
        apkDownloadUrl: String,
        releaseNotes: String
    ): Triple<List<String>, String, String> {
        val actorName = myMembership.value?.displayName?.takeIf { it.isNotBlank() }
            ?: userAccount.value?.displayName?.takeIf { it.isNotBlank() }
            ?: "AERM Admin"

        val allEmails = buildList {
            memberships.value
                .filter { it.canReceiveNotificationsAndEmails() }
                .forEach { m ->
                    val e = m.email.trim()
                    if (e.contains("@")) add(e)
                }
            val ownerEmail = systemConfig.value?.ownerEmail?.trim().orEmpty()
            if (ownerEmail.contains("@")) add(ownerEmail)
        }.distinctBy { it.lowercase() }

        val cleanVer = latestVersionName.trim().removePrefix("v").removePrefix("V")
        val versionLabel = if (cleanVer.isNotBlank()) "v$cleanVer" else "v$latestVersionCode"

        val cleanUrl = apkDownloadUrl.trim()
        val normalizedUrl = if (cleanUrl.startsWith("http://", true) || cleanUrl.startsWith("https://", true)) {
            cleanUrl
        } else if (cleanUrl.isNotBlank()) {
            "https://$cleanUrl"
        } else {
            ""
        }

        val formattedNotes = releaseNotes
            .lines()
            .map { it.trim().removePrefix("-").removePrefix("•").trim() }
            .filter { it.isNotBlank() }
            .joinToString("\n") { "- $it" }
            .ifBlank { "- Performance improvements and latest AERM AMS features" }

        val subject = "AERM AMS Update Available ($versionLabel) - Please Update the App"
        val body = """
            Hello AERM Team,

            A new update for the AERM AMS app ($versionLabel, Build $latestVersionCode) is now available.
            Please update the app right away to continue using AERM smoothly.

            Download & Update Link (Google Drive / APK):
            $normalizedUrl

            What's New in $versionLabel:
            $formattedNotes

            How to update safely:
            1. Tap the download link above to download the latest AERM AMS APK.
            2. Open the downloaded file and tap "Update" (do not uninstall your existing app).

            Published by: $actorName
            AERM Management System
        """.trimIndent()

        return Triple(allEmails, subject, body)
    }

    private suspend fun dispatchOtaUpdateEmails(
        versionLabel: String,
        versionCode: Long,
        apkDownloadUrl: String,
        releaseNotes: String
    ): String {
        val ws = _activeWorkspaceId.value
        val (allEmails, subject, body) = buildOtaUpdateEmailDraft(
            latestVersionName = versionLabel,
            latestVersionCode = versionCode,
            apkDownloadUrl = apkDownloadUrl,
            releaseNotes = releaseNotes
        )

        if (allEmails.isEmpty()) {
            return "No member email addresses found."
        }

        var sentCount = 0
        var previewCount = 0
        var failedCount = 0
        var lastError: String? = null

        allEmails.chunked(20).forEach { batch ->
            val delivery = smtpMailer.sendEmail(batch, subject, body)
            val statusStr = when (delivery) {
                is SmtpDeliveryResult.Sent -> {
                    sentCount += batch.size
                    "sent"
                }
                is SmtpDeliveryResult.Unconfigured -> {
                    previewCount += batch.size
                    lastError = delivery.reason
                    "preview_only"
                }
                is SmtpDeliveryResult.Failed -> {
                    failedCount += batch.size
                    lastError = delivery.error
                    "failed"
                }
            }
            repository.recordEmailOutbox(
                workspaceId = ws.id,
                recipientEmails = batch,
                subject = subject,
                body = body,
                category = "app_update",
                deliveryStatus = statusStr,
                errorDetail = lastError
            )
        }

        return when {
            sentCount > 0 && failedCount == 0 -> "Update email sent to $sentCount members with download link."
            sentCount > 0 -> "Update email sent to $sentCount members ($failedCount failed)."
            previewCount > 0 -> "Saved to Outbox for $previewCount members (configure server SMTP_EMAIL & SMTP_APP_PASSWORD on Vercel backend to send live emails)."
            else -> "Email delivery failed: ${lastError ?: "SMTP error"}."
        }
    }

    fun markNotificationRead(notificationId: String) {
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            repository.markNotificationRead(ws.id, notificationId)
        }
    }

    fun deleteNotification(notificationId: String) {
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.deleteNotification(ws.id, notificationId)
            if (res.isFailure) {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not remove alert.", isError = true)
            }
        }
    }

    fun clearNotifications(onlyRead: Boolean) {
        val current = (notificationsUiState.value as? UiState.Success)?.data ?: return
        val ids = if (onlyRead) current.filter { it.isRead }.map { it.id } else current.map { it.id }
        if (ids.isEmpty()) {
            postBanner(if (onlyRead) "No read alerts to clear." else "No alerts to clear.")
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.clearNotifications(ws.id, ids)
            if (res.isSuccess) {
                postBanner(if (onlyRead) "Cleared ${ids.size} read alert(s)." else "Cleared all ${ids.size} alert(s).")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not clear alerts.", isError = true)
            }
        }
    }

    fun deleteOutboxRecord(emailId: String) {
        viewModelScope.launch {
            val res = repository.deleteEmailOutboxRecord(emailId)
            if (res.isFailure) {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not delete outbox item.", isError = true)
            }
        }
    }

    fun updatePasswordDirectly(
        newPassword: String,
        confirmPassword: String,
        onSuccess: () -> Unit = {}
    ) {
        val cleanNew = newPassword.trim()
        val cleanConfirm = confirmPassword.trim()
        if (cleanNew.length < 6) {
            postBanner("New password must be at least 6 characters.", isError = true)
            return
        }
        if (cleanNew != cleanConfirm) {
            postBanner("New password and confirm password do not match.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        val email = (myMembership.value?.email ?: userEmail).trim()
        val name = (myMembership.value?.displayName ?: _userAccount.value?.displayName ?: "Member").ifBlank { "Member" }
        viewModelScope.launch {
            val updated = repository.updateWorkspacePasscode(currentUserId, cleanNew)
            if (updated.isFailure) {
                postBanner(updated.exceptionOrNull()?.localizedMessage ?: "Password update failed.", isError = true)
                return@launch
            }
            onSuccess()
            postBanner("Password updated across AERM.")
            if (email.contains("@")) {
                viewModelScope.launch {
                    runCatching {
                        val aiConfirm = withTimeoutOrNull(12_000L) {
                            geminiDrafter.draftPasswordResetConfirmationEmail(ws.displayName, name)
                        }
                        val subject = aiConfirm?.getOrNull()?.subject ?: "${ws.displayName} Password Updated"
                        val body = aiConfirm?.getOrNull()?.body
                            ?: "Hello $name,\n\nYour AERM password has been updated successfully. You can continue using Email & Password or Login with ID."
                        val delivery = smtpMailer.sendEmail(listOf(email), subject, body)
                        repository.recordEmailOutbox(
                            workspaceId = ws.id,
                            recipientEmails = listOf(email),
                            subject = subject,
                            body = body,
                            category = "password_reset",
                            deliveryStatus = if (delivery is SmtpDeliveryResult.Sent) "sent" else "preview_only"
                        )
                    }
                }
            }
        }
    }

    fun polishTextWithGemini(
        kind: String,
        titleHint: String,
        draftText: String,
        onPolished: (String) -> Unit
    ) {
        if (_isAiPolishing.value) return
        if (draftText.isBlank() && titleHint.isBlank()) {
            postBanner("Enter a brief note or title first so Gemini AI can polish it.", isError = true)
            return
        }
        viewModelScope.launch {
            _isAiPolishing.value = true
            try {
                val res = geminiDrafter.polishContentWithGemini(
                    kind = kind,
                    titleHint = titleHint,
                    draftText = draftText
                )
                if (res.isSuccess) {
                    onPolished(res.getOrThrow())
                } else {
                    postBanner(
                        res.exceptionOrNull()?.localizedMessage ?: "Gemini AI could not polish text right now.",
                        isError = true
                    )
                }
            } finally {
                _isAiPolishing.value = false
            }
        }
    }

    fun exportWorkspaceBackup() {
        val ws = _activeWorkspaceId.value
        val membership = myMembership.value
        val adminActive = isGlobalOwner.value || membership?.isAdminOrOwner() == true
        if (!adminActive) {
            postBanner("Only Admins and Owners can export full workspace backups.", isError = true)
            return
        }
        if (_isExportingBackup.value || _isRestoringBackup.value) return
        viewModelScope.launch {
            _isExportingBackup.value = true
            _backupProgressLabel.value = "Starting read-only full backup..."
            try {
                val res = repository.exportFullWorkspaceBackup(
                    workspaceId = ws.id,
                    callerUid = currentUserId,
                    onProgress = { label -> _backupProgressLabel.value = label }
                )
                if (res.isSuccess) {
                    val export = res.getOrThrow()
                    _backupExportResult.value = export
                    postBanner(
                        "Full backup ready: ${export.summary.totalDocuments} records & ${export.summary.uploadedFileReferencesCount} file links."
                    )
                } else {
                    postBanner(res.exceptionOrNull()?.localizedMessage ?: "Backup export failed.", isError = true)
                }
            } finally {
                _isExportingBackup.value = false
                _backupProgressLabel.value = null
            }
        }
    }

    fun saveBackupToUri(context: Context, destinationUri: Uri) {
        val export = _backupExportResult.value ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                        out.write(export.jsonText.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("Could not open destination file for writing.")
                }
            }
            if (res.isSuccess) {
                postBanner("Backup file saved safely to your device.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not save backup file.", isError = true)
            }
        }
    }

    fun prepareBackupShareFile(context: Context, onReady: (File) -> Unit) {
        val export = _backupExportResult.value ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                AermBackupManager.writeBackupToCacheFile(context, export.fileName, export.jsonText)
            }
            if (res.isSuccess) {
                onReady(res.getOrThrow())
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not prepare backup file for sharing.", isError = true)
            }
        }
    }

    fun prepareRestoreFromUri(context: Context, sourceUri: Uri) {
        val membership = myMembership.value
        val adminActive = isGlobalOwner.value || membership?.isAdminOrOwner() == true
        if (!adminActive) {
            postBanner("Only Admins and Owners can restore workspace backups.", isError = true)
            return
        }
        if (_isExportingBackup.value || _isRestoringBackup.value) return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    var fileName = "AERM_Backup.json"
                    context.contentResolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) {
                                val resolved = cursor.getString(idx)
                                if (!resolved.isNullOrBlank()) fileName = resolved
                            }
                        }
                    }
                    val rawText = context.contentResolver.openInputStream(sourceUri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Could not read selected backup file.")
                    AermBackupManager.inspectBackupJson(fileName, rawText).getOrThrow()
                }
            }
            if (res.isSuccess) {
                _backupRestorePreview.value = res.getOrThrow()
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Invalid backup JSON file.", isError = true)
            }
        }
    }

    fun confirmNonDestructiveRestore() {
        val preview = _backupRestorePreview.value ?: return
        val ws = _activeWorkspaceId.value
        val membership = myMembership.value
        val adminActive = isGlobalOwner.value || membership?.isAdminOrOwner() == true
        if (!adminActive) {
            postBanner("Only Admins and Owners can restore workspace backups.", isError = true)
            return
        }
        if (_isRestoringBackup.value) return
        viewModelScope.launch {
            _isRestoringBackup.value = true
            _backupProgressLabel.value = "Verifying existing records (non-destructive)..."
            try {
                val res = repository.restoreFullWorkspaceBackupNonDestructive(
                    workspaceId = ws.id,
                    rawJson = preview.rawJson,
                    onProgress = { label -> _backupProgressLabel.value = label }
                )
                if (res.isSuccess) {
                    val report = res.getOrThrow()
                    _backupRestorePreview.value = null
                    _backupRestoreReport.value = report
                    postBanner(
                        "Restore complete: ${report.restoredCount} missing restored, ${report.skippedExistingCount} existing untouched."
                    )
                } else {
                    postBanner(res.exceptionOrNull()?.localizedMessage ?: "Backup restore failed.", isError = true)
                }
            } finally {
                _isRestoringBackup.value = false
                _backupProgressLabel.value = null
            }
        }
    }

    // -------------------------------------------------------------------------
    // Profile, Team Rename, Member/Slot Edit & Content Edit Actions
    // -------------------------------------------------------------------------
    fun updateMyProfile(
        fullName: String,
        phoneNumber: String,
        aadhaarNumber: String,
        dateOfBirth: String? = null,
        pendingAvatarUri: Uri?,
        clearAvatar: Boolean,
        designation: String? = null,
        onDone: () -> Unit = {}
    ) {
        val cleanName = fullName.trim()
        val cleanPhone = phoneNumber.filter { it.isDigit() }
        val cleanAadhaar = aadhaarNumber.filter { it.isDigit() }
        val cleanDob = dateOfBirth?.trim()?.take(20)
        val cleanDesignation = if (hasAdminAccess()) designation?.trim()?.take(100) else null
        if (cleanName.isBlank()) {
            postBanner("Full name cannot be blank.", isError = true)
            return
        }
        if (cleanPhone.isNotEmpty() && cleanPhone.length !in 6..10) {
            postBanner("Phone number must be 6–10 digits (or leave empty).", isError = true)
            return
        }
        if (cleanAadhaar.length > 12) {
            postBanner("Aadhaar number cannot exceed 12 digits.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            _isUpdatingProfile.value = true
            try {
                val photoPayload: String? = when {
                    pendingAvatarUri != null -> {
                        val avatarRes = driveUploader.prepareAvatarBase64(pendingAvatarUri)
                        if (avatarRes.isFailure) {
                            postBanner(
                                avatarRes.exceptionOrNull()?.localizedMessage
                                    ?: "Could not process selected profile image.",
                                isError = true
                            )
                            return@launch
                        }
                        avatarRes.getOrThrow()
                    }
                    clearAvatar -> ""
                    else -> null
                }

                val res = repository.updateMyProfile(
                    workspaceId = ws.id,
                    fullName = cleanName,
                    phoneNumber = cleanPhone,
                    aadhaarNumber = cleanAadhaar,
                    dateOfBirth = cleanDob,
                    photoBase64 = photoPayload,
                    designation = cleanDesignation
                )
                if (res.isSuccess) {
                    refreshUserAccount()
                    loadPrivatePii(ws)
                    onDone()
                    postBanner("Profile updated successfully.")
                } else {
                    postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to update profile.", isError = true)
                }
            } finally {
                _isUpdatingProfile.value = false
            }
        }
    }

    fun renameTeam(teamId: String, newName: String, onSuccess: () -> Unit = {}) {
        if (!hasAdminAccess()) {
            postBanner("Only Admins or the Owner can rename teams.", isError = true)
            return
        }
        val cleanName = newName.trim()
        if (cleanName.length < 2) {
            postBanner("Team name must be at least 2 characters.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.renameTeamInWorkspace(ws.id, teamId, cleanName)
            if (res.isSuccess) {
                onSuccess()
                postBanner("Renamed team to '$cleanName'.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to rename team.", isError = true)
            }
        }
    }

    fun updateMemberByAdmin(
        targetUid: String,
        displayName: String,
        rawMemberId: String,
        designation: String,
        role: MemberRole,
        isTechMember: Boolean,
        teamIds: List<String>,
        teamRoles: Map<String, MemberRole> = emptyMap(),
        onSuccess: () -> Unit = {},
        onComplete: (String?) -> Unit = {}
    ) {
        if (!hasAdminAccess()) {
            val err = "Access denied: Only Admin or Owner can edit member details or roles."
            postBanner(err, isError = true)
            onComplete(err)
            return
        }
        if (displayName.trim().isBlank()) {
            val err = "Member name is required."
            postBanner(err, isError = true)
            onComplete(err)
            return
        }
        if (!CryptoUtils.isValidFlexibleMemberId(rawMemberId)) {
            val err = "AERM ID must be 2–40 chars (letters, numbers, hyphens)."
            postBanner(err, isError = true)
            onComplete(err)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.updateMemberByAdmin(
                workspaceId = ws.id,
                targetUid = targetUid,
                displayName = displayName,
                rawMemberId = rawMemberId,
                designation = designation,
                role = role,
                isTechMember = isTechMember,
                teamIds = teamIds,
                teamRoles = teamRoles
            )
            if (res.isSuccess) {
                if (targetUid == currentUserId) {
                    refreshUserAccount()
                    refreshProfileData()
                }
                onSuccess()
                onComplete(null)
                postBanner("Saved changes for '${displayName.trim()}'.")
            } else {
                val err = res.exceptionOrNull()?.localizedMessage ?: "Could not update member."
                postBanner(err, isError = true)
                onComplete(err)
            }
        }
    }

    fun updateMemberSlot(
        slot: MemberSlot,
        newRawMemberId: String,
        teamId: String,
        role: MemberRole,
        designation: String,
        isTechMember: Boolean,
        assignedEmail: String,
        onSuccess: () -> Unit = {}
    ) {
        val isAdmin = hasAdminAccess()
        val isCore = myMembership.value?.isCore() == true
        if (!isAdmin && !(isCore && slot.createdByUid == currentUserId)) {
            postBanner("You do not have permission to edit this pending invite.", isError = true)
            return
        }
        if (!isAdmin && role in listOf(MemberRole.CORE, MemberRole.ADMIN, MemberRole.OWNER)) {
            postBanner("Core can only assign Member, Team Leader, or Team Head roles.", isError = true)
            return
        }
        if (!CryptoUtils.isValidFlexibleMemberId(newRawMemberId)) {
            postBanner("AERM ID must be 2–40 chars (letters, numbers, hyphens).", isError = true)
            return
        }
        val cleanEmail = assignedEmail.trim()
        if (cleanEmail.isNotBlank() && (!cleanEmail.contains("@") || cleanEmail.length < 5)) {
            postBanner("Enter a valid email address or leave blank.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.updateMemberSlot(
                workspaceId = ws.id,
                oldNormalizedId = slot.memberIdNormalized,
                newRawMemberId = newRawMemberId,
                teamId = teamId,
                role = role,
                designation = designation,
                isTechMember = isTechMember,
                assignedEmail = cleanEmail.ifBlank { null }
            )
            if (res.isSuccess) {
                onSuccess()
                postBanner("Updated pending invite '${newRawMemberId.trim()}'.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to update pending invite.", isError = true)
            }
        }
    }

    fun updateTask(
        task: WorkspaceTask,
        title: String,
        description: String,
        teamId: String,
        teamName: String,
        assigneeUids: List<String>,
        deadlineEpochMs: Long,
        requiredHours: Long,
        checkpoints: List<String>,
        onSuccess: () -> Unit = {}
    ) {
        val isAdmin = hasAdminAccess()
        val membership = myMembership.value
        val canManage = isAdmin || membership?.canManageTasksInTeam(task.teamId) == true
        if (!canManage) {
            postBanner("You do not have permission to edit tasks in ${task.teamName}.", isError = true)
            return
        }
        if (title.isBlank()) {
            postBanner("Task title cannot be blank.", isError = true)
            return
        }
        // Only Admin/Owner may reassign a task to another department per Firestore rules
        val effectiveTeamId = if (isAdmin) teamId else task.teamId
        val effectiveTeamName = if (isAdmin) teamName else task.teamName
        val allMembers = memberships.value
        val teamMembers = allMembers.filter { it.belongsToTeam(effectiveTeamId) }.distinctBy { it.uid }
        val adminUids = allMembers.filter { it.isAdminOrOwner() }.map { it.uid }
        val viewers = (task.allowedViewerUids + teamMembers.map { it.uid } + adminUids + currentUserId).distinct()
        val chosenAssignees = assigneeUids.distinct()
        val chosenNames = chosenAssignees.map { uid ->
            allMembers.firstOrNull { it.uid == uid }?.displayName ?: "Member"
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.updateTask(
                workspaceId = ws.id,
                task = task,
                title = title,
                description = description,
                teamId = effectiveTeamId,
                teamName = effectiveTeamName,
                assigneeUids = chosenAssignees,
                assigneeNames = chosenNames,
                allowedViewerUids = viewers,
                deadlineEpochMs = deadlineEpochMs,
                requiredHours = requiredHours,
                checkpointTitles = checkpoints
            )
            if (res.isSuccess) {
                onSuccess()
                postBanner("Saved changes to '${title.trim()}'.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not save task changes.", isError = true)
            }
        }
    }

    fun updateFeedPost(
        post: FeedPost,
        newCaption: String,
        newLinkedTaskId: String?,
        onSuccess: () -> Unit = {}
    ) {
        val canEdit = hasAdminAccess() || post.authorUid == currentUserId
        if (!canEdit) {
            postBanner("Only the author or an Admin can edit this post.", isError = true)
            return
        }
        if (newCaption.isBlank()) {
            postBanner("Post caption cannot be empty.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.updateFeedPost(ws.id, post.id, newCaption, newLinkedTaskId)
            if (res.isSuccess) {
                onSuccess()
                postBanner("Updated Live Stream post.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Could not update post.", isError = true)
            }
        }
    }

    fun deleteFeedPost(post: FeedPost) {
        val canDelete = hasAdminAccess() || post.authorUid == currentUserId
        if (!canDelete) {
            postBanner("Only the author or an Admin can delete this post.", isError = true)
            return
        }
        val ws = _activeWorkspaceId.value
        val isInline = post.driveWebUrl.startsWith("aerm://attachment/")
        viewModelScope.launch {
            val res = repository.deleteFeedPost(ws.id, post.id, isInline)
            if (res.isSuccess) {
                postBanner("Deleted post '${post.fileName}'.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to delete post.", isError = true)
            }
        }
    }

    fun updateMeeting(
        meeting: WorkspaceMeeting,
        subject: String,
        description: String,
        platform: MeetingPlatform,
        meetingLink: String,
        scheduledAtEpochMs: Long,
        scope: String,
        targetTeamId: String,
        targetTeamName: String,
        targetTeamIds: List<String> = emptyList(),
        targetTeamNames: List<String> = emptyList(),
        invitedMemberUids: List<String> = emptyList(),
        invitedMemberNames: List<String> = emptyList(),
        onSuccess: () -> Unit = {}
    ) {
        val isAdmin = hasAdminAccess()
        val membership = myMembership.value
        val canEdit = isAdmin || meeting.organizerUid == currentUserId
        if (!canEdit) {
            postBanner("Only the organizer or an Admin can edit this meeting.", isError = true)
            return
        }
        if (subject.isBlank() || meetingLink.isBlank()) {
            postBanner("Meeting subject and link are required.", isError = true)
            return
        }
        val cleanMultiTeamIds = targetTeamIds.map { it.trim() }.filter { it.isNotBlank() && it != "all" && it != "executive" }.distinct()
        val cleanInvitedUids = invitedMemberUids.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val effectiveScope = if (isAdmin) {
            scope
        } else if (scope == "individual") {
            "individual"
        } else {
            "specific_team"
        }
        val effectiveTeamId = when (effectiveScope) {
            "all_teams" -> "all"
            "multi_team" -> "multi"
            "individual" -> "individual"
            else -> if (isAdmin) targetTeamId else meeting.targetTeamId
        }
        val effectiveTeamName = when (effectiveScope) {
            "all_teams" -> "All Teams"
            "multi_team" -> targetTeamNames.joinToString(", ").ifBlank { "Multiple Teams" }
            "individual" -> invitedMemberNames.joinToString(", ").ifBlank { "Selected Members" }
            else -> if (isAdmin) targetTeamName else meeting.targetTeamName
        }
        if (!isAdmin && effectiveScope == "specific_team" && (membership == null || !membership.canScheduleMeetingForTeam(effectiveTeamId))) {
            postBanner("You can only edit meetings for teams where you hold Head/Core authority.", isError = true)
            return
        }
        val allMembers = memberships.value
        val adminUids = allMembers.filter { it.isAdminOrOwner() }.map { it.uid }
        val resolvedInvitedNames = if (invitedMemberNames.size == cleanInvitedUids.size && invitedMemberNames.isNotEmpty()) {
            invitedMemberNames
        } else {
            cleanInvitedUids.map { uid ->
                allMembers.firstOrNull { it.uid == uid }?.displayName?.ifBlank { "Member" } ?: "Member"
            }
        }
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.updateMeeting(
                workspaceId = ws.id,
                meetingId = meeting.id,
                subject = subject,
                description = description,
                platform = platform,
                meetingLink = meetingLink,
                scheduledAtEpochMs = scheduledAtEpochMs,
                scope = effectiveScope,
                targetTeamId = effectiveTeamId,
                targetTeamName = effectiveTeamName,
                recipients = allMembers,
                workspaceAdminUids = adminUids,
                targetTeamIds = cleanMultiTeamIds,
                targetTeamNames = targetTeamNames,
                invitedMemberUids = cleanInvitedUids,
                invitedMemberNames = resolvedInvitedNames
            )
            if (res.isSuccess) {
                onSuccess()
                postBanner("Updated meeting '${subject.trim()}'.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to update meeting.", isError = true)
            }
        }
    }

    fun updateAnnouncement(
        announcement: WorkspaceAnnouncement,
        title: String,
        body: String,
        scope: String,
        targetTeamId: String,
        targetTeamName: String,
        onSuccess: () -> Unit = {}
    ) {
        // Strict author-only edit: only the person who posted the announcement can edit it
        if (announcement.authorUid != currentUserId) {
            postBanner("Only the person who posted this announcement can edit it.", isError = true)
            return
        }
        val isAdmin = hasAdminAccess()
        val role = effectiveRole.value
        val canAll = isAdmin || role == MemberRole.CORE
        if (title.isBlank() || body.isBlank()) {
            postBanner("Announcement title and body are required.", isError = true)
            return
        }
        val effectiveScope = if (canAll) scope else announcement.scope
        val effectiveTeamId = if (canAll) targetTeamId else announcement.targetTeamId
        val effectiveTeamName = if (canAll) targetTeamName else announcement.targetTeamName
        val ws = _activeWorkspaceId.value
        viewModelScope.launch {
            val res = repository.updateAnnouncement(
                workspaceId = ws.id,
                announcementId = announcement.id,
                title = title,
                body = body,
                scope = effectiveScope,
                targetTeamId = effectiveTeamId,
                targetTeamName = effectiveTeamName
            )
            if (res.isSuccess) {
                onSuccess()
                postBanner("Updated announcement '${title.trim()}'.")
            } else {
                postBanner(res.exceptionOrNull()?.localizedMessage ?: "Failed to update announcement.", isError = true)
            }
        }
    }

    private fun <T> Flow<T>.asUiState(label: String): Flow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = unwrapFirestore(error)
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing $label", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load $label"))
            }

    private fun unwrapFirestore(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private data class AccessScopeKey(
        val hasMembership: Boolean = false,
        val isOwner: Boolean = false,
        val role: MemberRole = MemberRole.MEMBER,
        val isAdminOrOwner: Boolean = false,
        val isCore: Boolean = false,
        val isTeamHead: Boolean = false,
        val isSuspended: Boolean = false,
        val allTeamIds: List<String> = emptyList(),
        val headTeamIds: List<String> = emptyList(),
        val announcementTeams: List<String> = emptyList(),
        val taskManagingTeams: List<String> = emptyList()
    )

    private data class QuadrupleLeaveKey(
        val ws: WorkspaceId,
        val hasMembership: Boolean,
        val isAdminOrOwner: Boolean,
        val refreshTick: Int
    )

    private companion object {
        const val TAG = "WorkspaceVM"
    }
}
