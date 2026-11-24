package com.example.ui.admin

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.DepartmentInfo
import com.example.data.model.MemberRole
import com.example.data.model.TeamDescriptor
import com.example.data.model.WorkspaceMembership
import com.example.data.model.WorkspaceTask
import com.example.ui.components.AermAvatar
import com.example.ui.components.AermStatusPill
import com.example.ui.components.OnLeaveBadge
import com.example.ui.theme.LocalAermColors
import com.example.ui.workspace.WorkspaceViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TeamEditionSheet(
    team: TeamDescriptor,
    allTeams: List<TeamDescriptor>,
    allMemberships: List<WorkspaceMembership>,
    pendingTasks: List<WorkspaceTask>,
    departmentInfo: DepartmentInfo?,
    isOwner: Boolean,
    viewModel: WorkspaceViewModel,
    onOpenTask: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val banner by viewModel.banner.collectAsStateWithLifecycle()
    val effectiveRole by viewModel.effectiveRole.collectAsStateWithLifecycle()
    val systemConfig by viewModel.systemConfig.collectAsStateWithLifecycle()
    val ownerUid = systemConfig?.ownerUid
    val onLeaveTodayUids by viewModel.onLeaveTodayUids.collectAsStateWithLifecycle()
    val teamMembers = remember(allMemberships, team.id) {
        allMemberships.filter { it.belongsToTeam(team.id) }
    }
    val teamTasks = remember(pendingTasks, team.id) {
        pendingTasks.filter { it.teamId == team.id }
    }
    val busyCount = remember(teamMembers, teamTasks) {
        teamMembers.count { m ->
            teamTasks.any { t -> t.assigneeUids.isEmpty() || t.assigneeUids.contains(m.uid) }
        }
    }
    val freeCount = (teamMembers.size - busyCount).coerceAtLeast(0)

    var showRenameEditor by rememberSaveable(team.id) { mutableStateOf(false) }
    var renameInput by rememberSaveable(team.id, team.name) { mutableStateOf(team.name) }

    var searchQuery by rememberSaveable(team.id) { mutableStateOf("") }
    var showGuidelinesEditor by rememberSaveable(team.id) { mutableStateOf(false) }
    var descInput by rememberSaveable(team.id, departmentInfo?.description) {
        mutableStateOf(departmentInfo?.description.orEmpty())
    }
    var guideInput by rememberSaveable(team.id, departmentInfo?.guidelines) {
        mutableStateOf(departmentInfo?.guidelines.orEmpty())
    }

    var showAddExistingSection by rememberSaveable(team.id) { mutableStateOf(false) }
    var showInviteSection by rememberSaveable(team.id) { mutableStateOf(false) }
    var existingMenuExpanded by remember { mutableStateOf(false) }
    var selectedExistingUid by rememberSaveable(team.id) { mutableStateOf("") }
    var addExistingRole by rememberSaveable(team.id) { mutableStateOf(MemberRole.MEMBER) }

    var inviteEmail by rememberSaveable(team.id) { mutableStateOf("") }
    var inviteId by rememberSaveable(team.id) { mutableStateOf("") }
    var inviteDesignation by rememberSaveable(team.id) { mutableStateOf("") }
    var inviteRole by rememberSaveable(team.id) { mutableStateOf(MemberRole.MEMBER) }
    var inviteTech by rememberSaveable(team.id) { mutableStateOf(false) }

    var editingMember by remember { mutableStateOf<WorkspaceMembership?>(null) }
    var confirmDeleteTeam by remember { mutableStateOf(false) }

    val filteredMembers = remember(teamMembers, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) teamMembers
        else teamMembers.filter {
            it.displayName.contains(q, ignoreCase = true) ||
                it.memberIdDisplay.contains(q, ignoreCase = true) ||
                it.designation.contains(q, ignoreCase = true)
        }
    }

    val nonTeamMembers = remember(allMemberships, team.id) {
        allMemberships.filter { it.role != MemberRole.OWNER.key && !it.belongsToTeam(team.id) }
    }
    val chosenExisting = nonTeamMembers.firstOrNull { it.uid == selectedExistingUid } ?: nonTeamMembers.firstOrNull()

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            banner?.let { msg ->
                Surface(
                    color = if (msg.isError) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (msg.isError) MaterialTheme.colorScheme.onErrorContainer
                    else MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().testTag("team_sheet_inline_banner")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = msg.text,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f).padding(vertical = 4.dp)
                        )
                        IconButton(
                            onClick = { viewModel.dismissBanner() },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Dismiss message")
                        }
                    }
                }
            }
            // Header + Rename & Delete actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = team.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${teamMembers.size} member(s) • ${teamTasks.size} open task(s)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showRenameEditor = !showRenameEditor },
                        modifier = Modifier.size(48.dp).testTag("toggle_rename_team_${team.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Rename ${team.name}",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = { confirmDeleteTeam = true },
                        modifier = Modifier.size(48.dp).testTag("sheet_delete_team_${team.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete ${team.name}",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AermStatusPill("$busyCount Working", aermColors.warningContainer, aermColors.warning)
                AermStatusPill("$freeCount Free", aermColors.successContainer, aermColors.success)
            }

            AnimatedVisibility(visible = showRenameEditor) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = renameInput,
                        onValueChange = { renameInput = it },
                        label = { Text("Rename Department") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("team_edition_rename_input")
                    )
                    Button(
                        onClick = {
                            viewModel.renameTeam(team.id, renameInput) {
                                showRenameEditor = false
                            }
                        },
                        enabled = renameInput.trim().length >= 2 && renameInput.trim() != team.name,
                        modifier = Modifier.height(52.dp).testTag("team_edition_rename_button")
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = "Save name")
                    }
                }
            }

            // Quick Action Chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = showGuidelinesEditor,
                    onClick = { showGuidelinesEditor = !showGuidelinesEditor },
                    leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Info & SOP") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
                FilterChip(
                    selected = showAddExistingSection,
                    onClick = { showAddExistingSection = !showAddExistingSection },
                    leadingIcon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Add Existing") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
                FilterChip(
                    selected = showInviteSection,
                    onClick = { showInviteSection = !showInviteSection },
                    leadingIcon = { Icon(Icons.Outlined.Badge, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Invite New") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }

            // Collapsible Guidelines Editor
            AnimatedVisibility(visible = showGuidelinesEditor) {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = aermColors.subtleSurface),
                    border = BorderStroke(1.dp, aermColors.hairline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Department Info & SOP", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = descInput,
                            onValueChange = { descInput = it },
                            label = { Text("Department Description") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = guideInput,
                            onValueChange = { guideInput = it },
                            label = { Text("Guidelines & SOP") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                viewModel.saveDepartmentInfo(team.id, team.name, descInput, guideInput) {
                                    showGuidelinesEditor = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Save Department Info")
                        }
                    }
                }
            }

            // Collapsible Add Existing Member
            AnimatedVisibility(visible = showAddExistingSection) {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = aermColors.subtleSurface),
                    border = BorderStroke(1.dp, aermColors.hairline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Add Existing Member to ${team.name}", style = MaterialTheme.typography.titleMedium)
                        if (chosenExisting == null) {
                            Text(
                                "All active workspace members are already in ${team.name}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = "${chosenExisting.displayName} (${chosenExisting.memberIdDisplay})",
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Select Member") },
                                    trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Pick member") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Box(modifier = Modifier.matchParentSize().clickable { existingMenuExpanded = true })
                                DropdownMenu(
                                    expanded = existingMenuExpanded,
                                    onDismissRequest = { existingMenuExpanded = false }
                                ) {
                                    nonTeamMembers.forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text("${m.displayName} (${m.memberIdDisplay})") },
                                            onClick = {
                                                selectedExistingUid = m.uid
                                                existingMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                            if (!chosenExisting.effectiveRole(ownerUid).isOrgWide()) {
                                Text(
                                    text = "Role in ${team.name} (isolated to this team)",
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
                                            selected = addExistingRole == r,
                                            onClick = { addExistingRole = r },
                                            label = { Text(r.label) }
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = {
                                    viewModel.addExistingMemberToTeam(
                                        targetMember = chosenExisting,
                                        teamId = team.id,
                                        teamRole = addExistingRole
                                    ) {
                                        addExistingRole = MemberRole.MEMBER
                                        showAddExistingSection = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text("Add ${chosenExisting.displayName} as ${if (chosenExisting.effectiveRole(ownerUid).isOrgWide()) chosenExisting.effectiveRole(ownerUid).label else addExistingRole.shortLabel()}")
                            }
                        }
                    }
                }
            }

            // Collapsible Invite New Member directly into this team
            AnimatedVisibility(visible = showInviteSection) {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = aermColors.subtleSurface),
                    border = BorderStroke(1.dp, aermColors.hairline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Invite New Member to ${team.name}", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = inviteEmail,
                            onValueChange = { inviteEmail = it },
                            label = { Text("Member Email") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = inviteId,
                            onValueChange = { inviteId = it },
                            label = { Text("Unique AERM ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = inviteDesignation,
                            onValueChange = { inviteDesignation = it },
                            label = { Text("Locked Designation") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                MemberRole.MEMBER,
                                MemberRole.LEADER,
                                MemberRole.TEAM_HEAD,
                                MemberRole.CORE,
                                MemberRole.ADMIN
                            ).forEach { r ->
                                FilterChip(
                                    selected = inviteRole == r,
                                    onClick = { inviteRole = r },
                                    label = { Text(r.label) }
                                )
                            }
                        }
                        if (isOwner) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { inviteTech = !inviteTech }
                            ) {
                                Checkbox(checked = inviteTech, onCheckedChange = { inviteTech = it })
                                Text("Tech Member", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Button(
                            onClick = {
                                viewModel.createMemberSlot(
                                    rawMemberId = inviteId,
                                    teamId = team.id,
                                    teamName = team.name,
                                    role = inviteRole,
                                    designation = inviteDesignation,
                                    isTechMember = isOwner && inviteTech,
                                    assignedEmail = inviteEmail,
                                    onSuccess = {
                                        inviteEmail = ""
                                        inviteId = ""
                                        inviteDesignation = ""
                                        inviteTech = false
                                        showInviteSection = false
                                    }
                                )
                            },
                            enabled = inviteId.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Invite to ${team.name}")
                        }
                    }
                }
            }

            HorizontalDivider(color = aermColors.hairline)

            if (teamMembers.size > 3) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    label = { Text("Filter ${team.name} members") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("team_edition_search_input")
                )
            }

            if (filteredMembers.isEmpty()) {
                Text(
                    text = if (teamMembers.isEmpty()) "No members assigned to ${team.name} yet."
                    else "No members match \"$searchQuery\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                filteredMembers.forEach { member ->
                    val memberTasks = teamTasks.filter { t ->
                        t.assigneeUids.isEmpty() || t.assigneeUids.contains(member.uid)
                    }
                    val canRemoveFromThisTeam = member.role != MemberRole.OWNER.key && member.allTeamIds().size > 1
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, aermColors.hairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                        name = member.displayName,
                                        photoBase64 = member.photoBase64,
                                        size = 38.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = member.displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (member.uid in onLeaveTodayUids) {
                                                OnLeaveBadge()
                                            }
                                        }
                                        val roleHere = member.roleInTeam(team.id, ownerUid)
                                        Text(
                                            "${member.memberIdDisplay} • ${roleHere.label} • ${member.designation}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                AermStatusPill(
                                    text = if (memberTasks.isEmpty()) "Free" else "${memberTasks.size} Task(s)",
                                    containerColor = if (memberTasks.isEmpty()) aermColors.successContainer else aermColors.warningContainer,
                                    contentColor = if (memberTasks.isEmpty()) aermColors.success else aermColors.warning
                                )
                            }

                            if (memberTasks.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    memberTasks.forEach { t ->
                                        Surface(
                                            color = aermColors.workspaceContainer,
                                            shape = MaterialTheme.shapes.small,
                                            modifier = Modifier.clickable { onOpenTask(t.id) }
                                        ) {
                                            Text(
                                                text = t.title,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = aermColors.workspaceAccent,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (canRemoveFromThisTeam) {
                                    TextButton(
                                        onClick = { viewModel.removeMemberFromTeam(member, team.id) },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Remove from Team")
                                    }
                                }
                                if (member.role != MemberRole.OWNER.key || isOwner) {
                                    TextButton(
                                        onClick = { editingMember = member },
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("sheet_edit_member_${member.memberIdNormalized}")
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Edit Member")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }

    editingMember?.let { member ->
        EditMemberDialog(
            member = member,
            teams = allTeams,
            allMemberships = allMemberships,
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

    if (confirmDeleteTeam) {
        AlertDialog(
            onDismissRequest = { confirmDeleteTeam = false },
            title = { Text("Delete Team?") },
            text = {
                val warn = if (teamMembers.isNotEmpty()) {
                    " Note: ${teamMembers.size} active member(s) are currently assigned to this team."
                } else ""
                Text("Remove '${team.name}' from AERM?$warn")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteTeam(team.id, team.name)
                        confirmDeleteTeam = false
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete Team")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteTeam = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
