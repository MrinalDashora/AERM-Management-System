package com.example.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Apartment
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.LeaveRequestStatus
import com.example.data.model.MeetingPlatform
import com.example.data.model.MemberRole
import com.example.data.model.TaskStatus
import com.example.data.model.TeamDescriptor
import com.example.data.model.WorkspaceMembership
import com.example.data.model.WorkspaceTask
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.ui.graphics.StrokeCap
import com.example.ui.admin.TeamEditionSheet
import com.example.ui.components.AermAvatar
import com.example.ui.components.AermEmptyState
import com.example.ui.components.AermIdBadge
import com.example.ui.components.AermStatusPill
import com.example.ui.components.OnLeaveBadge
import com.example.ui.components.RoleBadge
import com.example.ui.theme.LocalAermColors
import com.example.ui.workspace.FeedSubTab
import com.example.ui.workspace.HomeTaskFilter
import com.example.ui.workspace.UiState
import com.example.ui.workspace.WorkspaceTab
import com.example.ui.workspace.WorkspaceViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeDashboardScreen(
    viewModel: WorkspaceViewModel,
    onNavigateTab: (WorkspaceTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val myMembership by viewModel.myMembership.collectAsStateWithLifecycle()
    val userAccount by viewModel.userAccount.collectAsStateWithLifecycle()
    val workspaceMeta by viewModel.workspaceMeta.collectAsStateWithLifecycle()
    val memberships by viewModel.memberships.collectAsStateWithLifecycle()
    val tasksState by viewModel.tasksUiState.collectAsStateWithLifecycle()
    val meetingsState by viewModel.meetingsUiState.collectAsStateWithLifecycle()
    val announcementsState by viewModel.announcementsUiState.collectAsStateWithLifecycle()
    val leaveRequestsState by viewModel.leaveRequestsUiState.collectAsStateWithLifecycle()
    val onLeaveTodayUids by viewModel.onLeaveTodayUids.collectAsStateWithLifecycle()
    val pendingLeaveCount by viewModel.pendingLeaveCount.collectAsStateWithLifecycle()
    val memberJoinRequests by viewModel.memberJoinRequests.collectAsStateWithLifecycle()
    val meetingRequests by viewModel.meetingRequests.collectAsStateWithLifecycle()
    val departmentInfos by viewModel.departmentInfos.collectAsStateWithLifecycle()
    val effectiveRole by viewModel.effectiveRole.collectAsStateWithLifecycle()
    val isAdminOrOwner by viewModel.isAdminOrOwner.collectAsStateWithLifecycle()
    val isGlobalOwner by viewModel.isGlobalOwner.collectAsStateWithLifecycle()
    val aermColors = LocalAermColors.current

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(15_000L)
        }
    }

    val greeting = remember(nowMs) {
        val hour = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
        when (hour) {
            in 5..11 -> "Good Morning"
            in 12..16 -> "Good Afternoon"
            else -> "Good Evening"
        }
    }
    val dayDateText = remember(nowMs) {
        SimpleDateFormat("EEEE, dd MMM yyyy", Locale.getDefault()).format(Date(nowMs))
    }
    val liveTimeText = remember(nowMs) {
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(nowMs))
    }

    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val displayName = (myMembership?.displayName ?: userAccount?.displayName ?: "Member")
        .trim()
        .ifBlank { "Member" }
    val teams = remember(workspaceMeta) { workspaceMeta?.teams() ?: emptyList() }
    val allTasks = (tasksState as? UiState.Success)?.data ?: emptyList()
    val allMeetings = (meetingsState as? UiState.Success)?.data ?: emptyList()
    val allAnnouncements = (announcementsState as? UiState.Success)?.data ?: emptyList()
    val allLeaveRequests = (leaveRequestsState as? UiState.Success)?.data ?: emptyList()
    val latestAnnouncement = remember(allAnnouncements) {
        allAnnouncements.maxByOrNull { it.createdAt?.toDate()?.time ?: 0L }
    }

    val myRelevantTasks = remember(allTasks, isAdminOrOwner, effectiveRole, viewModel.userId) {
        if (isAdminOrOwner || effectiveRole in listOf(MemberRole.CORE, MemberRole.TEAM_HEAD, MemberRole.LEADER)) {
            allTasks
        } else {
            allTasks.filter { it.assigneeUids.isEmpty() || it.assigneeUids.contains(viewModel.userId) }
        }
    }
    val ongoingTasks = remember(allTasks) { allTasks.filter { it.statusEnum() == TaskStatus.ONGOING } }
    val pendingTasks = remember(allTasks) { allTasks.filter { it.statusEnum() != TaskStatus.COMPLETED } }
    val myPendingTasks = remember(myRelevantTasks) { myRelevantTasks.filter { it.statusEnum() != TaskStatus.COMPLETED } }
    val myCompletedTasks = remember(myRelevantTasks) { myRelevantTasks.filter { it.statusEnum() == TaskStatus.COMPLETED } }

    val pendingMemberReqs = remember(memberJoinRequests) { memberJoinRequests.count { it.status == "pending" } }
    val pendingMeetingReqs = remember(meetingRequests) { meetingRequests.count { it.status == "pending" } }

    val isMeOnLeaveToday = viewModel.userId in onLeaveTodayUids
    val myPendingLeaveCount = remember(allLeaveRequests, viewModel.userId) {
        allLeaveRequests.count { it.uid == viewModel.userId && it.statusEnum() == LeaveRequestStatus.PENDING }
    }
    val nextMeeting = remember(allMeetings, nowMs) {
        allMeetings.filter { it.scheduledAtEpochMs >= nowMs - 30 * 60_000L }
            .minByOrNull { it.scheduledAtEpochMs }
    }

    var selectedTeamForSheet by remember { mutableStateOf<TeamDescriptor?>(null) }
    val myHeadTeamIds = remember(myMembership) { myMembership?.headTeamIds().orEmpty() }
    val myLeaderTeamIds = remember(myMembership) { myMembership?.leaderTeamIds().orEmpty() }
    val hasHeadScope = !isAdminOrOwner && myHeadTeamIds.isNotEmpty()
    val hasLeaderScope = !isAdminOrOwner && myLeaderTeamIds.isNotEmpty()

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .align(Alignment.TopCenter)
                .widthIn(max = 720.dp)
                .testTag("home_dashboard_list"),
            contentPadding = PaddingValues(16.dp, 14.dp, 16.dp, 92.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Live Greeting + Real-Time Clock/Date Card
            item {
                AnimatedVisibility(
                    visible = visible,
                    enter = fadeIn(tween(320)) + slideInVertically(tween(320)) { -it / 6 }
                ) {
                    Card(
                        shape = MaterialTheme.shapes.extraLarge,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                        modifier = Modifier.fillMaxWidth().testTag("home_hero_card")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            aermColors.workspaceContainer.copy(alpha = 0.9f),
                                            MaterialTheme.colorScheme.surface
                                        )
                                    )
                                )
                                .padding(20.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                // Top bar: Date/Time pill + Semantic RoleBadge in FlowRow so narrow screens never crowd
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Schedule,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = "$dayDateText • $liveTimeText",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    RoleBadge(
                                        role = effectiveRole,
                                        isTech = myMembership?.isTechMember == true
                                    )
                                }

                                val heroPhoto = myMembership?.photoBase64?.takeIf { it.isNotBlank() }
                                    ?: userAccount?.photoBase64?.takeIf { it.isNotBlank() }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "$greeting, ${displayName.substringBefore(' ')}",
                                                style = MaterialTheme.typography.headlineMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (isMeOnLeaveToday) {
                                                OnLeaveBadge(modifier = Modifier.testTag("home_on_leave_badge"))
                                            }
                                        }
                                        val designationText = myMembership?.designation?.takeIf { it.isNotBlank() }
                                        if (designationText != null) {
                                            Text(
                                                text = designationText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    AermAvatar(
                                        name = displayName,
                                        photoBase64 = heroPhoto,
                                        size = 50.dp,
                                        contentDescription = "Open Profile",
                                        modifier = Modifier
                                            .clickable { onNavigateTab(WorkspaceTab.PROFILE) }
                                            .testTag("home_profile_avatar_button")
                                    )
                                }

                                val heroId = myMembership?.memberIdDisplay?.takeIf { it.isNotBlank() }
                                val heroTeamPairs = myMembership?.teamPairs().orEmpty().filter { it.name.isNotBlank() }
                                val showHeroMixedRoles = myMembership?.hasMixedTeamRoles() == true
                                if (heroId != null || heroTeamPairs.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (heroId != null) {
                                            AermIdBadge(memberId = heroId)
                                        }
                                        heroTeamPairs.forEach { (tid, tName) ->
                                            val roleInTeam = myMembership?.roleInTeam(tid)
                                            val chipLabel = if (showHeroMixedRoles && roleInTeam != null && !roleInTeam.isOrgWide()) {
                                                "$tName • ${roleInTeam.shortLabel()}"
                                            } else {
                                                tName
                                            }
                                            Surface(
                                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                                shape = MaterialTheme.shapes.small,
                                                border = BorderStroke(1.dp, aermColors.hairline)
                                            ) {
                                                Text(
                                                    text = chipLabel,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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

            // 2. Role-Adaptive KPI Grid
            item {
                AnimatedVisibility(
                    visible = visible,
                    enter = fadeIn(tween(380, delayMillis = 70)) + slideInVertically(tween(380, delayMillis = 70)) { it / 5 }
                ) {
                    if (isAdminOrOwner) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Command Center Overview", style = MaterialTheme.typography.titleLarge)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HomeMetricTile(
                                    title = "Departments",
                                    count = teams.size,
                                    subtitle = "Tap to manage",
                                    icon = Icons.Outlined.Apartment,
                                    accent = MaterialTheme.colorScheme.primary,
                                    onClick = { onNavigateTab(WorkspaceTab.ADMIN) },
                                    modifier = Modifier.weight(1f).testTag("home_metric_departments")
                                )
                                HomeMetricTile(
                                    title = "Active Tasks",
                                    count = ongoingTasks.size,
                                    subtitle = "In progress",
                                    icon = Icons.Outlined.Bolt,
                                    accent = aermColors.warning,
                                    onClick = { viewModel.openTasksWithFilter(HomeTaskFilter.PENDING, onNavigateTab) },
                                    modifier = Modifier.weight(1f).testTag("home_metric_active_tasks")
                                )
                                HomeMetricTile(
                                    title = "Pending",
                                    count = pendingTasks.size,
                                    subtitle = "Open total",
                                    icon = Icons.Outlined.PendingActions,
                                    accent = MaterialTheme.colorScheme.tertiary,
                                    onClick = { viewModel.openTasksWithFilter(HomeTaskFilter.PENDING, onNavigateTab) },
                                    modifier = Modifier.weight(1f).testTag("home_metric_pending_tasks")
                                )
                            }
                        }
                    } else {
                        val totalCount = myRelevantTasks.size
                        val doneFraction = if (totalCount > 0) myCompletedTasks.size.toFloat() / totalCount.toFloat() else 0f
                        val animatedCompletion by animateFloatAsState(
                            targetValue = doneFraction,
                            animationSpec = tween(550),
                            label = "member_completion_progress"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Your Work Snapshot", style = MaterialTheme.typography.titleLarge)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HomeMetricTile(
                                    title = "All Tasks",
                                    count = myRelevantTasks.size,
                                    subtitle = "Assigned",
                                    icon = Icons.Outlined.AssignmentTurnedIn,
                                    accent = MaterialTheme.colorScheme.primary,
                                    onClick = { viewModel.openTasksWithFilter(HomeTaskFilter.ALL, onNavigateTab) },
                                    modifier = Modifier.weight(1f).testTag("home_metric_all_tasks")
                                )
                                HomeMetricTile(
                                    title = "Pending",
                                    count = myPendingTasks.size,
                                    subtitle = "In queue",
                                    icon = Icons.Outlined.PendingActions,
                                    accent = aermColors.warning,
                                    onClick = { viewModel.openTasksWithFilter(HomeTaskFilter.PENDING, onNavigateTab) },
                                    modifier = Modifier.weight(1f).testTag("home_metric_my_pending")
                                )
                                HomeMetricTile(
                                    title = "Completed",
                                    count = myCompletedTasks.size,
                                    subtitle = "Finished",
                                    icon = Icons.Outlined.CheckCircle,
                                    accent = aermColors.success,
                                    onClick = { viewModel.openTasksWithFilter(HomeTaskFilter.COMPLETED, onNavigateTab) },
                                    modifier = Modifier.weight(1f).testTag("home_metric_completed")
                                )
                            }
                            if (totalCount > 0) {
                                Card(
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, aermColors.hairline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Completion Progress",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "${myCompletedTasks.size} of $totalCount done (${(doneFraction * 100).toInt()}%)",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = aermColors.success,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { animatedCompletion },
                                            color = aermColors.success,
                                            trackColor = aermColors.subtleSurface,
                                            strokeCap = StrokeCap.Round,
                                            modifier = Modifier.fillMaxWidth().height(7.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Pending Approvals / Role Quick Requests
            if ((isAdminOrOwner && (pendingMemberReqs > 0 || pendingMeetingReqs > 0 || pendingLeaveCount > 0)) ||
                hasHeadScope ||
                hasLeaderScope
            ) {
                item {
                    AnimatedVisibility(
                        visible = visible,
                        enter = fadeIn(tween(420, delayMillis = 120)) + slideInVertically(tween(420, delayMillis = 120)) { it / 5 }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (isAdminOrOwner && (pendingMemberReqs > 0 || pendingMeetingReqs > 0 || pendingLeaveCount > 0)) {
                                Card(
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Text("Pending Approvals", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        }
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (pendingLeaveCount > 0) {
                                                Button(
                                                    onClick = { viewModel.openAttendanceTab(onNavigateTab) },
                                                    modifier = Modifier.height(48.dp).testTag("home_review_leave_reqs_btn")
                                                ) {
                                                    Text("$pendingLeaveCount Leave Req(s)")
                                                }
                                            }
                                            if (pendingMemberReqs > 0) {
                                                Button(
                                                    onClick = { viewModel.openAdminFocus("requests", onNavigateTab) },
                                                    modifier = Modifier.height(48.dp).testTag("home_review_member_reqs_btn")
                                                ) {
                                                    Text("$pendingMemberReqs Member Req(s)")
                                                }
                                            }
                                            if (pendingMeetingReqs > 0) {
                                                OutlinedButton(
                                                    onClick = { onNavigateTab(WorkspaceTab.MEETINGS) },
                                                    modifier = Modifier.height(48.dp).testTag("home_review_meet_reqs_btn")
                                                ) {
                                                    Text("$pendingMeetingReqs Meet Req(s)")
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (hasHeadScope) {
                                val headDeptNames = myMembership?.teamPairs()
                                    ?.filter { it.id in myHeadTeamIds }
                                    ?.joinToString(", ") { it.name }
                                    ?.takeIf { it.isNotBlank() } ?: "your department"
                                QuickActionBannerCard(
                                    icon = Icons.Outlined.GroupAdd,
                                    title = "Team Head Controls",
                                    subtitle = if (pendingMeetingReqs > 0) {
                                        "$pendingMeetingReqs Leader meeting request(s) awaiting approval for $headDeptNames."
                                    } else {
                                        "Manage department guidelines & request new members for $headDeptNames."
                                    },
                                    buttonLabel = "Request Member",
                                    secondaryButtonLabel = if (pendingMeetingReqs > 0) "Review Meets ($pendingMeetingReqs)" else null,
                                    onClick = { onNavigateTab(WorkspaceTab.ADMIN) },
                                    onSecondaryClick = { onNavigateTab(WorkspaceTab.MEETINGS) },
                                    testTag = "home_head_request_member_btn"
                                )
                            }
                            if (hasLeaderScope) {
                                val leaderDeptNames = myMembership?.teamPairs()
                                    ?.filter { it.id in myLeaderTeamIds }
                                    ?.joinToString(", ") { it.name }
                                    ?.takeIf { it.isNotBlank() } ?: "your team"
                                QuickActionBannerCard(
                                    icon = Icons.Outlined.Videocam,
                                    title = "Team Leader Actions",
                                    subtitle = "Request a meeting for $leaderDeptNames or update task assignees.",
                                    buttonLabel = "Request Meeting",
                                    onClick = { onNavigateTab(WorkspaceTab.MEETINGS) },
                                    testTag = "home_leader_request_meeting_btn"
                                )
                            }
                        }
                    }
                }
            }

            // 4. Admin Teams / Departments Breakdown OR Member Next Meeting & Attendance
            if (isAdminOrOwner) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Departments & Member Load", style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { onNavigateTab(WorkspaceTab.ADMIN) }) {
                            Text("Manage")
                        }
                    }
                }

                if (teams.isEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, aermColors.hairline)
                        ) {
                            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("No Departments Created Yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Create your first team (for example Investigation, Engineering, or Operations) in Admin Console before inviting members.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { onNavigateTab(WorkspaceTab.ADMIN) },
                                    modifier = Modifier.height(48.dp).testTag("home_create_first_team_btn")
                                ) {
                                    Text("Create Department in Admin")
                                }
                            }
                        }
                    }
                } else {
                    items(teams, key = { "team_${it.id}" }) { team ->
                        val teamMembers = memberships.filter { it.belongsToTeam(team.id) }
                        val teamOpenTasks = pendingTasks.filter { it.teamId == team.id }
                        val busyCount = teamMembers.count { m ->
                            teamOpenTasks.any { t -> t.assigneeUids.isEmpty() || t.assigneeUids.contains(m.uid) }
                        }
                        val freeCount = (teamMembers.size - busyCount).coerceAtLeast(0)

                        val onLeaveCount = teamMembers.count { it.uid in onLeaveTodayUids }
                        val loadRatio = if (teamMembers.isNotEmpty()) (busyCount.toFloat() / teamMembers.size.toFloat()).coerceIn(0f, 1f) else 0f

                        AnimatedVisibility(
                            visible = visible,
                            enter = fadeIn(tween(440, delayMillis = 150))
                        ) {
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, aermColors.hairline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedTeamForSheet = team }
                                    .testTag("home_team_card_${team.id}")
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                team.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${teamMembers.size} member(s) • ${teamOpenTasks.size} open task(s)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                            contentDescription = "Inspect ${team.name}",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (teamMembers.isNotEmpty()) {
                                        LinearProgressIndicator(
                                            progress = { loadRatio },
                                            color = if (loadRatio >= 0.8f) aermColors.warning else MaterialTheme.colorScheme.primary,
                                            trackColor = aermColors.subtleSurface,
                                            strokeCap = StrokeCap.Round,
                                            modifier = Modifier.fillMaxWidth().height(6.dp)
                                        )
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        AermStatusPill("$busyCount Working", aermColors.warningContainer, aermColors.warning)
                                        AermStatusPill("$freeCount Free", aermColors.successContainer, aermColors.success)
                                        if (onLeaveCount > 0) {
                                            AermStatusPill("$onLeaveCount On Leave", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Non-Admin Quick Cards: Leave Status & Next Meeting
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val leaveAccent = when {
                            isMeOnLeaveToday -> aermColors.warning
                            myPendingLeaveCount > 0 -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, aermColors.hairline),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { viewModel.openAttendanceTab(onNavigateTab) }
                                .testTag("home_attendance_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(leaveAccent.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Outlined.EventBusy,
                                            contentDescription = null,
                                            tint = leaveAccent,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Text(
                                        "Leave Status",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = when {
                                        isMeOnLeaveToday -> "On Leave"
                                        myPendingLeaveCount > 0 -> "Pending"
                                        else -> "Apply Leave"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = leaveAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when {
                                        isMeOnLeaveToday -> "Approved for today"
                                        myPendingLeaveCount > 0 -> "$myPendingLeaveCount awaiting review"
                                        else -> "Tap to request"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, aermColors.hairline),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onNavigateTab(WorkspaceTab.MEETINGS) }
                                .testTag("home_next_meeting_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Outlined.CalendarMonth,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Text(
                                        "Next Meeting",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = nextMeeting?.subject ?: "None Scheduled",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meetSub = nextMeeting?.let {
                                    "${MeetingPlatform.fromKey(it.platform).label} • " +
                                        SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(it.scheduledAtEpochMs))
                                } ?: "Tap Meets to view"
                                Text(
                                    meetSub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Non-Admin Quick Shortcuts Strip
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Quick Workspace Access", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickShortcutTile(
                                icon = Icons.Outlined.Forum,
                                label = "Live Stream",
                                onClick = { viewModel.openFeedSubTab(FeedSubTab.WORK_FEED, onNavigateTab) },
                                modifier = Modifier.weight(1f).testTag("home_shortcut_stream")
                            )
                            QuickShortcutTile(
                                icon = Icons.Outlined.Campaign,
                                label = "Notices",
                                onClick = { viewModel.openFeedSubTab(FeedSubTab.ANNOUNCEMENTS, onNavigateTab) },
                                modifier = Modifier.weight(1f).testTag("home_shortcut_notices")
                            )
                            QuickShortcutTile(
                                icon = Icons.Outlined.Group,
                                label = "Directory",
                                onClick = { onNavigateTab(WorkspaceTab.ADMIN) },
                                modifier = Modifier.weight(1f).testTag("home_shortcut_directory")
                            )
                        }
                    }
                }

                // Latest Announcement Preview (Non-Admin)
                if (latestAnnouncement != null) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = aermColors.workspaceContainer.copy(alpha = 0.42f)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.openFeedSubTab(FeedSubTab.ANNOUNCEMENTS, onNavigateTab) }
                                .testTag("home_latest_announcement_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.Campaign,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Latest Announcement • ${latestAnnouncement.targetTeamName}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = "Open Announcements",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(
                                    text = latestAnnouncement.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (latestAnnouncement.body.isNotBlank()) {
                                    Text(
                                        text = latestAnnouncement.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. Active Tasks Preview (for both Admin and Team Roles)
            val previewTasks = if (isAdminOrOwner) pendingTasks.take(5) else myPendingTasks.take(5)
            if (previewTasks.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (isAdminOrOwner) "Active Workspace Tasks" else "Priority Pending Tasks",
                            style = MaterialTheme.typography.titleLarge
                        )
                        TextButton(onClick = { viewModel.openTasksWithFilter(HomeTaskFilter.ALL, onNavigateTab) }) {
                            Text("See All")
                        }
                    }
                }
                items(previewTasks, key = { "home_task_${it.id}" }) { task ->
                    HomeTaskPreviewCard(
                        task = task,
                        onClick = { viewModel.openTaskById(task.id, onNavigateTab) }
                    )
                }
            } else if (!isAdminOrOwner) {
                item {
                    AermEmptyState(
                        icon = Icons.Outlined.TaskAlt,
                        title = "You're All Caught Up",
                        subtitle = "No pending tasks assigned to you right now. Check the Live Stream or your team directory for updates.",
                        actionLabel = "View All Tasks",
                        onAction = { viewModel.openTasksWithFilter(HomeTaskFilter.ALL, onNavigateTab) }
                    )
                }
            }
        }
    }

    // Team Edition Drill-Down ModalBottomSheet (Admin/Owner)
    selectedTeamForSheet?.let { team ->
        val freshTeam = teams.firstOrNull { it.id == team.id }
        if (freshTeam == null) {
            selectedTeamForSheet = null
        } else {
            TeamEditionSheet(
                team = freshTeam,
                allTeams = teams,
                allMemberships = memberships,
                pendingTasks = pendingTasks,
                departmentInfo = departmentInfos.firstOrNull { it.teamId == freshTeam.id },
                isOwner = isGlobalOwner,
                viewModel = viewModel,
                onOpenTask = { taskId ->
                    selectedTeamForSheet = null
                    viewModel.openTaskById(taskId, onNavigateTab)
                },
                onDismiss = { selectedTeamForSheet = null }
            )
        }
    }
}

@Composable
private fun HomeMetricTile(
    title: String,
    count: Int,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val aermColors = LocalAermColors.current
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, aermColors.hairline),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickShortcutTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val aermColors = LocalAermColors.current
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, aermColors.hairline),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickActionBannerCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    buttonLabel: String,
    secondaryButtonLabel: String? = null,
    onClick: () -> Unit,
    onSecondaryClick: () -> Unit = {},
    testTag: String
) {
    val aermColors = LocalAermColors.current
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = aermColors.workspaceContainer.copy(alpha = 0.5f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onClick,
                    modifier = Modifier.weight(1f).height(48.dp).testTag(testTag)
                ) {
                    Text(buttonLabel)
                }
                if (secondaryButtonLabel != null) {
                    OutlinedButton(
                        onClick = onSecondaryClick,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text(secondaryButtonLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTaskPreviewCard(
    task: WorkspaceTask,
    onClick: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val animatedProgress by animateFloatAsState(
        targetValue = task.progressFraction(),
        animationSpec = tween(500),
        label = "home_task_progress"
    )
    val deadlineStr = remember(task.deadlineEpochMs) {
        SimpleDateFormat("dd MMM • hh:mm a", Locale.getDefault()).format(Date(task.deadlineEpochMs))
    }
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, aermColors.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("home_task_card_${task.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = task.teamName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                AermStatusPill(
                    text = task.statusEnum().label,
                    containerColor = if (task.statusEnum() == TaskStatus.ONGOING) aermColors.warningContainer else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (task.statusEnum() == TaskStatus.ONGOING) aermColors.warning else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(task.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            LinearProgressIndicator(progress = { animatedProgress }, modifier = Modifier.fillMaxWidth())
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (task.assigneeNames.isNotEmpty()) task.assigneeNames.joinToString(", ") else "Entire ${task.teamName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Due $deadlineStr",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

