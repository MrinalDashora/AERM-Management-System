package com.example.ui.admin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.CryptoUtils
import com.example.data.model.MemberRole
import com.example.data.model.MemberSlot
import com.example.data.model.TeamDescriptor
import com.example.data.model.WorkspaceMembership
import com.example.ui.theme.LocalAermColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditMemberDialog(
    member: WorkspaceMembership,
    teams: List<TeamDescriptor>,
    allMemberships: List<WorkspaceMembership>,
    isCallerOwner: Boolean,
    callerUid: String,
    ownerUid: String? = null,
    callerRole: MemberRole = if (isCallerOwner) MemberRole.OWNER else MemberRole.ADMIN,
    onDismiss: () -> Unit,
    onSave: (
        displayName: String,
        rawMemberId: String,
        designation: String,
        role: MemberRole,
        isTechMember: Boolean,
        teamIds: List<String>,
        teamRoles: Map<String, MemberRole>,
        onComplete: (String?) -> Unit
    ) -> Unit
) {
    val targetIsOwner = member.isDesignatedOwner(ownerUid)
    val effectiveIsCallerOwner = isCallerOwner ||
        callerRole == MemberRole.OWNER ||
        (targetIsOwner && member.uid == callerUid)
    val callerIsAdminOrOwner = effectiveIsCallerOwner || callerRole == MemberRole.ADMIN
    val isSelfNonOwnerAdmin = !effectiveIsCallerOwner && member.uid == callerUid
    val canChangeRole = !targetIsOwner && !isSelfNonOwnerAdmin

    val initialEffectiveRole = member.effectiveRole(ownerUid)
    var displayName by rememberSaveable(member.uid) { mutableStateOf(member.displayName) }
    var rawMemberId by rememberSaveable(member.uid) { mutableStateOf(member.memberIdDisplay) }
    var designation by rememberSaveable(member.uid) { mutableStateOf(member.designation) }
    var isOrgWideRole by rememberSaveable(member.uid) {
        mutableStateOf(initialEffectiveRole in listOf(MemberRole.CORE, MemberRole.ADMIN))
    }
    var selectedOrgRole by rememberSaveable(member.uid) {
        mutableStateOf(
            if (initialEffectiveRole in listOf(MemberRole.CORE, MemberRole.ADMIN)) initialEffectiveRole
            else MemberRole.CORE
        )
    }
    var isTechMember by rememberSaveable(member.uid) { mutableStateOf(member.isTechMember) }
    var isSaving by remember(member.uid) { mutableStateOf(false) }
    var inlineError by remember(member.uid) { mutableStateOf<String?>(null) }
    val selectedTeamIds = remember(member.uid) {
        mutableStateListOf<String>().apply {
            addAll(member.allTeamIds())
        }
    }
    val teamRoleMap = remember(member.uid) {
        mutableStateMapOf<String, MemberRole>().apply {
            val resolved = member.resolvedTeamRoleMap(ownerUid)
            member.allTeamIds().forEach { tid ->
                val r = resolved[tid] ?: MemberRole.MEMBER
                put(tid, if (r.isOrgWide()) MemberRole.MEMBER else r)
            }
        }
    }

    val normalizedCandidate = CryptoUtils.normalizeMemberId(rawMemberId)
    val idFormatValid = CryptoUtils.isValidFlexibleMemberId(rawMemberId)
    val idCollision = idFormatValid && allMemberships.any {
        it.uid != member.uid && it.memberIdNormalized == normalizedCandidate
    }
    val effectiveRoleToSave = when {
        targetIsOwner -> MemberRole.OWNER
        !canChangeRole -> initialEffectiveRole
        isOrgWideRole -> selectedOrgRole
        else -> MemberRole.highestOf(selectedTeamIds.map { teamRoleMap[it] ?: MemberRole.MEMBER })
    }
    val effectiveTeamRolesToSave: Map<String, MemberRole> = when {
        targetIsOwner || !canChangeRole || isOrgWideRole -> emptyMap()
        else -> selectedTeamIds.associateWith { tid -> teamRoleMap[tid] ?: MemberRole.MEMBER }
    }
    val needsTeamSelection = !targetIsOwner &&
        effectiveRoleToSave != MemberRole.ADMIN &&
        teams.isNotEmpty() &&
        selectedTeamIds.isEmpty()

    val canSubmit = !isSaving &&
        displayName.isNotBlank() &&
        idFormatValid &&
        !idCollision &&
        !needsTeamSelection

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Edit Member Details") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!inlineError.isNullOrBlank()) {
                    androidx.compose.material3.Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().testTag("edit_member_error_banner")
                    ) {
                        Text(
                            text = inlineError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it; inlineError = null },
                    label = { Text("Full Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_member_name_input")
                )
                OutlinedTextField(
                    value = rawMemberId,
                    onValueChange = { rawMemberId = it; inlineError = null },
                    label = { Text("AERM ID") },
                    isError = rawMemberId.isNotBlank() && (!idFormatValid || idCollision),
                    supportingText = {
                        when {
                            rawMemberId.isNotBlank() && !idFormatValid ->
                                Text("2–40 chars (letters, numbers, hyphens)")
                            idCollision ->
                                Text("This AERM ID is already assigned to another member.")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_member_id_input")
                )
                OutlinedTextField(
                    value = designation,
                    onValueChange = { designation = it; inlineError = null },
                    label = { Text("Designation") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_member_designation_input")
                )

                Text("Authority Scope", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (!canChangeRole) {
                    Text(
                        text = if (targetIsOwner) {
                            "Owner role is locked to ${member.email.ifBlank { "tanujkumar2405@gmail.com" }}. Owner & Admins can still edit name, ID & designation."
                        } else {
                            "Admins cannot change their own role, but can edit name, ID & designation."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !isOrgWideRole,
                            onClick = { isOrgWideRole = false; inlineError = null },
                            label = { Text("Team-Scoped") },
                            modifier = Modifier.testTag("edit_member_scope_team")
                        )
                        FilterChip(
                            selected = isOrgWideRole && selectedOrgRole == MemberRole.CORE,
                            onClick = {
                                isOrgWideRole = true
                                selectedOrgRole = MemberRole.CORE
                                inlineError = null
                            },
                            label = { Text(MemberRole.CORE.label) },
                            modifier = Modifier.testTag("edit_member_role_${MemberRole.CORE.key}")
                        )
                        FilterChip(
                            selected = isOrgWideRole && selectedOrgRole == MemberRole.ADMIN,
                            onClick = {
                                isOrgWideRole = true
                                selectedOrgRole = MemberRole.ADMIN
                                inlineError = null
                            },
                            label = { Text(MemberRole.ADMIN.label) },
                            modifier = Modifier.testTag("edit_member_role_${MemberRole.ADMIN.key}")
                        )
                    }
                    Text(
                        text = if (!isOrgWideRole) {
                            "Assign an independent role (Member, Leader, Head) for each team below — authority never leaks across teams."
                        } else {
                            "${selectedOrgRole.label} applies across the entire organization."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (effectiveIsCallerOwner) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isTechMember = !isTechMember; inlineError = null }
                    ) {
                        Checkbox(checked = isTechMember, onCheckedChange = { isTechMember = it; inlineError = null })
                        Text("Tech Team Specialist tag (Maintenance Mode requires Tech Team Head)", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (teams.isNotEmpty()) {
                    HorizontalDivider(color = LocalAermColors.current.hairline)
                    Text(
                        text = if (!isOrgWideRole && canChangeRole) "Assigned Teams & Per-Team Role" else "Assigned Teams",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (needsTeamSelection) {
                        Text(
                            text = "Select at least one team for non-admin members.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    teams.forEach { t ->
                        val checked = selectedTeamIds.contains(t.id)
                        val roleForThisTeam = teamRoleMap[t.id] ?: MemberRole.MEMBER
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        inlineError = null
                                        if (checked) {
                                            selectedTeamIds.remove(t.id)
                                            teamRoleMap.remove(t.id)
                                        } else {
                                            selectedTeamIds.add(t.id)
                                            teamRoleMap.putIfAbsent(t.id, MemberRole.MEMBER)
                                        }
                                    }
                                    .padding(vertical = 2.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        inlineError = null
                                        if (isChecked) {
                                            if (!selectedTeamIds.contains(t.id)) selectedTeamIds.add(t.id)
                                            teamRoleMap.putIfAbsent(t.id, MemberRole.MEMBER)
                                        } else {
                                            selectedTeamIds.remove(t.id)
                                            teamRoleMap.remove(t.id)
                                        }
                                    }
                                )
                                Text(
                                    text = t.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                            if (checked && !isOrgWideRole && canChangeRole) {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 40.dp, bottom = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    listOf(
                                        MemberRole.MEMBER,
                                        MemberRole.LEADER,
                                        MemberRole.TEAM_HEAD
                                    ).forEach { r ->
                                        FilterChip(
                                            selected = roleForThisTeam == r,
                                            onClick = {
                                                teamRoleMap[t.id] = r
                                                inlineError = null
                                            },
                                            label = { Text(r.shortLabel()) },
                                            modifier = Modifier.testTag("edit_member_team_role_${t.id}_${r.key}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!callerIsAdminOrOwner) {
                        inlineError = "Access denied: Only Admin or Owner can edit member details or roles."
                        return@Button
                    }
                    isSaving = true
                    inlineError = null
                    onSave(
                        displayName,
                        rawMemberId,
                        designation,
                        effectiveRoleToSave,
                        isTechMember,
                        selectedTeamIds.toList(),
                        effectiveTeamRolesToSave
                    ) { errorMessage ->
                        isSaving = false
                        if (errorMessage == null) {
                            onDismiss()
                        } else {
                            inlineError = errorMessage
                        }
                    }
                },
                enabled = canSubmit,
                modifier = Modifier.testTag("confirm_edit_member_button")
            ) {
                if (isSaving) {
                    androidx.compose.material3.CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(end = 8.dp).size(16.dp)
                    )
                    Text("Saving…")
                } else {
                    Text("Save Changes")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditMemberSlotDialog(
    slot: MemberSlot,
    teams: List<TeamDescriptor>,
    isAdmin: Boolean,
    isOwner: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        newRawMemberId: String,
        teamId: String,
        role: MemberRole,
        designation: String,
        isTechMember: Boolean,
        assignedEmail: String
    ) -> Unit
) {
    var assignedEmail by rememberSaveable(slot.memberIdNormalized) { mutableStateOf(slot.assignedEmail.orEmpty()) }
    var rawMemberId by rememberSaveable(slot.memberIdNormalized) { mutableStateOf(slot.memberIdDisplay) }
    var designation by rememberSaveable(slot.memberIdNormalized) { mutableStateOf(slot.designation) }
    var selectedTeamId by rememberSaveable(slot.memberIdNormalized) { mutableStateOf(slot.teamId) }
    var selectedRole by rememberSaveable(slot.memberIdNormalized) { mutableStateOf(MemberRole.fromKey(slot.role)) }
    var isTechMember by rememberSaveable(slot.memberIdNormalized) { mutableStateOf(slot.isTechMember) }
    var teamDropdownExpanded by remember { mutableStateOf(false) }

    val pickedTeam = teams.firstOrNull { it.id == selectedTeamId }
        ?: TeamDescriptor(slot.teamId, slot.teamName)
    val idValid = CryptoUtils.isValidFlexibleMemberId(rawMemberId)
    val emailValid = assignedEmail.isBlank() || (assignedEmail.trim().contains("@") && assignedEmail.trim().length >= 5)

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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Pending Invite") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = assignedEmail,
                    onValueChange = { assignedEmail = it },
                    label = { Text("Assigned Email") },
                    isError = !emailValid,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_slot_email_input")
                )
                OutlinedTextField(
                    value = rawMemberId,
                    onValueChange = { rawMemberId = it },
                    label = { Text("AERM ID") },
                    isError = rawMemberId.isNotBlank() && !idValid,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_slot_id_input")
                )
                OutlinedTextField(
                    value = designation,
                    onValueChange = { designation = it },
                    label = { Text("Locked Designation") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_slot_designation_input")
                )

                if (teams.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = pickedTeam.name,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Team") },
                            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Select team") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Box(modifier = Modifier.matchParentSize().clickable { teamDropdownExpanded = true })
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

                Text("Role", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    roleChoices.forEach { r ->
                        FilterChip(
                            selected = selectedRole == r,
                            onClick = { selectedRole = r },
                            label = { Text(r.label) }
                        )
                    }
                }

                if (isOwner) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isTechMember = !isTechMember }
                    ) {
                        Checkbox(checked = isTechMember, onCheckedChange = { isTechMember = it })
                        Text("Tech Member", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        rawMemberId,
                        pickedTeam.id,
                        selectedRole,
                        designation,
                        isOwner && isTechMember,
                        assignedEmail
                    )
                },
                enabled = idValid && emailValid && pickedTeam.id.isNotBlank(),
                modifier = Modifier.testTag("confirm_edit_slot_button")
            ) {
                Text("Save Invite")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
