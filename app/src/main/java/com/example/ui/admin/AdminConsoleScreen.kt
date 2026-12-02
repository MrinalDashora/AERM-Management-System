package com.example.ui.admin

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.text.input.KeyboardType
import com.example.BuildConfig
import com.example.data.model.AccountStatus
import com.example.data.model.MemberJoinRequest
import com.example.data.model.MemberRole
import com.example.data.model.MemberSlot
import com.example.data.model.TaskStatus
import com.example.data.model.TeamDescriptor
import com.example.data.model.WorkspaceMembership
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.ManageAccounts
import com.example.ui.components.AermAvatar
import com.example.ui.components.AermIdBadge
import com.example.ui.components.AermStatusPill
import com.example.ui.components.OnLeaveBadge
import com.example.ui.components.RoleBadge
import com.example.ui.theme.LocalAermColors
import com.example.ui.workspace.UiState
import com.example.ui.workspace.WorkspaceTab
import com.example.ui.workspace.WorkspaceViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AdminConsoleSubTab(val label: String) {
    TEAMS("Teams"),
    DIRECTORY("Directory"),
    INVITES("Invites"),
    SYSTEM("System")
}

private enum class DirectorySortMode(val label: String, val shortLabel: String) {
    DEFAULT("Default Order", "Default"),
    HIERARCHY("Hierarchy (Top → Bottom)", "Hierarchy"),
    ALPHABETICAL("Alphabetical (A → Z)", "A → Z")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminConsoleScreen(
    viewModel: WorkspaceViewModel,
    onSignOut: () -> Unit = {},
    onNavigateTab: (WorkspaceTab) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val myMembership by viewModel.myMembership.collectAsStateWithLifecycle()
    val workspaceMeta by viewModel.workspaceMeta.collectAsStateWithLifecycle()
    val memberships by viewModel.memberships.collectAsStateWithLifecycle()
    val memberSlots by viewModel.memberSlots.collectAsStateWithLifecycle()
    val tasksState by viewModel.tasksUiState.collectAsStateWithLifecycle()
    val leaveRequestsState by viewModel.leaveRequestsUiState.collectAsStateWithLifecycle()
    val inspectedMemberPii by viewModel.inspectedMemberPii.collectAsStateWithLifecycle()
    val isLoadingInspectedPii by viewModel.isLoadingInspectedPii.collectAsStateWithLifecycle()
    val systemConfig by viewModel.systemConfig.collectAsStateWithLifecycle()
    val backupExportResult by viewModel.backupExportResult.collectAsStateWithLifecycle()
    val isExportingBackup by viewModel.isExportingBackup.collectAsStateWithLifecycle()
    val backupRestorePreview by viewModel.backupRestorePreview.collectAsStateWithLifecycle()
    val isRestoringBackup by viewModel.isRestoringBackup.collectAsStateWithLifecycle()
    val backupRestoreReport by viewModel.backupRestoreReport.collectAsStateWithLifecycle()
    val backupProgressLabel by viewModel.backupProgressLabel.collectAsStateWithLifecycle()
    val isPublishingOta by viewModel.isPublishingOta.collectAsStateWithLifecycle()
    val effectiveRole by viewModel.effectiveRole.collectAsStateWithLifecycle()
    val departmentInfos by viewModel.departmentInfos.collectAsStateWithLifecycle()
    val memberJoinRequests by viewModel.memberJoinRequests.collectAsStateWithLifecycle()
    val onLeaveTodayUids by viewModel.onLeaveTodayUids.collectAsStateWithLifecycle()
    val pendingAdminFocus by viewModel.pendingAdminFocus.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val aermColors = LocalAermColors.current
    val restoreBackupPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.prepareRestoreFromUri(context, uri)
        }
    }

    val isOwner by viewModel.isGlobalOwner.collectAsStateWithLifecycle()
    val canControlMaintenance by viewModel.canControlMaintenanceMode.collectAsStateWithLifecycle()
    val isAdmin = effectiveRole == MemberRole.OWNER || effectiveRole == MemberRole.ADMIN
    val isCore = effectiveRole == MemberRole.CORE
    val isHead = effectiveRole == MemberRole.TEAM_HEAD
    val ownerUid = systemConfig?.ownerUid

    val teams = remember(workspaceMeta) { workspaceMeta?.teams() ?: emptyList() }
    val allTasksList = remember(tasksState) {
        (tasksState as? UiState.Success)?.data ?: emptyList()
    }
    val allLeaveRequestsList = remember(leaveRequestsState) {
        (leaveRequestsState as? UiState.Success)?.data ?: emptyList()
    }
    val pendingTasks = remember(allTasksList) {
        allTasksList.filter { it.statusEnum() != TaskStatus.COMPLETED }
    }
    val pendingRequests = remember(memberJoinRequests) { memberJoinRequests.filter { it.status == "pending" } }
    val resolvedRequests = remember(memberJoinRequests) {
        memberJoinRequests.filter { it.status != "pending" }.take(10)
    }
    val pendingInvites = remember(memberSlots) { memberSlots.filter { it.claimedByUid.isBlank() } }

    var selectedAdminSubTab by rememberSaveable { mutableStateOf(AdminConsoleSubTab.TEAMS) }
    LaunchedEffect(pendingAdminFocus) {
        if (pendingAdminFocus != null && isAdmin) {
            selectedAdminSubTab = AdminConsoleSubTab.INVITES
        }
    }

    var newTeamName by rememberSaveable { mutableStateOf("") }
    var editingDeptTeamId by rememberSaveable { mutableStateOf<String?>(null) }
    var deptDescInput by rememberSaveable { mutableStateOf("") }
    var deptGuideInput by rememberSaveable { mutableStateOf("") }
    var teamSheetTarget by remember { mutableStateOf<TeamDescriptor?>(null) }

    var directoryQuery by rememberSaveable { mutableStateOf("") }
    var selectedRoleFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTeamFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedDesignationFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var sortModeName by rememberSaveable { mutableStateOf(DirectorySortMode.DEFAULT.name) }
    val sortMode = remember(sortModeName) {
        runCatching { DirectorySortMode.valueOf(sortModeName) }.getOrDefault(DirectorySortMode.DEFAULT)
    }
    var showFiltersPanel by rememberSaveable { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    var assignMemberUid by rememberSaveable { mutableStateOf("") }
    var assignTeamId by rememberSaveable { mutableStateOf("") }
    var assignTeamRole by rememberSaveable { mutableStateOf(MemberRole.MEMBER) }
    var assignMemberMenuExpanded by remember { mutableStateOf(false) }
    var assignTeamMenuExpanded by remember { mutableStateOf(false) }

    var newMemberId by rememberSaveable { mutableStateOf("") }
    var newMemberEmail by rememberSaveable { mutableStateOf("") }
    var newDesignation by rememberSaveable { mutableStateOf("") }
    var newTeamId by rememberSaveable { mutableStateOf("") }
    var newRole by rememberSaveable { mutableStateOf(MemberRole.MEMBER) }
    var newIsTech by rememberSaveable { mutableStateOf(false) }
    var teamMenuExpanded by remember { mutableStateOf(false) }

    // Team Head -> Request Member
    var reqEmail by rememberSaveable { mutableStateOf("") }
    var reqMemberId by rememberSaveable { mutableStateOf("") }
    var reqDesignation by rememberSaveable { mutableStateOf("") }
    var reqRole by rememberSaveable { mutableStateOf(MemberRole.MEMBER) }
    var headReqTeamId by rememberSaveable { mutableStateOf("") }
    var headReqTeamMenuExpanded by remember { mutableStateOf(false) }

    var maintenanceMessage by rememberSaveable(systemConfig?.maintenanceMessage) {
        mutableStateOf(systemConfig?.maintenanceMessage.orEmpty())
    }
    var otaManifestUrlInput by rememberSaveable(systemConfig?.otaManifestUrl) {
        mutableStateOf(systemConfig?.otaManifestUrl.orEmpty())
    }
    var otaLatestVersionNameInput by rememberSaveable(systemConfig?.latestVersionName) {
        mutableStateOf(systemConfig?.latestVersionName.orEmpty())
    }
    var otaLatestVersionCodeInput by rememberSaveable(systemConfig?.latestVersionCode) {
        mutableStateOf(
            systemConfig?.latestVersionCode?.takeIf { it > 0L }?.toString()
                ?: BuildConfig.VERSION_CODE.toString()
        )
    }
    var otaMinSupportedCodeInput by rememberSaveable(systemConfig?.minSupportedVersionCode) {
        mutableStateOf(
            systemConfig?.minSupportedVersionCode?.takeIf { it > 0L }?.toString()
                ?: BuildConfig.VERSION_CODE.toString()
        )
    }
    var otaMandatorySwitch by rememberSaveable(systemConfig?.mandatoryUpdate) {
        mutableStateOf(systemConfig?.mandatoryUpdate == true)
    }
    var otaApkDownloadUrlInput by rememberSaveable(systemConfig?.apkDownloadUrl) {
        mutableStateOf(systemConfig?.apkDownloadUrl.orEmpty())
    }
    var otaApkSha256Input by rememberSaveable(systemConfig?.apkSha256) {
        mutableStateOf(systemConfig?.apkSha256.orEmpty())
    }
    var otaReleaseNotesInput by rememberSaveable(systemConfig?.releaseNotes) {
        mutableStateOf(systemConfig?.releaseNotes.orEmpty())
    }
    var pushApiUrlInput by rememberSaveable(systemConfig?.pushApiBaseUrl) {
        mutableStateOf(systemConfig?.pushApiBaseUrl.orEmpty())
    }
    var otaSendEmailSwitch by rememberSaveable { mutableStateOf(true) }
    var editingMember by remember { mutableStateOf<WorkspaceMembership?>(null) }
    var inspectedMember by remember { mutableStateOf<WorkspaceMembership?>(null) }
    var inspectedInviteSlot by remember { mutableStateOf<MemberSlot?>(null) }
    var inspectedJoinRequest by remember { mutableStateOf<MemberJoinRequest?>(null) }
    var editingSlot by remember { mutableStateOf<MemberSlot?>(null) }
    var pendingDeleteMember by remember { mutableStateOf<WorkspaceMembership?>(null) }
    var pendingDeleteSlot by remember { mutableStateOf<MemberSlot?>(null) }
    var pendingDeleteJoinRequest by remember { mutableStateOf<MemberJoinRequest?>(null) }
    var pendingDeleteTeam by remember { mutableStateOf<TeamDescriptor?>(null) }

    val selectedInviteTeam = remember(teams, newTeamId) {
        teams.firstOrNull { it.id == newTeamId } ?: teams.firstOrNull()
    }

    LaunchedEffect(isCore, newRole) {
        if (isCore && (newRole == MemberRole.ADMIN || newRole == MemberRole.OWNER || newRole == MemberRole.CORE)) {
            newRole = MemberRole.MEMBER
            newIsTech = false
        }
    }

    val myTeamIds = remember(myMembership) { myMembership?.allTeamIds().orEmpty() }
    val myTeamDescriptors = remember(teams, myMembership) {
        val pairs = myMembership?.teamPairs().orEmpty()
        pairs.map { (tid, fallbackName) ->
            teams.firstOrNull { it.id == tid } ?: TeamDescriptor(tid, fallbackName)
        }
    }
    val filterableTeams = remember(isAdmin, teams, myTeamDescriptors) {
        if (isAdmin) teams else myTeamDescriptors
    }
    val hasActiveFilter = selectedRoleFilter != null ||
        selectedTeamFilter != null ||
        selectedDesignationFilter != null
    val hasActiveFilterOrSort = hasActiveFilter || sortMode != DirectorySortMode.DEFAULT
    val activeFilterCount = listOfNotNull(
        selectedRoleFilter,
        selectedTeamFilter,
        selectedDesignationFilter
    ).size

    // Reset team filter if it no longer exists in filterableTeams
    LaunchedEffect(filterableTeams, selectedTeamFilter) {
        if (selectedTeamFilter != null && filterableTeams.none { it.id == selectedTeamFilter }) {
            selectedTeamFilter = null
        }
    }

    // Non-admin scoping pool: unfiltered/unsorted shows ALL workspace members;
    // any active filter or sort scopes strictly to the user's own team(s) to prevent cross-team clashes.
    val isTeamScopedView = !isAdmin && hasActiveFilterOrSort && myTeamIds.isNotEmpty()
    val effectiveScopedTeamIds = remember(isAdmin, isTeamScopedView, selectedTeamFilter, myTeamIds) {
        when {
            isAdmin -> if (selectedTeamFilter != null) listOf(selectedTeamFilter!!) else emptyList()
            isTeamScopedView -> {
                if (selectedTeamFilter != null && selectedTeamFilter in myTeamIds) {
                    listOf(selectedTeamFilter!!)
                } else {
                    myTeamIds
                }
            }
            else -> emptyList()
        }
    }
    val singleActiveTeamScopeId = effectiveScopedTeamIds.singleOrNull()

    val designationPool = remember(memberships, isAdmin, myTeamIds) {
        val pool = if (isAdmin || myTeamIds.isEmpty()) memberships
        else memberships.filter { m -> myTeamIds.any { m.belongsToTeam(it) } }
        pool.map { it.designation.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedBy { it.lowercase() }
    }

    val filteredDirectory = remember(
        memberships,
        directoryQuery,
        selectedRoleFilter,
        selectedTeamFilter,
        selectedDesignationFilter,
        sortMode,
        isAdmin,
        isTeamScopedView,
        effectiveScopedTeamIds,
        ownerUid
    ) {
        // 1. Base pool: Everyone sees ALL members when no filter/sort is active;
        //    Non-admins automatically scope to their own team(s) when any filter or sort is applied.
        val scopedBase = when {
            isAdmin && selectedTeamFilter != null ->
                memberships.filter { it.belongsToTeam(selectedTeamFilter!!) }
            isTeamScopedView ->
                memberships.filter { m -> effectiveScopedTeamIds.any { m.belongsToTeam(it) } }
            else -> memberships
        }

        // 2. Role, Designation & Search filtering (per-team role aware!)
        val q = directoryQuery.trim()
        val matched = scopedBase.filter { member ->
            val matchesRole = if (selectedRoleFilter == null) {
                true
            } else if (effectiveScopedTeamIds.isNotEmpty()) {
                val relevantTeams = effectiveScopedTeamIds.filter { member.belongsToTeam(it) }
                relevantTeams.any { tid -> member.roleInTeam(tid, ownerUid).key == selectedRoleFilter }
            } else {
                if (selectedRoleFilter == MemberRole.OWNER.key) {
                    member.isDesignatedOwner(ownerUid)
                } else {
                    member.effectiveRole(ownerUid).key == selectedRoleFilter ||
                        member.resolvedTeamRoleMap(ownerUid).values.any { it.key == selectedRoleFilter }
                }
            }

            val matchesDesignation = selectedDesignationFilter == null ||
                member.designation.trim().equals(selectedDesignationFilter, ignoreCase = true)

            val matchesQuery = q.isBlank() ||
                member.displayName.contains(q, ignoreCase = true) ||
                member.memberIdDisplay.contains(q, ignoreCase = true) ||
                member.designation.contains(q, ignoreCase = true) ||
                member.primaryTeamDisplay().contains(q, ignoreCase = true) ||
                member.allTeamNames().any { it.contains(q, ignoreCase = true) }

            matchesRole && matchesDesignation && matchesQuery
        }

        // 3. Sorting (Hierarchy respects the active team scope to eliminate cross-team clashes)
        when (sortMode) {
            DirectorySortMode.DEFAULT -> matched
            DirectorySortMode.ALPHABETICAL -> matched.sortedBy { it.displayName.trim().lowercase() }
            DirectorySortMode.HIERARCHY -> matched.sortedWith(
                compareBy<WorkspaceMembership> { member ->
                    if (effectiveScopedTeamIds.isNotEmpty()) {
                        val relevantTeams = effectiveScopedTeamIds.filter { member.belongsToTeam(it) }
                        relevantTeams.minOfOrNull { tid ->
                            member.roleInTeam(tid, ownerUid).hierarchyRank()
                        } ?: member.effectiveRole(ownerUid).hierarchyRank()
                    } else {
                        member.effectiveRole(ownerUid).hierarchyRank()
                    }
                }.thenBy { it.displayName.trim().lowercase() }
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .align(Alignment.TopCenter)
                .widthIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Role & Scope Banner
            Surface(
                color = aermColors.workspaceContainer.copy(alpha = 0.65f),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, aermColors.hairline)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${effectiveRole.label} Console • AERM",
                        style = MaterialTheme.typography.titleMedium,
                        color = aermColors.workspaceAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                    val scopeDesc = when (effectiveRole) {
                        MemberRole.OWNER, MemberRole.ADMIN ->
                            "Full control: inspect/rename/edit teams, edit member IDs/roles/teams, manage invites, and system controls."
                        MemberRole.CORE ->
                            "Core access: view all members and invite/edit own pending Member, Team Leader, or Team Head invites."
                        MemberRole.TEAM_HEAD ->
                            "Department Head (${myMembership?.primaryTeamDisplay().orEmpty().ifBlank { "Department" }}): supervise leaders, manage department guidelines, and request new members."
                        MemberRole.LEADER ->
                            "Team Leader (${myMembership?.primaryTeamDisplay().orEmpty().ifBlank { "Team" }}): view your team roster, assign tasks, and request team meetings."
                        MemberRole.MEMBER ->
                            "Member Directory: read-only access to workspace member directory."
                    }
                    Text(
                        text = scopeDesc,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (pendingAdminFocus != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Review pending member requests below.",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        TextButton(onClick = { viewModel.consumePendingAdminFocus() }) {
                            Text("OK")
                        }
                    }
                }
            }

            if (isAdmin) {
                val inviteCountBadge = pendingRequests.size + pendingInvites.size
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    AdminConsoleSubTab.entries.forEachIndexed { idx, tab ->
                        val labelText = when (tab) {
                            AdminConsoleSubTab.TEAMS -> if (teams.isNotEmpty()) "Teams (${teams.size})" else tab.label
                            AdminConsoleSubTab.INVITES -> if (inviteCountBadge > 0) "Invites ($inviteCountBadge)" else tab.label
                            else -> tab.label
                        }
                        SegmentedButton(
                            selected = selectedAdminSubTab == tab,
                            onClick = { selectedAdminSubTab = tab },
                            icon = {},
                            shape = SegmentedButtonDefaults.itemShape(idx, AdminConsoleSubTab.entries.size),
                            modifier = Modifier.testTag("admin_subtab_${tab.name.lowercase()}")
                        ) {
                            Text(
                                text = labelText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selectedAdminSubTab == tab) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // -----------------------------------------------------------------
            // TAB 1 (Admin) -> TEAMS & TEAM EDITION
            // -----------------------------------------------------------------
            if (isAdmin && selectedAdminSubTab == AdminConsoleSubTab.TEAMS) {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, aermColors.hairline)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.GroupAdd, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Departments & Team Edition", style = MaterialTheme.typography.titleLarge)
                        }
                        if (teams.isEmpty()) {
                            Text(
                                "No teams created yet. Create your first department below before inviting members.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        teams.forEach { team ->
                            val teamMembers = memberships.filter { it.belongsToTeam(team.id) }
                            val teamOpenTasks = pendingTasks.filter { it.teamId == team.id }
                            val busyCount = teamMembers.count { m ->
                                teamOpenTasks.any { t -> t.assigneeUids.isEmpty() || t.assigneeUids.contains(m.uid) }
                            }
                            val freeCount = (teamMembers.size - busyCount).coerceAtLeast(0)
                            val info = departmentInfos.firstOrNull { it.teamId == team.id }

                            Card(
                                shape = MaterialTheme.shapes.medium,
                                colors = CardDefaults.cardColors(containerColor = aermColors.subtleSurface),
                                border = BorderStroke(1.dp, aermColors.hairline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { teamSheetTarget = team }
                                    .testTag("admin_team_card_${team.id}")
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(team.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text(
                                                "${teamMembers.size} member(s) • ${teamOpenTasks.size} open task(s)",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            TextButton(
                                                onClick = {
                                                    if (editingDeptTeamId == team.id) {
                                                        editingDeptTeamId = null
                                                    } else {
                                                        editingDeptTeamId = team.id
                                                        deptDescInput = info?.description.orEmpty()
                                                        deptGuideInput = info?.guidelines.orEmpty()
                                                    }
                                                },
                                                modifier = Modifier.testTag("edit_dept_info_${team.id}")
                                            ) {
                                                Text(if (editingDeptTeamId == team.id) "Close" else "Guidelines")
                                            }
                                            IconButton(
                                                onClick = { teamSheetTarget = team },
                                                modifier = Modifier.size(48.dp).testTag("open_team_edition_${team.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                    contentDescription = "Open ${team.name} edition",
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            IconButton(
                                                onClick = { pendingDeleteTeam = team },
                                                modifier = Modifier.size(48.dp).testTag("delete_team_${team.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = "Delete ${team.name}",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        AermStatusPill("$busyCount Working", aermColors.warningContainer, aermColors.warning)
                                        AermStatusPill("$freeCount Free", aermColors.successContainer, aermColors.success)
                                    }
                                    if (!info?.description.isNullOrBlank()) {
                                        Text(
                                            info!!.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            if (editingDeptTeamId == team.id) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = deptDescInput,
                                        onValueChange = { deptDescInput = it },
                                        label = { Text("Department Description") },
                                        minLines = 2,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = deptGuideInput,
                                        onValueChange = { deptGuideInput = it },
                                        label = { Text("Guidelines & SOP") },
                                        minLines = 2,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = {
                                            viewModel.saveDepartmentInfo(team.id, team.name, deptDescInput, deptGuideInput) {
                                                editingDeptTeamId = null
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().height(48.dp)
                                    ) {
                                        Text("Save ${team.name} Details")
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newTeamName,
                                onValueChange = { newTeamName = it },
                                label = { Text("New Team Name") },
                                placeholder = { Text("e.g., Investigation") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("admin_new_team_input")
                            )
                            Button(
                                onClick = {
                                    if (newTeamName.isNotBlank()) {
                                        viewModel.addTeam(newTeamName) {
                                            newTeamName = ""
                                        }
                                    }
                                },
                                enabled = newTeamName.isNotBlank(),
                                modifier = Modifier.height(52.dp).testTag("admin_add_team_button")
                            ) {
                                Text("Create Team")
                            }
                        }
                    }
                }
            }

            // -----------------------------------------------------------------
            // TAB 2 (Admin) OR Core/Head INVITES & REQUESTS
            // -----------------------------------------------------------------
            if ((isAdmin && selectedAdminSubTab == AdminConsoleSubTab.INVITES) || (!isAdmin && (isCore || isHead))) {
                if (isAdmin && pendingRequests.isNotEmpty()) {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "Pending Member Requests (${pendingRequests.size})",
                                style = MaterialTheme.typography.titleLarge
                            )
                            pendingRequests.forEachIndexed { idx, req ->
                                val requestedTime = remember(req.createdAt) {
                                    val ms = req.createdAt?.toDate()?.time
                                    if (ms != null) {
                                        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
                                    } else null
                                }
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = aermColors.subtleSurface,
                                    border = BorderStroke(1.dp, aermColors.hairline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { inspectedJoinRequest = req }
                                        .testTag("inspect_member_req_${req.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Person,
                                                        contentDescription = "View details for ${req.assignedEmail}",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = req.assignedEmail.ifBlank { req.memberIdDisplay },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${req.teamName} • ${MemberRole.fromKey(req.requestedRole).label} • ${req.designation}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = { pendingDeleteJoinRequest = req },
                                                modifier = Modifier.size(48.dp).testTag("delete_member_req_${req.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = "Delete request ${req.memberIdDisplay}",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            AermIdBadge(req.memberIdDisplay)
                                            AermStatusPill("Pending", aermColors.warningContainer, aermColors.warning)
                                        }
                                        Text(
                                            text = if (requestedTime != null) {
                                                "Requested by ${req.requestedByName} • $requestedTime"
                                            } else {
                                                "Requested by ${req.requestedByName}"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = { viewModel.resolveMemberJoinRequest(req, approve = true) },
                                                modifier = Modifier.weight(1f).height(48.dp).testTag("approve_request_${req.id}")
                                            ) {
                                                Text("Approve", maxLines = 1, softWrap = false)
                                            }
                                            OutlinedButton(
                                                onClick = { viewModel.resolveMemberJoinRequest(req, approve = false) },
                                                modifier = Modifier.weight(1f).height(48.dp).testTag("decline_request_${req.id}")
                                            ) {
                                                Text("Decline", maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (isAdmin && resolvedRequests.isNotEmpty()) {
                    var expandResolvedReq by rememberSaveable { mutableStateOf(false) }
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, aermColors.hairline),
                        modifier = Modifier.testTag("recent_member_request_decisions_card")
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expandResolvedReq = !expandResolvedReq },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Recent Request Decisions (${resolvedRequests.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = if (expandResolvedReq) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = if (expandResolvedReq) "Collapse" else "Expand",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            AnimatedVisibility(visible = expandResolvedReq) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    resolvedRequests.forEach { req ->
                                        val isApproved = req.status == "approved"
                                        val statusLabel = if (isApproved) "Approved" else "Declined"
                                        val (pillBg, pillFg) = if (isApproved) {
                                            aermColors.successContainer to aermColors.success
                                        } else {
                                            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
                                        }
                                        val decisionTime = remember(req.reviewedAt, req.updatedAt) {
                                            val ms = (req.reviewedAt ?: req.updatedAt)?.toDate()?.time
                                            if (ms != null) {
                                                SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
                                            } else null
                                        }
                                        Surface(
                                            shape = MaterialTheme.shapes.medium,
                                            color = aermColors.subtleSurface,
                                            border = BorderStroke(1.dp, aermColors.hairline),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { inspectedJoinRequest = req }
                                                .testTag("inspect_resolved_req_${req.id}")
                                        ) {
                                            Column(
                                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = aermColors.workspaceContainer,
                                                        modifier = Modifier.size(38.dp)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(
                                                                imageVector = Icons.Outlined.Person,
                                                                contentDescription = "View details for ${req.assignedEmail}",
                                                                tint = aermColors.workspaceAccent,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                    }
                                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        Text(
                                                            text = req.assignedEmail.ifBlank { req.memberIdDisplay },
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${req.teamName} • ${MemberRole.fromKey(req.requestedRole).label} • ${req.designation}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = { pendingDeleteJoinRequest = req },
                                                        modifier = Modifier.size(48.dp).testTag("delete_resolved_req_${req.id}")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.DeleteOutline,
                                                            contentDescription = "Delete request ${req.memberIdDisplay}",
                                                            tint = MaterialTheme.colorScheme.error
                                                        )
                                                    }
                                                }
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    AermIdBadge(req.memberIdDisplay)
                                                    AermStatusPill(statusLabel, pillBg, pillFg)
                                                }
                                                val reviewer = req.reviewedByName.ifBlank { "Admin" }
                                                val requester = req.requestedByName.ifBlank { "Department Head" }
                                                Text(
                                                    text = "Requested by $requester",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = if (decisionTime != null) {
                                                        "$statusLabel by $reviewer • $decisionTime"
                                                    } else {
                                                        "$statusLabel by $reviewer"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = pillFg
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Invite & Pre-Assign New Member (Admin or Core)
                if (isAdmin || isCore) {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, aermColors.hairline)
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.Badge, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Invite & Pre-Assign Member", style = MaterialTheme.typography.titleLarge)
                            }
                            if (teams.isEmpty()) {
                                Surface(
                                    color = aermColors.warningContainer,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        "Create at least one team in the Teams tab before inviting a member.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = aermColors.warning,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            } else {
                                Text(
                                    if (isCore) {
                                        "Core can invite Member, Team Leader, or Team Head roles. Only Admins can create Core/Admin or edit active member roles."
                                    } else {
                                        "Assign unique Email, AERM ID, immutable Designation, Team, and Role."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = newMemberEmail,
                                    onValueChange = { newMemberEmail = it },
                                    label = { Text("Member Email (Receives Invite + AERM ID)") },
                                    placeholder = { Text("e.g., analyst@org.com") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("admin_create_email_input")
                                )
                                OutlinedTextField(
                                    value = newMemberId,
                                    onValueChange = { newMemberId = it },
                                    label = { Text("Unique AERM ID (Alphanumeric)") },
                                    placeholder = { Text("e.g., AERM-001") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("admin_create_id_input")
                                )
                                OutlinedTextField(
                                    value = newDesignation,
                                    onValueChange = { newDesignation = it },
                                    label = { Text("Locked Designation (Cannot be changed by member)") },
                                    placeholder = { Text("e.g., Senior Analyst") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("admin_create_designation_input")
                                )

                                Box(modifier = Modifier.fillMaxWidth()) {
                                    OutlinedTextField(
                                        value = selectedInviteTeam?.name.orEmpty(),
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Select Team") },
                                        trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Pick team") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Box(modifier = Modifier.matchParentSize().clickable { teamMenuExpanded = true })
                                    DropdownMenu(
                                        expanded = teamMenuExpanded,
                                        onDismissRequest = { teamMenuExpanded = false }
                                    ) {
                                        teams.forEach { t ->
                                            DropdownMenuItem(
                                                text = { Text(t.name) },
                                                onClick = {
                                                    newTeamId = t.id
                                                    teamMenuExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }

                                Text("Explicit Role (Admin > Core > Team Head > Team Leader > Member)", style = MaterialTheme.typography.titleMedium)
                                val roleChoices = if (isAdmin) {
                                    listOf(
                                        MemberRole.MEMBER,
                                        MemberRole.LEADER,
                                        MemberRole.TEAM_HEAD,
                                        MemberRole.CORE,
                                        MemberRole.ADMIN
                                    )
                                } else {
                                    listOf(
                                        MemberRole.MEMBER,
                                        MemberRole.LEADER,
                                        MemberRole.TEAM_HEAD
                                    )
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    roleChoices.forEach { r ->
                                        FilterChip(
                                            selected = newRole == r,
                                            onClick = { newRole = r },
                                            label = { Text(r.label) },
                                            modifier = Modifier.testTag("invite_role_chip_${r.key}")
                                        )
                                    }
                                }
                                if (isOwner) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable { newIsTech = !newIsTech }
                                    ) {
                                        Checkbox(checked = newIsTech, onCheckedChange = { newIsTech = it })
                                        Text(
                                            "Tag as Tech Team specialist",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        val targetTeam = selectedInviteTeam ?: return@Button
                                        viewModel.createMemberSlot(
                                            rawMemberId = newMemberId,
                                            teamId = targetTeam.id,
                                            teamName = targetTeam.name,
                                            role = newRole,
                                            designation = newDesignation,
                                            isTechMember = isOwner && newIsTech,
                                            assignedEmail = newMemberEmail,
                                            onSuccess = {
                                                newMemberId = ""
                                                newDesignation = ""
                                                newMemberEmail = ""
                                                newIsTech = false
                                            }
                                        )
                                    },
                                    enabled = newMemberId.isNotBlank() && selectedInviteTeam != null,
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_create_slot_button")
                                ) {
                                    Text("Save & Send AERM Invite")
                                }
                            }
                        }
                    }

                    // Pending Invites List
                    if (pendingInvites.isNotEmpty()) {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, aermColors.hairline)
                        ) {
                            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Pending Invites (${pendingInvites.size})", style = MaterialTheme.typography.titleLarge)
                                pendingInvites.forEach { slot ->
                                    val canModifySlot = isAdmin || (isCore && slot.createdByUid == viewModel.userId)
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = aermColors.subtleSurface,
                                        border = BorderStroke(1.dp, aermColors.hairline),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { inspectedInviteSlot = slot }
                                            .testTag("inspect_slot_${slot.memberIdNormalized}")
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    modifier = Modifier.size(40.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.Person,
                                                            contentDescription = "View details for invite ${slot.memberIdDisplay}",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = slot.assignedEmail?.takeIf { it.isNotBlank() } ?: slot.memberIdDisplay,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${slot.teamName} • ${MemberRole.fromKey(slot.role).label} • ${slot.designation}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                if (canModifySlot) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        IconButton(
                                                            onClick = { editingSlot = slot },
                                                            modifier = Modifier.size(44.dp).testTag("edit_slot_${slot.memberIdNormalized}")
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Outlined.Edit,
                                                                contentDescription = "Edit invite ${slot.memberIdDisplay}",
                                                                tint = MaterialTheme.colorScheme.primary
                                                            )
                                                        }
                                                        IconButton(
                                                            onClick = { pendingDeleteSlot = slot },
                                                            modifier = Modifier.size(44.dp).testTag("delete_slot_${slot.memberIdNormalized}")
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Outlined.DeleteOutline,
                                                                contentDescription = "Delete invite ${slot.memberIdDisplay}",
                                                                tint = MaterialTheme.colorScheme.error
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                AermIdBadge(slot.memberIdDisplay)
                                                AermStatusPill("Waiting to Join", aermColors.warningContainer, aermColors.warning)
                                            }
                                            val slotAttribution = when {
                                                slot.requestedByName.isNotBlank() && slot.approvedByName.isNotBlank() ->
                                                    "Requested by ${slot.requestedByName} • Approved by ${slot.approvedByName}"
                                                slot.approvedByName.isNotBlank() ->
                                                    "Approved by ${slot.approvedByName}"
                                                slot.createdByName.isNotBlank() ->
                                                    "Added by ${slot.createdByName}"
                                                else -> null
                                            }
                                            if (slotAttribution != null) {
                                                Text(
                                                    text = slotAttribution,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        val shareText = viewModel.buildInviteShareText(slot)
                                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                            type = "text/plain"
                                                            putExtra(Intent.EXTRA_SUBJECT, "Your AERM ID (${slot.memberIdDisplay}) & App Link")
                                                            putExtra(Intent.EXTRA_TEXT, shareText)
                                                        }
                                                        runCatching {
                                                            context.startActivity(Intent.createChooser(shareIntent, "Share Member Invite"))
                                                        }
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("share_invite_${slot.memberIdNormalized}")
                                                ) {
                                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Share", maxLines = 1, softWrap = false)
                                                }
                                                if (!slot.assignedEmail.isNullOrBlank()) {
                                                    OutlinedButton(
                                                        onClick = { viewModel.resendMemberInvite(slot) },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(48.dp)
                                                            .testTag("resend_invite_${slot.memberIdNormalized}")
                                                    ) {
                                                        Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text("Resend", maxLines = 1, softWrap = false)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Team Head Only: Request New Member (strictly scoped to teams where caller is TEAM_HEAD)
                val myHeadTeamIds = remember(myMembership) { myMembership?.headTeamIds().orEmpty() }
                if (!isAdmin && myMembership != null && myHeadTeamIds.isNotEmpty()) {
                    val headTeams = remember(teams, myMembership, myHeadTeamIds) {
                        val pairs = myMembership!!.teamPairs().filter { (tid, _) -> tid in myHeadTeamIds }
                        pairs.map { (tid, fallbackName) ->
                            teams.firstOrNull { it.id == tid } ?: TeamDescriptor(tid, fallbackName)
                        }.filter { it.id != "executive" }
                    }
                    val selectedHeadTeam = headTeams.firstOrNull { it.id == headReqTeamId } ?: headTeams.firstOrNull()
                    if (selectedHeadTeam != null) {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, aermColors.hairline)
                        ) {
                            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Outlined.Badge, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Request New Member (${selectedHeadTeam.name})", style = MaterialTheme.typography.titleLarge)
                                }
                                if (headTeams.size > 1) {
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        OutlinedTextField(
                                            value = selectedHeadTeam.name,
                                            onValueChange = {},
                                            readOnly = true,
                                            label = { Text("Your Department") },
                                            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Pick department") },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Box(modifier = Modifier.matchParentSize().clickable { headReqTeamMenuExpanded = true })
                                        DropdownMenu(
                                            expanded = headReqTeamMenuExpanded,
                                            onDismissRequest = { headReqTeamMenuExpanded = false }
                                        ) {
                                            headTeams.forEach { t ->
                                                DropdownMenuItem(
                                                    text = { Text(t.name) },
                                                    onClick = {
                                                        headReqTeamId = t.id
                                                        headReqTeamMenuExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = reqEmail,
                                    onValueChange = { reqEmail = it },
                                    label = { Text("Member Email") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("head_request_email_input")
                                )
                                OutlinedTextField(
                                    value = reqMemberId,
                                    onValueChange = { reqMemberId = it },
                                    label = { Text("Proposed AERM ID") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("head_request_id_input")
                                )
                                OutlinedTextField(
                                    value = reqDesignation,
                                    onValueChange = { reqDesignation = it },
                                    label = { Text("Designation") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("head_request_designation_input")
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(MemberRole.MEMBER, MemberRole.LEADER).forEach { r ->
                                        FilterChip(
                                            selected = reqRole == r,
                                            onClick = { reqRole = r },
                                            label = { Text(r.label) }
                                        )
                                    }
                                }
                                Button(
                                    onClick = {
                                        viewModel.submitMemberJoinRequest(
                                            teamId = selectedHeadTeam.id,
                                            teamName = selectedHeadTeam.name,
                                            rawMemberId = reqMemberId,
                                            assignedEmail = reqEmail,
                                            designation = reqDesignation,
                                            requestedRole = reqRole,
                                            onSuccess = {
                                                reqEmail = ""
                                                reqMemberId = ""
                                                reqDesignation = ""
                                            }
                                        )
                                    },
                                    enabled = reqMemberId.isNotBlank() && reqEmail.contains("@"),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("head_submit_member_request_button")
                                ) {
                                    Text("Request Member from Admin")
                                }

                                val mySubmittedRequests = memberJoinRequests.filter { it.requestedByUid == viewModel.userId }
                                if (mySubmittedRequests.isNotEmpty()) {
                                    HorizontalDivider(color = aermColors.hairline)
                                    Text("Your Submitted Requests", style = MaterialTheme.typography.titleMedium)
                                    mySubmittedRequests.forEach { r ->
                                        val statusLabel = when (r.status) {
                                            "approved" -> "Approved"
                                            "rejected", "declined" -> "Declined"
                                            else -> "Pending"
                                        }
                                        val (pillBg, pillFg) = when (r.status) {
                                            "approved" -> aermColors.successContainer to aermColors.success
                                            "rejected", "declined" -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
                                            else -> aermColors.warningContainer to aermColors.warning
                                        }
                                        val decisionTime = remember(r.reviewedAt, r.updatedAt) {
                                            val ms = (r.reviewedAt ?: r.updatedAt)?.toDate()?.time
                                            if (ms != null) {
                                                SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
                                            } else null
                                        }
                                        val requestedTime = remember(r.createdAt) {
                                            val ms = r.createdAt?.toDate()?.time
                                            if (ms != null) {
                                                SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
                                            } else null
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clickable { inspectedJoinRequest = r }
                                                    .testTag("inspect_my_req_${r.id}")
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Person,
                                                        contentDescription = "View details for ${r.assignedEmail}",
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable { inspectedJoinRequest = r },
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text("${r.memberIdDisplay} • ${r.assignedEmail}", style = MaterialTheme.typography.bodyMedium)
                                                Text(
                                                    "${r.teamName} • ${MemberRole.fromKey(r.requestedRole).label} • ${r.designation}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                if (r.status != "pending") {
                                                    val reviewer = r.reviewedByName.ifBlank { "Admin" }
                                                    Text(
                                                        text = if (decisionTime != null) {
                                                            "$statusLabel by $reviewer • $decisionTime"
                                                        } else {
                                                            "$statusLabel by $reviewer"
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Medium,
                                                        color = pillFg
                                                    )
                                                } else if (requestedTime != null) {
                                                    Text(
                                                        text = "Requested on $requestedTime",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                AermStatusPill(
                                                    text = statusLabel,
                                                    containerColor = pillBg,
                                                    contentColor = pillFg
                                                )
                                                IconButton(
                                                    onClick = { pendingDeleteJoinRequest = r },
                                                    modifier = Modifier.size(48.dp).testTag("delete_my_req_${r.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.DeleteOutline,
                                                        contentDescription = "Delete request ${r.memberIdDisplay}",
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // -----------------------------------------------------------------
            // TAB 3 (Admin) OR ALL NON-ADMIN -> DIRECTORY & MULTI-TEAM ASSIGN
            // -----------------------------------------------------------------
            if (!isAdmin || selectedAdminSubTab == AdminConsoleSubTab.DIRECTORY) {
                if (isAdmin && teams.isNotEmpty() && memberships.isNotEmpty()) {
                    val eligibleExistingMembers = remember(memberships) {
                        memberships.filter { it.role != MemberRole.OWNER.key }
                    }
                    if (eligibleExistingMembers.isNotEmpty()) {
                        val pickedMember = eligibleExistingMembers.firstOrNull { it.uid == assignMemberUid }
                            ?: eligibleExistingMembers.first()
                        val availableTeamsForMember = teams.filter { !pickedMember.belongsToTeam(it.id) }
                        val pickedExtraTeam = availableTeamsForMember.firstOrNull { it.id == assignTeamId }
                            ?: availableTeamsForMember.firstOrNull()

                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, aermColors.hairline)
                        ) {
                            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Add Existing Member to Another Team", style = MaterialTheme.typography.titleLarge)
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    OutlinedTextField(
                                        value = "${pickedMember.displayName} (${pickedMember.memberIdDisplay})",
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Select Member") },
                                        trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Select member") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Box(modifier = Modifier.matchParentSize().clickable { assignMemberMenuExpanded = true })
                                    DropdownMenu(
                                        expanded = assignMemberMenuExpanded,
                                        onDismissRequest = { assignMemberMenuExpanded = false }
                                    ) {
                                        eligibleExistingMembers.forEach { m ->
                                            DropdownMenuItem(
                                                text = { Text("${m.displayName} (${m.memberIdDisplay})") },
                                                onClick = {
                                                    assignMemberUid = m.uid
                                                    assignMemberMenuExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                                if (availableTeamsForMember.isEmpty()) {
                                    Text(
                                        "${pickedMember.displayName} already belongs to all created teams.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else if (pickedExtraTeam != null) {
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        OutlinedTextField(
                                            value = pickedExtraTeam.name,
                                            onValueChange = {},
                                            readOnly = true,
                                            label = { Text("Additional Team") },
                                            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Pick additional team") },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Box(modifier = Modifier.matchParentSize().clickable { assignTeamMenuExpanded = true })
                                        DropdownMenu(
                                            expanded = assignTeamMenuExpanded,
                                            onDismissRequest = { assignTeamMenuExpanded = false }
                                        ) {
                                            availableTeamsForMember.forEach { t ->
                                                DropdownMenuItem(
                                                    text = { Text(t.name) },
                                                    onClick = {
                                                        assignTeamId = t.id
                                                        assignTeamMenuExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    if (!pickedMember.effectiveRole(ownerUid).isOrgWide()) {
                                        Text(
                                            text = "Role in ${pickedExtraTeam.name} (isolated to this team)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf(
                                                MemberRole.MEMBER,
                                                MemberRole.LEADER,
                                                MemberRole.TEAM_HEAD
                                            ).forEach { r ->
                                                FilterChip(
                                                    selected = assignTeamRole == r,
                                                    onClick = { assignTeamRole = r },
                                                    label = { Text(r.label) },
                                                    modifier = Modifier.testTag("assign_extra_team_role_${r.key}")
                                                )
                                            }
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            viewModel.addExistingMemberToTeam(
                                                targetMember = pickedMember,
                                                teamId = pickedExtraTeam.id,
                                                teamRole = assignTeamRole
                                            ) {
                                                assignTeamRole = MemberRole.MEMBER
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("add_existing_member_team_button")
                                    ) {
                                        val roleTag = if (pickedMember.effectiveRole(ownerUid).isOrgWide()) {
                                            pickedMember.effectiveRole(ownerUid).label
                                        } else {
                                            assignTeamRole.shortLabel()
                                        }
                                        Text("Add ${pickedMember.displayName} to ${pickedExtraTeam.name} ($roleTag)")
                                    }
                                }
                            }
                        }
                    }
                }

                val directoryHeading = when {
                    isTeamScopedView -> {
                        val scopeLabel = if (selectedTeamFilter != null) {
                            filterableTeams.firstOrNull { it.id == selectedTeamFilter }?.name ?: "Your Team"
                        } else {
                            myTeamDescriptors.joinToString(", ") { it.name }.ifBlank { "Your Team" }
                        }
                        "$scopeLabel (${filteredDirectory.size})"
                    }
                    hasActiveFilterOrSort || directoryQuery.isNotBlank() ->
                        "AERM Directory (${filteredDirectory.size} of ${memberships.size})"
                    else -> "AERM Directory (${memberships.size})"
                }

                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, aermColors.hairline)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = directoryHeading,
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (hasActiveFilterOrSort || directoryQuery.isNotBlank()) {
                                TextButton(
                                    onClick = {
                                        directoryQuery = ""
                                        selectedRoleFilter = null
                                        selectedTeamFilter = null
                                        selectedDesignationFilter = null
                                        sortModeName = DirectorySortMode.DEFAULT.name
                                    },
                                    modifier = Modifier.testTag("directory_reset_all_button")
                                ) {
                                    Text("Show All")
                                }
                            }
                        }

                        // Always-available Search field
                        OutlinedTextField(
                            value = directoryQuery,
                            onValueChange = { directoryQuery = it },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            trailingIcon = {
                                if (directoryQuery.isNotBlank()) {
                                    IconButton(onClick = { directoryQuery = "" }) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            label = { Text("Search name, ID, designation, or team") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("directory_search_input")
                        )

                        // Filter & Sort Toolbar
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = showFiltersPanel || hasActiveFilter,
                                onClick = { showFiltersPanel = !showFiltersPanel },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.FilterList,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        if (activeFilterCount > 0) "Filters ($activeFilterCount)" else "Filters",
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                modifier = Modifier.testTag("directory_filters_toggle")
                            )

                            Box {
                                FilterChip(
                                    selected = sortMode != DirectorySortMode.DEFAULT,
                                    onClick = { sortMenuExpanded = true },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowDropDown,
                                            contentDescription = "Choose sort order",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            "Sort: ${sortMode.shortLabel}",
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    },
                                    modifier = Modifier.testTag("directory_sort_button")
                                )
                                DropdownMenu(
                                    expanded = sortMenuExpanded,
                                    onDismissRequest = { sortMenuExpanded = false }
                                ) {
                                    DirectorySortMode.entries.forEach { mode ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = mode.label,
                                                    fontWeight = if (sortMode == mode) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (sortMode == mode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            onClick = {
                                                sortModeName = mode.name
                                                sortMenuExpanded = false
                                            },
                                            modifier = Modifier.testTag("directory_sort_option_${mode.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        }

                        // Expandable Smart Filter Drawer (Role, Team, Designation)
                        AnimatedVisibility(visible = showFiltersPanel) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = aermColors.subtleSurface,
                                border = BorderStroke(1.dp, aermColors.hairline),
                                modifier = Modifier.fillMaxWidth().testTag("directory_filters_panel")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // 1. Role Filter
                                    Text(
                                        text = if (isAdmin) "Filter by Role" else "Filter by Role (in your team)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        FilterChip(
                                            selected = selectedRoleFilter == null,
                                            onClick = { selectedRoleFilter = null },
                                            label = { Text("All Roles", maxLines = 1, softWrap = false) },
                                            modifier = Modifier.testTag("dir_filter_role_all")
                                        )
                                        val roleFilterChoices = if (isAdmin) {
                                            listOf(
                                                MemberRole.OWNER,
                                                MemberRole.ADMIN,
                                                MemberRole.CORE,
                                                MemberRole.TEAM_HEAD,
                                                MemberRole.LEADER,
                                                MemberRole.MEMBER
                                            )
                                        } else {
                                            listOf(
                                                MemberRole.TEAM_HEAD,
                                                MemberRole.LEADER,
                                                MemberRole.MEMBER,
                                                MemberRole.CORE,
                                                MemberRole.ADMIN
                                            )
                                        }
                                        roleFilterChoices.forEach { roleChoice ->
                                            FilterChip(
                                                selected = selectedRoleFilter == roleChoice.key,
                                                onClick = {
                                                    selectedRoleFilter = if (selectedRoleFilter == roleChoice.key) null else roleChoice.key
                                                },
                                                label = { Text(roleChoice.label, maxLines = 1, softWrap = false) },
                                                modifier = Modifier.testTag("dir_filter_role_${roleChoice.key}")
                                            )
                                        }
                                    }

                                    // 2. Team Filter
                                    if (filterableTeams.isNotEmpty()) {
                                        HorizontalDivider(color = aermColors.hairline)
                                        Text(
                                            text = if (isAdmin) "Filter by Team" else "Your Team Scope",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            FilterChip(
                                                selected = selectedTeamFilter == null,
                                                onClick = { selectedTeamFilter = null },
                                                label = {
                                                    Text(
                                                        if (isAdmin) "All Teams" else "All My Teams",
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                },
                                                modifier = Modifier.testTag("dir_filter_team_all")
                                            )
                                            filterableTeams.forEach { t ->
                                                FilterChip(
                                                    selected = selectedTeamFilter == t.id,
                                                    onClick = {
                                                        selectedTeamFilter = if (selectedTeamFilter == t.id) null else t.id
                                                    },
                                                    label = { Text(t.name, maxLines = 1, softWrap = false) },
                                                    modifier = Modifier.testTag("dir_filter_team_${t.id}")
                                                )
                                            }
                                        }
                                    }

                                    // 3. Single Designation Filter
                                    if (designationPool.isNotEmpty()) {
                                        HorizontalDivider(color = aermColors.hairline)
                                        Text(
                                            text = "Filter by Designation",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            FilterChip(
                                                selected = selectedDesignationFilter == null,
                                                onClick = { selectedDesignationFilter = null },
                                                label = { Text("All Designations", maxLines = 1, softWrap = false) },
                                                modifier = Modifier.testTag("dir_filter_desig_all")
                                            )
                                            designationPool.forEach { desig ->
                                                FilterChip(
                                                    selected = selectedDesignationFilter.equals(desig, ignoreCase = true),
                                                    onClick = {
                                                        selectedDesignationFilter =
                                                            if (selectedDesignationFilter.equals(desig, ignoreCase = true)) null else desig
                                                    },
                                                    label = {
                                                        Text(
                                                            desig,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Clear scope explanation banner for Non-Admin users when Filter/Sort is active
                        if (isTeamScopedView) {
                            Surface(
                                color = aermColors.workspaceContainer.copy(alpha = 0.55f),
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, aermColors.workspaceAccent.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth().testTag("directory_team_scope_banner")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Filtered & sorted strictly within your team to keep team hierarchy isolated.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = aermColors.workspaceAccent,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = {
                                            selectedRoleFilter = null
                                            selectedTeamFilter = null
                                            selectedDesignationFilter = null
                                            sortModeName = DirectorySortMode.DEFAULT.name
                                        }
                                    ) {
                                        Text("Show All")
                                    }
                                }
                            }
                        }

                        val selfUid = viewModel.userId
                        if (filteredDirectory.isEmpty()) {
                            Surface(
                                color = aermColors.subtleSurface,
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, aermColors.hairline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "No members match the active filters",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    TextButton(
                                        onClick = {
                                            directoryQuery = ""
                                            selectedRoleFilter = null
                                            selectedTeamFilter = null
                                            selectedDesignationFilter = null
                                            sortModeName = DirectorySortMode.DEFAULT.name
                                        }
                                    ) {
                                        Text("Clear Filters & Show All")
                                    }
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                filteredDirectory.forEach { member ->
                                    val memberIsOwner = member.isDesignatedOwner(ownerUid)
                                    val canEditRoles = isAdmin &&
                                        !memberIsOwner &&
                                        (isOwner || member.uid != selfUid)
                                    val canEditDetails = isAdmin
                                    val canDeleteMember = isAdmin &&
                                        !memberIsOwner &&
                                        member.uid != selfUid

                                    MemberDirectoryRow(
                                        member = member,
                                        ownerUid = ownerUid,
                                        activeTeamScopeId = singleActiveTeamScopeId,
                                        isOnLeave = member.uid in onLeaveTodayUids,
                                        isCurrentUserOwner = isOwner,
                                        canInspectDetails = isAdmin,
                                        canEditDetails = canEditDetails,
                                        canEditRoles = canEditRoles,
                                        canDeleteMember = canDeleteMember,
                                        onInspectMember = {
                                            if (isAdmin) {
                                                inspectedMember = member
                                                viewModel.loadInspectedMemberPii(member.uid)
                                            }
                                        },
                                        onEditMember = { editingMember = member },
                                        onPromote = { role, tech -> viewModel.promoteMember(member.uid, role, tech) },
                                        onUpdateAccountStatus = { status -> viewModel.updateMemberAccountStatus(member.uid, status) },
                                        onRemoveFromTeam = { tid -> viewModel.removeMemberFromTeam(member, tid) },
                                        onDeleteMember = { pendingDeleteMember = member }
                                    )
                                }
                            }
                        }
                    }
                }

                // Non-Admin Department Guidelines: Editable ONLY for teams where user is TEAM_HEAD,
                // read-only for other teams where user is Leader/Member.
                if (!isAdmin && myMembership != null) {
                    val myHeadIds = myMembership!!.headTeamIds().filter { it != "executive" }
                    val myHeadPairs = myMembership!!.teamPairs().filter { (tid, _) -> tid in myHeadIds }
                    myHeadPairs.forEach { (headTeamId, fallbackName) ->
                        val headTeamName = teams.firstOrNull { it.id == headTeamId }?.name ?: fallbackName.ifBlank { "Department" }
                        val currentInfo = departmentInfos.firstOrNull { it.teamId == headTeamId }
                        var headDesc by rememberSaveable(headTeamId, currentInfo?.description) {
                            mutableStateOf(currentInfo?.description.orEmpty())
                        }
                        var headGuide by rememberSaveable(headTeamId, currentInfo?.guidelines) {
                            mutableStateOf(currentInfo?.guidelines.orEmpty())
                        }
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, aermColors.hairline)
                        ) {
                            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Manage Department ($headTeamName)", style = MaterialTheme.typography.titleLarge)
                                OutlinedTextField(
                                    value = headDesc,
                                    onValueChange = { headDesc = it },
                                    label = { Text("Department Description") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth().testTag("head_dept_desc_input_$headTeamId")
                                )
                                OutlinedTextField(
                                    value = headGuide,
                                    onValueChange = { headGuide = it },
                                    label = { Text("Department Guidelines / SOP") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth().testTag("head_dept_guide_input_$headTeamId")
                                )
                                Button(
                                    onClick = {
                                        viewModel.saveDepartmentInfo(headTeamId, headTeamName, headDesc, headGuide)
                                    },
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_dept_info_button_$headTeamId")
                                ) {
                                    Text("Save $headTeamName Guidelines")
                                }
                            }
                        }
                    }

                    val readOnlyIds = myMembership!!.allTeamIds().filter { it !in myHeadIds }
                    val readOnlyInfos = departmentInfos.filter {
                        readOnlyIds.contains(it.teamId) && (it.description.isNotBlank() || it.guidelines.isNotBlank())
                    }
                    readOnlyInfos.forEach { ownInfo ->
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, aermColors.hairline)
                        ) {
                            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("${ownInfo.teamName} Guidelines", style = MaterialTheme.typography.titleLarge)
                                if (ownInfo.description.isNotBlank()) {
                                    Text(ownInfo.description, style = MaterialTheme.typography.bodyMedium)
                                }
                                if (ownInfo.guidelines.isNotBlank()) {
                                    Text(
                                        ownInfo.guidelines,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // -----------------------------------------------------------------
            // TAB 4 (Admin) OR Tech Team -> SYSTEM & MAINTENANCE
            // -----------------------------------------------------------------
            if ((isAdmin && selectedAdminSubTab == AdminConsoleSubTab.SYSTEM) || (!isAdmin && canControlMaintenance)) {
                if (isOwner || canControlMaintenance) {
                    val maintenanceOn = systemConfig?.maintenanceMode == true
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, if (maintenanceOn) MaterialTheme.colorScheme.error else aermColors.hairline)
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Build,
                                        contentDescription = null,
                                        tint = if (maintenanceOn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            "Maintenance Mode",
                                            style = MaterialTheme.typography.titleLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "Authorized for Tech Team & Owner only",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = maintenanceOn,
                                    onCheckedChange = { checked ->
                                        viewModel.toggleMaintenanceMode(checked, maintenanceMessage)
                                    },
                                    modifier = Modifier.testTag("maintenance_mode_switch")
                                )
                            }
                            OutlinedTextField(
                                value = maintenanceMessage,
                                onValueChange = { maintenanceMessage = it },
                                label = { Text("Maintenance Banner Message") },
                                placeholder = { Text("AERM is undergoing scheduled maintenance…") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else if (isAdmin) {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = aermColors.subtleSurface),
                        border = BorderStroke(1.dp, aermColors.hairline)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Maintenance Mode Restricted", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Only Tech Team members (and the Organization Owner) can toggle Maintenance Mode.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Self-Hosted OTA Release & Mandatory Update Publisher (STRICTLY Owner & Admins ONLY)
                if (isOwner || isAdmin) {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, aermColors.hairline),
                        modifier = Modifier.testTag("ota_release_config_card")
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SystemUpdate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "OTA Mandatory App Updates",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Text(
                                        text = "Installed on this device: v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Instant Push & iOS Web App URL (Vercel)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Paste your deployed Vercel Web PWA URL (e.g. https://aerm.yourdomain.com) so Android & iPhone send instant closed-app FCM push notifications.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedTextField(
                                        value = pushApiUrlInput,
                                        onValueChange = { pushApiUrlInput = it },
                                        label = { Text("Vercel Web App / Push API URL") },
                                        placeholder = { Text("https://aerm-web.vercel.app") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("push_api_url_input")
                                    )
                                    OutlinedButton(
                                        onClick = { viewModel.savePushApiBaseUrl(pushApiUrlInput) },
                                        modifier = Modifier.fillMaxWidth().height(44.dp).testTag("save_push_api_url_button")
                                    ) {
                                        Text("Save Instant Push URL")
                                    }
                                }
                            }
                            Text(
                                text = "Publish updates via a GitHub Releases version.json URL, directly below, or both. When a newer mandatory version is published, old app installs are locked until updated.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = {
                                    otaLatestVersionNameInput = BuildConfig.VERSION_NAME
                                    otaLatestVersionCodeInput = BuildConfig.VERSION_CODE.toString()
                                    otaMinSupportedCodeInput = BuildConfig.VERSION_CODE.toString()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("ota_fill_installed_version_button")
                            ) {
                                Text(
                                    text = "Use Installed Build: v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            OutlinedTextField(
                                value = otaManifestUrlInput,
                                onValueChange = { otaManifestUrlInput = it },
                                label = { Text("GitHub version.json URL (Optional)") },
                                placeholder = { Text("https://raw.githubusercontent.com/org/repo/main/version.json") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("ota_manifest_url_input")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = otaLatestVersionNameInput,
                                    onValueChange = { otaLatestVersionNameInput = it },
                                    label = { Text("Latest Version") },
                                    placeholder = { Text(BuildConfig.VERSION_NAME) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("ota_version_name_input")
                                )
                                OutlinedTextField(
                                    value = otaLatestVersionCodeInput,
                                    onValueChange = { otaLatestVersionCodeInput = it.filter(Char::isDigit) },
                                    label = { Text("Version Code") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f).testTag("ota_version_code_input")
                                )
                            }
                            OutlinedTextField(
                                value = otaMinSupportedCodeInput,
                                onValueChange = { otaMinSupportedCodeInput = it.filter(Char::isDigit) },
                                label = { Text("Minimum Supported Version Code") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth().testTag("ota_min_supported_input")
                            )
                            val enteredLatestCode = otaLatestVersionCodeInput.toLongOrNull() ?: 0L
                            val enteredMinCode = otaMinSupportedCodeInput.toLongOrNull() ?: 0L
                            val wouldGateCurrentDevice =
                                enteredMinCode > BuildConfig.VERSION_CODE ||
                                    (otaMandatorySwitch && enteredLatestCode > BuildConfig.VERSION_CODE)
                            if (wouldGateCurrentDevice) {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                                    shape = MaterialTheme.shapes.medium,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.WarningAmber,
                                            contentDescription = "Version warning",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "Heads up: Code ${maxOf(enteredLatestCode, enteredMinCode)} is higher than this device's build (Code ${BuildConfig.VERSION_CODE}). Only publish this after building & uploading an APK with Code >= ${maxOf(enteredLatestCode, enteredMinCode)}, otherwise members on older builds will be locked until they install it.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Enforce Mandatory Update Popup",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Blocks outdated apps with a non-dismissible update screen",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = otaMandatorySwitch,
                                    onCheckedChange = { otaMandatorySwitch = it },
                                    modifier = Modifier.testTag("ota_mandatory_switch")
                                )
                            }
                            OutlinedTextField(
                                value = otaApkDownloadUrlInput,
                                onValueChange = { otaApkDownloadUrlInput = it },
                                label = { Text("Google Drive / APK Download Link") },
                                placeholder = { Text("https://drive.google.com/file/d/.../view?usp=sharing") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("ota_apk_url_input")
                            )
                            OutlinedTextField(
                                value = otaApkSha256Input,
                                onValueChange = { otaApkSha256Input = it },
                                label = { Text("APK SHA-256 Checksum (Optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("ota_sha256_input")
                            )
                            OutlinedTextField(
                                value = otaReleaseNotesInput,
                                onValueChange = { otaReleaseNotesInput = it },
                                label = { Text("Release Notes (one bullet per line)") },
                                minLines = 2,
                                maxLines = 5,
                                modifier = Modifier.fillMaxWidth().testTag("ota_release_notes_input")
                            )
                            val memberEmailCount = remember(memberships, systemConfig?.ownerEmail) {
                                buildSet {
                                    memberships.forEach { m ->
                                        val e = m.email.trim().lowercase()
                                        if (e.contains("@")) add(e)
                                    }
                                    val ownerE = systemConfig?.ownerEmail?.trim()?.lowercase().orEmpty()
                                    if (ownerE.contains("@")) add(ownerE)
                                }.size
                            }
                            Surface(
                                color = if (viewModel.isSmtpConfigured) {
                                    aermColors.success.copy(alpha = 0.12f)
                                } else {
                                    aermColors.warning.copy(alpha = 0.14f)
                                },
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(
                                    1.dp,
                                    if (viewModel.isSmtpConfigured) {
                                        aermColors.success.copy(alpha = 0.35f)
                                    } else {
                                        aermColors.warning.copy(alpha = 0.45f)
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = if (viewModel.isSmtpConfigured) {
                                            Icons.Outlined.CheckCircle
                                        } else {
                                            Icons.Outlined.WarningAmber
                                        },
                                        contentDescription = "SMTP status",
                                        tint = if (viewModel.isSmtpConfigured) aermColors.success else aermColors.warning,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (viewModel.isSmtpConfigured) {
                                            "Auto-SMTP Active (${viewModel.configuredSmtpEmail}). Publishing automatically emails all $memberEmailCount members."
                                        } else {
                                            "Server email relay is not configured yet. Add SMTP_EMAIL & SMTP_APP_PASSWORD in Vercel Server Environment Variables (never inside the APK) — or use the 1-tap Gmail button below right now."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Auto-Email All Members with Drive Link",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (viewModel.isSmtpConfigured) {
                                            "Automatically emails $memberEmailCount members asking them to update the app"
                                        } else {
                                            "Logs email for $memberEmailCount members (add SMTP secrets to send live)"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = otaSendEmailSwitch,
                                    onCheckedChange = { otaSendEmailSwitch = it },
                                    modifier = Modifier.testTag("ota_send_email_switch")
                                )
                            }
                            Button(
                                onClick = {
                                    viewModel.saveOtaReleaseConfig(
                                        otaManifestUrl = otaManifestUrlInput,
                                        latestVersionName = otaLatestVersionNameInput,
                                        latestVersionCode = otaLatestVersionCodeInput.toLongOrNull() ?: 0L,
                                        minSupportedVersionCode = otaMinSupportedCodeInput.toLongOrNull() ?: 0L,
                                        mandatoryUpdate = otaMandatorySwitch,
                                        releaseNotes = otaReleaseNotesInput,
                                        apkDownloadUrl = otaApkDownloadUrlInput,
                                        apkSha256 = otaApkSha256Input,
                                        sendUpdateEmail = otaSendEmailSwitch
                                    )
                                },
                                enabled = !isPublishingOta,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_ota_config_button")
                            ) {
                                Text(
                                    if (isPublishingOta) {
                                        "Publishing & Emailing Members..."
                                    } else if (otaSendEmailSwitch) {
                                        "Publish Update & Email All Members"
                                    } else {
                                        "Save & Publish OTA Release"
                                    }
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.sendOtaUpdateEmailNow(
                                        latestVersionName = otaLatestVersionNameInput,
                                        latestVersionCode = otaLatestVersionCodeInput.toLongOrNull() ?: 0L,
                                        apkDownloadUrl = otaApkDownloadUrlInput,
                                        releaseNotes = otaReleaseNotesInput
                                    )
                                },
                                enabled = !isPublishingOta && otaApkDownloadUrlInput.isNotBlank(),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("send_ota_email_now_button")
                            ) {
                                Icon(Icons.Outlined.Email, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Send Auto-SMTP Email Now ($memberEmailCount)")
                            }
                            OutlinedButton(
                                onClick = {
                                    val (recipients, subject, body) = viewModel.buildOtaUpdateEmailDraft(
                                        latestVersionName = otaLatestVersionNameInput,
                                        latestVersionCode = otaLatestVersionCodeInput.toLongOrNull() ?: 0L,
                                        apkDownloadUrl = otaApkDownloadUrlInput,
                                        releaseNotes = otaReleaseNotesInput
                                    )
                                    val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                        data = Uri.parse("mailto:")
                                        putExtra(Intent.EXTRA_BCC, recipients.toTypedArray())
                                        putExtra(Intent.EXTRA_SUBJECT, subject)
                                        putExtra(Intent.EXTRA_TEXT, body)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    runCatching {
                                        context.startActivity(
                                            Intent.createChooser(emailIntent, "Send Update Email to All Members")
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                },
                                enabled = otaApkDownloadUrlInput.isNotBlank() && memberEmailCount > 0,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_gmail_ota_fallback_button")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Open in Gmail / Email App ($memberEmailCount)")
                            }
                            OutlinedButton(
                                onClick = { viewModel.recheckForUpdates() },
                                enabled = !isPublishingOta,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("recheck_ota_button")
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Test / Check for Update Now")
                            }
                        }
                    }
                }

                if (isAdmin) {
                    BackupRestoreCard(
                        isExporting = isExportingBackup,
                        isRestoring = isRestoringBackup,
                        progressLabel = backupProgressLabel,
                        onExportClick = { viewModel.exportWorkspaceBackup() },
                        onPickRestoreFile = {
                            restoreBackupPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                        }
                    )
                }
            }

            Spacer(Modifier.height(72.dp))
        }
    }

    // Team Edition Sheet
    teamSheetTarget?.let { target ->
        val freshTeam = teams.firstOrNull { it.id == target.id }
        if (freshTeam == null) {
            teamSheetTarget = null
        } else {
            TeamEditionSheet(
                team = freshTeam,
                allTeams = teams,
                allMemberships = memberships,
                pendingTasks = pendingTasks,
                departmentInfo = departmentInfos.firstOrNull { it.teamId == freshTeam.id },
                isOwner = isOwner,
                viewModel = viewModel,
                onOpenTask = { taskId ->
                    teamSheetTarget = null
                    viewModel.openTaskById(taskId, onNavigateTab)
                },
                onDismiss = { teamSheetTarget = null }
            )
        }
    }

    // Member Full Detail Inspector Sheet (Admin & Owner ONLY)
    inspectedMember?.let { target ->
        val freshMember = memberships.firstOrNull { it.uid == target.uid } ?: target
        MemberDetailSheet(
            member = freshMember,
            ownerUid = ownerUid,
            privatePii = inspectedMemberPii,
            isLoadingPii = isLoadingInspectedPii,
            allTasks = allTasksList,
            allLeaveRequests = allLeaveRequestsList,
            isOnLeaveToday = freshMember.uid in onLeaveTodayUids,
            canEditDetails = isAdmin,
            onEditMember = {
                inspectedMember = null
                viewModel.clearInspectedMemberPii()
                editingMember = freshMember
            },
            onOpenTask = { taskId ->
                inspectedMember = null
                viewModel.clearInspectedMemberPii()
                viewModel.openTaskById(taskId, onNavigateTab)
            },
            onDismiss = {
                inspectedMember = null
                viewModel.clearInspectedMemberPii()
            }
        )
    }

    // Edit Member Dialog
    editingMember?.let { member ->
        EditMemberDialog(
            member = member,
            teams = teams,
            allMemberships = memberships,
            isCallerOwner = isOwner,
            callerUid = viewModel.userId,
            ownerUid = ownerUid,
            callerRole = effectiveRole,
            onDismiss = { editingMember = null },
            onSave = { name, rawId, desig, role, isTech, teamIds, teamRoles, onComplete ->
                viewModel.updateMemberByAdmin(
                    targetUid = member.uid,
                    displayName = name,
                    rawMemberId = rawId,
                    designation = desig,
                    role = role,
                    isTechMember = isTech,
                    teamIds = teamIds,
                    teamRoles = teamRoles,
                    onComplete = onComplete
                )
            }
        )
    }

    // Edit Pending Invite Slot Dialog
    editingSlot?.let { slot ->
        EditMemberSlotDialog(
            slot = slot,
            teams = teams,
            isAdmin = isAdmin,
            isOwner = isOwner,
            onDismiss = { editingSlot = null },
            onSave = { newRawId, tid, role, desig, isTech, email ->
                viewModel.updateMemberSlot(
                    slot = slot,
                    newRawMemberId = newRawId,
                    teamId = tid,
                    role = role,
                    designation = desig,
                    isTechMember = isTech,
                    assignedEmail = email,
                    onSuccess = { editingSlot = null }
                )
            }
        )
    }

    BackupRestoreDialogsHost(
        exportResult = backupExportResult,
        restorePreview = backupRestorePreview,
        isRestoring = isRestoringBackup,
        progressLabel = backupProgressLabel,
        restoreReport = backupRestoreReport,
        onSaveBackupToUri = { uri -> viewModel.saveBackupToUri(context, uri) },
        onPrepareShareFile = { onReady -> viewModel.prepareBackupShareFile(context, onReady) },
        onDismissExport = { viewModel.clearBackupPreview() },
        onConfirmRestore = { viewModel.confirmNonDestructiveRestore() },
        onDismissRestorePreview = { viewModel.clearRestorePreview() },
        onDismissRestoreReport = { viewModel.clearRestoreReport() }
    )

    inspectedInviteSlot?.let { slot ->
        val canModifySlot = isAdmin || (isCore && slot.createdByUid == viewModel.userId)
        InviteSlotDetailsSheet(
            slot = slot,
            canModify = canModifySlot,
            onDismiss = { inspectedInviteSlot = null },
            onShare = {
                val shareText = viewModel.buildInviteShareText(slot)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Your AERM ID (${slot.memberIdDisplay}) & App Link")
                    putExtra(Intent.EXTRA_TEXT, shareText)
                }
                runCatching {
                    context.startActivity(Intent.createChooser(shareIntent, "Share Member Invite"))
                }
            },
            onResendEmail = { viewModel.resendMemberInvite(slot) },
            onEdit = {
                inspectedInviteSlot = null
                editingSlot = slot
            },
            onDelete = {
                inspectedInviteSlot = null
                pendingDeleteSlot = slot
            }
        )
    }

    inspectedJoinRequest?.let { req ->
        val canDeleteReq = isAdmin || req.requestedByUid == viewModel.userId
        MemberJoinRequestDetailsSheet(
            request = req,
            canReview = isAdmin && req.status == "pending",
            canDelete = canDeleteReq,
            onDismiss = { inspectedJoinRequest = null },
            onApprove = {
                inspectedJoinRequest = null
                viewModel.resolveMemberJoinRequest(req, approve = true)
            },
            onDecline = {
                inspectedJoinRequest = null
                viewModel.resolveMemberJoinRequest(req, approve = false)
            },
            onDelete = {
                inspectedJoinRequest = null
                pendingDeleteJoinRequest = req
            }
        )
    }

    pendingDeleteSlot?.let { slot ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSlot = null },
            title = { Text("Delete Pending Invite?") },
            text = { Text("Delete the pending invite for '${slot.memberIdDisplay}' (${slot.teamName})?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteMemberSlot(slot)
                        pendingDeleteSlot = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_slot_button")
                ) {
                    Text("Delete Invite")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSlot = null }) { Text("Keep Invite") }
            }
        )
    }

    pendingDeleteJoinRequest?.let { req ->
        AlertDialog(
            onDismissRequest = { pendingDeleteJoinRequest = null },
            title = { Text("Delete Member Request?") },
            text = { Text("Delete member invitation request for '${req.memberIdDisplay}' (${req.assignedEmail})?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteMemberJoinRequest(req)
                        pendingDeleteJoinRequest = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_join_req_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteJoinRequest = null }) { Text("Cancel") }
            }
        )
    }

    pendingDeleteMember?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteMember = null },
            title = { Text("Remove Member?") },
            text = {
                Text("Remove ${target.displayName} (${target.memberIdDisplay}) from AERM? Their membership, private PII, and assigned ID slot will be deleted.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteMember(target)
                        pendingDeleteMember = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_member_button")
                ) {
                    Text("Remove Member")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteMember = null }) { Text("Cancel") }
            }
        )
    }

    pendingDeleteTeam?.let { team ->
        val assignedCount = memberships.count { it.belongsToTeam(team.id) }
        AlertDialog(
            onDismissRequest = { pendingDeleteTeam = null },
            title = { Text("Delete Team?") },
            text = {
                val warn = if (assignedCount > 0) {
                    " Note: $assignedCount active member(s) are currently assigned to this team."
                } else ""
                Text("Remove '${team.name}' from AERM?$warn")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteTeam(team.id, team.name)
                        pendingDeleteTeam = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_team_button")
                ) {
                    Text("Delete Team")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTeam = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberDirectoryRow(
    member: WorkspaceMembership,
    ownerUid: String?,
    activeTeamScopeId: String? = null,
    isOnLeave: Boolean,
    isCurrentUserOwner: Boolean,
    canInspectDetails: Boolean,
    canEditDetails: Boolean,
    canEditRoles: Boolean,
    canDeleteMember: Boolean,
    onInspectMember: () -> Unit,
    onEditMember: () -> Unit,
    onPromote: (MemberRole, Boolean) -> Unit,
    onUpdateAccountStatus: (AccountStatus) -> Unit,
    onRemoveFromTeam: (String) -> Unit,
    onDeleteMember: () -> Unit
) {
    val memberTeamIds = member.allTeamIds()
    val memberTeamNames = member.allTeamNames()
    val aermColors = LocalAermColors.current
    val resolvedRole = if (activeTeamScopeId != null && member.belongsToTeam(activeTeamScopeId)) {
        member.roleInTeam(activeTeamScopeId, ownerUid)
    } else {
        member.effectiveRole(ownerUid)
    }
    val hasMixedRoles = member.hasMixedTeamRoles(ownerUid)
    val isMemberOwner = member.isDesignatedOwner(ownerUid)
    var expandQuickRoles by rememberSaveable(member.uid) { mutableStateOf(false) }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = aermColors.subtleSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isMemberOwner) aermColors.warning.copy(alpha = 0.45f) else aermColors.hairline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (canInspectDetails) Modifier.clickable(onClick = onInspectMember) else Modifier
            )
            .testTag("directory_member_card_${member.memberIdNormalized}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Row 1: Tappable Avatar + Full-width Name/Role/Designation + Clean Edit/Delete Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AermAvatar(
                    name = member.displayName,
                    photoBase64 = member.photoBase64,
                    size = 46.dp,
                    accentColor = if (isMemberOwner) aermColors.warning else MaterialTheme.colorScheme.primary,
                    contentDescription = if (canInspectDetails) "Inspect ${member.displayName} details" else "${member.displayName} avatar",
                    modifier = Modifier
                        .then(
                            if (canInspectDetails) {
                                Modifier
                                    .clickable(onClick = onInspectMember)
                                    .testTag("inspect_member_${member.memberIdNormalized}")
                            } else Modifier
                        )
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = member.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isMemberOwner) {
                            RoleBadge(role = MemberRole.OWNER, isTech = false)
                        }
                        if (isOnLeave) {
                            OnLeaveBadge(modifier = Modifier.testTag("on_leave_badge_${member.memberIdNormalized}"))
                        }
                    }
                    Text(
                        text = member.designation.ifBlank { resolvedRole.label },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val lastSeenText = remember(member.lastSeenAt) {
                        val ms = member.lastSeenAt?.toDate()?.time
                        if (ms != null) {
                            val rel = DateUtils.getRelativeTimeSpanString(
                                ms,
                                System.currentTimeMillis(),
                                DateUtils.MINUTE_IN_MILLIS
                            )
                            val exact = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(ms))
                            "Last seen: $rel ($exact)"
                        } else {
                            "Last seen: Not active yet"
                        }
                    }
                    Text(
                        text = lastSeenText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    if (canEditDetails) {
                        IconButton(
                            onClick = onEditMember,
                            modifier = Modifier.size(48.dp).testTag("edit_member_${member.memberIdNormalized}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Edit ${member.displayName}",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (canDeleteMember) {
                        IconButton(
                            onClick = onDeleteMember,
                            modifier = Modifier.size(48.dp).testTag("delete_member_${member.memberIdNormalized}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Remove ${member.displayName}",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // Row 2: Unbroken Monospace AERM ID + Semantic Role Badge + Account Status + Team Chips
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AermIdBadge(memberId = member.memberIdDisplay)
                if (!isMemberOwner) {
                    RoleBadge(
                        role = resolvedRole,
                        isTech = member.isTechMember
                    )
                }
                when (member.accountStatusEnum()) {
                    AccountStatus.INACTIVE -> AermStatusPill("Inactive", aermColors.warningContainer, aermColors.warning)
                    AccountStatus.SUSPENDED -> AermStatusPill("Suspended", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.error)
                    AccountStatus.ACTIVE -> Unit
                }
                memberTeamIds.forEachIndexed { idx, tid ->
                    val tName = memberTeamNames.getOrElse(idx) { tid }
                    val roleInThisTeam = member.roleInTeam(tid, ownerUid)
                    val isElevatedHere = hasMixedRoles && !roleInThisTeam.isOrgWide() &&
                        (roleInThisTeam == MemberRole.TEAM_HEAD || roleInThisTeam == MemberRole.LEADER)
                    val isFocusedTeam = activeTeamScopeId == tid
                    val chipText = if (hasMixedRoles && !roleInThisTeam.isOrgWide()) {
                        "$tName • ${roleInThisTeam.shortLabel()}"
                    } else {
                        tName
                    }
                    val canRemoveChip = canEditRoles && (memberTeamIds.size > 1 || isMemberOwner)
                    Surface(
                        color = when {
                            isFocusedTeam -> aermColors.workspaceContainer
                            isElevatedHere -> aermColors.workspaceContainer.copy(alpha = 0.55f)
                            else -> MaterialTheme.colorScheme.surface
                        },
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(
                            1.dp,
                            if (isFocusedTeam || isElevatedHere) aermColors.workspaceAccent.copy(alpha = 0.45f)
                            else aermColors.hairline
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(
                                start = 8.dp,
                                end = if (canRemoveChip) 4.dp else 8.dp,
                                top = 3.dp,
                                bottom = 3.dp
                            )
                        ) {
                            Text(
                                text = chipText,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isFocusedTeam || isElevatedHere) aermColors.workspaceAccent else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (isFocusedTeam || isElevatedHere) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (canRemoveChip) {
                                Spacer(Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Remove from $tName",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { onRemoveFromTeam(tid) }
                                        .padding(2.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Row 3: Account Status Control (Owner: Active/Inactive/Suspend; Admin: Active/Inactive only)
            if (canEditRoles && !isMemberOwner) {
                HorizontalDivider(color = aermColors.hairline)
                val currentStatus = member.accountStatusEnum()
                val adminBlockedBySuspension = !isCurrentUserOwner && currentStatus == AccountStatus.SUSPENDED
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isCurrentUserOwner) "Account Status (Owner Control)" else "Account Status (Admin Control)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (adminBlockedBySuspension) {
                        Text(
                            text = "Suspended by Owner — only the Organization Owner can reactivate this account.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        val allowedStatuses = if (isCurrentUserOwner) {
                            listOf(AccountStatus.ACTIVE, AccountStatus.INACTIVE, AccountStatus.SUSPENDED)
                        } else {
                            listOf(AccountStatus.ACTIVE, AccountStatus.INACTIVE)
                        }
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            allowedStatuses.forEachIndexed { idx, statusOption ->
                                val selected = currentStatus == statusOption
                                SegmentedButton(
                                    selected = selected,
                                    onClick = {
                                        if (!selected) onUpdateAccountStatus(statusOption)
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(idx, allowedStatuses.size),
                                    modifier = Modifier.testTag("status_${member.memberIdNormalized}_${statusOption.key}")
                                ) {
                                    Text(
                                        text = if (statusOption == AccountStatus.SUSPENDED) "Suspend" else statusOption.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Row 4: Collapsible Quick Role Tray (keeps Directory clean and scannable!)
            if (canEditRoles) {
                HorizontalDivider(color = aermColors.hairline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 40.dp)
                        .clickable { expandQuickRoles = !expandQuickRoles }
                        .testTag("toggle_quick_role_${member.memberIdNormalized}"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ManageAccounts,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (expandQuickRoles) "Hide Quick Role Controls" else "Quick Role Change",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Icon(
                        imageVector = if (expandQuickRoles) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expandQuickRoles) "Collapse roles" else "Expand roles",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                AnimatedVisibility(visible = expandQuickRoles) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            MemberRole.MEMBER,
                            MemberRole.LEADER,
                            MemberRole.TEAM_HEAD,
                            MemberRole.CORE,
                            MemberRole.ADMIN
                        ).forEach { r ->
                            FilterChip(
                                selected = member.role == r.key,
                                onClick = { onPromote(r, member.isTechMember) },
                                label = { Text(r.label, maxLines = 1, softWrap = false) },
                                modifier = Modifier.testTag("promote_${member.memberIdNormalized}_${r.key}")
                            )
                        }
                        if (isCurrentUserOwner) {
                            FilterChip(
                                selected = member.isTechMember,
                                onClick = { onPromote(member.roleEnum(), !member.isTechMember) },
                                label = { Text("Tech Tag", maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InviteSlotDetailsSheet(
    slot: MemberSlot,
    canModify: Boolean,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onResendEmail: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val createdStr = remember(slot.createdAt) {
        val ms = slot.createdAt?.toDate()?.time
        if (ms != null) SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
        else "Just now"
    }
    val role = MemberRole.fromKey(slot.role)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag("invite_slot_details_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = slot.assignedEmail?.takeIf { it.isNotBlank() } ?: slot.memberIdDisplay,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        AermIdBadge(slot.memberIdDisplay)
                        AermStatusPill("Waiting to Join", aermColors.warningContainer, aermColors.warning)
                    }
                }
            }

            HorizontalDivider(color = aermColors.hairline)

            Surface(
                color = aermColors.subtleSurface,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, aermColors.hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Email: ${slot.assignedEmail?.takeIf { it.isNotBlank() } ?: "Not locked to an email"}", style = MaterialTheme.typography.bodyMedium)
                    Text("AERM ID: ${slot.memberIdDisplay}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("Department: ${slot.teamName}", style = MaterialTheme.typography.bodyMedium)
                    Text("Role: ${role.label}", style = MaterialTheme.typography.bodyMedium)
                    Text("Designation: ${slot.designation.ifBlank { "Member" }}", style = MaterialTheme.typography.bodyMedium)
                    Text("Tech Specialist Tag: ${if (slot.isTechMember) "Yes" else "No"}", style = MaterialTheme.typography.bodyMedium)
                    if (slot.requestedByName.isNotBlank()) {
                        Text("Requested By: ${slot.requestedByName}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                    if (slot.approvedByName.isNotBlank()) {
                        Text("Approved By: ${slot.approvedByName}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    } else if (slot.createdByName.isNotBlank()) {
                        Text("Added By: ${slot.createdByName}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                    Text("Invited On: $createdStr", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onShare,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
                if (!slot.assignedEmail.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onResendEmail,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Outlined.Email, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Resend")
                    }
                }
            }

            if (canModify) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onEdit,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("sheet_edit_invite_${slot.memberIdNormalized}")
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Edit Invite")
                    }
                    OutlinedButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("sheet_delete_invite_${slot.memberIdNormalized}")
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Delete")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemberJoinRequestDetailsSheet(
    request: MemberJoinRequest,
    canReview: Boolean,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onApprove: () -> Unit,
    onDecline: () -> Unit,
    onDelete: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val createdStr = remember(request.createdAt) {
        val ms = request.createdAt?.toDate()?.time
        if (ms != null) SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
        else "Just now"
    }
    val reviewedStr = remember(request.reviewedAt, request.updatedAt) {
        val ms = (request.reviewedAt ?: request.updatedAt)?.toDate()?.time
        if (ms != null) SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
        else null
    }
    val statusLabel = when (request.status) {
        "approved" -> "Approved"
        "rejected", "declined" -> "Declined"
        else -> "Pending Approval"
    }
    val (pillBg, pillFg) = when (request.status) {
        "approved" -> aermColors.successContainer to aermColors.success
        "rejected", "declined" -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
        else -> aermColors.warningContainer to aermColors.warning
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag("member_join_request_details_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = request.assignedEmail.ifBlank { request.memberIdDisplay },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        AermIdBadge(request.memberIdDisplay)
                        AermStatusPill(statusLabel, pillBg, pillFg)
                    }
                }
            }

            HorizontalDivider(color = aermColors.hairline)

            Surface(
                color = aermColors.subtleSurface,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, aermColors.hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Email: ${request.assignedEmail}", style = MaterialTheme.typography.bodyMedium)
                    Text("Proposed AERM ID: ${request.memberIdDisplay}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("Department: ${request.teamName}", style = MaterialTheme.typography.bodyMedium)
                    Text("Requested Role: ${MemberRole.fromKey(request.requestedRole).label}", style = MaterialTheme.typography.bodyMedium)
                    Text("Designation: ${request.designation.ifBlank { "Member" }}", style = MaterialTheme.typography.bodyMedium)
                    Text("Requested By: ${request.requestedByName} • $createdStr", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (request.status != "pending") {
                        val reviewer = request.reviewedByName.ifBlank { "Admin" }
                        Text(
                            text = if (reviewedStr != null) "$statusLabel by $reviewer • $reviewedStr" else "$statusLabel by $reviewer",
                            style = MaterialTheme.typography.labelMedium,
                            color = pillFg,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (canReview) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onApprove,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Approve & Invite")
                    }
                    OutlinedButton(
                        onClick = onDecline,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Decline")
                    }
                }
            }

            if (canDelete) {
                OutlinedButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sheet_delete_member_req_${request.id}")
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Delete Request")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

