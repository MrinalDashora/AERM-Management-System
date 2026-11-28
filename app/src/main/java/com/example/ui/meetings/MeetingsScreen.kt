package com.example.ui.meetings

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.example.data.model.MeetingPlatform
import com.example.data.model.MeetingRequest
import com.example.data.model.MemberRole
import com.example.data.model.TeamDescriptor
import com.example.data.model.WorkspaceMeeting
import com.example.data.model.WorkspaceMembership
import com.example.ui.components.AermEmptyState
import com.example.ui.theme.LocalAermColors
import com.example.ui.workspace.UiState
import com.example.ui.workspace.WorkspaceViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class MeetingListTab(val label: String, val tagKey: String) {
    ALL("All", "all"),
    UPCOMING("Upcoming", "upcoming"),
    COMPLETED("Done", "completed"),
    DELETED("Deleted", "deleted")
}

private enum class AdminMeetingAudienceMode(val label: String) {
    ALL_TEAMS("All Teams"),
    TEAMS_AND_INDIVIDUALS("Team(s) + People"),
    INDIVIDUAL_ONLY("Individual(s)")
}

private enum class MemberMeetingAudienceMode(val label: String) {
    MY_TEAM("My Team (+ People)"),
    INDIVIDUAL_ONLY("Individual(s)")
}

