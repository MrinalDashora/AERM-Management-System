package com.example.ui.admin

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.PendingActions
import android.text.format.DateUtils
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.LeaveRequest
import com.example.data.model.LeaveRequestStatus
import com.example.data.model.MemberPrivatePii
import com.example.data.model.TaskStatus
import com.example.data.model.WorkspaceMembership
import com.example.data.model.WorkspaceTask
import com.example.ui.components.AermAvatar
import com.example.ui.components.AermIdBadge
import com.example.ui.components.AermStatusPill
import com.example.ui.components.OnLeaveBadge
import com.example.ui.components.RoleBadge
import com.example.ui.theme.LocalAermColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MemberDetailSheet(
    member: WorkspaceMembership,
    ownerUid: String?,
    privatePii: MemberPrivatePii?,
    isLoadingPii: Boolean,
    allTasks: List<WorkspaceTask>,
    allLeaveRequests: List<LeaveRequest>,
    isOnLeaveToday: Boolean,
    canEditDetails: Boolean,
    onEditMember: () -> Unit,
    onOpenTask: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val effectiveRole = member.effectiveRole(ownerUid)

    val memberTasks = remember(allTasks, member.uid, member.teamId, member.teamIds) {
        allTasks.filter { task ->
            task.assigneeUids.contains(member.uid) ||
                (task.assigneeUids.isEmpty() && member.belongsToTeam(task.teamId))
        }
    }
    val completedTasks = remember(memberTasks) { memberTasks.filter { it.statusEnum() == TaskStatus.COMPLETED } }
    val ongoingTasks = remember(memberTasks) { memberTasks.filter { it.statusEnum() == TaskStatus.ONGOING } }
    val pendingTasks = remember(memberTasks) { memberTasks.filter { it.statusEnum() != TaskStatus.COMPLETED } }
    val completionFraction = if (memberTasks.isNotEmpty()) {
        completedTasks.size.toFloat() / memberTasks.size.toFloat()
    } else 0f
    val animatedCompletion by animateFloatAsState(
        targetValue = completionFraction,
        animationSpec = tween(500),
        label = "member_detail_completion"
    )

    val memberLeaves = remember(allLeaveRequests, member.uid) {
        allLeaveRequests.filter { it.uid == member.uid }
            .sortedByDescending { it.startDateKey }
    }
    val approvedLeaves = remember(memberLeaves) { memberLeaves.filter { it.statusEnum() == LeaveRequestStatus.APPROVED } }
    val pendingLeaves = remember(memberLeaves) { memberLeaves.filter { it.statusEnum() == LeaveRequestStatus.PENDING } }
    val approvedLeaveDays = remember(approvedLeaves) {
        approvedLeaves.sumOf { countLeaveDaysInclusive(it.startDateKey, it.endDateKey) }
    }

    val joinedDateText = remember(member.createdAt) {
        member.createdAt?.toDate()?.let {
            SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(it)
        } ?: "—"
    }

    val lastSeenText = remember(member.lastSeenAt) {
        val ms = member.lastSeenAt?.toDate()?.time
        if (ms != null) {
            val rel = DateUtils.getRelativeTimeSpanString(
                ms,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS
            )
            val exact = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(ms))
            "$rel ($exact)"
        } else {
            "Not active yet"
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp)
                .testTag("member_detail_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Profile Hero Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AermAvatar(
                    name = member.displayName,
                    photoBase64 = member.photoBase64,
                    size = 62.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = member.displayName,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isOnLeaveToday) {
                            OnLeaveBadge()
                        }
                    }
                    Text(
                        text = member.designation.ifBlank { effectiveRole.label },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AermIdBadge(memberId = member.memberIdDisplay)
                        RoleBadge(role = effectiveRole, isTech = member.isTechMember)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Last seen: $lastSeenText",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Team tags (with per-team authority when member holds mixed roles across teams)
            val teamPairs = member.teamPairs()
            val showPerTeamRoles = member.hasMixedTeamRoles(ownerUid)
            if (teamPairs.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    teamPairs.forEach { (tid, tName) ->
                        val tRole = member.roleInTeam(tid, ownerUid)
                        val isElevatedInTeam = showPerTeamRoles && !tRole.isOrgWide() &&
                            (tRole == com.example.data.model.MemberRole.TEAM_HEAD || tRole == com.example.data.model.MemberRole.LEADER)
                        val chipLabel = if (showPerTeamRoles && !tRole.isOrgWide()) {
                            "$tName • ${tRole.shortLabel()}"
                        } else {
                            tName
                        }
                        Surface(
                            color = if (isElevatedInTeam) aermColors.workspaceContainer.copy(alpha = 0.7f) else aermColors.subtleSurface,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(
                                1.dp,
                                if (isElevatedInTeam) aermColors.workspaceAccent.copy(alpha = 0.45f) else aermColors.hairline
                            )
                        ) {
                            Text(
                                text = chipLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isElevatedInTeam) aermColors.workspaceAccent else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (isElevatedInTeam) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (canEditDetails) {
                Button(
                    onClick = onEditMember,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("member_detail_edit_button")
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Edit Designation, ID, Role & Teams")
                }
            }

            // 2. Identity & Private PII Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = aermColors.subtleSurface),
                border = BorderStroke(1.dp, aermColors.hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Badge, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Identity & Contact Info", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        if (isLoadingPii) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                    }
                    HorizontalDivider(color = aermColors.hairline)

                    DetailInfoRow(
                        icon = Icons.Outlined.Person,
                        label = "Full Name",
                        value = privatePii?.fullName?.takeIf { it.isNotBlank() } ?: member.displayName
                    )
                    DetailInfoRow(
                        icon = Icons.Outlined.Email,
                        label = "Email",
                        value = privatePii?.email?.takeIf { it.isNotBlank() } ?: member.email.ifBlank { "Not available" }
                    )
                    DetailInfoRow(
                        icon = Icons.Outlined.Phone,
                        label = "Phone",
                        value = if (isLoadingPii) "Loading…" else privatePii?.phoneNumber?.takeIf { it.isNotBlank() } ?: "Not provided"
                    )
                    DetailInfoRow(
                        icon = Icons.Outlined.CreditCard,
                        label = "Aadhaar Number",
                        value = if (isLoadingPii) {
                            "Loading…"
                        } else {
                            formatAadhaarDisplay(privatePii?.aadhaarNumber)
                        },
                        valueTag = "member_detail_aadhaar"
                    )
                    val dob = privatePii?.dateOfBirth?.takeIf { it.isNotBlank() }
                    if (dob != null) {
                        DetailInfoRow(
                            icon = Icons.Outlined.Cake,
                            label = "Date of Birth",
                            value = dob
                        )
                    }
                    val onboardingSummary = when {
                        member.requestedByName.isNotBlank() && member.approvedByName.isNotBlank() ->
                            "Requested by ${member.requestedByName} • Approved by ${member.approvedByName}"
                        member.approvedByName.isNotBlank() ->
                            "Approved by ${member.approvedByName}"
                        member.addedByName.isNotBlank() ->
                            "Added by ${member.addedByName}"
                        else -> null
                    }
                    if (onboardingSummary != null) {
                        DetailInfoRow(
                            icon = Icons.Outlined.Badge,
                            label = "Onboarding",
                            value = onboardingSummary
                        )
                    }
                    DetailInfoRow(
                        icon = Icons.Outlined.Schedule,
                        label = "Last Seen",
                        value = lastSeenText,
                        valueTag = "member_detail_last_seen"
                    )
                    DetailInfoRow(
                        icon = Icons.Outlined.CalendarMonth,
                        label = "Joined AERM",
                        value = joinedDateText
                    )
                }
            }

            // 3. Work & Task Performance Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = aermColors.subtleSurface),
                border = BorderStroke(1.dp, aermColors.hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.AssignmentTurnedIn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Work & Task Metrics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = "${(completionFraction * 100).toInt()}% done",
                            style = MaterialTheme.typography.labelLarge,
                            color = aermColors.success,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MemberStatBox(
                            label = "Total",
                            count = memberTasks.size,
                            icon = Icons.Outlined.AssignmentTurnedIn,
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f).testTag("member_detail_total_tasks")
                        )
                        MemberStatBox(
                            label = "Completed",
                            count = completedTasks.size,
                            icon = Icons.Outlined.CheckCircle,
                            accent = aermColors.success,
                            modifier = Modifier.weight(1f).testTag("member_detail_completed_tasks")
                        )
                        MemberStatBox(
                            label = "Ongoing",
                            count = ongoingTasks.size,
                            icon = Icons.Outlined.Bolt,
                            accent = aermColors.warning,
                            modifier = Modifier.weight(1f).testTag("member_detail_ongoing_tasks")
                        )
                        MemberStatBox(
                            label = "Pending",
                            count = pendingTasks.size,
                            icon = Icons.Outlined.PendingActions,
                            accent = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.weight(1f).testTag("member_detail_pending_tasks")
                        )
                    }

                    LinearProgressIndicator(
                        progress = { animatedCompletion },
                        color = aermColors.success,
                        trackColor = MaterialTheme.colorScheme.surface,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier.fillMaxWidth().height(7.dp)
                    )

                    if (pendingTasks.isNotEmpty()) {
                        HorizontalDivider(color = aermColors.hairline)
                        Text(
                            text = "Currently Working On (${pendingTasks.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        pendingTasks.take(5).forEach { task ->
                            val dueStr = remember(task.deadlineEpochMs) {
                                SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(task.deadlineEpochMs))
                            }
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, aermColors.hairline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenTask(task.id) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = task.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${task.teamName} • Due $dueStr",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    AermStatusPill(
                                        text = task.statusEnum().label,
                                        containerColor = if (task.statusEnum() == TaskStatus.ONGOING) aermColors.warningContainer else MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = if (task.statusEnum() == TaskStatus.ONGOING) aermColors.warning else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = "Open task ${task.title}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = if (memberTasks.isEmpty()) "No tasks assigned yet." else "All assigned tasks completed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 4. Leave & Availability Summary Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = aermColors.subtleSurface),
                border = BorderStroke(1.dp, aermColors.hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.EventBusy, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Leave & Attendance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        AermStatusPill(
                            text = if (isOnLeaveToday) "On Leave Today" else "Active Today",
                            containerColor = if (isOnLeaveToday) aermColors.warningContainer else aermColors.successContainer,
                            contentColor = if (isOnLeaveToday) aermColors.warning else aermColors.success
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LeaveCountChip(
                            label = "Approved Leaves",
                            value = "${approvedLeaves.size}",
                            modifier = Modifier.weight(1f)
                        )
                        LeaveCountChip(
                            label = "Total Days",
                            value = "$approvedLeaveDays d",
                            modifier = Modifier.weight(1f)
                        )
                        LeaveCountChip(
                            label = "Pending",
                            value = "${pendingLeaves.size}",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (memberLeaves.isNotEmpty()) {
                        HorizontalDivider(color = aermColors.hairline)
                        memberLeaves.take(4).forEach { req ->
                            val status = req.statusEnum()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = if (req.startDateKey == req.endDateKey) req.startDateKey else "${req.startDateKey} → ${req.endDateKey}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (req.reason.isNotBlank()) {
                                        Text(
                                            text = req.reason,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                AermStatusPill(
                                    text = status.label,
                                    containerColor = when (status) {
                                        LeaveRequestStatus.APPROVED -> aermColors.successContainer
                                        LeaveRequestStatus.DECLINED -> MaterialTheme.colorScheme.errorContainer
                                        LeaveRequestStatus.CANCELLED -> MaterialTheme.colorScheme.surfaceVariant
                                        LeaveRequestStatus.PENDING -> aermColors.warningContainer
                                    },
                                    contentColor = when (status) {
                                        LeaveRequestStatus.APPROVED -> aermColors.success
                                        LeaveRequestStatus.DECLINED -> MaterialTheme.colorScheme.onErrorContainer
                                        LeaveRequestStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
                                        LeaveRequestStatus.PENDING -> aermColors.warning
                                    }
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "No leave requests recorded.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailInfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    valueTag: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = if (valueTag != null) Modifier.testTag(valueTag) else Modifier
            )
        }
    }
}

@Composable
private fun MemberStatBox(
    label: String,
    count: Int,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val aermColors = LocalAermColors.current
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, aermColors.hairline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
            }
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = label,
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
private fun LeaveCountChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val aermColors = LocalAermColors.current
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, aermColors.hairline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatAadhaarDisplay(raw: String?): String {
    val digits = raw.orEmpty().filter(Char::isDigit)
    if (digits.isBlank()) return "Not provided"
    return if (digits.length == 12) {
        "${digits.substring(0, 4)} ${digits.substring(4, 8)} ${digits.substring(8, 12)}"
    } else {
        digits
    }
}

private fun countLeaveDaysInclusive(startKey: String, endKey: String): Int {
    return runCatching {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val s = fmt.parse(startKey)?.time ?: return 1
        val e = fmt.parse(endKey)?.time ?: return 1
        val diff = TimeUnit.MILLISECONDS.toDays(e - s).toInt()
        (diff + 1).coerceAtLeast(1)
    }.getOrDefault(1)
}
