package com.example.ui.feed

import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.data.model.LeaveRequest
import com.example.data.model.LeaveRequestStatus
import com.example.data.model.MemberRole
import com.example.data.model.TeamDescriptor
import com.example.data.model.WorkspaceAnnouncement
import com.example.data.model.WorkspaceMembership
import com.example.ui.components.AermAvatar
import com.example.ui.components.AermStatusPill
import com.example.ui.components.OnLeaveBadge
import com.example.ui.theme.LocalAermColors
import com.example.ui.workspace.UiState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnnouncementsTabContent(
    announcementsState: UiState<List<WorkspaceAnnouncement>>,
    effectiveRole: MemberRole,
    currentUserId: String,
    highlightedAnnouncementId: String?,
    isNoticesMode: Boolean = false,
    memberships: List<WorkspaceMembership> = emptyList(),
    onAcknowledgeNotice: (WorkspaceAnnouncement) -> Unit = {},
    onEditAnnouncement: (WorkspaceAnnouncement) -> Unit,
    onDeleteAnnouncement: (WorkspaceAnnouncement) -> Unit,
    onOpenAttachment: (WorkspaceAnnouncement) -> Unit
) {
    val aermColors = LocalAermColors.current
    val context = LocalContext.current
    var pendingDeleteAnnouncement by remember { mutableStateOf<WorkspaceAnnouncement?>(null) }
    var inspectingReadersNotice by remember { mutableStateOf<WorkspaceAnnouncement?>(null) }

    when (announcementsState) {
        UiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(announcementsState.message, color = MaterialTheme.colorScheme.error)
            }
        }
        is UiState.Success -> {
            val list = announcementsState.data
            if (list.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (isNoticesMode) Icons.Outlined.NotificationsActive else Icons.Outlined.Campaign,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            tint = if (isNoticesMode) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (isNoticesMode) "No priority notices yet" else "No announcements yet",
                            style = MaterialTheme.typography.titleLarge
                        )
                        val hint = if (isNoticesMode) {
                            "Priority notices for all members, your department, or specifically addressed to you pop up on-screen and are archived here."
                        } else if (effectiveRole == MemberRole.MEMBER) {
                            "Org-wide and department updates from Admin, Core, or your Head will appear here."
                        } else {
                            "Tap 'Post Announcement' to publish an org-wide or department update."
                        }
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(if (isNoticesMode) "priority_notices_list" else "announcements_list"),
                    contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(list, key = { it.id }) { ann ->
                        val isHighlighted = highlightedAnnouncementId == ann.id
                        val isPriority = ann.isPriorityNotice
                        val isSeenByMe = ann.isSeenBy(currentUserId)
                        // Strict author-only edit: ONLY the user who posted the announcement can edit it.
                        val canEdit = ann.authorUid == currentUserId
                        val canDelete = effectiveRole in listOf(MemberRole.OWNER, MemberRole.ADMIN) ||
                            ann.authorUid == currentUserId
                        val relTime = remember(ann.createdAt) {
                            val millis = ann.createdAt?.toDate()?.time
                            if (millis != null) {
                                DateUtils.getRelativeTimeSpanString(
                                    millis,
                                    System.currentTimeMillis(),
                                    DateUtils.MINUTE_IN_MILLIS
                                ).toString()
                            } else "Just now"
                        }
                        val exactPostedTime = remember(ann.createdAt) {
                            val millis = ann.createdAt?.toDate()?.time
                            if (millis != null) {
                                SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(millis))
                            } else "Just now"
                        }
                        val exactEditedTime = remember(ann.createdAt, ann.updatedAt) {
                            if (ann.isEdited()) {
                                val millis = ann.updatedAt?.toDate()?.time
                                if (millis != null) {
                                    SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(millis))
                                } else null
                            } else null
                        }
                        val targetedMembers = remember(ann, memberships) {
                            resolveTargetedMembersForNotice(ann, memberships)
                        }
                        val seenCount = remember(ann.seenByUids, targetedMembers) {
                            val seenSet = ann.seenByUids.toSet()
                            if (targetedMembers.isEmpty()) seenSet.size
                            else targetedMembers.count { it.uid in seenSet || it.uid == ann.authorUid }
                        }

                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(
                                containerColor = when {
                                    isHighlighted -> aermColors.workspaceContainer.copy(alpha = 0.35f)
                                    isPriority && !isSeenByMe && ann.authorUid != currentUserId ->
                                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.18f)
                                    else -> MaterialTheme.colorScheme.surface
                                }
                            ),
                            border = BorderStroke(
                                width = if (isHighlighted || (isPriority && !isSeenByMe && ann.authorUid != currentUserId)) 1.5.dp else 1.dp,
                                color = when {
                                    isHighlighted -> MaterialTheme.colorScheme.primary
                                    isPriority -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                                    else -> aermColors.hairline
                                }
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("announcement_card_${ann.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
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
                                        if (isPriority) {
                                            AermStatusPill(
                                                text = "PRIORITY NOTICE",
                                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                                contentColor = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        Surface(
                                            color = aermColors.workspaceContainer,
                                            shape = MaterialTheme.shapes.small
                                        ) {
                                            Text(
                                                text = ann.audienceDisplayLabel(),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = aermColors.workspaceAccent,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = relTime,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (canEdit) {
                                            IconButton(
                                                onClick = { onEditAnnouncement(ann) },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("edit_announcement_${ann.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Edit,
                                                    contentDescription = "Edit ${if (isPriority) "notice" else "announcement"} ${ann.title}",
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        if (canDelete) {
                                            IconButton(
                                                onClick = { pendingDeleteAnnouncement = ann },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("delete_announcement_${ann.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = "Delete ${if (isPriority) "notice" else "announcement"} ${ann.title}",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(ann.title, style = MaterialTheme.typography.titleLarge)
                                Text(ann.body, style = MaterialTheme.typography.bodyLarge)

                                if (ann.hasInlineAttachment && ann.fileName.isNotBlank()) {
                                    val sizeLabel = remember(ann.sizeBytes) {
                                        if (ann.sizeBytes > 0L) Formatter.formatShortFileSize(context, ann.sizeBytes)
                                        else "Attachment"
                                    }
                                    Card(
                                        shape = MaterialTheme.shapes.medium,
                                        colors = CardDefaults.cardColors(containerColor = aermColors.subtleSurface),
                                        border = BorderStroke(1.dp, aermColors.hairline),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenAttachment(ann) }
                                            .testTag("announcement_attachment_${ann.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Surface(
                                                color = aermColors.workspaceContainer,
                                                shape = MaterialTheme.shapes.small
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Description,
                                                    contentDescription = "Attached file",
                                                    tint = aermColors.workspaceAccent,
                                                    modifier = Modifier.padding(8.dp).size(20.dp)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = ann.fileName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "$sizeLabel • Tap to open",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                contentDescription = "Open attachment ${ann.fileName}",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }

                                if (isPriority) {
                                    if (!isSeenByMe && ann.authorUid != currentUserId) {
                                        Button(
                                            onClick = { onAcknowledgeNotice(ann) },
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("acknowledge_notice_card_${ann.id}")
                                        ) {
                                            Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Acknowledge Notice")
                                        }
                                    }
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = aermColors.subtleSurface,
                                        border = BorderStroke(1.dp, aermColors.hairline),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { inspectingReadersNotice = ann }
                                            .testTag("inspect_notice_readers_${ann.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Visibility,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = if (targetedMembers.isNotEmpty()) {
                                                        "Seen by $seenCount / ${targetedMembers.size} • View Readers & Last Seen"
                                                    } else {
                                                        "Seen by $seenCount member(s) • View Details"
                                                    },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            if (isSeenByMe || ann.authorUid == currentUserId) {
                                                AermStatusPill(
                                                    text = "Seen",
                                                    containerColor = aermColors.successContainer,
                                                    contentColor = aermColors.success
                                                )
                                            }
                                        }
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Posted by ${ann.authorName} (${MemberRole.fromKey(ann.authorRole).label})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val timingText = buildString {
                                        append("Posted ")
                                        append(exactPostedTime)
                                        if (!exactEditedTime.isNullOrBlank()) {
                                            append(" • Edited ")
                                            append(exactEditedTime)
                                        }
                                    }
                                    Text(
                                        text = timingText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeleteAnnouncement?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAnnouncement = null },
            title = { Text(if (target.isPriorityNotice) "Delete Priority Notice?" else "Delete Announcement?") },
            text = { Text("Remove '${target.title}' permanently?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAnnouncement(target)
                        pendingDeleteAnnouncement = null
                    },
                    modifier = Modifier.testTag("confirm_delete_announcement_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAnnouncement = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    inspectingReadersNotice?.let { notice ->
        NoticeReadersDialog(
            notice = notice,
            memberships = memberships,
            onDismiss = { inspectingReadersNotice = null }
        )
    }
}

private fun resolveTargetedMembersForNotice(
    notice: WorkspaceAnnouncement,
    memberships: List<WorkspaceMembership>
): List<WorkspaceMembership> {
    val activeReachable = memberships.filter { it.canReceiveNotificationsAndEmails() }
    val explicitUids = notice.targetMemberUids.toSet()
    val matched = when {
        notice.scope == "individual" && explicitUids.isNotEmpty() ->
            activeReachable.filter { it.uid in explicitUids }
        explicitUids.isNotEmpty() ->
            activeReachable.filter { it.uid in explicitUids }
        notice.scope == "all_teams" -> activeReachable
        else -> activeReachable.filter { it.belongsToTeam(notice.targetTeamId) }
    }
    return matched.sortedBy { it.displayName.lowercase() }
}

@Composable
private fun NoticeReadersDialog(
    notice: WorkspaceAnnouncement,
    memberships: List<WorkspaceMembership>,
    onDismiss: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val targeted = remember(notice, memberships) {
        resolveTargetedMembersForNotice(notice, memberships)
    }
    val seenSet = remember(notice.seenByUids, notice.authorUid) {
        notice.seenByUids.toSet() + notice.authorUid
    }
    val seenCount = targeted.count { it.uid in seenSet }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Readers & Last Seen", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "$seenCount of ${targeted.size} acknowledged • ${notice.audienceDisplayLabel()}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (targeted.isEmpty()) {
                    Text(
                        text = "No recipient status available yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    targeted.forEach { member ->
                        val hasSeen = member.uid in seenSet
                        val lastSeenText = remember(member.lastSeenAt) {
                            val ms = member.lastSeenAt?.toDate()?.time
                            if (ms != null) {
                                val rel = DateUtils.getRelativeTimeSpanString(
                                    ms,
                                    System.currentTimeMillis(),
                                    DateUtils.MINUTE_IN_MILLIS
                                ).toString()
                                val exact = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(ms))
                                "Last seen $rel ($exact)"
                            } else {
                                "Last seen: Not recorded yet"
                            }
                        }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = aermColors.subtleSurface,
                            border = BorderStroke(1.dp, aermColors.hairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AermAvatar(
                                    name = member.displayName,
                                    photoBase64 = member.photoBase64,
                                    size = 34.dp
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = member.displayName.ifBlank { member.memberIdDisplay },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${member.memberIdDisplay} • ${member.roleEnum().label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = lastSeenText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                AermStatusPill(
                                    text = if (hasSeen) "Seen" else "Pending",
                                    containerColor = if (hasSeen) aermColors.successContainer else aermColors.warningContainer,
                                    contentColor = if (hasSeen) aermColors.success else aermColors.warning
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("Close")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PostAnnouncementModalSheet(
    effectiveRole: MemberRole,
    myMembership: WorkspaceMembership?,
    teams: List<TeamDescriptor>,
    memberships: List<WorkspaceMembership> = emptyList(),
    isAiPolishing: Boolean,
    defaultPriorityNotice: Boolean = false,
    initialAnnouncement: WorkspaceAnnouncement? = null,
    onPolishBody: (String, String, (String) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onPublish: (
        title: String,
        body: String,
        scope: String,
        teamId: String,
        teamName: String,
        attachmentUri: Uri?,
        isPriorityNotice: Boolean,
        targetMemberUids: List<String>,
        targetMemberNames: List<String>
    ) -> Unit
) {
    val context = LocalContext.current
    val aermColors = LocalAermColors.current
    val isEditing = initialAnnouncement != null
    val canPickAllTeams = effectiveRole in listOf(MemberRole.OWNER, MemberRole.ADMIN, MemberRole.CORE)
    val scopedTeams = remember(teams, canPickAllTeams, myMembership) {
        if (canPickAllTeams) teams else teams.filter { myMembership?.isHeadOfTeam(it.id) == true }
    }
    val selectableMembers = remember(memberships) {
        memberships
            .filter { it.canReceiveNotificationsAndEmails() }
            .sortedBy { it.displayName.lowercase() }
    }

    var isPriorityNotice by rememberSaveable(initialAnnouncement?.id, defaultPriorityNotice) {
        mutableStateOf(initialAnnouncement?.isPriorityNotice ?: defaultPriorityNotice)
    }
    var title by rememberSaveable(initialAnnouncement?.id) { mutableStateOf(initialAnnouncement?.title.orEmpty()) }
    var body by rememberSaveable(initialAnnouncement?.id) { mutableStateOf(initialAnnouncement?.body.orEmpty()) }
    var scope by rememberSaveable(initialAnnouncement?.id) {
        mutableStateOf(
            initialAnnouncement?.scope ?: if (canPickAllTeams) "all_teams" else "specific_team"
        )
    }
    var selectedTeamId by rememberSaveable(initialAnnouncement?.id) {
        mutableStateOf(
            initialAnnouncement?.targetTeamId?.takeIf { it.isNotBlank() && it != "all" && it != "individual" }
                ?: scopedTeams.firstOrNull()?.id.orEmpty()
        )
    }
    var selectedMemberUids by remember(initialAnnouncement?.id) {
        mutableStateOf(initialAnnouncement?.targetMemberUids?.toSet() ?: emptySet())
    }
    var memberSearchQuery by rememberSaveable { mutableStateOf("") }
    var teamDropdownExpanded by remember { mutableStateOf(false) }
    var selectedAttachmentUri by remember { mutableStateOf<Uri?>(null) }
    var selectedAttachmentName by remember { mutableStateOf<String?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedAttachmentUri = uri
            val resolvedName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()
            selectedAttachmentName = resolvedName?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "Attached file"
        }
    }

    val resolvedTeam = scopedTeams.firstOrNull { it.id == selectedTeamId } ?: scopedTeams.firstOrNull()
    val resolvedTeamId = resolvedTeam?.id.orEmpty()
    val resolvedTeamName = resolvedTeam?.name ?: "No Department Created"

    val filteredMembers = remember(selectableMembers, memberSearchQuery) {
        val q = memberSearchQuery.trim().lowercase()
        if (q.isBlank()) selectableMembers
        else selectableMembers.filter {
            it.displayName.lowercase().contains(q) ||
                it.memberIdDisplay.lowercase().contains(q) ||
                it.primaryTeamDisplay().lowercase().contains(q)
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
            Text(
                text = when {
                    isEditing && isPriorityNotice -> "Edit Priority Notice"
                    isEditing -> "Edit Announcement"
                    isPriorityNotice -> "Post Priority Notice"
                    else -> "Post Announcement"
                },
                style = MaterialTheme.typography.headlineMedium
            )

            if (!isEditing) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !isPriorityNotice,
                        onClick = {
                            isPriorityNotice = false
                            if (scope == "individual") {
                                scope = if (canPickAllTeams) "all_teams" else "specific_team"
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        modifier = Modifier.testTag("toggle_regular_announcement")
                    ) {
                        Text("Announcement", maxLines = 1, softWrap = false)
                    }
                    SegmentedButton(
                        selected = isPriorityNotice,
                        onClick = { isPriorityNotice = true },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        modifier = Modifier.testTag("toggle_priority_notice")
                    ) {
                        Text("Priority Notice", maxLines = 1, softWrap = false)
                    }
                }
                if (isPriorityNotice) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Priority Notices appear as an on-screen popup + high-priority alert and track who acknowledged them with Last Seen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(if (isPriorityNotice) "Notice Title" else "Announcement Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("announcement_title_input")
            )

            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text("Message") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth().testTag("announcement_body_input")
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    onClick = {
                        onPolishBody(title, body) { polished -> body = polished }
                    },
                    enabled = !isAiPolishing && (body.isNotBlank() || title.isNotBlank()),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("polish_announcement_gemini_button")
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

            if (!isEditing) {
                Text("Attachment (Optional)", style = MaterialTheme.typography.titleMedium)
                if (selectedAttachmentUri == null) {
                    OutlinedButton(
                        onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("attach_announcement_file_button")
                    ) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Attach File (PDF, Image, Doc • max 700 KB)")
                    }
                } else {
                    Surface(
                        color = aermColors.subtleSurface,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, aermColors.hairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = selectedAttachmentName ?: "Selected File",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Will be uploaded with ${if (isPriorityNotice) "notice" else "announcement"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    selectedAttachmentUri = null
                                    selectedAttachmentName = null
                                },
                                modifier = Modifier.size(48.dp).testTag("clear_announcement_attachment_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Remove attached file",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            Text("Audience", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (canPickAllTeams) {
                    FilterChip(
                        selected = scope == "all_teams",
                        onClick = { scope = "all_teams" },
                        label = { Text("All Members") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("audience_all_chip")
                    )
                }
                if (scopedTeams.isNotEmpty()) {
                    FilterChip(
                        selected = scope == "specific_team",
                        onClick = { scope = "specific_team" },
                        label = { Text("Department") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("audience_team_chip")
                    )
                }
                if (isPriorityNotice && !isEditing) {
                    FilterChip(
                        selected = scope == "individual",
                        onClick = { scope = "individual" },
                        enabled = selectableMembers.isNotEmpty(),
                        label = {
                            Text(
                                if (selectedMemberUids.isEmpty()) "Individual(s)"
                                else "Individual (${selectedMemberUids.size})"
                            )
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("audience_individual_chip")
                    )
                }
            }

            if (scope == "specific_team") {
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = resolvedTeamName,
                        onValueChange = {},
                        readOnly = true,
                        enabled = scopedTeams.size > 1,
                        label = { Text(if (scopedTeams.size > 1) "Target Department" else "Department (Locked)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (scopedTeams.size > 1) {
                    Box {
                        TextButton(
                            onClick = { teamDropdownExpanded = true },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Change Team: $resolvedTeamName")
                        }
                        DropdownMenu(
                            expanded = teamDropdownExpanded,
                            onDismissRequest = { teamDropdownExpanded = false }
                        ) {
                            scopedTeams.forEach { t ->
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

            if (scope == "individual" && !isEditing) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Select Recipients (${selectedMemberUids.size} selected)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { selectedMemberUids = selectableMembers.map { it.uid }.toSet() },
                                modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                            ) {
                                Text("Select All")
                            }
                            if (selectedMemberUids.isNotEmpty()) {
                                TextButton(
                                    onClick = { selectedMemberUids = emptySet() },
                                    modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                                ) {
                                    Text("Clear")
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = memberSearchQuery,
                        onValueChange = { memberSearchQuery = it },
                        placeholder = { Text("Search member name, ID, or team") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("notice_member_search_input")
                    )
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = aermColors.subtleSurface,
                        border = BorderStroke(1.dp, aermColors.hairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (filteredMembers.isEmpty()) {
                                Text(
                                    text = "No matching members found.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp)
                                )
                            } else {
                                filteredMembers.forEach { member ->
                                    val checked = member.uid in selectedMemberUids
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedMemberUids = if (checked) {
                                                    selectedMemberUids - member.uid
                                                } else {
                                                    selectedMemberUids + member.uid
                                                }
                                            }
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                            .testTag("select_notice_member_${member.uid}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { isChecked ->
                                                selectedMemberUids = if (isChecked) {
                                                    selectedMemberUids + member.uid
                                                } else {
                                                    selectedMemberUids - member.uid
                                                }
                                            }
                                        )
                                        AermAvatar(
                                            name = member.displayName,
                                            photoBase64 = member.photoBase64,
                                            size = 30.dp
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = member.displayName.ifBlank { member.memberIdDisplay },
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${member.memberIdDisplay} • ${member.primaryTeamDisplay()}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val selectedMembersOrdered = remember(selectableMembers, selectedMemberUids) {
                selectableMembers.filter { it.uid in selectedMemberUids }
            }
            val canSubmit = title.isNotBlank() && body.isNotBlank() && when (scope) {
                "all_teams" -> true
                "individual" -> selectedMembersOrdered.isNotEmpty()
                else -> resolvedTeamId.isNotBlank()
            }

            Button(
                onClick = {
                    val targetUids = if (scope == "individual") {
                        selectedMembersOrdered.map { it.uid }
                    } else emptyList()
                    val targetNames = if (scope == "individual") {
                        selectedMembersOrdered.map { it.displayName.ifBlank { it.memberIdDisplay } }
                    } else emptyList()
                    val finalTeamId = when (scope) {
                        "all_teams" -> "all"
                        "individual" -> "individual"
                        else -> resolvedTeamId
                    }
                    val finalTeamName = when (scope) {
                        "all_teams" -> "All Members"
                        "individual" -> if (targetNames.size == 1) targetNames.first() else "${targetNames.size} Selected Members"
                        else -> resolvedTeamName
                    }
                    onPublish(
                        title,
                        body,
                        scope,
                        finalTeamId,
                        finalTeamName,
                        if (isEditing) null else selectedAttachmentUri,
                        isPriorityNotice,
                        targetUids,
                        targetNames
                    )
                },
                enabled = canSubmit,
                colors = if (isPriorityNotice) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("publish_announcement_button")
            ) {
                Text(
                    when {
                        isEditing && isPriorityNotice -> "Save Priority Notice"
                        isEditing -> "Save Announcement"
                        isPriorityNotice -> "Publish Priority Notice"
                        else -> "Publish Announcement"
                    }
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AttendanceTabContent(
    leaveRequestsState: UiState<List<LeaveRequest>>,
    onLeaveTodayUids: Set<String>,
    isAdminOrOwner: Boolean,
    currentUserId: String,
    memberships: List<WorkspaceMembership>,
    highlightedLeaveId: String? = null,
    leaveNavigationNotice: String? = null,
    onDismissNotice: () -> Unit = {},
    onRefreshLeaves: () -> Unit = {},
    onSubmitLeave: (startDateKey: String, endDateKey: String, reason: String, onComplete: (String?) -> Unit) -> Unit,
    onResolveLeave: (request: LeaveRequest, approve: Boolean) -> Unit,
    onCancelLeave: (request: LeaveRequest) -> Unit,
    onCancelApprovedLeave: (request: LeaveRequest) -> Unit = {}
) {
    val aermColors = LocalAermColors.current
    var showApplyDialog by rememberSaveable { mutableStateOf(false) }
    var pendingCancelApprovedLeave by remember { mutableStateOf<LeaveRequest?>(null) }

    val todayKey = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Calendar.getInstance().time)
    }
    val todayLabel = remember {
        SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()).format(Calendar.getInstance().time)
    }

    val allRequests = (leaveRequestsState as? UiState.Success)?.data ?: emptyList()
    val pendingRequests = remember(allRequests) {
        allRequests.filter { it.statusEnum() == LeaveRequestStatus.PENDING }
    }
    val activeApprovedToday = remember(allRequests, todayKey) {
        allRequests.filter { it.isActiveOn(todayKey) }
    }
    val myRequests = remember(allRequests, currentUserId) {
        allRequests.filter { it.uid == currentUserId }
    }
    val recentResolved = remember(allRequests) {
        allRequests.filter { it.statusEnum() != LeaveRequestStatus.PENDING }.take(15)
    }
    val isMeOnLeaveToday = currentUserId in onLeaveTodayUids
    val myPendingCount = remember(myRequests) {
        myRequests.count { it.statusEnum() == LeaveRequestStatus.PENDING }
    }
    val photoByUid = remember(memberships) { memberships.associate { it.uid to it.photoBase64 } }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("attendance_list"),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Single action for everyone: Apply for Leave
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, aermColors.hairline)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Outlined.BeachAccess,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text("Leave & Attendance", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    text = todayLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (isMeOnLeaveToday) {
                            OnLeaveBadge(modifier = Modifier.testTag("my_on_leave_badge"))
                        } else if (myPendingCount > 0) {
                            AermStatusPill(
                                text = "$myPendingCount Pending",
                                containerColor = aermColors.warningContainer,
                                contentColor = aermColors.warning
                            )
                        }
                    }

                    Text(
                        text = if (isMeOnLeaveToday) {
                            "Your leave is approved for today. An \"On Leave\" badge is displayed beside your name across AERM."
                        } else {
                            "Need time off? Submit a leave request — Admins and the Owner will be notified immediately to approve or decline."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = { showApplyDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("apply_for_leave_button")
                    ) {
                        Icon(Icons.Outlined.Today, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Apply for Leave")
                    }
                }
            }
        }

        if (!leaveNavigationNotice.isNullOrBlank()) {
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = aermColors.warningContainer),
                    border = BorderStroke(1.dp, aermColors.warning.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = leaveNavigationNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = aermColors.warning,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissNotice, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Dismiss notice", tint = aermColors.warning)
                        }
                    }
                }
            }
        }

        when (leaveRequestsState) {
            UiState.Loading -> {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            is UiState.Error -> {
                item {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = leaveRequestsState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            OutlinedButton(
                                onClick = onRefreshLeaves,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("retry_leaves_button")
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry Sync")
                            }
                        }
                    }
                }
            }
            is UiState.Success -> {
                // Admin & Owner Approval Queue
                if (isAdminOrOwner) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Pending Leave Approvals (${pendingRequests.size})",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onRefreshLeaves,
                                modifier = Modifier.size(48.dp).testTag("refresh_leaves_button")
                            ) {
                                Icon(
                                    Icons.Outlined.Refresh,
                                    contentDescription = "Refresh leave requests",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    if (pendingRequests.isEmpty()) {
                        item {
                            Card(
                                shape = MaterialTheme.shapes.medium,
                                colors = CardDefaults.cardColors(containerColor = aermColors.subtleSurface),
                                border = BorderStroke(1.dp, aermColors.hairline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "No pending leave requests right now.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        items(pendingRequests, key = { "pending_${it.id}" }) { req ->
                            val isHighlighted = highlightedLeaveId == req.id
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isHighlighted) {
                                        aermColors.workspaceContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                ),
                                border = BorderStroke(
                                    if (isHighlighted) 2.dp else 1.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = if (isHighlighted) 0.9f else 0.45f)
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("leave_approval_card_${req.id}")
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
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            AermAvatar(
                                                name = req.displayName,
                                                photoBase64 = photoByUid[req.uid],
                                                size = 40.dp
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = req.displayName,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${req.teamName} • ${req.dateRangeLabel()}",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                val appliedTime = remember(req.createdAt) {
                                                    val ms = req.createdAt?.toDate()?.time
                                                    if (ms != null) {
                                                        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
                                                    } else null
                                                }
                                                if (appliedTime != null) {
                                                    Text(
                                                        text = "Applied on $appliedTime",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                        AermStatusPill(
                                            text = "Pending",
                                            containerColor = aermColors.warningContainer,
                                            contentColor = aermColors.warning
                                        )
                                    }
                                    Text(
                                        text = "Reason: ${req.reason}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = { onResolveLeave(req, true) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("approve_leave_${req.id}")
                                        ) {
                                            Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Approve")
                                        }
                                        OutlinedButton(
                                            onClick = { onResolveLeave(req, false) },
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("decline_leave_${req.id}")
                                        ) {
                                            Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Decline")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Members currently on approved leave today (visible to everyone)
                item {
                    Text(
                        text = "On Leave Today (${activeApprovedToday.size})",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                if (activeApprovedToday.isEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = aermColors.subtleSurface),
                            border = BorderStroke(1.dp, aermColors.hairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Everyone is currently active — nobody is on approved leave today.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(activeApprovedToday, key = { "today_${it.id}" }) { req ->
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, aermColors.hairline),
                            modifier = Modifier.fillMaxWidth().testTag("on_leave_today_card_${req.uid}")
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    AermAvatar(
                                        name = req.displayName,
                                        photoBase64 = photoByUid[req.uid],
                                        size = 40.dp
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = req.displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            OnLeaveBadge()
                                        }
                                        Text(
                                            text = "${req.teamName} • ${req.dateRangeLabel()}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (isAdminOrOwner) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        OutlinedButton(
                                            onClick = { pendingCancelApprovedLeave = req },
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("cancel_approved_leave_today_${req.id}")
                                        ) {
                                            Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Cancel Leave")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // My Leave Requests
                if (myRequests.isNotEmpty()) {
                    item {
                        Text(
                            text = "My Leave Requests (${myRequests.size})",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    items(myRequests, key = { "mine_${it.id}" }) { req ->
                        LeaveHistoryCard(
                            request = req,
                            canCancel = req.statusEnum() == LeaveRequestStatus.PENDING,
                            cancelButtonLabel = "Cancel Request",
                            onCancel = { onCancelLeave(req) }
                        )
                    }
                }

                // Admin/Owner Recent Leave Decisions
                if (isAdminOrOwner && recentResolved.isNotEmpty()) {
                    item {
                        Text(
                            text = "Recent Leave Decisions",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    items(recentResolved, key = { "hist_${it.id}" }) { req ->
                        val canCancelApproved = req.statusEnum() == LeaveRequestStatus.APPROVED
                        LeaveHistoryCard(
                            request = req,
                            canCancel = canCancelApproved,
                            cancelButtonLabel = "Cancel Leave",
                            onCancel = { pendingCancelApprovedLeave = req }
                        )
                    }
                }
            }
        }
    }

    if (showApplyDialog) {
        ApplyLeaveDialog(
            onDismiss = { showApplyDialog = false },
            onSubmit = { startKey, endKey, reason, onComplete ->
                onSubmitLeave(startKey, endKey, reason, onComplete)
            }
        )
    }

    pendingCancelApprovedLeave?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingCancelApprovedLeave = null },
            title = { Text("Cancel Approved Leave?") },
            text = {
                Text(
                    "Cancel ${target.displayName}'s approved leave (${target.dateRangeLabel()})? Their \"On Leave\" badge will be removed immediately and they will be notified."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCancelApprovedLeave(target)
                        pendingCancelApprovedLeave = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("confirm_cancel_approved_leave")
                ) {
                    Text("Cancel Leave")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingCancelApprovedLeave = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Keep Leave")
                }
            }
        )
    }
}

@Composable
private fun LeaveHistoryCard(
    request: LeaveRequest,
    canCancel: Boolean,
    cancelButtonLabel: String = "Cancel Request",
    onCancel: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val statusEnum = request.statusEnum()
    val (bg, fg) = when (statusEnum) {
        LeaveRequestStatus.APPROVED -> aermColors.successContainer to aermColors.success
        LeaveRequestStatus.DECLINED, LeaveRequestStatus.CANCELLED ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
        LeaveRequestStatus.PENDING -> aermColors.warningContainer to aermColors.warning
    }
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, aermColors.hairline),
        modifier = Modifier.fillMaxWidth().testTag("leave_history_card_${request.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${request.displayName} • ${request.dateRangeLabel()}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = request.teamName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AermStatusPill(text = statusEnum.label, containerColor = bg, contentColor = fg)
            }
            Text(
                text = request.reason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val appliedTimeLabel = remember(request.createdAt) {
                val ms = request.createdAt?.toDate()?.time
                if (ms != null) {
                    SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
                } else null
            }
            val decisionTimeLabel = remember(request.reviewedAt, request.updatedAt) {
                val ms = (request.reviewedAt ?: request.updatedAt)?.toDate()?.time
                if (ms != null) {
                    SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
                } else null
            }
            val cancelledTimeLabel = remember(request.cancelledAt, request.updatedAt) {
                val ms = (request.cancelledAt ?: request.updatedAt)?.toDate()?.time
                if (ms != null) {
                    SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
                } else null
            }
            if (statusEnum == LeaveRequestStatus.CANCELLED) {
                val canceller = request.cancelledByName.ifBlank { "Admin" }
                val cancelLine = if (cancelledTimeLabel != null) {
                    "Cancelled by $canceller • $cancelledTimeLabel"
                } else {
                    "Cancelled by $canceller"
                }
                Text(
                    text = cancelLine,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error
                )
            } else if (statusEnum != LeaveRequestStatus.PENDING) {
                val reviewer = request.reviewedByName.ifBlank { "Admin" }
                val decisionLine = if (decisionTimeLabel != null) {
                    "${statusEnum.label} by $reviewer • $decisionTimeLabel"
                } else {
                    "${statusEnum.label} by $reviewer"
                }
                Text(
                    text = decisionLine,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = fg
                )
            }
            if (appliedTimeLabel != null) {
                Text(
                    text = "Applied on $appliedTimeLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (canCancel) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("cancel_leave_${request.id}")
                    ) {
                        Text(cancelButtonLabel, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApplyLeaveDialog(
    onDismiss: () -> Unit,
    onSubmit: (startDateKey: String, endDateKey: String, reason: String, onComplete: (String?) -> Unit) -> Unit
) {
    var startOffset by rememberSaveable { mutableIntStateOf(0) }
    var endOffset by rememberSaveable { mutableIntStateOf(0) }
    var reason by rememberSaveable { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var inlineError by remember { mutableStateOf<String?>(null) }

    fun keyForOffset(offsetDays: Int): String {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offsetDays) }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    fun labelForOffset(offsetDays: Int): String {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offsetDays) }
        val formatted = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(cal.time)
        return when (offsetDays) {
            0 -> "Today ($formatted)"
            1 -> "Tomorrow ($formatted)"
            else -> formatted
        }
    }

    val startKey = remember(startOffset) { keyForOffset(startOffset) }
    val endKey = remember(endOffset) { keyForOffset(endOffset) }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text("Apply for Leave") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!inlineError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = inlineError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                Text(
                    text = "Your leave request will notify Admins and the Owner for approval.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = startOffset == 0 && endOffset == 0,
                        onClick = { startOffset = 0; endOffset = 0; inlineError = null },
                        label = { Text("Today") }
                    )
                    FilterChip(
                        selected = startOffset == 1 && endOffset == 1,
                        onClick = { startOffset = 1; endOffset = 1; inlineError = null },
                        label = { Text("Tomorrow") }
                    )
                    FilterChip(
                        selected = startOffset == 0 && endOffset == 1,
                        onClick = { startOffset = 0; endOffset = 1; inlineError = null },
                        label = { Text("2 Days") }
                    )
                }

                // Start Date Stepper
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("From Date", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(labelForOffset(startOffset), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { if (startOffset > 0) startOffset -= 1 },
                            enabled = startOffset > 0 && !isSubmitting,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous start day")
                        }
                        IconButton(
                            onClick = {
                                startOffset += 1
                                if (endOffset < startOffset) endOffset = startOffset
                            },
                            enabled = !isSubmitting,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next start day")
                        }
                    }
                }

                // End Date Stepper
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("To Date", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(labelForOffset(endOffset), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { if (endOffset > startOffset) endOffset -= 1 },
                            enabled = endOffset > startOffset && !isSubmitting,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous end day")
                        }
                        IconButton(
                            onClick = { endOffset += 1 },
                            enabled = !isSubmitting,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next end day")
                        }
                    }
                }

                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it; inlineError = null },
                    label = { Text("Reason for Leave") },
                    placeholder = { Text("e.g., Medical appointment, family travel…") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("leave_reason_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    isSubmitting = true
                    inlineError = null
                    onSubmit(startKey, endKey, reason) { err ->
                        isSubmitting = false
                        if (err == null) onDismiss() else inlineError = err
                    }
                },
                enabled = !isSubmitting && reason.trim().isNotEmpty(),
                modifier = Modifier.testTag("submit_leave_request_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(end = 8.dp).size(16.dp)
                    )
                    Text("Submitting…")
                } else {
                    Text("Submit Request")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text("Cancel")
            }
        }
    )
}