private fun formatDateTime(epochMs: Long): String =
    SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(epochMs))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeetingsScreen(
    viewModel: WorkspaceViewModel,
    modifier: Modifier = Modifier
) {
    val meetingsState by viewModel.meetingsUiState.collectAsStateWithLifecycle()
    val meetingRequests by viewModel.meetingRequests.collectAsStateWithLifecycle()
    val myMembership by viewModel.myMembership.collectAsStateWithLifecycle()
    val memberships by viewModel.memberships.collectAsStateWithLifecycle()
    val systemConfig by viewModel.systemConfig.collectAsStateWithLifecycle()
    val workspaceMeta by viewModel.workspaceMeta.collectAsStateWithLifecycle()
    val isGlobalOwner by viewModel.isGlobalOwner.collectAsStateWithLifecycle()
    val isAdminOrOwner by viewModel.isAdminOrOwner.collectAsStateWithLifecycle()
    val effectiveRole by viewModel.effectiveRole.collectAsStateWithLifecycle()
    val pendingOpenMeetingId by viewModel.pendingOpenMeetingId.collectAsStateWithLifecycle()
    val userAccount by viewModel.userAccount.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val aermColors = LocalAermColors.current
    val ownerUid = systemConfig?.ownerUid

    var selectedTabName by rememberSaveable { mutableStateOf(MeetingListTab.ALL.name) }
    val selectedTab = remember(selectedTabName) {
        runCatching { MeetingListTab.valueOf(selectedTabName) }.getOrDefault(MeetingListTab.ALL)
    }
    var showScheduleSheet by rememberSaveable { mutableStateOf(false) }
    var showRequestSheet by rememberSaveable { mutableStateOf(false) }
    var showNoTeamsAlert by rememberSaveable { mutableStateOf(false) }
    var selectedMeeting by remember { mutableStateOf<WorkspaceMeeting?>(null) }
    var editingMeeting by remember { mutableStateOf<WorkspaceMeeting?>(null) }
    var pendingDeleteMeeting by remember { mutableStateOf<WorkspaceMeeting?>(null) }
    var pendingDeleteRequest by remember { mutableStateOf<MeetingRequest?>(null) }
    var momSubmissionMeeting by remember { mutableStateOf<WorkspaceMeeting?>(null) }
    var readingMomMeeting by remember { mutableStateOf<WorkspaceMeeting?>(null) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    LaunchedEffect(pendingOpenMeetingId, meetingsState) {
        val targetId = pendingOpenMeetingId ?: return@LaunchedEffect
        val data = (meetingsState as? UiState.Success)?.data ?: return@LaunchedEffect
        val matched = data.firstOrNull { it.id == targetId }
        if (matched != null) {
            selectedTabName = if (matched.isDeleted) MeetingListTab.DELETED.name else MeetingListTab.ALL.name
            selectedMeeting = matched
        }
        viewModel.consumePendingMeeting()
    }

    val teams = remember(workspaceMeta) { workspaceMeta?.teams() ?: emptyList() }
    val schedulableTeams = remember(teams, isAdminOrOwner, myMembership) {
        if (isAdminOrOwner) teams
        else teams.filter { myMembership?.canScheduleMeetingForTeam(it.id) == true }
    }
    val requestableTeams = remember(teams, isAdminOrOwner, myMembership) {
        if (isAdminOrOwner) emptyList()
        else teams.filter { myMembership?.canRequestMeetingForTeam(it.id) == true }
    }
    val canScheduleDirect = isAdminOrOwner || effectiveRole == MemberRole.CORE || schedulableTeams.isNotEmpty()
    val canRequestMeeting = !isAdminOrOwner && requestableTeams.isNotEmpty()

    val pendingApprovals = remember(meetingRequests, isAdminOrOwner, myMembership) {
        meetingRequests.filter { req ->
            req.status == "pending" && (
                isAdminOrOwner || myMembership?.isHeadOfTeam(req.teamId) == true
                )
        }
    }
    val resolvedApprovals = remember(meetingRequests, isAdminOrOwner, myMembership) {
        meetingRequests.filter { req ->
            req.status != "pending" && (
                isAdminOrOwner || myMembership?.isHeadOfTeam(req.teamId) == true
                )
        }.take(10)
    }
    val myLeaderRequests = remember(meetingRequests, canRequestMeeting, viewModel.userId) {
        if (canRequestMeeting || meetingRequests.any { it.requestedByUid == viewModel.userId }) {
            meetingRequests.filter { it.requestedByUid == viewModel.userId }
        } else emptyList()
    }

    val allMeetingsRaw = (meetingsState as? UiState.Success)?.data ?: emptyList()
    val deletedMeetings = remember(allMeetingsRaw) {
        allMeetingsRaw
            .filter { it.isDeleted }
            .sortedByDescending { it.deletedAt?.toDate()?.time ?: it.updatedAt?.toDate()?.time ?: it.scheduledAtEpochMs }
    }
    val activeMeetingsList = remember(allMeetingsRaw) {
        allMeetingsRaw.filter { !it.isDeleted }
    }
    val ongoingMeetings = remember(activeMeetingsList, nowMs) {
        activeMeetingsList.filter { it.isOngoing(nowMs) }.sortedBy { it.scheduledAtEpochMs }
    }
    val upcomingMeetings = remember(activeMeetingsList, nowMs) {
        activeMeetingsList.filter { !it.isCompleted(nowMs) }.sortedWith(
            compareByDescending<WorkspaceMeeting> { it.isOngoing(nowMs) }.thenBy { it.scheduledAtEpochMs }
        )
    }
    val completedMeetings = remember(activeMeetingsList, nowMs) {
        activeMeetingsList.filter { it.isCompleted(nowMs) }.sortedByDescending {
            it.momSubmittedAt?.toDate()?.time ?: it.scheduledAtEpochMs
        }
    }
    val visibleMeetings = remember(selectedTab, upcomingMeetings, completedMeetings, deletedMeetings) {
        when (selectedTab) {
            MeetingListTab.ALL -> upcomingMeetings + completedMeetings
            MeetingListTab.UPCOMING -> upcomingMeetings
            MeetingListTab.COMPLETED -> completedMeetings
            MeetingListTab.DELETED -> deletedMeetings
        }
    }

    fun openMomFile(meeting: WorkspaceMeeting) {
        viewModel.openMeetingMomAttachment(meeting) { file, mimeType ->
            val fileUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val resolvedMime = mimeType.ifBlank { "*/*" }
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(fileUri, resolvedMime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val opened = runCatching { context.startActivity(viewIntent) }.isSuccess
            if (!opened) {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = resolvedMime
                    putExtra(Intent.EXTRA_STREAM, fileUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    context.startActivity(Intent.createChooser(shareIntent, "Open MOM File"))
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .align(Alignment.TopCenter)
                .widthIn(max = 680.dp)
        ) {
            // 4 Top Tabs: All | Upcoming | Done | Deleted
            Surface(color = MaterialTheme.colorScheme.surface) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    MeetingListTab.entries.forEachIndexed { idx, tab ->
                        val isSelected = selectedTab == tab
                        val count = when (tab) {
                            MeetingListTab.ALL -> activeMeetingsList.size
                            MeetingListTab.UPCOMING -> upcomingMeetings.size
                            MeetingListTab.COMPLETED -> completedMeetings.size
                            MeetingListTab.DELETED -> deletedMeetings.size
                        }
                        val tabText = if (meetingsState is UiState.Success) "${tab.label} ($count)" else tab.label
                        SegmentedButton(
                            selected = isSelected,
                            onClick = { selectedTabName = tab.name },
                            icon = {},
                            shape = SegmentedButtonDefaults.itemShape(idx, MeetingListTab.entries.size),
                            modifier = Modifier.testTag("meetings_tab_${tab.tagKey}")
                        ) {
                            Text(
                                text = tabText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = aermColors.hairline)

            when (val state = meetingsState) {
                UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(state.message, color = MaterialTheme.colorScheme.error)
                    }
                }
                is UiState.Success -> {
                    val showRequestsInTab = selectedTab == MeetingListTab.ALL || selectedTab == MeetingListTab.UPCOMING
                    val showRecentDecisions = selectedTab == MeetingListTab.ALL && resolvedApprovals.isNotEmpty() && myLeaderRequests.isEmpty()
                    val hasAnyItems = visibleMeetings.isNotEmpty() ||
                        (showRequestsInTab && (pendingApprovals.isNotEmpty() || myLeaderRequests.isNotEmpty())) ||
                        showRecentDecisions

                    if (!hasAnyItems) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val (emptyTitle, emptySub) = when (selectedTab) {
                                MeetingListTab.UPCOMING -> "No Upcoming or Ongoing Meetings" to if (canRequestMeeting && !canScheduleDirect) {
                                    "Tap 'Request Meeting' below to request a team session with your Team Head or Admin."
                                } else {
                                    "Scheduled Google Meet, Zoom, and external sessions sync automatically across all devices."
                                }
                                MeetingListTab.COMPLETED -> "No Completed Meetings Yet" to
                                    "Meetings move here after the organizer submits the Minutes of Meeting (MOM) and marks them Completed."
                                MeetingListTab.DELETED -> "No Deleted Meetings" to
                                    "Cancelled or deleted meetings appear here with the name of who deleted them."
                                MeetingListTab.ALL -> "No Meetings Scheduled" to if (canRequestMeeting && !canScheduleDirect) {
                                    "Tap 'Request Meeting' below to request a team session."
                                } else {
                                    "Schedule an All-Teams, Multi-Team, Team, or Direct 1:1 / Group meeting below."
                                }
                            }
                            AermEmptyState(
                                icon = Icons.Outlined.EventAvailable,
                                title = emptyTitle,
                                subtitle = emptySub
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().testTag("meetings_list"),
                            contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (showRequestsInTab && pendingApprovals.isNotEmpty()) {
                                item(key = "pending_meeting_approvals") {
                                    Card(
                                        shape = MaterialTheme.shapes.large,
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(
                                                "Pending Meeting Requests (${pendingApprovals.size})",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            pendingApprovals.forEachIndexed { idx, req ->
                                                MeetingRequestApprovalRow(
                                                    request = req,
                                                    onApprove = { viewModel.resolveMeetingRequest(req, approve = true) },
                                                    onDecline = { viewModel.resolveMeetingRequest(req, approve = false) },
                                                    onDelete = { pendingDeleteRequest = req }
                                                )
                                                if (idx < pendingApprovals.lastIndex) {
                                                    HorizontalDivider(color = aermColors.hairline)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (showRequestsInTab && myLeaderRequests.isNotEmpty()) {
                                item(key = "my_leader_meeting_requests") {
                                    MeetingRequestHistoryCard(
                                        title = "Your Meeting Requests",
                                        requests = myLeaderRequests,
                                        canDeleteRequest = { req ->
                                            isAdminOrOwner || req.requestedByUid == viewModel.userId || myMembership?.isHeadOfTeam(req.teamId) == true
                                        },
                                        onDeleteRequest = { req -> pendingDeleteRequest = req }
                                    )
                                }
                            }

                            if (showRecentDecisions) {
                                item(key = "recent_meeting_decisions") {
                                    MeetingRequestHistoryCard(
                                        title = "Recent Meeting Decisions",
                                        requests = resolvedApprovals,
                                        collapsible = true,
                                        initiallyExpanded = false,
                                        canDeleteRequest = { req ->
                                            isAdminOrOwner || req.requestedByUid == viewModel.userId || myMembership?.isHeadOfTeam(req.teamId) == true
                                        },
                                        onDeleteRequest = { req -> pendingDeleteRequest = req }
                                    )
                                }
                            }

                            items(visibleMeetings, key = { it.id }) { meeting ->
                                val canModify = !meeting.isDeleted && (isAdminOrOwner || meeting.organizerUid == viewModel.userId)
                                val canSubmitMom = !meeting.isDeleted && !meeting.isCompleted(nowMs) &&
                                    (isAdminOrOwner || meeting.organizerUid == viewModel.userId)
                                MeetingCard(
                                    meeting = meeting,
                                    isCompleted = meeting.isCompleted(nowMs),
                                    isOngoing = meeting.isOngoing(nowMs),
                                    canDelete = canModify,
                                    canSubmitMom = canSubmitMom,
                                    onCardClick = { selectedMeeting = meeting },
                                    onEditClick = { editingMeeting = meeting },
                                    onDeleteClick = { pendingDeleteMeeting = meeting },
                                    onSubmitMomClick = { momSubmissionMeeting = meeting },
                                    onOpenMomFile = { openMomFile(meeting) },
                                    onReadMomNotes = { readingMomMeeting = meeting },
                                    onJoinClick = { link ->
                                        runCatching {
                                            val normalized = if (link.startsWith("http")) link else "https://$link"
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)))
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (canScheduleDirect || canRequestMeeting) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (canRequestMeeting) {
                    FloatingActionButton(
                        onClick = {
                            if (requestableTeams.isEmpty()) showNoTeamsAlert = true else showRequestSheet = true
                        },
                        containerColor = if (canScheduleDirect) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primary,
                        contentColor = if (canScheduleDirect) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("request_meeting_fab")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Text("Request Meeting", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                if (canScheduleDirect) {
                    FloatingActionButton(
                        onClick = { showScheduleSheet = true },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("schedule_meeting_fab")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Text("Schedule Meeting", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }

    val effectiveMembership = myMembership ?: if (isGlobalOwner) {
        WorkspaceMembership(
            uid = viewModel.userId,
            teamId = teams.firstOrNull()?.id ?: "executive",
            teamName = teams.firstOrNull()?.name ?: "All Teams",
            role = MemberRole.OWNER.key,
            displayName = userAccount?.displayName ?: "Owner"
        )
    } else null

    if (showNoTeamsAlert) {
        AlertDialog(
            onDismissRequest = { showNoTeamsAlert = false },
            title = { Text("No Assigned Team") },
            text = { Text("You need an active team assignment before requesting a team meeting.") },
            confirmButton = {
                TextButton(onClick = { showNoTeamsAlert = false }) { Text("OK") }
            }
        )
    }

    if (showScheduleSheet && effectiveMembership != null) {
        ScheduleMeetingBottomSheet(
            titleHeading = "Schedule Meeting",
            submitLabel = "Schedule & Sync Across Devices",
            myMembership = effectiveMembership,
            teams = if (isAdminOrOwner) teams else schedulableTeams,
            allMemberships = memberships,
            ownerUid = ownerUid,
            isAdminOrOwner = isAdminOrOwner,
            isRequestMode = false,
            onDismiss = { showScheduleSheet = false },
            onSubmit = { subject, desc, platform, link, whenMs, scope, teamId, teamName, multiTeamIds, multiTeamNames, invitedUids, invitedNames ->
                showScheduleSheet = false
                viewModel.scheduleMeeting(
                    subject = subject,
                    description = desc,
                    platform = platform,
                    meetingLink = link,
                    scheduledAtEpochMs = whenMs,
                    scope = scope,
                    targetTeamId = teamId,
                    targetTeamName = teamName,
                    targetTeamIds = multiTeamIds,
                    targetTeamNames = multiTeamNames,
                    invitedMemberUids = invitedUids,
                    invitedMemberNames = invitedNames
                )
            }
        )
    }

    if (showRequestSheet && effectiveMembership != null && requestableTeams.isNotEmpty()) {
        ScheduleMeetingBottomSheet(
            titleHeading = "Request Team Meeting",
            submitLabel = "Send Request to Head / Admin",
            myMembership = effectiveMembership,
            teams = requestableTeams,
            allMemberships = memberships,
            ownerUid = ownerUid,
            isAdminOrOwner = false,
            isRequestMode = true,
            onDismiss = { showRequestSheet = false },
            onSubmit = { subject, desc, platform, link, whenMs, _, teamId, teamName, _, _, invitedUids, invitedNames ->
                showRequestSheet = false
                viewModel.submitMeetingRequest(
                    subject = subject,
                    description = desc,
                    platform = platform,
                    meetingLink = link,
                    scheduledAtEpochMs = whenMs,
                    teamId = teamId,
                    teamName = teamName,
                    invitedMemberUids = invitedUids,
                    invitedMemberNames = invitedNames
                )
            }
        )
    }

    editingMeeting?.let { targetMeeting ->
        if (effectiveMembership != null) {
            val editTeams = if (isAdminOrOwner) {
                teams
            } else {
                schedulableTeams.ifEmpty {
                    if (targetMeeting.targetTeamId.isNotBlank() && targetMeeting.targetTeamId !in listOf("all", "multi", "individual")) {
                        listOf(TeamDescriptor(targetMeeting.targetTeamId, targetMeeting.targetTeamName))
                    } else emptyList()
                }
            }
            ScheduleMeetingBottomSheet(
                titleHeading = "Edit Meeting",
                submitLabel = "Save Meeting Changes",
                myMembership = effectiveMembership,
                teams = editTeams,
                allMemberships = memberships,
                ownerUid = ownerUid,
                isAdminOrOwner = isAdminOrOwner,
                isRequestMode = false,
                initialMeeting = targetMeeting,
                onDismiss = { editingMeeting = null },
                onSubmit = { subject, desc, platform, link, whenMs, scope, teamId, teamName, multiTeamIds, multiTeamNames, invitedUids, invitedNames ->
                    viewModel.updateMeeting(
                        meeting = targetMeeting,
                        subject = subject,
                        description = desc,
                        platform = platform,
                        meetingLink = link,
                        scheduledAtEpochMs = whenMs,
                        scope = scope,
                        targetTeamId = teamId,
                        targetTeamName = teamName,
                        targetTeamIds = multiTeamIds,
                        targetTeamNames = multiTeamNames,
                        invitedMemberUids = invitedUids,
                        invitedMemberNames = invitedNames,
                        onSuccess = { editingMeeting = null }
                    )
                }
            )
        }
    }

    selectedMeeting?.let { meeting ->
        val freshMeeting = allMeetingsRaw.firstOrNull { it.id == meeting.id } ?: meeting
        val canDelete = !freshMeeting.isDeleted && (isAdminOrOwner || freshMeeting.organizerUid == viewModel.userId)
        val canSubmitMom = !freshMeeting.isDeleted && !freshMeeting.isCompleted(nowMs) &&
            (isAdminOrOwner || freshMeeting.organizerUid == viewModel.userId)
        MeetingDetailModalSheet(
            meeting = freshMeeting,
            isCompleted = freshMeeting.isCompleted(nowMs),
            isOngoing = freshMeeting.isOngoing(nowMs),
            canDelete = canDelete,
            canSubmitMom = canSubmitMom,
            onDismiss = { selectedMeeting = null },
            onJoinClick = { link ->
                runCatching {
                    val normalized = if (link.startsWith("http")) link else "https://$link"
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)))
                }
            },
            onSubmitMomClick = {
                selectedMeeting = null
                momSubmissionMeeting = freshMeeting
            },
            onOpenMomFile = { openMomFile(freshMeeting) },
            onEditClick = {
                selectedMeeting = null
                editingMeeting = freshMeeting
            },
            onDeleteClick = {
                selectedMeeting = null
                pendingDeleteMeeting = freshMeeting
            }
        )
    }

    momSubmissionMeeting?.let { targetMeeting ->
        SubmitMeetingMomSheet(
            meeting = targetMeeting,
            onDismiss = { momSubmissionMeeting = null },
            onSubmitMom = { notes, fileUri, onDone ->
                viewModel.submitMeetingMomAndComplete(
                    meeting = targetMeeting,
                    momSummary = notes,
                    momFileUri = fileUri,
                    onComplete = { err ->
                        onDone(err)
                        if (err == null) {
                            momSubmissionMeeting = null
                        }
                    }
                )
            }
        )
    }

    readingMomMeeting?.let { targetMeeting ->
        val submittedAtStr = targetMeeting.momSubmittedAt?.toDate()?.time?.let { formatDateTime(it) }
        AlertDialog(
            onDismissRequest = { readingMomMeeting = null },
            title = { Text("Minutes of Meeting (MOM)") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = targetMeeting.subject,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    val byText = buildString {
                        append("Submitted by ${targetMeeting.momSubmittedByName.ifBlank { targetMeeting.organizerName }}")
                        if (submittedAtStr != null) append(" • $submittedAtStr")
                    }
                    Text(
                        text = byText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (targetMeeting.momSummary.isNotBlank()) {
                        HorizontalDivider(color = aermColors.hairline)
                        Text(
                            text = targetMeeting.momSummary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (targetMeeting.hasMomAttachment && targetMeeting.momFileName.isNotBlank()) {
                        HorizontalDivider(color = aermColors.hairline)
                        OutlinedButton(
                            onClick = { openMomFile(targetMeeting) },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Outlined.Description, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Open ${targetMeeting.momFileName}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { readingMomMeeting = null }) { Text("Close") }
            }
        )
    }

    pendingDeleteMeeting?.let { meeting ->
        AlertDialog(
            onDismissRequest = { pendingDeleteMeeting = null },
            title = { Text("Delete Meeting?") },
            text = {
                Text(
                    "Delete '${meeting.subject}' (${meeting.audienceSummary()})? It will move to the Deleted tab showing your name as the person who deleted it."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteMeeting(meeting)
                        pendingDeleteMeeting = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_meeting_button")
                ) {
                    Text("Delete Meeting")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteMeeting = null }) {
                    Text("Keep")
                }
            }
        )
    }

    pendingDeleteRequest?.let { req ->
        AlertDialog(
            onDismissRequest = { pendingDeleteRequest = null },
            title = { Text("Delete Meeting Request?") },
            text = {
                Text("Remove meeting request '${req.subject}' (${req.teamName}) from this list?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteMeetingRequest(req)
                        pendingDeleteRequest = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_meeting_req_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRequest = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun MeetingRequestApprovalRow(
    request: MeetingRequest,
    onApprove: () -> Unit,
    onDecline: () -> Unit,
    onDelete: () -> Unit
) {
    val whenStr = remember(request.scheduledAtEpochMs) { formatDateTime(request.scheduledAtEpochMs) }
    val requestedAtStr = remember(request.createdAt) {
        val ms = request.createdAt?.toDate()?.time
        if (ms != null) formatDateTime(ms) else null
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = request.subject,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(48.dp).testTag("delete_pending_meeting_req_${request.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete meeting request ${request.subject}",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
        Text(
            "${request.teamName} • Meeting: $whenStr",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = buildString {
                append("Requested by ${request.requestedByName}")
                if (requestedAtStr != null) append(" on $requestedAtStr")
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (request.invitedMemberNames.isNotEmpty()) {
            Text(
                text = "Invited Individuals: ${request.invitedMemberNames.joinToString(", ")}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onApprove,
                modifier = Modifier.weight(1f).height(48.dp).testTag("approve_meeting_req_${request.id}")
            ) {
                Text("Approve & Schedule")
            }
            OutlinedButton(
                onClick = onDecline,
                modifier = Modifier.weight(1f).height(48.dp).testTag("decline_meeting_req_${request.id}")
            ) {
                Text("Decline")
            }
        }
    }
}

@Composable
private fun MeetingRequestHistoryCard(
    title: String,
    requests: List<MeetingRequest>,
    canDeleteRequest: (MeetingRequest) -> Boolean,
    onDeleteRequest: (MeetingRequest) -> Unit,
    collapsible: Boolean = false,
    initiallyExpanded: Boolean = true
) {
    val aermColors = LocalAermColors.current
    var expanded by rememberSaveable(title, collapsible) { mutableStateOf(initiallyExpanded) }
    val showContent = !collapsible || expanded

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, aermColors.hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (collapsible) {
                            Modifier
                                .clickable { expanded = !expanded }
                                .testTag("toggle_meeting_decisions_dropdown")
                        } else Modifier
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        color = aermColors.workspaceContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = requests.size.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = aermColors.workspaceAccent,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                if (collapsible) {
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            AnimatedVisibility(visible = showContent) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (collapsible) {
                        HorizontalDivider(color = aermColors.hairline)
                    }
                    requests.forEachIndexed { idx, req ->
                        val decisionLabel = when (req.status) {
                            "approved" -> "Approved"
                            "rejected", "declined" -> "Declined"
                            else -> "Pending"
                        }
                        val decisionTimestamp = (req.reviewedAt ?: req.updatedAt)?.toDate()?.time
                        val decisionTimeStr = remember(decisionTimestamp) {
                            if (decisionTimestamp != null) formatDateTime(decisionTimestamp) else null
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    req.subject,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${req.teamName} • ${SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(req.scheduledAtEpochMs))}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (req.status != "pending") {
                                    val reviewer = req.reviewedByName.ifBlank { "Reviewer" }
                                    val auditText = if (decisionTimeStr != null) {
                                        "$decisionLabel by $reviewer • $decisionTimeStr"
                                    } else {
                                        "$decisionLabel by $reviewer"
                                    }
                                    Text(
                                        text = auditText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (req.status == "approved") aermColors.success else MaterialTheme.colorScheme.error
                                    )
                                } else {
                                    val reqAt = req.createdAt?.toDate()?.time?.let { formatDateTime(it) }
                                    if (reqAt != null) {
                                        Text(
                                            text = "Requested on $reqAt",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = when (req.status) {
                                        "approved" -> aermColors.successContainer
                                        "rejected", "declined" -> MaterialTheme.colorScheme.errorContainer
                                        else -> aermColors.warningContainer
                                    },
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = decisionLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when (req.status) {
                                            "approved" -> aermColors.success
                                            "rejected", "declined" -> MaterialTheme.colorScheme.error
                                            else -> aermColors.warning
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                if (canDeleteRequest(req)) {
                                    IconButton(
                                        onClick = { onDeleteRequest(req) },
                                        modifier = Modifier.size(48.dp).testTag("delete_meeting_req_${req.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete meeting request ${req.subject}",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                        if (idx < requests.lastIndex) {
                            HorizontalDivider(color = aermColors.hairline)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeetingCard(
    meeting: WorkspaceMeeting,
    isCompleted: Boolean,
    isOngoing: Boolean,
    canDelete: Boolean,
    canSubmitMom: Boolean,
    onCardClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onSubmitMomClick: () -> Unit,
    onOpenMomFile: () -> Unit,
    onReadMomNotes: () -> Unit,
    onJoinClick: (String) -> Unit
) {
    val aermColors = LocalAermColors.current
    val dateLabel = remember(meeting.scheduledAtEpochMs) {
        SimpleDateFormat("EEE, dd MMM yyyy • hh:mm a", Locale.getDefault())
            .format(Date(meeting.scheduledAtEpochMs))
    }
    val scheduledOnLabel = remember(meeting.createdAt) {
        val ms = meeting.createdAt?.toDate()?.time
        if (ms != null) formatDateTime(ms) else "Just now"
    }
    val deletedAtLabel = remember(meeting.deletedAt) {
        val ms = meeting.deletedAt?.toDate()?.time
        if (ms != null) formatDateTime(ms) else null
    }
    val momSubmittedLabel = remember(meeting.momSubmittedAt) {
        val ms = meeting.momSubmittedAt?.toDate()?.time
        if (ms != null) formatDateTime(ms) else null
    }
    val platform = MeetingPlatform.fromKey(meeting.platform)
    val audienceText = remember(meeting) { meeting.audienceSummary() }

    val cardBorderColor = when {
        meeting.isDeleted -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
        isOngoing -> aermColors.priorityAccent
        else -> aermColors.hairline
    }
    val cardContainerColor = when {
        meeting.isDeleted -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.16f)
        isOngoing -> aermColors.priorityContainer.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.surface
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cardContainerColor),
        border = BorderStroke(if (isOngoing) 1.5.dp else 1.dp, cardBorderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCardClick)
            .testTag("meeting_card_${meeting.id}")
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(color = aermColors.workspaceContainer, shape = MaterialTheme.shapes.small) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Videocam,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = aermColors.workspaceAccent
                            )
                            Text(
                                text = platform.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = aermColors.workspaceAccent,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    val (statusBg, statusFg, statusText) = when {
                        meeting.isDeleted -> Triple(
                            MaterialTheme.colorScheme.errorContainer,
                            MaterialTheme.colorScheme.error,
                            "Deleted"
                        )
                        isCompleted -> Triple(
                            aermColors.successContainer,
                            aermColors.success,
                            "Completed"
                        )
                        isOngoing -> Triple(
                            aermColors.priorityContainer,
                            aermColors.priorityAccent,
                            "Ongoing"
                        )
                        else -> Triple(
                            aermColors.warningContainer,
                            aermColors.warning,
                            "Upcoming"
                        )
                    }
                    Surface(color = statusBg, shape = MaterialTheme.shapes.small) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isOngoing && !meeting.isDeleted && !isCompleted) {
                                Icon(
                                    imageVector = Icons.Rounded.FiberManualRecord,
                                    contentDescription = null,
                                    tint = statusFg,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelMedium,
                                color = statusFg,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Surface(
                        color = aermColors.subtleSurface,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, aermColors.hairline)
                    ) {
                        Text(
                            text = audienceText,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (canDelete) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        if (!isCompleted) {
                            IconButton(
                                onClick = onEditClick,
                                modifier = Modifier.size(48.dp).testTag("edit_meeting_${meeting.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Edit meeting ${meeting.subject}",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        IconButton(
                            onClick = onDeleteClick,
                            modifier = Modifier.size(48.dp).testTag("delete_meeting_${meeting.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete meeting ${meeting.subject}",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            Text(meeting.subject, style = MaterialTheme.typography.titleLarge)
            if (meeting.description.isNotBlank()) {
                Text(
                    meeting.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (meeting.isDeleted) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth().testTag("deleted_by_banner_${meeting.id}")
                ) {
                    val deleter = meeting.deletedByName.ifBlank { "Admin" }
                    val text = if (deletedAtLabel != null) {
                        "Deleted by $deleter • $deletedAtLabel"
                    } else {
                        "Deleted by $deleter"
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "Meeting Time: $dateLabel",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Scheduled on $scheduledOnLabel by ${meeting.organizerName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (meeting.invitedMemberNames.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Group,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Invited: ${meeting.invitedMemberNames.joinToString(", ")}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Clickable Minutes of Meeting (MOM) section below Completed meetings
            if (!meeting.isDeleted && meeting.hasMom()) {
                Surface(
                    color = aermColors.successContainer.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, aermColors.success.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (meeting.hasMomAttachment && meeting.momSummary.isBlank()) {
                                onOpenMomFile()
                            } else {
                                onReadMomNotes()
                            }
                        }
                        .testTag("meeting_mom_card_${meeting.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                tint = aermColors.success,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Minutes of Meeting (MOM)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = aermColors.success
                            )
                        }
                        val submitter = meeting.momSubmittedByName.ifBlank { meeting.organizerName }
                        Text(
                            text = if (momSubmittedLabel != null) {
                                "Submitted by $submitter • $momSubmittedLabel"
                            } else {
                                "Submitted by $submitter"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (meeting.momSummary.isNotBlank()) {
                            Text(
                                text = meeting.momSummary,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (meeting.hasMomAttachment && meeting.momFileName.isNotBlank()) {
                            OutlinedButton(
                                onClick = onOpenMomFile,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("open_mom_file_${meeting.id}")
                            ) {
                                Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Open MOM: ${meeting.momFileName}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else if (meeting.momSummary.isNotBlank()) {
                            Text(
                                text = "Tap to read full MOM notes",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (!meeting.isDeleted) {
                OutlinedButton(
                    onClick = { onJoinClick(meeting.meetingLink) },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("join_meeting_${meeting.id}")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (isCompleted) "Open ${platform.label} Link" else "Join ${platform.label}")
                }

                if (canSubmitMom) {
                    Button(
                        onClick = onSubmitMomClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("submit_mom_button_${meeting.id}")
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Submit MOM & Mark Completed")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MeetingDetailModalSheet(
    meeting: WorkspaceMeeting,
    isCompleted: Boolean,
    isOngoing: Boolean,
    canDelete: Boolean,
    canSubmitMom: Boolean,
    onDismiss: () -> Unit,
    onJoinClick: (String) -> Unit,
    onSubmitMomClick: () -> Unit,
    onOpenMomFile: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val platform = MeetingPlatform.fromKey(meeting.platform)
    val dateLabel = remember(meeting.scheduledAtEpochMs) {
        SimpleDateFormat("EEE, dd MMM yyyy • hh:mm a", Locale.getDefault())
            .format(Date(meeting.scheduledAtEpochMs))
    }
    val scheduledOnLabel = remember(meeting.createdAt) {
        val ms = meeting.createdAt?.toDate()?.time
        if (ms != null) formatDateTime(ms) else "Just now"
    }
    val deletedAtLabel = remember(meeting.deletedAt) {
        val ms = meeting.deletedAt?.toDate()?.time
        if (ms != null) formatDateTime(ms) else null
    }
    val momSubmittedLabel = remember(meeting.momSubmittedAt) {
        val ms = meeting.momSubmittedAt?.toDate()?.time
        if (ms != null) formatDateTime(ms) else null
    }
    val teamNames = remember(meeting) { meeting.resolvedTeamNames() }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag("meeting_detail_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = aermColors.workspaceContainer, shape = MaterialTheme.shapes.small) {
                        Text(
                            text = platform.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = aermColors.workspaceAccent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    val (statusBg, statusFg, statusLabel) = when {
                        meeting.isDeleted -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.error, "Deleted")
                        isCompleted -> Triple(aermColors.successContainer, aermColors.success, "Completed")
                        isOngoing -> Triple(aermColors.priorityContainer, aermColors.priorityAccent, "Ongoing")
                        else -> Triple(aermColors.warningContainer, aermColors.warning, "Upcoming")
                    }
                    Surface(color = statusBg, shape = MaterialTheme.shapes.small) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = statusFg,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                if (canDelete) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!isCompleted) {
                            IconButton(
                                onClick = onEditClick,
                                modifier = Modifier.size(48.dp).testTag("detail_edit_meeting_${meeting.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Edit meeting",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        IconButton(
                            onClick = onDeleteClick,
                            modifier = Modifier.size(48.dp).testTag("detail_delete_meeting_${meeting.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete meeting",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            Text(meeting.subject, style = MaterialTheme.typography.headlineMedium)

            if (meeting.isDeleted) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val deleter = meeting.deletedByName.ifBlank { "Admin" }
                    Text(
                        text = if (deletedAtLabel != null) "Deleted by $deleter • $deletedAtLabel" else "Deleted by $deleter",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Text(
                text = "Meeting Time: $dateLabel",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Scheduled On: $scheduledOnLabel",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Organizer: ${meeting.organizerName}",
                style = MaterialTheme.typography.bodyLarge
            )
            if (teamNames.isNotEmpty()) {
                Text(
                    text = "Team(s): ${teamNames.joinToString(", ")}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            if (meeting.invitedMemberNames.isNotEmpty()) {
                Text(
                    text = "Individual Invitees: ${meeting.invitedMemberNames.joinToString(", ")}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            if (meeting.description.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = meeting.description,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (!meeting.isDeleted && meeting.hasMom()) {
                Surface(
                    color = aermColors.successContainer.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, aermColors.success.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.Description, contentDescription = null, tint = aermColors.success)
                            Text(
                                text = "Minutes of Meeting (MOM)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = aermColors.success
                            )
                        }
                        val submitter = meeting.momSubmittedByName.ifBlank { meeting.organizerName }
                        Text(
                            text = if (momSubmittedLabel != null) "Submitted by $submitter • $momSubmittedLabel" else "Submitted by $submitter",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (meeting.momSummary.isNotBlank()) {
                            Text(
                                text = meeting.momSummary,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        if (meeting.hasMomAttachment && meeting.momFileName.isNotBlank()) {
                            Button(
                                onClick = onOpenMomFile,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("detail_open_mom_${meeting.id}")
                            ) {
                                Icon(Icons.Outlined.AttachFile, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Open ${meeting.momFileName}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            if (!meeting.isDeleted) {
                Text(
                    text = "Link: ${meeting.meetingLink}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = { onJoinClick(meeting.meetingLink) },
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("detail_join_meeting_${meeting.id}")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Join ${platform.label}")
                }

                if (canSubmitMom) {
                    Button(
                        onClick = onSubmitMomClick,
                        colors = ButtonDefaults.buttonColors(containerColor = aermColors.success),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("detail_submit_mom_${meeting.id}")
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Submit MOM & Mark Completed")
                    }
                }

                if (canDelete) {
                    OutlinedButton(
                        onClick = onDeleteClick,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Delete Meeting")
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubmitMeetingMomSheet(
    meeting: WorkspaceMeeting,
    onDismiss: () -> Unit,
    onSubmitMom: (notes: String, fileUri: Uri?, onDone: (String?) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val aermColors = LocalAermColors.current
    var momNotes by rememberSaveable(meeting.id) { mutableStateOf("") }
    var pickedUri by remember(meeting.id) { mutableStateOf<Uri?>(null) }
    var pickedFileName by remember(meeting.id) { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pickedUri = uri
            pickedFileName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
            }.getOrNull().orEmpty().ifBlank { uri.lastPathSegment ?: "MOM_Document" }
            errorMessage = null
        }
    }

    val canMarkCompleted = (momNotes.isNotBlank() || pickedUri != null) && !isSubmitting

    ModalBottomSheet(onDismissRequest = { if (!isSubmitting) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag("submit_mom_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Submit Minutes of Meeting (MOM)",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Meeting: ${meeting.subject}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Surface(
                color = aermColors.workspaceContainer.copy(alpha = 0.45f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Attach a MOM file (PDF, Doc, Image) or type the meeting notes below. Once submitted, the meeting status will change to Completed and all attendees can read the MOM.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }

            OutlinedButton(
                onClick = { filePicker.launch(arrayOf("*/*")) },
                enabled = !isSubmitting,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pick_mom_file_button")
            ) {
                Icon(Icons.Outlined.UploadFile, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (pickedUri == null) "Attach MOM File (PDF / Doc / Image)" else "Replace MOM File")
            }

            if (pickedUri != null) {
                Surface(
                    color = aermColors.successContainer.copy(alpha = 0.5f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.AttachFile, contentDescription = null, tint = aermColors.success)
                            Text(
                                text = pickedFileName,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                pickedUri = null
                                pickedFileName = ""
                            },
                            enabled = !isSubmitting
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Remove MOM file")
                        }
                    }
                }
            }

            OutlinedTextField(
                value = momNotes,
                onValueChange = {
                    momNotes = it
                    errorMessage = null
                },
                label = { Text("MOM Notes / Action Items (Optional if file attached)") },
                placeholder = { Text("Key decisions, owners, next steps...") },
                minLines = 4,
                maxLines = 8,
                enabled = !isSubmitting,
                modifier = Modifier.fillMaxWidth().testTag("mom_notes_input")
            )

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Button(
                onClick = {
                    isSubmitting = true
                    errorMessage = null
                    onSubmitMom(momNotes.trim(), pickedUri) { err ->
                        isSubmitting = false
                        if (err != null) {
                            errorMessage = err
                        }
                    }
                },
                enabled = canMarkCompleted,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("confirm_submit_mom_complete_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Submitting MOM…")
                } else {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Submit MOM & Mark Completed")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ScheduleMeetingBottomSheet(
    titleHeading: String,
    submitLabel: String,
    myMembership: WorkspaceMembership,
    teams: List<TeamDescriptor>,
    allMemberships: List<WorkspaceMembership>,
    ownerUid: String?,
    isAdminOrOwner: Boolean,
    isRequestMode: Boolean,
    initialMeeting: WorkspaceMeeting? = null,
    onDismiss: () -> Unit,
    onSubmit: (
        subject: String,
        description: String,
        platform: MeetingPlatform,
        link: String,
        whenMs: Long,
        scope: String,
        teamId: String,
        teamName: String,
        targetTeamIds: List<String>,
        targetTeamNames: List<String>,
        invitedMemberUids: List<String>,
        invitedMemberNames: List<String>
    ) -> Unit
) {
    val canPickSingleTeam = teams.size > 1
    var subject by rememberSaveable(initialMeeting?.id) { mutableStateOf(initialMeeting?.subject.orEmpty()) }
    var description by rememberSaveable(initialMeeting?.id) { mutableStateOf(initialMeeting?.description.orEmpty()) }
    var platform by rememberSaveable(initialMeeting?.id) {
        mutableStateOf(
            initialMeeting?.platform?.let { MeetingPlatform.fromKey(it) } ?: MeetingPlatform.GOOGLE_MEET
        )
    }
    var meetingLink by rememberSaveable(initialMeeting?.id) { mutableStateOf(initialMeeting?.meetingLink.orEmpty()) }

    // Admin/Owner audience mode (supports All Teams, Single/Multi Team + Individuals, or Individuals Only)
    var adminModeName by rememberSaveable(initialMeeting?.id) {
        val initial = when (initialMeeting?.scope) {
            "all_teams" -> AdminMeetingAudienceMode.ALL_TEAMS
            "multi_team", "specific_team" -> AdminMeetingAudienceMode.TEAMS_AND_INDIVIDUALS
            "individual" -> AdminMeetingAudienceMode.INDIVIDUAL_ONLY
            else -> AdminMeetingAudienceMode.ALL_TEAMS
        }
        mutableStateOf(initial.name)
    }
    val adminMode = runCatching { AdminMeetingAudienceMode.valueOf(adminModeName) }
        .getOrDefault(AdminMeetingAudienceMode.ALL_TEAMS)

    // Non-Admin (Head / Core) audience mode: My Team (+ optional individuals) OR Individual(s) Only
    var memberModeName by rememberSaveable(initialMeeting?.id) {
        val initial = when {
            isRequestMode -> MemberMeetingAudienceMode.MY_TEAM
            initialMeeting?.scope == "individual" -> MemberMeetingAudienceMode.INDIVIDUAL_ONLY
            teams.isEmpty() -> MemberMeetingAudienceMode.INDIVIDUAL_ONLY
            else -> MemberMeetingAudienceMode.MY_TEAM
        }
        mutableStateOf(initial.name)
    }
    val memberMode = runCatching { MemberMeetingAudienceMode.valueOf(memberModeName) }
        .getOrDefault(MemberMeetingAudienceMode.MY_TEAM)

    // Multi-team selection (Admin & Owner ONLY)
    val selectedMultiTeamIds = remember(initialMeeting?.id) {
        mutableStateListOf<String>().apply {
            val existing = initialMeeting?.resolvedTeamIds().orEmpty()
            if (existing.isNotEmpty()) {
                addAll(existing)
            } else if (teams.isNotEmpty()) {
                add(teams.first().id)
            }
        }
    }

    // Single team selection (for Non-Admin / Request mode)
    var selectedTeamId by rememberSaveable(initialMeeting?.id) {
        mutableStateOf(
            initialMeeting?.targetTeamId?.takeIf { it.isNotBlank() && it !in listOf("all", "multi", "individual") }
                ?: teams.firstOrNull()?.id
                ?: myMembership.teamId
        )
    }
    var teamDropdownExpanded by remember { mutableStateOf(false) }

    // Individual invitees (available to EVERYONE including selecting Admin & Owner!)
    val selectedInviteeUids = remember(initialMeeting?.id) {
        mutableStateListOf<String>().apply {
            addAll(initialMeeting?.invitedMemberUids.orEmpty())
        }
    }
    var inviteeDropdownExpanded by remember { mutableStateOf(false) }
    var inviteeSearch by rememberSaveable { mutableStateOf("") }

    // Sort all members with Owner & Admin prominently at the top so anyone can easily invite them
    val sortedInviteCandidates = remember(allMemberships, ownerUid) {
        allMemberships
            .distinctBy { it.uid }
            .sortedWith(
                compareBy<WorkspaceMembership> { it.effectiveRole(ownerUid).hierarchyRank() }
                    .thenBy { it.displayName.lowercase() }
            )
    }
    val filteredInviteCandidates = remember(sortedInviteCandidates, inviteeSearch, ownerUid) {
        val q = inviteeSearch.trim()
        if (q.isBlank()) sortedInviteCandidates
        else sortedInviteCandidates.filter { m ->
            m.displayName.contains(q, ignoreCase = true) ||
                m.effectiveRole(ownerUid).label.contains(q, ignoreCase = true) ||
                m.primaryTeamDisplay().contains(q, ignoreCase = true) ||
                m.memberIdDisplay.contains(q, ignoreCase = true)
        }
    }

    val defaultCal = remember(initialMeeting?.id) {
        Calendar.getInstance().apply {
            if (initialMeeting != null && initialMeeting.scheduledAtEpochMs > 0L) {
                timeInMillis = initialMeeting.scheduledAtEpochMs
            } else {
                add(Calendar.HOUR_OF_DAY, 2)
                set(Calendar.MINUTE, 0)
            }
        }
    }
    var scheduledMs by rememberSaveable(initialMeeting?.id) { mutableLongStateOf(defaultCal.timeInMillis) }
    var pickedHour by rememberSaveable(initialMeeting?.id) { mutableIntStateOf(defaultCal.get(Calendar.HOUR_OF_DAY)) }
    var pickedMinute by rememberSaveable(initialMeeting?.id) { mutableIntStateOf(defaultCal.get(Calendar.MINUTE)) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val effectiveSingleTeam = teams.firstOrNull { it.id == selectedTeamId } ?: teams.firstOrNull()
    val effectiveSingleTeamId = effectiveSingleTeam?.id.orEmpty()
    val effectiveSingleTeamName = effectiveSingleTeam?.name ?: "No Team Created"

    val selectedInviteeNames = selectedInviteeUids.mapNotNull { uid ->
        allMemberships.firstOrNull { it.uid == uid }?.displayName?.ifBlank { "Member" }
    }
    val chosenMultiTeams = teams.filter { it.id in selectedMultiTeamIds }

    val canSubmit = remember(
        subject,
        meetingLink,
        isAdminOrOwner,
        isRequestMode,
        adminMode,
        memberMode,
        chosenMultiTeams.size,
        effectiveSingleTeamId,
        selectedInviteeUids.size
    ) {
        if (subject.isBlank() || meetingLink.isBlank()) return@remember false
        when {
            isRequestMode -> effectiveSingleTeamId.isNotBlank()
            isAdminOrOwner -> when (adminMode) {
                AdminMeetingAudienceMode.ALL_TEAMS -> true
                AdminMeetingAudienceMode.TEAMS_AND_INDIVIDUALS ->
                    chosenMultiTeams.isNotEmpty() || selectedInviteeUids.isNotEmpty()
                AdminMeetingAudienceMode.INDIVIDUAL_ONLY ->
                    selectedInviteeUids.isNotEmpty()
            }
            else -> when (memberMode) {
                MemberMeetingAudienceMode.MY_TEAM -> effectiveSingleTeamId.isNotBlank()
                MemberMeetingAudienceMode.INDIVIDUAL_ONLY -> selectedInviteeUids.isNotEmpty()
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(titleHeading, style = MaterialTheme.typography.headlineMedium)

            OutlinedTextField(
                value = subject,
                onValueChange = { subject = it },
                label = { Text("Meeting Subject") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("meeting_subject_input")
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Agenda / Notes") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth().testTag("meeting_description_input")
            )

            Text("Platform", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MeetingPlatform.entries.forEach { p ->
                    FilterChip(
                        selected = platform == p,
                        onClick = { platform = p },
                        label = { Text(p.label) }
                    )
                }
            }

            OutlinedTextField(
                value = meetingLink,
                onValueChange = { meetingLink = it },
                label = { Text("${platform.label} URL") },
                placeholder = { Text("https://meet.google.com/...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("meeting_link_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(scheduledMs)))
                }
                OutlinedButton(
                    onClick = { showTimePicker = true },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.Schedule, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(scheduledMs)))
                }
            }

            HorizontalDivider(color = LocalAermColors.current.hairline)

            Text("Participants & Audience", style = MaterialTheme.typography.titleMedium)

            if (isAdminOrOwner && !isRequestMode) {
                // Admin & Owner: All Teams | Multi-Team + Individuals | Individual(s) Only
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AdminMeetingAudienceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = adminMode == mode,
                            onClick = { adminModeName = mode.name },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("admin_meeting_mode_${mode.name.lowercase()}")
                        )
                    }
                }

                if (adminMode == AdminMeetingAudienceMode.TEAMS_AND_INDIVIDUALS) {
                    Text(
                        text = "Select 1 or Multiple Teams (Admin & Owner Access)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (teams.isEmpty()) {
                        Text(
                            text = "No teams created yet. You can still select individual members below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            teams.forEach { t ->
                                val isChecked = t.id in selectedMultiTeamIds
                                FilterChip(
                                    selected = isChecked,
                                    onClick = {
                                        if (isChecked) selectedMultiTeamIds.remove(t.id)
                                        else selectedMultiTeamIds.add(t.id)
                                    },
                                    label = { Text(t.name) },
                                    modifier = Modifier.testTag("meeting_multi_team_${t.id}")
                                )
                            }
                        }
                    }
                }
            } else if (!isRequestMode) {
                // Team Head / Core: Single Team (+ optional individuals) OR Individual(s) Only
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = memberMode == MemberMeetingAudienceMode.MY_TEAM,
                        onClick = { memberModeName = MemberMeetingAudienceMode.MY_TEAM.name },
                        enabled = teams.isNotEmpty(),
                        label = { Text(MemberMeetingAudienceMode.MY_TEAM.label) },
                        modifier = Modifier.testTag("member_meeting_mode_team")
                    )
                    FilterChip(
                        selected = memberMode == MemberMeetingAudienceMode.INDIVIDUAL_ONLY,
                        onClick = { memberModeName = MemberMeetingAudienceMode.INDIVIDUAL_ONLY.name },
                        label = { Text(MemberMeetingAudienceMode.INDIVIDUAL_ONLY.label) },
                        modifier = Modifier.testTag("member_meeting_mode_individual")
                    )
                }

                if (memberMode == MemberMeetingAudienceMode.MY_TEAM && teams.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = effectiveSingleTeamName,
                            onValueChange = {},
                            readOnly = true,
                            enabled = canPickSingleTeam,
                            label = { Text(if (canPickSingleTeam) "Target Team" else "Team (Locked)") },
                            trailingIcon = {
                                if (canPickSingleTeam) Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Pick team")
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (canPickSingleTeam) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .clickable { teamDropdownExpanded = true }
                            )
                            DropdownMenu(
                                expanded = teamDropdownExpanded,
                                onDismissRequest = { teamDropdownExpanded = false }
                            ) {
                                teams.forEach { t ->
                                    DropdownMenuItem(
                                        text = { Text(t.name) },
                                        onClick = {
                                            selectedTeamId = t.id
                                            teamDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Request mode (Team Leader): single team
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = effectiveSingleTeamName,
                        onValueChange = {},
                        readOnly = true,
                        enabled = canPickSingleTeam,
                        label = { Text(if (canPickSingleTeam) "Target Team" else "Team (Locked)") },
                        trailingIcon = {
                            if (canPickSingleTeam) Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Pick team")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (canPickSingleTeam) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable { teamDropdownExpanded = true }
                        )
                        DropdownMenu(
                            expanded = teamDropdownExpanded,
                            onDismissRequest = { teamDropdownExpanded = false }
                        ) {
                            teams.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(t.name) },
                                    onClick = {
                                        selectedTeamId = t.id
                                        teamDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Individual Invitees Multi-Select Dropdown (shown whenever not All Teams, includes Owner & Admin!)
            val showIndividualPicker = isRequestMode ||
                (isAdminOrOwner && adminMode != AdminMeetingAudienceMode.ALL_TEAMS) ||
                (!isAdminOrOwner)

            if (showIndividualPicker && sortedInviteCandidates.isNotEmpty()) {
                val pickerHeading = when {
                    (isAdminOrOwner && adminMode == AdminMeetingAudienceMode.INDIVIDUAL_ONLY) ||
                        (!isAdminOrOwner && !isRequestMode && memberMode == MemberMeetingAudienceMode.INDIVIDUAL_ONLY) ->
                        "Invite Individual Members (Includes Owner & Admin)"
                    else -> "Also Invite Individual Members (Optional — Includes Owner & Admin)"
                }
                Text(
                    text = pickerHeading,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Box(modifier = Modifier.fillMaxWidth()) {
                    val summaryValue = when {
                        selectedInviteeUids.isEmpty() -> "Tap to choose 1 or multiple members…"
                        selectedInviteeUids.size <= 2 -> selectedInviteeNames.joinToString(", ")
                        else -> "${selectedInviteeNames.take(2).joinToString(", ")} +${selectedInviteeUids.size - 2} more"
                    }
                    OutlinedTextField(
                        value = summaryValue,
                        onValueChange = {},
                        readOnly = true,
                        leadingIcon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null) },
                        trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Select individual members") },
                        label = { Text("Individual Invitees (${selectedInviteeUids.size} selected)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable { inviteeDropdownExpanded = true }
                            .testTag("meeting_individual_invitees_dropdown")
                    )
                    DropdownMenu(
                        expanded = inviteeDropdownExpanded,
                        onDismissRequest = { inviteeDropdownExpanded = false },
                        modifier = Modifier
                            .widthIn(min = 280.dp, max = 380.dp)
                            .heightIn(max = 360.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = inviteeSearch,
                                onValueChange = { inviteeSearch = it },
                                placeholder = { Text("Search member, Owner, Admin…") },
                                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        filteredInviteCandidates.forEach { member ->
                            val isSelected = member.uid in selectedInviteeUids
                            val roleObj = member.effectiveRole(ownerUid)
                            val roleLabel = roleObj.label
                            val teamInfo = member.primaryTeamDisplay().takeIf { it.isNotBlank() && it != "Organization" }
                            val subText = if (teamInfo != null) "$roleLabel • $teamInfo" else roleLabel
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Checkbox(
                                            checked = isSelected,
                                            onCheckedChange = null
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = member.displayName.ifBlank { member.email },
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (roleObj in listOf(MemberRole.OWNER, MemberRole.ADMIN)) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = subText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (roleObj in listOf(MemberRole.OWNER, MemberRole.ADMIN)) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    if (isSelected) selectedInviteeUids.remove(member.uid)
                                    else selectedInviteeUids.add(member.uid)
                                },
                                modifier = Modifier.testTag("meeting_invitee_option_${member.uid}")
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Done (${selectedInviteeUids.size} selected)",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            onClick = { inviteeDropdownExpanded = false }
                        )
                    }
                }

                if (selectedInviteeUids.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        selectedInviteeUids.toList().forEach { uid ->
                            val member = allMemberships.firstOrNull { it.uid == uid }
                            val display = member?.displayName?.ifBlank { "Member" } ?: "Member"
                            val badge = member?.effectiveRole(ownerUid)?.let {
                                if (it == MemberRole.OWNER || it == MemberRole.ADMIN) " (${it.label})" else ""
                            }.orEmpty()
                            FilterChip(
                                selected = true,
                                onClick = { selectedInviteeUids.remove(uid) },
                                label = { Text("$display$badge") },
                                trailingIcon = {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = "Remove $display",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val resolvedScope: String
                    val resolvedTeamId: String
                    val resolvedTeamName: String
                    val resolvedMultiIds: List<String>
                    val resolvedMultiNames: List<String>
                    val resolvedInvitedUids = if (isAdminOrOwner && !isRequestMode && adminMode == AdminMeetingAudienceMode.ALL_TEAMS) {
                        emptyList()
                    } else {
                        selectedInviteeUids.distinct()
                    }
                    val resolvedInvitedNames = resolvedInvitedUids.map { uid ->
                        allMemberships.firstOrNull { it.uid == uid }?.displayName?.ifBlank { "Member" } ?: "Member"
                    }

                    when {
                        isRequestMode -> {
                            resolvedScope = "specific_team"
                            resolvedTeamId = effectiveSingleTeamId
                            resolvedTeamName = effectiveSingleTeamName
                            resolvedMultiIds = listOf(effectiveSingleTeamId)
                            resolvedMultiNames = listOf(effectiveSingleTeamName)
                        }
                        isAdminOrOwner -> when (adminMode) {
                            AdminMeetingAudienceMode.ALL_TEAMS -> {
                                resolvedScope = "all_teams"
                                resolvedTeamId = "all"
                                resolvedTeamName = "All Teams"
                                resolvedMultiIds = emptyList()
                                resolvedMultiNames = emptyList()
                            }
                            AdminMeetingAudienceMode.INDIVIDUAL_ONLY -> {
                                resolvedScope = "individual"
                                resolvedTeamId = "individual"
                                resolvedTeamName = resolvedInvitedNames.joinToString(", ").ifBlank { "Selected Members" }
                                resolvedMultiIds = emptyList()
                                resolvedMultiNames = emptyList()
                            }
                            AdminMeetingAudienceMode.TEAMS_AND_INDIVIDUALS -> {
                                when {
                                    chosenMultiTeams.size > 1 -> {
                                        resolvedScope = "multi_team"
                                        resolvedTeamId = "multi"
                                        resolvedTeamName = chosenMultiTeams.joinToString(", ") { it.name }
                                        resolvedMultiIds = chosenMultiTeams.map { it.id }
                                        resolvedMultiNames = chosenMultiTeams.map { it.name }
                                    }
                                    chosenMultiTeams.size == 1 -> {
                                        resolvedScope = "specific_team"
                                        resolvedTeamId = chosenMultiTeams.first().id
                                        resolvedTeamName = chosenMultiTeams.first().name
                                        resolvedMultiIds = listOf(chosenMultiTeams.first().id)
                                        resolvedMultiNames = listOf(chosenMultiTeams.first().name)
                                    }
                                    else -> {
                                        resolvedScope = "individual"
                                        resolvedTeamId = "individual"
                                        resolvedTeamName = resolvedInvitedNames.joinToString(", ").ifBlank { "Selected Members" }
                                        resolvedMultiIds = emptyList()
                                        resolvedMultiNames = emptyList()
                                    }
                                }
                            }
                        }
                        else -> when (memberMode) {
                            MemberMeetingAudienceMode.INDIVIDUAL_ONLY -> {
                                resolvedScope = "individual"
                                resolvedTeamId = "individual"
                                resolvedTeamName = resolvedInvitedNames.joinToString(", ").ifBlank { "Selected Members" }
                                resolvedMultiIds = emptyList()
                                resolvedMultiNames = emptyList()
                            }
                            MemberMeetingAudienceMode.MY_TEAM -> {
                                resolvedScope = "specific_team"
                                resolvedTeamId = effectiveSingleTeamId
                                resolvedTeamName = effectiveSingleTeamName
                                resolvedMultiIds = listOf(effectiveSingleTeamId)
                                resolvedMultiNames = listOf(effectiveSingleTeamName)
                            }
                        }
                    }

                    onSubmit(
                        subject,
                        description,
                        platform,
                        meetingLink,
                        scheduledMs,
                        resolvedScope,
                        resolvedTeamId,
                        resolvedTeamName,
                        resolvedMultiIds,
                        resolvedMultiNames,
                        resolvedInvitedUids,
                        resolvedInvitedNames
                    )
                },
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("submit_schedule_meeting_button")
            ) {
                Text(submitLabel)
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showDatePicker) {
        val dateState = rememberDatePickerState(initialSelectedDateMillis = scheduledMs)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { pickedDate ->
                        val cal = Calendar.getInstance().apply { timeInMillis = pickedDate }
                        cal.set(Calendar.HOUR_OF_DAY, pickedHour)
                        cal.set(Calendar.MINUTE, pickedMinute)
                        scheduledMs = cal.timeInMillis
                    }
                    showDatePicker = false
                }) { Text("Set Date") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(initialHour = pickedHour, initialMinute = pickedMinute)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickedHour = timeState.hour
                    pickedMinute = timeState.minute
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = scheduledMs
                        set(Calendar.HOUR_OF_DAY, pickedHour)
                        set(Calendar.MINUTE, pickedMinute)
                    }
                    scheduledMs = cal.timeInMillis
                    showTimePicker = false
                }) { Text("Set Time") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            },
            title = { Text("Meeting Time") },
            text = { TimePicker(state = timeState) }
        )
    }
}
