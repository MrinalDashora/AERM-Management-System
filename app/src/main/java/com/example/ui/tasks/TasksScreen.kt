package com.example.ui.tasks

import androidx.compose.animation.animateContentSize

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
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
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.LeaveRequest
import com.example.data.model.MemberRole
import com.example.data.model.ResolvedTaskQueueInfo
import com.example.data.model.TaskQueuePlacement
import com.example.data.model.TaskStatus
import com.example.data.model.TeamDescriptor
import com.example.data.model.WorkspaceMembership
import com.example.data.model.WorkspaceTask
import com.example.data.model.resolveTaskQueueMap
import com.example.ui.components.OnLeaveBadge
import com.example.ui.theme.LocalAermColors
import com.example.ui.workspace.HomeTaskFilter
import com.example.ui.workspace.UiState
import com.example.ui.workspace.WorkspaceViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class TaskListTab(val label: String, val tagKey: String) {
    ALL("All", "all"),
    ONGOING("Ongoing", "ongoing"),
    QUEUED("Queue", "not_started"),
    DONE("Done", "completed")
}

/**
 * Returns UIDs of members whose approved leave covers through the given deadline date.
 * If a task deadline is AFTER a member's leave ends, they are NOT considered on leave for that task.
 */
private fun onLeaveUidsForDeadline(
    leaveRequests: List<LeaveRequest>,
    deadlineEpochMs: Long
): Set<String> {
    if (deadlineEpochMs <= 0L || leaveRequests.isEmpty()) return emptySet()
    val deadlineDateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(deadlineEpochMs))
    return leaveRequests
        .filter { it.coversThroughDeadline(deadlineDateKey) }
        .map { it.uid }
        .toSet()
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    viewModel: WorkspaceViewModel,
    modifier: Modifier = Modifier
) {
    val tasksState by viewModel.tasksUiState.collectAsStateWithLifecycle()
    val myMembership by viewModel.myMembership.collectAsStateWithLifecycle()
    val memberships by viewModel.memberships.collectAsStateWithLifecycle()
    val workspaceMeta by viewModel.workspaceMeta.collectAsStateWithLifecycle()
    val isGlobalOwner by viewModel.isGlobalOwner.collectAsStateWithLifecycle()
    val effectiveRole by viewModel.effectiveRole.collectAsStateWithLifecycle()
    val userAccount by viewModel.userAccount.collectAsStateWithLifecycle()
    val isAiPolishing by viewModel.isAiPolishing.collectAsStateWithLifecycle()
    val leaveRequestsState by viewModel.leaveRequestsUiState.collectAsStateWithLifecycle()
    val allLeaveRequests = remember(leaveRequestsState) {
        (leaveRequestsState as? UiState.Success)?.data ?: emptyList()
    }
    val pendingOpenTaskId by viewModel.pendingOpenTaskId.collectAsStateWithLifecycle()
    val pendingTaskFilter by viewModel.pendingTaskFilter.collectAsStateWithLifecycle()

    var selectedTabName by rememberSaveable { mutableStateOf(TaskListTab.ALL.name) }
    val selectedTab = remember(selectedTabName) {
        runCatching { TaskListTab.valueOf(selectedTabName) }.getOrDefault(TaskListTab.ALL)
    }
    var onlyPending by rememberSaveable { mutableStateOf(false) }
    var onlyRequests by rememberSaveable { mutableStateOf(false) }
    var selectedTeamFilter by rememberSaveable { mutableStateOf("all") }
    var onlyMyTasks by rememberSaveable { mutableStateOf(false) }
    var selectedTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var detailSheetTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDeleteTask by remember { mutableStateOf<WorkspaceTask?>(null) }
    var editingTask by remember { mutableStateOf<WorkspaceTask?>(null) }
    var manageAssigneesTask by remember { mutableStateOf<WorkspaceTask?>(null) }
    var showCreateSheet by rememberSaveable { mutableStateOf(false) }
    var showNoTeamsAlert by rememberSaveable { mutableStateOf(false) }

    val isAdminOrOwner = isGlobalOwner || effectiveRole == MemberRole.OWNER || effectiveRole == MemberRole.ADMIN
    val teams = remember(workspaceMeta) { workspaceMeta?.teams() ?: emptyList() }
    val assignableTeams = remember(teams, isAdminOrOwner, myMembership) {
        if (isAdminOrOwner) teams
        else teams.filter { myMembership?.canManageTasksInTeam(it.id) == true }
    }
    val canCreateTasks = isAdminOrOwner || assignableTeams.isNotEmpty()
    val filterableTaskTeams = remember(teams, isAdminOrOwner, myMembership) {
        if (isAdminOrOwner) teams
        else teams.filter { myMembership?.belongsToTeam(it.id) == true }
    }
    val showTeamChips = (isAdminOrOwner && filterableTaskTeams.isNotEmpty()) ||
        (!isAdminOrOwner && filterableTaskTeams.size > 1)

    val allTasksData = (tasksState as? UiState.Success)?.data ?: emptyList()
    val queueMap = remember(allTasksData, viewModel.userId) {
        resolveTaskQueueMap(allTasksData, viewModel.userId)
    }
    val myIncomingRequests = remember(allTasksData, viewModel.userId) {
        allTasksData
            .filter { it.needsAcceptanceFrom(viewModel.userId) }
            .sortedWith(compareBy<WorkspaceTask> { it.assignedAtEpochMs() }.thenBy { it.id })
    }

    LaunchedEffect(pendingTaskFilter) {
        when (pendingTaskFilter) {
            HomeTaskFilter.ALL -> {
                selectedTabName = TaskListTab.ALL.name
                onlyPending = false
                onlyRequests = false
                viewModel.consumePendingTaskFilter()
            }
            HomeTaskFilter.PENDING -> {
                selectedTabName = TaskListTab.ALL.name
                onlyPending = true
                onlyRequests = false
                viewModel.consumePendingTaskFilter()
            }
            HomeTaskFilter.COMPLETED -> {
                selectedTabName = TaskListTab.DONE.name
                onlyPending = false
                onlyRequests = false
                viewModel.consumePendingTaskFilter()
            }
            null -> Unit
        }
    }

    LaunchedEffect(pendingOpenTaskId, tasksState) {
        val targetId = pendingOpenTaskId ?: return@LaunchedEffect
        val data = (tasksState as? UiState.Success)?.data ?: return@LaunchedEffect
        val match = data.firstOrNull { it.id == targetId }
        if (match != null) {
            selectedTabName = TaskListTab.ALL.name
            onlyPending = false
            onlyRequests = false
            selectedTeamFilter = "all"
            onlyMyTasks = false
            selectedTaskId = match.id
            detailSheetTaskId = match.id
        }
        viewModel.consumePendingTask()
    }

    fun canToggleCheckpointsFor(task: WorkspaceTask): Boolean {
        if (isAdminOrOwner || myMembership?.canManageTasksInTeam(task.teamId) == true) {
            return true
        }
        if (task.needsAcceptanceFrom(viewModel.userId)) return false
        val isOwnAssigned = task.assigneeUids.isEmpty() || task.assigneeUids.contains(viewModel.userId)
        return isOwnAssigned && task.statusEnum() != TaskStatus.COMPLETED
    }

    fun canManageAssignees(task: WorkspaceTask): Boolean {
        return isAdminOrOwner || myMembership?.canManageTasksInTeam(task.teamId) == true
    }

    fun canDeleteTask(task: WorkspaceTask): Boolean = canManageAssignees(task)

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Filter header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    TaskListTab.entries.forEachIndexed { idx, tab ->
                        val isSelected = !onlyPending && !onlyRequests && selectedTab == tab
                        SegmentedButton(
                            selected = isSelected,
                            onClick = {
                                onlyPending = false
                                onlyRequests = false
                                selectedTabName = tab.name
                            },
                            icon = {},
                            shape = SegmentedButtonDefaults.itemShape(idx, TaskListTab.entries.size),
                            modifier = Modifier.testTag("task_filter_${tab.tagKey}")
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                val effectiveFilter = if (!showTeamChips) {
                    "all"
                } else if (selectedTeamFilter == "all" || filterableTaskTeams.any { it.id == selectedTeamFilter }) {
                    selectedTeamFilter
                } else {
                    "all"
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (myIncomingRequests.isNotEmpty() || onlyRequests) {
                        FilterChip(
                            selected = onlyRequests,
                            onClick = {
                                onlyRequests = !onlyRequests
                                if (onlyRequests) {
                                    onlyPending = false
                                    selectedTabName = TaskListTab.ALL.name
                                }
                            },
                            label = { Text("Accept Requests (${myIncomingRequests.size})") },
                            modifier = Modifier.testTag("task_filter_requests")
                        )
                    }
                    FilterChip(
                        selected = onlyPending,
                        onClick = {
                            onlyPending = !onlyPending
                            if (onlyPending) {
                                onlyRequests = false
                                selectedTabName = TaskListTab.ALL.name
                            }
                        },
                        label = { Text("Pending Only") },
                        modifier = Modifier.testTag("task_filter_pending")
                    )
                    FilterChip(
                        selected = onlyMyTasks,
                        onClick = { onlyMyTasks = !onlyMyTasks },
                        label = { Text("Assigned to Me") },
                        modifier = Modifier.testTag("task_filter_mine")
                    )
                    if (showTeamChips) {
                        FilterChip(
                            selected = effectiveFilter == "all",
                            onClick = { selectedTeamFilter = "all" },
                            label = { Text(if (isAdminOrOwner) "All Teams" else "All My Teams") }
                        )
                        val showMixedRoleLabel = !isAdminOrOwner && myMembership?.hasMixedTeamRoles() == true
                        filterableTaskTeams.forEach { t ->
                            val roleSuffix = if (showMixedRoleLabel) {
                                val r = myMembership!!.roleInTeam(t.id)
                                if (!r.isOrgWide()) " • ${r.shortLabel()}" else ""
                            } else ""
                            FilterChip(
                                selected = effectiveFilter == t.id,
                                onClick = { selectedTeamFilter = t.id },
                                label = { Text("${t.name.removeSuffix(" Team")}$roleSuffix") }
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = LocalAermColors.current.hairline)

            when (val state = tasksState) {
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
                    val effectiveFilter = if (!showTeamChips) {
                        "all"
                    } else if (selectedTeamFilter == "all" || filterableTaskTeams.any { it.id == selectedTeamFilter }) {
                        selectedTeamFilter
                    } else {
                        "all"
                    }
                    val filtered = remember(
                        state.data,
                        queueMap,
                        selectedTab,
                        onlyPending,
                        onlyRequests,
                        effectiveFilter,
                        onlyMyTasks,
                        viewModel.userId
                    ) {
                        state.data.filter { task ->
                            val placement = queueMap[task.id]?.placement ?: TaskQueuePlacement.ONGOING
                            val matchesStatus = when {
                                onlyRequests -> task.needsAcceptanceFrom(viewModel.userId)
                                onlyPending -> placement != TaskQueuePlacement.COMPLETED
                                selectedTab == TaskListTab.ALL -> true
                                selectedTab == TaskListTab.ONGOING -> placement == TaskQueuePlacement.ONGOING
                                selectedTab == TaskListTab.QUEUED -> placement == TaskQueuePlacement.QUEUED
                                selectedTab == TaskListTab.DONE -> placement == TaskQueuePlacement.COMPLETED
                                else -> true
                            }
                            val matchesTeam = effectiveFilter == "all" || task.matchesTeam(effectiveFilter)
                            val matchesMine = !onlyMyTasks || task.isAssignedToUser(viewModel.userId)
                            matchesStatus && matchesTeam && matchesMine
                        }.sortedWith(
                            compareBy<WorkspaceTask> { task ->
                                if (task.statusEnum() == TaskStatus.COMPLETED) 1 else 0
                            }.thenBy { task ->
                                if (task.deadlineEpochMs > 0L) task.deadlineEpochMs else Long.MAX_VALUE
                            }.thenByDescending { task ->
                                task.isPriority
                            }.thenBy { task ->
                                task.assignedAtEpochMs()
                            }
                        )
                    }
                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.AddTask,
                                    contentDescription = null,
                                    modifier = Modifier.size(44.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text("No matching tasks", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    if (canCreateTasks) "Create a task with checkpoints and deadlines using the button below."
                                    else "Tasks assigned to ${myMembership?.teamName ?: "your team"} will appear here.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val isWide = maxWidth >= 680.dp
                            val activeTask = filtered.firstOrNull { it.id == selectedTaskId } ?: filtered.first()

                            if (isWide) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    LazyColumn(
                                        modifier = Modifier.weight(0.46f).fillMaxHeight(),
                                        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (myIncomingRequests.isNotEmpty() && selectedTab == TaskListTab.ALL && !onlyRequests) {
                                            item(key = "incoming_task_requests_banner") {
                                                IncomingTaskRequestsCard(
                                                    requests = myIncomingRequests,
                                                    onAccept = { viewModel.acceptTask(it) },
                                                    onOpenTask = { selectedTaskId = it.id }
                                                )
                                            }
                                        }
                                        items(filtered, key = { it.id }) { task ->
                                            val deadlineLeaveUids = remember(allLeaveRequests, task.deadlineEpochMs) {
                                                if (task.statusEnum() == TaskStatus.COMPLETED) emptySet()
                                                else onLeaveUidsForDeadline(allLeaveRequests, task.deadlineEpochMs)
                                            }
                                            TaskSummaryCard(
                                                task = task,
                                                queueInfo = queueMap[task.id],
                                                needsMyAcceptance = task.needsAcceptanceFrom(viewModel.userId),
                                                isSelected = task.id == activeTask.id,
                                                hasAssigneeOnLeave = task.assigneeUids.any { it in deadlineLeaveUids },
                                                onAcceptClick = { viewModel.acceptTask(task) },
                                                onClick = { selectedTaskId = task.id }
                                            )
                                        }
                                    }
                                    VerticalDivider(color = LocalAermColors.current.hairline)
                                    Box(
                                        modifier = Modifier
                                            .weight(0.54f)
                                            .fillMaxHeight()
                                            .verticalScroll(rememberScrollState())
                                            .padding(20.dp)
                                    ) {
                                        val activeLeaveUids = remember(allLeaveRequests, activeTask.deadlineEpochMs) {
                                            if (activeTask.statusEnum() == TaskStatus.COMPLETED) emptySet()
                                            else onLeaveUidsForDeadline(allLeaveRequests, activeTask.deadlineEpochMs)
                                        }
                                        TaskDetailPane(
                                            task = activeTask,
                                            queueInfo = queueMap[activeTask.id],
                                            needsMyAcceptance = activeTask.needsAcceptanceFrom(viewModel.userId),
                                            hasAssigneeOnLeave = activeTask.assigneeUids.any { it in activeLeaveUids },
                                            canToggleCheckpoints = canToggleCheckpointsFor(activeTask),
                                            canManageTask = canManageAssignees(activeTask),
                                            canDelete = canDeleteTask(activeTask),
                                            onAcceptClick = { viewModel.acceptTask(activeTask) },
                                            onOpenFullDetails = { detailSheetTaskId = activeTask.id },
                                            onEditClick = { editingTask = activeTask },
                                            onDeleteClick = { pendingDeleteTask = activeTask },
                                            onToggleCheckpoint = { idx, checked ->
                                                viewModel.toggleTaskCheckpoint(activeTask, idx, checked)
                                            }
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize().testTag("tasks_list"),
                                    contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (myIncomingRequests.isNotEmpty() && selectedTab == TaskListTab.ALL && !onlyRequests) {
                                        item(key = "incoming_task_requests_banner") {
                                            IncomingTaskRequestsCard(
                                                requests = myIncomingRequests,
                                                onAccept = { viewModel.acceptTask(it) },
                                                onOpenTask = { detailSheetTaskId = it.id }
                                            )
                                        }
                                    }
                                    items(filtered, key = { it.id }) { task ->
                                        val deadlineLeaveUids = remember(allLeaveRequests, task.deadlineEpochMs) {
                                            if (task.statusEnum() == TaskStatus.COMPLETED) emptySet()
                                            else onLeaveUidsForDeadline(allLeaveRequests, task.deadlineEpochMs)
                                        }
                                        TaskExpandableCard(
                                            task = task,
                                            queueInfo = queueMap[task.id],
                                            needsMyAcceptance = task.needsAcceptanceFrom(viewModel.userId),
                                            hasAssigneeOnLeave = task.assigneeUids.any { it in deadlineLeaveUids },
                                            canToggleCheckpoints = canToggleCheckpointsFor(task),
                                            canManageTask = canManageAssignees(task),
                                            canDelete = canDeleteTask(task),
                                            onAcceptClick = { viewModel.acceptTask(task) },
                                            onOpenDetails = { detailSheetTaskId = task.id },
                                            onEditClick = { editingTask = task },
                                            onDeleteClick = { pendingDeleteTask = task },
                                            onToggleCheckpoint = { idx, checked ->
                                                viewModel.toggleTaskCheckpoint(task, idx, checked)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (canCreateTasks) {
            FloatingActionButton(
                onClick = {
                    if (assignableTeams.isEmpty()) showNoTeamsAlert = true else showCreateSheet = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .testTag("create_task_fab")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Text("Assign Task", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }

    val effectiveMembership = myMembership ?: if (isGlobalOwner && assignableTeams.isNotEmpty()) {
        WorkspaceMembership(
            uid = viewModel.userId,
            teamId = assignableTeams.first().id,
            teamName = assignableTeams.first().name,
            role = MemberRole.OWNER.key,
            displayName = userAccount?.displayName ?: "Owner"
        )
    } else null

    if (showNoTeamsAlert) {
        AlertDialog(
            onDismissRequest = { showNoTeamsAlert = false },
            title = { Text("Create a Department First") },
            text = { Text("Admin must create at least one department/team in Admin Console before tasks can be assigned.") },
            confirmButton = {
                TextButton(onClick = { showNoTeamsAlert = false }) { Text("OK") }
            }
        )
    }

    if (showCreateSheet && effectiveMembership != null && assignableTeams.isNotEmpty()) {
        CreateTaskBottomSheet(
            initialTask = null,
            teams = assignableTeams,
            memberships = memberships,
            allLeaveRequests = allLeaveRequests,
            isAdminOrOwner = isAdminOrOwner,
            isAiPolishing = isAiPolishing,
            onPolishDescription = { titleHint, draft, onResult ->
                viewModel.polishTextWithGemini(
                    kind = "task description",
                    titleHint = titleHint,
                    draftText = draft,
                    onPolished = onResult
                )
            },
            onDismiss = { showCreateSheet = false },
            onCreate = { title, desc, teamId, teamName, assignees, deadlineMs, hours, checkpoints ->
                showCreateSheet = false
                viewModel.createTask(
                    title = title,
                    description = desc,
                    teamId = teamId,
                    teamName = teamName,
                    assigneeUids = assignees,
                    deadlineEpochMs = deadlineMs,
                    requiredHours = hours,
                    checkpoints = checkpoints
                )
            }
        )
    }

    editingTask?.let { targetTask ->
        val editTeams = if (isAdminOrOwner) {
            teams.ifEmpty { listOf(TeamDescriptor(targetTask.teamId, targetTask.teamName)) }
        } else {
            listOf(TeamDescriptor(targetTask.teamId, targetTask.teamName))
        }
        CreateTaskBottomSheet(
            initialTask = targetTask,
            teams = editTeams,
            memberships = memberships,
            allLeaveRequests = allLeaveRequests,
            isAdminOrOwner = isAdminOrOwner,
            isAiPolishing = isAiPolishing,
            onPolishDescription = { titleHint, draft, onResult ->
                viewModel.polishTextWithGemini(
                    kind = "task description",
                    titleHint = titleHint,
                    draftText = draft,
                    onPolished = onResult
                )
            },
            onDismiss = { editingTask = null },
            onCreate = { title, desc, teamId, teamName, assignees, deadlineMs, hours, checkpoints ->
                viewModel.updateTask(
                    task = targetTask,
                    title = title,
                    description = desc,
                    teamId = teamId,
                    teamName = teamName,
                    assigneeUids = assignees,
                    deadlineEpochMs = deadlineMs,
                    requiredHours = hours,
                    checkpoints = checkpoints,
                    onSuccess = { editingTask = null }
                )
            }
        )
    }

    val sheetTask = (tasksState as? UiState.Success)?.data?.firstOrNull { it.id == detailSheetTaskId }
    if (sheetTask != null) {
        TaskDetailModalSheet(
            task = sheetTask,
            queueInfo = queueMap[sheetTask.id],
            needsMyAcceptance = sheetTask.needsAcceptanceFrom(viewModel.userId),
            canToggleCheckpoints = canToggleCheckpointsFor(sheetTask),
            canManageAssignees = canManageAssignees(sheetTask),
            canDelete = canDeleteTask(sheetTask),
            onAcceptClick = { viewModel.acceptTask(sheetTask) },
            onDismiss = { detailSheetTaskId = null },
            onToggleCheckpoint = { idx, checked ->
                viewModel.toggleTaskCheckpoint(sheetTask, idx, checked)
            },
            onManageAssigneesClick = {
                detailSheetTaskId = null
                manageAssigneesTask = sheetTask
            },
            onEditTaskClick = {
                detailSheetTaskId = null
                editingTask = sheetTask
            },
            onDeleteClick = {
                detailSheetTaskId = null
                pendingDeleteTask = sheetTask
            }
        )
    }

    manageAssigneesTask?.let { targetTask ->
        val eligibleMembers = memberships.filter { it.belongsToTeam(targetTask.teamId) }
        val onLeaveForTaskDeadline = remember(allLeaveRequests, targetTask.deadlineEpochMs) {
            onLeaveUidsForDeadline(allLeaveRequests, targetTask.deadlineEpochMs)
        }
        val chosen = remember(targetTask.id) {
            mutableStateListOf<String>().apply { addAll(targetTask.assigneeUids) }
        }
        AlertDialog(
            onDismissRequest = { manageAssigneesTask = null },
            title = { Text("Manage Task Assignees") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Select members from ${targetTask.teamName} for '${targetTask.title}', or leave none selected to assign the whole team.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (eligibleMembers.isEmpty()) {
                        Text("No members assigned to ${targetTask.teamName} yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            eligibleMembers.forEach { m ->
                                val isSel = chosen.contains(m.uid)
                                val leaveSuffix = if (m.uid in onLeaveForTaskDeadline) " • On Leave" else ""
                                FilterChip(
                                    selected = isSel,
                                    onClick = { if (isSel) chosen.remove(m.uid) else chosen.add(m.uid) },
                                    label = { Text("${m.displayName} (${m.roleInTeam(targetTask.teamId).label})$leaveSuffix") }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateTaskAssignees(targetTask, chosen.toList())
                        manageAssigneesTask = null
                    },
                    modifier = Modifier.testTag("confirm_manage_assignees_button")
                ) {
                    Text("Save Assignees")
                }
            },
            dismissButton = {
                TextButton(onClick = { manageAssigneesTask = null }) { Text("Cancel") }
            }
        )
    }

    pendingDeleteTask?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTask = null },
            title = { Text("Delete Task?") },
            text = { Text("Delete '${target.title}' from ${target.teamName}? This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteTask(target)
                        pendingDeleteTask = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_task_button")
                ) {
                    Text("Delete Task")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTask = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun IncomingTaskRequestsCard(
    requests: List<WorkspaceTask>,
    onAccept: (WorkspaceTask) -> Unit,
    onOpenTask: (WorkspaceTask) -> Unit
) {
    val aermColors = LocalAermColors.current
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().testTag("incoming_task_requests_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Incoming Task Requests (${requests.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Accept assigned tasks to move them into your active Ongoing / Queue workflow (earliest assigned runs first).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            requests.forEachIndexed { idx, task ->
                val assignedStr = remember(task.createdAt) {
                    val ms = task.createdAt?.toDate()?.time
                    if (ms != null) SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(ms))
                    else "Just now"
                }
                val deadlineStr = remember(task.deadlineEpochMs) {
                    SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(task.deadlineEpochMs))
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenTask(task) },
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${task.teamName} • Assigned $assignedStr • Due $deadlineStr",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { onAccept(task) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("banner_accept_task_${task.id}")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Accept Task")
                    }
                }
                if (idx < requests.lastIndex) {
                    HorizontalDivider(color = aermColors.hairline)
                }
            }
        }
    }
}

@Composable
private fun TaskPlacementBadge(
    task: WorkspaceTask,
    queueInfo: ResolvedTaskQueueInfo?
) {
    val aermColors = LocalAermColors.current
    val placement = queueInfo?.placement ?: when (task.statusEnum()) {
        TaskStatus.COMPLETED -> TaskQueuePlacement.COMPLETED
        TaskStatus.ONGOING -> TaskQueuePlacement.ONGOING
        TaskStatus.NOT_STARTED -> TaskQueuePlacement.QUEUED
    }
    val (bg, fg, label) = when (placement) {
        TaskQueuePlacement.PENDING_ACCEPTANCE -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary,
            "Accept Required"
        )
        TaskQueuePlacement.ONGOING -> Triple(
            aermColors.warningContainer,
            aermColors.warning,
            "Ongoing"
        )
        TaskQueuePlacement.QUEUED -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            if (queueInfo?.queuePosition != null) "Queue #${queueInfo.queuePosition}" else "In Queue"
        )
        TaskQueuePlacement.COMPLETED -> Triple(
            aermColors.successContainer,
            aermColors.success,
            "Completed"
        )
    }
    Surface(color = bg, shape = MaterialTheme.shapes.small) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun formatAssigneesLabel(task: WorkspaceTask): String {
    return if (task.assigneeNames.isNotEmpty()) {
        task.assigneeNames.joinToString(", ")
    } else {
        "Entire ${task.teamName}"
    }
}

private fun formatAssignedTime(task: WorkspaceTask): String {
    val ms = task.createdAt?.toDate()?.time
    return if (ms != null) {
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
    } else {
        "Just now"
    }
}

private fun formatAcceptanceProgress(task: WorkspaceTask): String? {
    if (!task.requiresAcceptance || task.statusEnum() == TaskStatus.COMPLETED) return null
    val acceptedCount = task.acceptedByUids.size
    return when {
        acceptedCount == 0 -> "Awaiting acceptance"
        task.assigneeUids.isNotEmpty() -> "Accepted: $acceptedCount/${task.assigneeUids.size}"
        else -> "Accepted by $acceptedCount"
    }
}

@Composable
private fun PriorityTaskBadge(modifier: Modifier = Modifier) {
    val aermColors = LocalAermColors.current
    Surface(
        color = aermColors.priorityAccent,
        shape = MaterialTheme.shapes.small,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "PRIORITY",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun TaskSummaryCard(
    task: WorkspaceTask,
    queueInfo: ResolvedTaskQueueInfo?,
    needsMyAcceptance: Boolean,
    isSelected: Boolean,
    hasAssigneeOnLeave: Boolean,
    onAcceptClick: () -> Unit,
    onClick: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val assignedStr = remember(task.createdAt) { formatAssignedTime(task) }
    val deadlineStr = remember(task.deadlineEpochMs) {
        SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(task.deadlineEpochMs))
    }
    val assigneesLabel = remember(task.assigneeNames, task.teamName) { formatAssigneesLabel(task) }
    val acceptanceSummary = remember(task.requiresAcceptance, task.acceptedByUids, task.assigneeUids, task.status) {
        formatAcceptanceProgress(task)
    }

    val containerColor = when {
        isSelected -> aermColors.workspaceContainer.copy(alpha = 0.35f)
        task.isPriority -> aermColors.priorityContainer.copy(alpha = 0.34f)
        else -> MaterialTheme.colorScheme.surface
    }
    val borderColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        task.isPriority -> aermColors.priorityAccent
        else -> aermColors.hairline
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(
            width = if (isSelected || task.isPriority) 2.dp else 1.dp,
            color = borderColor
        ),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable(onClick = onClick)
            .testTag("task_card_${task.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = task.displayTeamLabel(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (task.isPriority) aermColors.priorityAccent else MaterialTheme.colorScheme.primary,
                    fontWeight = if (task.isPriority) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                TaskPlacementBadge(task = task, queueInfo = queueInfo)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (task.isPriority) {
                    PriorityTaskBadge(modifier = Modifier.testTag("priority_badge_${task.id}"))
                }
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (task.isPriority) FontWeight.Bold else FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }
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
                    text = "Assigned to: $assigneesLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (hasAssigneeOnLeave) {
                    OnLeaveBadge()
                }
            }
            Text(
                text = "Assigned: $assignedStr",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LinearProgressIndicator(
                progress = { task.progressFraction() },
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Deadline: $deadlineStr",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${task.requiredHours} hrs",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (acceptanceSummary != null) {
                Text(
                    text = acceptanceSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }
            if (needsMyAcceptance) {
                Button(
                    onClick = onAcceptClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("accept_task_${task.id}")
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Accept Task")
                }
            }
        }
    }
}

@Composable
private fun TaskExpandableCard(
    task: WorkspaceTask,
    queueInfo: ResolvedTaskQueueInfo?,
    needsMyAcceptance: Boolean,
    hasAssigneeOnLeave: Boolean,
    canToggleCheckpoints: Boolean,
    canManageTask: Boolean,
    canDelete: Boolean,
    onAcceptClick: () -> Unit,
    onOpenDetails: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onToggleCheckpoint: (Int, Boolean) -> Unit
) {
    val aermColors = LocalAermColors.current
    val assignedStr = remember(task.createdAt) { formatAssignedTime(task) }
    val deadlineStr = remember(task.deadlineEpochMs) {
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(task.deadlineEpochMs))
    }
    val checkpoints = remember(task.checkpointIds, task.checkpointTitles, task.checkpointDoneFlags, task.checkpointCompletedBy) {
        task.checkpoints()
    }
    val assigneesLabel = remember(task.assigneeNames, task.teamName) { formatAssigneesLabel(task) }
    val acceptanceSummary = remember(task.requiresAcceptance, task.acceptedByUids, task.assigneeUids, task.status) {
        formatAcceptanceProgress(task)
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (task.isPriority) aermColors.priorityContainer.copy(alpha = 0.32f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (task.isPriority) 2.dp else if (needsMyAcceptance) 1.5.dp else 1.dp,
            color = when {
                task.isPriority -> aermColors.priorityAccent
                needsMyAcceptance -> MaterialTheme.colorScheme.primary
                else -> aermColors.hairline
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable(onClick = onOpenDetails)
            .testTag("task_card_${task.id}")
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = task.displayTeamLabel(),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (task.isPriority) aermColors.priorityAccent else MaterialTheme.colorScheme.primary,
                    fontWeight = if (task.isPriority) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    TaskPlacementBadge(task = task, queueInfo = queueInfo)
                    if (canManageTask) {
                        IconButton(
                            onClick = onEditClick,
                            modifier = Modifier.size(48.dp).testTag("edit_task_${task.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Edit task ${task.title}",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (canDelete) {
                        IconButton(
                            onClick = onDeleteClick,
                            modifier = Modifier.size(48.dp).testTag("delete_task_${task.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete task ${task.title}",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (task.isPriority) {
                    PriorityTaskBadge(modifier = Modifier.testTag("priority_badge_${task.id}"))
                }
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = if (task.isPriority) FontWeight.Bold else FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }
            if (task.isPriority) {
                Text(
                    text = "Priority Task • Auto-accepted straight to Ongoing",
                    style = MaterialTheme.typography.labelMedium,
                    color = aermColors.priorityAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (task.description.isNotBlank()) {
                Text(
                    task.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                color = aermColors.workspaceContainer.copy(alpha = 0.45f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Group,
                            contentDescription = null,
                            tint = aermColors.workspaceAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Assigned to: $assigneesLabel",
                            style = MaterialTheme.typography.labelLarge,
                            color = aermColors.workspaceAccent,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (hasAssigneeOnLeave) {
                            OnLeaveBadge()
                        }
                    }
                    if (task.createdByName.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PersonOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Assigned by: ${task.createdByName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (acceptanceSummary != null) {
                        Text(
                            text = acceptanceSummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Assigned: $assignedStr",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Deadline: $deadlineStr",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "${task.requiredHours} hrs",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (needsMyAcceptance) {
                Button(
                    onClick = onAcceptClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("accept_task_${task.id}")
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Accept Task")
                }
            }

            LinearProgressIndicator(
                progress = { task.progressFraction() },
                modifier = Modifier.fillMaxWidth()
            )
            HorizontalDivider(color = aermColors.hairline)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Checkpoints", style = MaterialTheme.typography.titleMedium)
                if (!canToggleCheckpoints) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = when {
                                needsMyAcceptance -> "Accept task to start"
                                task.statusEnum() == TaskStatus.COMPLETED -> "Completed"
                                else -> "View only"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            checkpoints.forEachIndexed { idx, cp ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = canToggleCheckpoints) { onToggleCheckpoint(idx, !cp.isDone) }
                        .padding(vertical = 4.dp)
                        .testTag("checkpoint_${task.id}_$idx"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = cp.isDone,
                        enabled = canToggleCheckpoints,
                        onCheckedChange = { onToggleCheckpoint(idx, it) }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = cp.title,
                            style = MaterialTheme.typography.bodyMedium,
                            textDecoration = if (cp.isDone) TextDecoration.LineThrough else TextDecoration.None,
                            color = if (cp.isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                        if (cp.isDone && cp.completedBy.isNotBlank()) {
                            Text(
                                text = "Cleared by ${cp.completedBy}",
                                style = MaterialTheme.typography.labelSmall,
                                color = aermColors.success,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskDetailPane(
    task: WorkspaceTask,
    queueInfo: ResolvedTaskQueueInfo?,
    needsMyAcceptance: Boolean,
    hasAssigneeOnLeave: Boolean,
    canToggleCheckpoints: Boolean,
    canManageTask: Boolean,
    canDelete: Boolean,
    onAcceptClick: () -> Unit,
    onOpenFullDetails: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onToggleCheckpoint: (Int, Boolean) -> Unit
) {
    TaskExpandableCard(
        task = task,
        queueInfo = queueInfo,
        needsMyAcceptance = needsMyAcceptance,
        hasAssigneeOnLeave = hasAssigneeOnLeave,
        canToggleCheckpoints = canToggleCheckpoints,
        canManageTask = canManageTask,
        canDelete = canDelete,
        onAcceptClick = onAcceptClick,
        onOpenDetails = onOpenFullDetails,
        onEditClick = onEditClick,
        onDeleteClick = onDeleteClick,
        onToggleCheckpoint = onToggleCheckpoint
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskDetailModalSheet(
    task: WorkspaceTask,
    queueInfo: ResolvedTaskQueueInfo?,
    needsMyAcceptance: Boolean,
    canToggleCheckpoints: Boolean,
    canManageAssignees: Boolean,
    canDelete: Boolean,
    onAcceptClick: () -> Unit,
    onDismiss: () -> Unit,
    onToggleCheckpoint: (Int, Boolean) -> Unit,
    onManageAssigneesClick: () -> Unit,
    onEditTaskClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val assignedStr = remember(task.createdAt) { formatAssignedTime(task) }
    val deadlineStr = remember(task.deadlineEpochMs) {
        SimpleDateFormat("EEE, dd MMM yyyy • hh:mm a", Locale.getDefault()).format(Date(task.deadlineEpochMs))
    }
    val checkpoints = remember(task.checkpointIds, task.checkpointTitles, task.checkpointDoneFlags, task.checkpointCompletedBy) {
        task.checkpoints()
    }
    val assigneesLabel = remember(task.assigneeNames, task.teamName) { formatAssigneesLabel(task) }
    val acceptanceSummary = remember(task.requiresAcceptance, task.acceptedByUids, task.assigneeUids, task.status) {
        formatAcceptanceProgress(task)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = task.displayTeamLabel(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (task.isPriority) PriorityTaskBadge()
                    TaskPlacementBadge(task = task, queueInfo = queueInfo)
                }
            }
            Text(task.title, style = MaterialTheme.typography.headlineMedium)
            if (task.description.isNotBlank()) {
                Text(task.description, style = MaterialTheme.typography.bodyLarge)
            }

            if (needsMyAcceptance) {
                Button(
                    onClick = onAcceptClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("sheet_accept_task_${task.id}")
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Accept Task")
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = aermColors.workspaceContainer.copy(alpha = 0.4f)),
                border = BorderStroke(1.dp, aermColors.hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Assignment Details", style = MaterialTheme.typography.titleMedium)
                        if (canManageAssignees) {
                            TextButton(
                                onClick = onManageAssigneesClick,
                                modifier = Modifier.testTag("manage_task_assignees_button")
                            ) {
                                Text("Edit Assignees")
                            }
                        }
                    }
                    Text("Assigned to: $assigneesLabel", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    if (task.createdByName.isNotBlank()) {
                        Text("Assigned by: ${task.createdByName}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("Assigned at: $assignedStr", style = MaterialTheme.typography.bodyMedium)
                    Text("Deadline: $deadlineStr", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("Estimated Effort: ${task.requiredHours} hour(s)", style = MaterialTheme.typography.bodyMedium)
                    if (acceptanceSummary != null) {
                        Text(
                            text = acceptanceSummary,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { task.progressFraction() },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Checkpoints", style = MaterialTheme.typography.titleMedium)
                if (!canToggleCheckpoints) {
                    Text(
                        text = when {
                            needsMyAcceptance -> "Accept task first"
                            task.statusEnum() == TaskStatus.COMPLETED -> "Completed"
                            else -> "View only (Assigned to $assigneesLabel)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            checkpoints.forEachIndexed { idx, cp ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = canToggleCheckpoints) { onToggleCheckpoint(idx, !cp.isDone) }
                        .padding(vertical = 4.dp)
                        .testTag("sheet_checkpoint_${task.id}_$idx"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = cp.isDone,
                        enabled = canToggleCheckpoints,
                        onCheckedChange = { onToggleCheckpoint(idx, it) }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = cp.title,
                            style = MaterialTheme.typography.bodyLarge,
                            textDecoration = if (cp.isDone) TextDecoration.LineThrough else TextDecoration.None
                        )
                        if (cp.isDone && cp.completedBy.isNotBlank()) {
                            Text(
                                text = "Cleared by ${cp.completedBy}",
                                style = MaterialTheme.typography.labelSmall,
                                color = aermColors.success,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            if (canManageAssignees) {
                OutlinedButton(
                    onClick = onEditTaskClick,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sheet_edit_task_button")
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Edit Task Details")
                }
            }
            if (canDelete) {
                OutlinedButton(
                    onClick = onDeleteClick,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sheet_delete_task_button")
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Delete Task")
                }
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Done")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CreateTaskBottomSheet(
    initialTask: WorkspaceTask? = null,
    teams: List<TeamDescriptor>,
    memberships: List<WorkspaceMembership>,
    allLeaveRequests: List<LeaveRequest> = emptyList(),
    isAdminOrOwner: Boolean = false,
    isAiPolishing: Boolean,
    onPolishDescription: (String, String, (String) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onCreate: (
        title: String,
        description: String,
        teamId: String,
        teamName: String,
        assigneeUids: List<String>,
        deadlineEpochMs: Long,
        requiredHours: Long,
        checkpoints: List<String>
    ) -> Unit
) {
    val isEditing = initialTask != null
    val canPickTeam = teams.size > 1
    var title by rememberSaveable(initialTask?.id) { mutableStateOf(initialTask?.title.orEmpty()) }
    var description by rememberSaveable(initialTask?.id) { mutableStateOf(initialTask?.description.orEmpty()) }
    var selectedTeamId by rememberSaveable(initialTask?.id) {
        mutableStateOf(initialTask?.teamId?.takeIf { it.isNotBlank() } ?: teams.first().id)
    }
    var teamDropdownExpanded by remember { mutableStateOf(false) }
    var requiredHoursText by rememberSaveable(initialTask?.id) {
        mutableStateOf(initialTask?.requiredHours?.takeIf { it > 0L }?.toString() ?: "4")
    }

    val effectiveTeamId = teams.firstOrNull { it.id == selectedTeamId }?.id ?: teams.first().id
    val selectedTeamName = teams.firstOrNull { it.id == effectiveTeamId }?.name ?: teams.first().name
    val eligibleMembers = remember(memberships, effectiveTeamId) {
        memberships.filter { it.belongsToTeam(effectiveTeamId) }
    }
    val selectedAssignees = remember(effectiveTeamId, initialTask?.id) {
        mutableStateListOf<String>().apply {
            if (initialTask != null && initialTask.teamId == effectiveTeamId) {
                addAll(initialTask.assigneeUids)
            }
        }
    }

    val checkpoints = remember(initialTask?.id) {
        mutableStateListOf<String>().apply {
            val existing = initialTask?.checkpointTitles.orEmpty().filter { it.isNotBlank() }
            if (existing.isNotEmpty()) addAll(existing)
            else addAll(listOf("Research & Outline", "Draft Submission", "Final Review"))
        }
    }
    var newCheckpointInput by rememberSaveable { mutableStateOf("") }

    // Deadline picker state
    val defaultCal = remember(initialTask?.id) {
        Calendar.getInstance().apply {
            if (initialTask != null && initialTask.deadlineEpochMs > 0L) {
                timeInMillis = initialTask.deadlineEpochMs
            } else {
                add(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 18)
                set(Calendar.MINUTE, 0)
            }
        }
    }
    var deadlineMs by rememberSaveable(initialTask?.id) { mutableLongStateOf(defaultCal.timeInMillis) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var pickedHour by rememberSaveable(initialTask?.id) { mutableIntStateOf(defaultCal.get(Calendar.HOUR_OF_DAY)) }
    var pickedMinute by rememberSaveable(initialTask?.id) { mutableIntStateOf(defaultCal.get(Calendar.MINUTE)) }

    val onLeaveForSelectedDeadline = remember(allLeaveRequests, deadlineMs) {
        onLeaveUidsForDeadline(allLeaveRequests, deadlineMs)
    }
    val aermColors = LocalAermColors.current

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (isEditing) "Edit Team Task" else "Assign Team Task",
                style = MaterialTheme.typography.headlineMedium
            )
            if (isAdminOrOwner && !isEditing) {
                Surface(
                    color = aermColors.priorityContainer.copy(alpha = 0.5f),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, aermColors.priorityAccent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PriorityTaskBadge()
                        Text(
                            text = "Owner/Admin tasks are highlighted as Priority and auto-accepted into Ongoing.",
                            style = MaterialTheme.typography.labelMedium,
                            color = aermColors.priorityAccent,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Task Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("task_title_input")
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Description & Deliverables") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth().testTag("task_description_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = {
                        onPolishDescription(title, description) { polished ->
                            description = polished
                        }
                    },
                    enabled = !isAiPolishing && (title.isNotBlank() || description.isNotBlank()),
                    modifier = Modifier.testTag("polish_task_desc_ai_button")
                ) {
                    if (isAiPolishing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAiPolishing) "Polishing…" else "Polish with Gemini AI")
                }
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = selectedTeamName,
                    onValueChange = {},
                    readOnly = true,
                    enabled = canPickTeam,
                    label = { Text(if (canPickTeam) "Target Team" else "Team (Locked)") },
                    trailingIcon = {
                        if (canPickTeam) Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Select team")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (canPickTeam) {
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
                                    selectedAssignees.clear()
                                    teamDropdownExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            if (eligibleMembers.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Assign To ($selectedTeamName)", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = {
                        if (selectedAssignees.size == eligibleMembers.size) {
                            selectedAssignees.clear()
                        } else {
                            selectedAssignees.clear()
                            selectedAssignees.addAll(eligibleMembers.map { it.uid })
                        }
                    }) {
                        Text(if (selectedAssignees.size == eligibleMembers.size) "Clear" else "Select All")
                    }
                }
                Text(
                    text = if (selectedAssignees.isEmpty()) {
                        "Leave unselected to assign to all ${eligibleMembers.size} member(s) of $selectedTeamName."
                    } else {
                        val names = eligibleMembers.filter { selectedAssignees.contains(it.uid) }.map { it.displayName }
                        "Assignees: ${names.joinToString(", ")}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    eligibleMembers.forEach { member ->
                        val checked = selectedAssignees.contains(member.uid)
                        val isOnLeaveAtDeadline = member.uid in onLeaveForSelectedDeadline
                        val leaveSuffix = if (isOnLeaveAtDeadline) " • On Leave" else ""
                        FilterChip(
                            selected = checked,
                            onClick = {
                                if (checked) selectedAssignees.remove(member.uid)
                                else selectedAssignees.add(member.uid)
                            },
                            label = { Text("${member.displayName} (${member.roleEnum().label})$leaveSuffix") }
                        )
                    }
                }
                Text(
                    text = "On Leave status adjusts automatically for the chosen deadline (${SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(deadlineMs))}).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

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
                    Text(
                        SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(deadlineMs)),
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = { showTimePicker = true },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.Schedule, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(deadlineMs)),
                        maxLines = 1
                    )
                }
                OutlinedTextField(
                    value = requiredHoursText,
                    onValueChange = { requiredHoursText = it.filter(Char::isDigit) },
                    label = { Text("Hours") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(96.dp)
                )
            }

            Text("Custom Checkpoints", style = MaterialTheme.typography.titleMedium)
            checkpoints.forEachIndexed { idx, cp ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(cp, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (checkpoints.size > 1) {
                        IconButton(onClick = { checkpoints.removeAt(idx) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove checkpoint")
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
                    value = newCheckpointInput,
                    onValueChange = { newCheckpointInput = it },
                    label = { Text("Add checkpoint step") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        if (newCheckpointInput.isNotBlank()) {
                            checkpoints.add(newCheckpointInput.trim())
                            newCheckpointInput = ""
                        }
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Add")
                }
            }

            Button(
                onClick = {
                    val hrs = requiredHoursText.toLongOrNull()?.coerceAtLeast(1L) ?: 2L
                    onCreate(
                        title,
                        description,
                        effectiveTeamId,
                        selectedTeamName,
                        selectedAssignees.toList(),
                        deadlineMs,
                        hrs,
                        checkpoints.toList()
                    )
                },
                enabled = title.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("submit_create_task_button")
            ) {
                Text(if (isEditing) "Save Task Changes" else "Assign Task & Notify Team")
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showDatePicker) {
        val dateState = rememberDatePickerState(initialSelectedDateMillis = deadlineMs)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { pickedDate ->
                        val cal = Calendar.getInstance().apply { timeInMillis = pickedDate }
                        cal.set(Calendar.HOUR_OF_DAY, pickedHour)
                        cal.set(Calendar.MINUTE, pickedMinute)
                        deadlineMs = cal.timeInMillis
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
                        timeInMillis = deadlineMs
                        set(Calendar.HOUR_OF_DAY, pickedHour)
                        set(Calendar.MINUTE, pickedMinute)
                    }
                    deadlineMs = cal.timeInMillis
                    showTimePicker = false
                }) { Text("Set Time") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            },
            title = { Text("Deadline Time") },
            text = { TimePicker(state = timeState) }
        )
    }
}
