package com.example.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

enum class WorkspaceId(val id: String, val displayName: String) {
    AERM_MAIN("aerm_main", "AERM");

    companion object {
        fun fromId(@Suppress("UNUSED_PARAMETER") id: String): WorkspaceId = AERM_MAIN
    }
}

enum class MemberRole(val key: String, val label: String) {
    OWNER("owner", "Owner"),
    ADMIN("admin", "Admin"),
    CORE("core", "Core"),
    TEAM_HEAD("team_head", "Team Head"),
    LEADER("leader", "Team Leader"),
    MEMBER("member", "Member");

    fun hierarchyRank(): Int = when (this) {
        OWNER -> 0
        ADMIN -> 1
        CORE -> 2
        TEAM_HEAD -> 3
        LEADER -> 4
        MEMBER -> 5
    }

    fun shortLabel(): String = when (this) {
        OWNER -> "Owner"
        ADMIN -> "Admin"
        CORE -> "Core"
        TEAM_HEAD -> "Head"
        LEADER -> "Leader"
        MEMBER -> "Member"
    }

    fun isOrgWide(): Boolean = this == OWNER || this == ADMIN || this == CORE

    companion object {
        fun fromKey(key: String): MemberRole {
            val clean = key.trim().lowercase()
            return entries.firstOrNull { it.key == clean } ?: MEMBER
        }

        fun highestOf(roles: Collection<MemberRole>): MemberRole =
            roles.minByOrNull { it.hierarchyRank() } ?: MEMBER
    }
}

enum class AccountStatus(val key: String, val label: String) {
    ACTIVE("active", "Active"),
    INACTIVE("inactive", "Inactive"),
    SUSPENDED("suspended", "Suspended");

    companion object {
        fun fromKey(key: String?): AccountStatus {
            val clean = key?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.key == clean } ?: ACTIVE
        }
    }
}

enum class TaskStatus(val key: String, val label: String) {
    NOT_STARTED("not_started", "Not Started"),
    ONGOING("ongoing", "Ongoing"),
    COMPLETED("completed", "Completed");

    companion object {
        fun fromKey(key: String): TaskStatus =
            entries.firstOrNull { it.key == key } ?: NOT_STARTED
    }
}

enum class MeetingPlatform(val key: String, val label: String) {
    GOOGLE_MEET("google_meet", "Google Meet"),
    ZOOM("zoom", "Zoom"),
    OTHER("other", "External Link");

    companion object {
        fun fromKey(key: String): MeetingPlatform =
            entries.firstOrNull { it.key == key } ?: GOOGLE_MEET
    }
}

enum class AttendanceStatus(val key: String, val label: String) {
    PRESENT("present", "Present"),
    REMOTE("remote", "Remote"),
    HALF_DAY("half_day", "Half Day"),
    LEAVE("leave", "On Leave");

    companion object {
        fun fromKey(key: String): AttendanceStatus =
            entries.firstOrNull { it.key == key } ?: PRESENT
    }
}

enum class LeaveRequestStatus(val key: String, val label: String) {
    PENDING("pending", "Pending"),
    APPROVED("approved", "Approved"),
    DECLINED("declined", "Declined"),
    CANCELLED("cancelled", "Cancelled");

    companion object {
        fun fromKey(key: String): LeaveRequestStatus {
            val clean = key.trim().lowercase()
            return entries.firstOrNull { it.key == clean } ?: PENDING
        }
    }
}

data class TeamDescriptor(
    val id: String,
    val name: String
)

@IgnoreExtraProperties
data class SystemConfig(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "",
    val techMemberUids: List<String> = emptyList(),
    val otaManifestUrl: String = "",
    val latestVersionName: String = "",
    val latestVersionCode: Long = 0L,
    val minSupportedVersionCode: Long = 0L,
    val mandatoryUpdate: Boolean = false,
    val releaseNotes: String = "",
    val apkDownloadUrl: String = "",
    val apkSha256: String = "",
    val pushApiBaseUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoBase64: String? = null,
    @get:PropertyName("isGlobalOwner")
    @field:PropertyName("isGlobalOwner")
    val isGlobalOwner: Boolean = false,
    val passcodeHash: String = "",
    val passcodeSalt: String = "",
    val passcodeVersion: Long = 1L,
    val activeWorkspaceId: String = WorkspaceId.AERM_MAIN.id,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class WorkspaceMeta(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val name: String = WorkspaceId.AERM_MAIN.displayName,
    val teamIds: List<String> = emptyList(),
    val teamNames: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun teams(): List<TeamDescriptor> =
        teamIds.zip(teamNames).map { (tid, tname) -> TeamDescriptor(tid, tname) }
}

@IgnoreExtraProperties
data class MemberSlot(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val memberIdDisplay: String = "",
    val memberIdNormalized: String = "",
    val teamId: String = "",
    val teamName: String = "",
    val role: String = MemberRole.MEMBER.key,
    val designation: String = "",
    @get:PropertyName("isTechMember")
    @field:PropertyName("isTechMember")
    val isTechMember: Boolean = false,
    val assignedEmail: String? = null,
    val claimedByUid: String = "",
    val createdByUid: String = "",
    val createdByName: String = "",
    val requestedByName: String = "",
    val approvedByName: String = "",
    val workspaceAdminUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class WorkspaceMembership(
    @DocumentId val id: String = "",
    val uid: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val memberIdDisplay: String = "",
    val memberIdNormalized: String = "",
    val teamId: String = "executive",
    val teamName: String = "Organization",
    val teamIds: List<String> = emptyList(),
    val teamNames: List<String> = emptyList(),
    val teamRoles: Map<String, String> = emptyMap(),
    val role: String = MemberRole.MEMBER.key,
    @get:PropertyName("isTechMember")
    @field:PropertyName("isTechMember")
    val isTechMember: Boolean = false,
    val accountStatus: String = AccountStatus.ACTIVE.key,
    val lastSeenAt: Timestamp? = null,
    val designation: String = "",
    val displayName: String = "",
    val photoBase64: String? = null,
    val email: String = "",
    val allowedViewerUids: List<String> = emptyList(),
    val requestedByName: String = "",
    val approvedByName: String = "",
    val addedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun accountStatusEnum(): AccountStatus = AccountStatus.fromKey(accountStatus)
    fun isActiveAccount(): Boolean = accountStatusEnum() == AccountStatus.ACTIVE
    fun isInactiveAccount(): Boolean = accountStatusEnum() == AccountStatus.INACTIVE
    fun isSuspendedAccount(): Boolean = accountStatusEnum() == AccountStatus.SUSPENDED
    fun canReceiveNotificationsAndEmails(): Boolean = !isSuspendedAccount()
    fun allTeamIds(): List<String> =
        (teamIds + listOf(teamId))
            .map { it.trim() }
            .filter { it.isNotBlank() && it != "executive" }
            .distinct()

    fun allTeamNames(): List<String> =
        (teamNames + listOf(teamName))
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("Organization", ignoreCase = true) }
            .distinct()

    fun teamPairs(): List<TeamDescriptor> {
        val ids = allTeamIds()
        val names = allTeamNames()
        return ids.mapIndexed { idx, tid ->
            val fallbackName = if (tid == teamId && teamName.isNotBlank() && !teamName.equals("Organization", true)) {
                teamName
            } else {
                tid.replace('_', ' ').replaceFirstChar { it.uppercase() }
            }
            TeamDescriptor(tid, names.getOrElse(idx) { fallbackName })
        }
    }

    fun primaryTeamDisplay(): String {
        val names = allTeamNames()
        return if (names.isEmpty()) teamName.ifBlank { "Organization" } else names.joinToString(", ")
    }

    fun belongsToTeam(targetTeamId: String): Boolean {
        if (targetTeamId.isBlank()) return false
        if (targetTeamId == "all") return true
        return teamId == targetTeamId || targetTeamId in teamIds
    }

    fun roleEnum(): MemberRole = MemberRole.fromKey(role)
    fun isDesignatedOwner(ownerUid: String? = null): Boolean =
        role == MemberRole.OWNER.key ||
            (!ownerUid.isNullOrBlank() && uid == ownerUid) ||
            email.trim().equals("tanujkumar2405@gmail.com", ignoreCase = true)

    fun effectiveRole(ownerUid: String? = null): MemberRole =
        if (isDesignatedOwner(ownerUid)) MemberRole.OWNER else roleEnum()

    /**
     * Resolves this member's authoritative role within [targetTeamId].
     * - Org-wide roles (Owner, Admin, Core) apply across all teams.
     * - Team-scoped roles (Team Head, Team Leader, Member) read from [teamRoles] first,
     *   falling back to legacy [role] only when [teamRoles] has no entry for [targetTeamId].
     */
    fun roleInTeam(targetTeamId: String, ownerUid: String? = null): MemberRole {
        if (isDesignatedOwner(ownerUid)) return MemberRole.OWNER
        val top = roleEnum()
        if (top == MemberRole.ADMIN || top == MemberRole.CORE) return top
        val cleanTid = targetTeamId.trim()
        if (cleanTid.isBlank() || !belongsToTeam(cleanTid)) return MemberRole.MEMBER
        val explicit = teamRoles[cleanTid]
        return if (!explicit.isNullOrBlank()) MemberRole.fromKey(explicit) else top
    }

    fun resolvedTeamRoleMap(ownerUid: String? = null): Map<String, MemberRole> =
        allTeamIds().associateWith { tid -> roleInTeam(tid, ownerUid) }

    fun hasMixedTeamRoles(ownerUid: String? = null): Boolean {
        val top = effectiveRole(ownerUid)
        if (top.isOrgWide()) return false
        val ids = allTeamIds()
        if (ids.size <= 1) return false
        return ids.map { roleInTeam(it, ownerUid) }.distinct().size > 1
    }

    fun isAdminOrOwner(): Boolean = roleEnum() == MemberRole.OWNER || roleEnum() == MemberRole.ADMIN
    fun isCore(): Boolean = roleEnum() == MemberRole.CORE

    fun headTeamIds(): List<String> =
        if (isAdminOrOwner() || isCore()) emptyList()
        else allTeamIds().filter { roleInTeam(it) == MemberRole.TEAM_HEAD }

    fun leaderTeamIds(): List<String> =
        if (isAdminOrOwner() || isCore()) emptyList()
        else allTeamIds().filter { roleInTeam(it) == MemberRole.LEADER }

    fun taskManagingTeamIds(): List<String> =
        if (isAdminOrOwner() || isCore()) allTeamIds()
        else allTeamIds().filter { roleInTeam(it) in listOf(MemberRole.TEAM_HEAD, MemberRole.LEADER) }

    fun announcementReadableTeamIds(): List<String> =
        if (isAdminOrOwner() || isCore()) allTeamIds()
        else allTeamIds().filter { roleInTeam(it) in listOf(MemberRole.TEAM_HEAD, MemberRole.MEMBER) }

    fun isTeamHead(): Boolean =
        !isAdminOrOwner() && !isCore() && (headTeamIds().isNotEmpty() || (allTeamIds().isEmpty() && role == MemberRole.TEAM_HEAD.key))

    fun isHeadOfTeam(targetTeamId: String): Boolean =
        !isAdminOrOwner() && !isCore() && belongsToTeam(targetTeamId) && roleInTeam(targetTeamId) == MemberRole.TEAM_HEAD

    fun isLeaderOfTeam(targetTeamId: String): Boolean =
        !isAdminOrOwner() && !isCore() && belongsToTeam(targetTeamId) && roleInTeam(targetTeamId) == MemberRole.LEADER

    fun canManageTasksInTeam(targetTeamId: String): Boolean =
        isAdminOrOwner() || (belongsToTeam(targetTeamId) && roleInTeam(targetTeamId) in listOf(MemberRole.CORE, MemberRole.TEAM_HEAD, MemberRole.LEADER))

    fun canScheduleMeetingForTeam(targetTeamId: String): Boolean =
        isAdminOrOwner() || (belongsToTeam(targetTeamId) && roleInTeam(targetTeamId) in listOf(MemberRole.CORE, MemberRole.TEAM_HEAD))

    fun canRequestMeetingForTeam(targetTeamId: String): Boolean =
        !isAdminOrOwner() && belongsToTeam(targetTeamId) && roleInTeam(targetTeamId) == MemberRole.LEADER

    fun isTechTeamHead(): Boolean {
        if (isAdminOrOwner() || isCore()) return false
        val pairs = teamPairs()
        if (pairs.isEmpty()) {
            return role == MemberRole.TEAM_HEAD.key &&
                (teamId.trim().lowercase().contains("tech") || teamName.trim().lowercase().contains("tech"))
        }
        return pairs.any { (tid, tname) ->
            roleInTeam(tid) == MemberRole.TEAM_HEAD &&
                (tid.trim().lowercase().contains("tech") || tname.trim().lowercase().contains("tech"))
        }
    }

    fun isTechTeamMember(): Boolean {
        if (isTechMember) return true
        if (teamId.trim().lowercase().contains("tech") || teamName.trim().lowercase().contains("tech")) return true
        return teamPairs().any { (tid, tname) ->
            tid.trim().lowercase().contains("tech") || tname.trim().lowercase().contains("tech")
        }
    }

    fun isTechAdmin(): Boolean = isAdminOrOwner() && isTechTeamMember()

    fun canManageOtaReleases(): Boolean = isAdminOrOwner()

    fun isLeader(): Boolean =
        !isAdminOrOwner() && !isCore() && (leaderTeamIds().isNotEmpty() || (allTeamIds().isEmpty() && role == MemberRole.LEADER.key))

    fun isMemberOnly(): Boolean = role == MemberRole.MEMBER.key
    fun canViewAllMembers(): Boolean = isAdminOrOwner() || isCore()
    fun canAddMembersDirectly(): Boolean = isAdminOrOwner() || isCore()
    fun canRequestMembers(): Boolean = headTeamIds().isNotEmpty()
    fun canRequestMeetings(): Boolean = leaderTeamIds().isNotEmpty()
    fun canApproveMeetingRequests(): Boolean = isAdminOrOwner() || headTeamIds().isNotEmpty()
    fun canEditMemberRoles(): Boolean = isAdminOrOwner()
    fun canManageAllDepartments(): Boolean = isAdminOrOwner()
    fun canManageOwnDepartment(): Boolean = isAdminOrOwner() || headTeamIds().isNotEmpty()
    fun canCreateOrAssignTasks(): Boolean = isAdminOrOwner() || isCore() || taskManagingTeamIds().isNotEmpty()
    fun canUpdateAnyTeamTask(): Boolean = isAdminOrOwner() || isCore() || taskManagingTeamIds().isNotEmpty()
    fun canViewAllAttendance(): Boolean = isAdminOrOwner() || isCore()
    fun canViewTeamAttendance(): Boolean = taskManagingTeamIds().isNotEmpty()
    fun canViewAnnouncements(): Boolean = isAdminOrOwner() || isCore() || announcementReadableTeamIds().isNotEmpty() || isMemberOnly()
    fun canPostAnnouncements(): Boolean = isAdminOrOwner() || isCore() || headTeamIds().isNotEmpty()
    fun canManageOrganization(): Boolean = isAdminOrOwner()
}

@IgnoreExtraProperties
data class MemberJoinRequest(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val requestedByUid: String = "",
    val requestedByName: String = "",
    val teamId: String = "",
    val teamName: String = "",
    val memberIdDisplay: String = "",
    val memberIdNormalized: String = "",
    val assignedEmail: String = "",
    val designation: String = "",
    val requestedRole: String = MemberRole.MEMBER.key,
    val status: String = "pending",
    val reviewedByUid: String = "",
    val reviewedByName: String = "",
    val reviewedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class MeetingRequest(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val requestedByUid: String = "",
    val requestedByName: String = "",
    val teamId: String = "",
    val teamName: String = "",
    val subject: String = "",
    val description: String = "",
    val platform: String = MeetingPlatform.GOOGLE_MEET.key,
    val meetingLink: String = "",
    val scheduledAtEpochMs: Long = 0L,
    val status: String = "pending",
    val reviewedByUid: String = "",
    val reviewedByName: String = "",
    val reviewedAt: Timestamp? = null,
    val invitedMemberUids: List<String> = emptyList(),
    val invitedMemberNames: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class DepartmentInfo(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val teamId: String = "",
    val teamName: String = "",
    val description: String = "",
    val guidelines: String = "",
    val updatedByUid: String = "",
    val updatedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class AttendanceRecord(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val uid: String = "",
    val displayName: String = "",
    val teamId: String = "",
    val teamName: String = "",
    val dateKey: String = "",
    val status: String = AttendanceStatus.PRESENT.key,
    val note: String = "",
    val markedByUid: String = "",
    val markedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): AttendanceStatus = AttendanceStatus.fromKey(status)
}

@IgnoreExtraProperties
data class LeaveRequest(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val uid: String = "",
    val displayName: String = "",
    val teamId: String = "",
    val teamName: String = "",
    val startDateKey: String = "",
    val endDateKey: String = "",
    val reason: String = "",
    val status: String = LeaveRequestStatus.PENDING.key,
    val reviewedByUid: String = "",
    val reviewedByName: String = "",
    val reviewedAt: Timestamp? = null,
    val cancelledByUid: String = "",
    val cancelledByName: String = "",
    val cancelledAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): LeaveRequestStatus = LeaveRequestStatus.fromKey(status)

    fun isActiveOn(dateKey: String): Boolean =
        status == LeaveRequestStatus.APPROVED.key &&
            startDateKey.isNotBlank() &&
            endDateKey.isNotBlank() &&
            dateKey >= startDateKey &&
            dateKey <= endDateKey

    /**
     * Deadline-aware leave check for task assignment:
     * Returns true ONLY if this approved leave covers through the selected task deadline
     * (i.e. member will still be on leave on the deadline date: startDateKey <= deadlineDateKey <= endDateKey).
     * If the task deadline is AFTER the member's leave ends (deadlineDateKey > endDateKey), returns false.
     */
    fun coversThroughDeadline(deadlineDateKey: String): Boolean =
        status == LeaveRequestStatus.APPROVED.key &&
            startDateKey.isNotBlank() &&
            endDateKey.isNotBlank() &&
            deadlineDateKey.isNotBlank() &&
            startDateKey <= deadlineDateKey &&
            endDateKey >= deadlineDateKey

    fun dateRangeLabel(): String =
        if (endDateKey.isBlank() || endDateKey == startDateKey) startDateKey
        else "$startDateKey to $endDateKey"
}

@IgnoreExtraProperties
data class WorkspaceAnnouncement(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val title: String = "",
    val body: String = "",
    val scope: String = "all_teams",
    val targetTeamId: String = "all",
    val targetTeamName: String = "All Teams",
    val targetTeamIds: List<String> = emptyList(),
    val targetTeamNames: List<String> = emptyList(),
    val authorUid: String = "",
    val authorName: String = "",
    val authorRole: String = MemberRole.ADMIN.key,
    @get:PropertyName("isPriorityNotice")
    @field:PropertyName("isPriorityNotice")
    val isPriorityNotice: Boolean = false,
    val targetMemberUids: List<String> = emptyList(),
    val targetMemberNames: List<String> = emptyList(),
    val seenByUids: List<String> = emptyList(),
    val fileName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val hasInlineAttachment: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isEdited(): Boolean {
        val createdMs = createdAt?.toDate()?.time ?: return false
        val updatedMs = updatedAt?.toDate()?.time ?: return false
        return updatedMs - createdMs > 60_000L
    }

    fun isSeenBy(uid: String): Boolean = uid.isNotBlank() && uid in seenByUids

    fun isTargetedTo(uid: String, member: WorkspaceMembership?): Boolean {
        if (uid.isBlank()) return false
        return when (scope) {
            "all_teams" -> true
            "individual" -> uid in targetMemberUids
            "multi_team" -> (uid in targetMemberUids) ||
                targetTeamIds.any { tid -> member?.belongsToTeam(tid) == true } ||
                (targetTeamId.isNotBlank() && member?.belongsToTeam(targetTeamId) == true)
            else -> member?.belongsToTeam(targetTeamId) == true
        }
    }

    fun audienceDisplayLabel(): String = when (scope) {
        "all_teams" -> "All Members"
        "individual" -> {
            if (targetMemberNames.isEmpty()) "Selected Member(s)"
            else if (targetMemberNames.size <= 2) "Direct: ${targetMemberNames.joinToString(", ")}"
            else "Direct: ${targetMemberNames.take(2).joinToString(", ")} +${targetMemberNames.size - 2}"
        }
        "multi_team" -> {
            if (targetTeamNames.isNotEmpty()) targetTeamNames.joinToString(", ")
            else targetTeamName.ifBlank { "Multiple Teams" }
        }
        else -> targetTeamName.ifBlank { "Department" }
    }
}

@IgnoreExtraProperties
data class MemberPrivatePii(
    @DocumentId val id: String = "",
    val uid: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val fullName: String = "",
    val email: String = "",
    val phoneNumber: String = "",
    val aadhaarNumber: String = "",
    val dateOfBirth: String = "",
    val designation: String = "",
    val teamName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class TaskCheckpoint(
    val id: String,
    val title: String,
    val isDone: Boolean,
    val completedBy: String = ""
)

@IgnoreExtraProperties
data class WorkspaceTask(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val title: String = "",
    val description: String = "",
    val teamId: String = "",
    val teamName: String = "",
    val teamIds: List<String> = emptyList(),
    val teamNames: List<String> = emptyList(),
    val assigneeUids: List<String> = emptyList(),
    val assigneeNames: List<String> = emptyList(),
    val allowedViewerUids: List<String> = emptyList(),
    val deadlineEpochMs: Long = 0L,
    val requiredHours: Long = 0L,
    val status: String = TaskStatus.NOT_STARTED.key,
    val checkpointIds: List<String> = emptyList(),
    val checkpointTitles: List<String> = emptyList(),
    val checkpointDoneFlags: List<Boolean> = emptyList(),
    val checkpointCompletedBy: List<String> = emptyList(),
    val acceptedByUids: List<String> = emptyList(),
    val acceptedAtByUid: Map<String, Long> = emptyMap(),
    val requiresAcceptance: Boolean = false,
    @get:PropertyName("isPriority")
    @field:PropertyName("isPriority")
    val isPriority: Boolean = false,
    val createdByUid: String = "",
    val createdByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun checkpoints(): List<TaskCheckpoint> =
        checkpointIds.indices.map { i ->
            TaskCheckpoint(
                id = checkpointIds[i],
                title = checkpointTitles.getOrElse(i) { "Step ${i + 1}" },
                isDone = checkpointDoneFlags.getOrElse(i) { false },
                completedBy = checkpointCompletedBy.getOrElse(i) { "" }
            )
        }

    fun resolvedTeamIds(): List<String> =
        (teamIds + listOfNotNull(teamId.takeIf { it.isNotBlank() })).distinct()

    fun matchesTeam(filterTeamId: String): Boolean =
        teamId == filterTeamId || filterTeamId in teamIds

    fun displayTeamLabel(): String =
        if (teamNames.size > 1) teamNames.joinToString(", ") else teamName

    fun progressFraction(): Float {
        if (checkpointDoneFlags.isEmpty()) {
            return if (status == TaskStatus.COMPLETED.key) 1f else 0f
        }
        val done = checkpointDoneFlags.count { it }
        return done.toFloat() / checkpointDoneFlags.size.toFloat()
    }

    fun statusEnum(): TaskStatus = TaskStatus.fromKey(status)

    fun assignedAtEpochMs(): Long = createdAt?.toDate()?.time ?: 0L

    fun isAssignedToUser(uid: String): Boolean =
        uid.isNotBlank() && (assigneeUids.isEmpty() || uid in assigneeUids)

    fun isAcceptedByUser(uid: String): Boolean =
        isPriority || !requiresAcceptance || status == TaskStatus.COMPLETED.key || uid in acceptedByUids

    fun needsAcceptanceFrom(uid: String): Boolean =
        !isPriority && requiresAcceptance && status != TaskStatus.COMPLETED.key && isAssignedToUser(uid) && uid !in acceptedByUids

    fun isAwaitingAnyAcceptance(): Boolean =
        !isPriority && requiresAcceptance && status != TaskStatus.COMPLETED.key && acceptedByUids.isEmpty()
}

enum class TaskQueuePlacement {
    PENDING_ACCEPTANCE,
    ONGOING,
    QUEUED,
    COMPLETED
}

data class ResolvedTaskQueueInfo(
    val placement: TaskQueuePlacement,
    val queuePosition: Int? = null
)

/**
 * Computes per-task placement (Pending Acceptance, Ongoing, In Queue #N, Completed) for a viewer.
 * - Priority tasks (Owner/Admin) auto-accept and jump straight to ONGOING above normal tasks.
 * - If any active Priority tasks exist for the member, all active Priority tasks are ONGOING and
 *   normal tasks queue behind them (#1, #2, ...).
 * - If no Priority tasks are active, earliest-assigned accepted normal task is ONGOING and #2+ are QUEUED.
 */
fun resolveTaskQueueMap(
    allTasks: List<WorkspaceTask>,
    viewerUid: String
): Map<String, ResolvedTaskQueueInfo> {
    val result = mutableMapOf<String, ResolvedTaskQueueInfo>()

    fun assignPlacementsForGroup(
        tasks: List<WorkspaceTask>,
        isPendingFn: (WorkspaceTask) -> Boolean
    ) {
        val activeAccepted = tasks.filter { it.statusEnum() != TaskStatus.COMPLETED && !isPendingFn(it) }
        val activePriority = activeAccepted
            .filter { it.isPriority }
            .sortedWith(compareBy<WorkspaceTask> { it.assignedAtEpochMs() }.thenBy { it.id })
        val activeNormal = activeAccepted
            .filter { !it.isPriority }
            .sortedWith(compareBy<WorkspaceTask> { it.assignedAtEpochMs() }.thenBy { it.id })

        tasks.forEach { task ->
            when {
                task.statusEnum() == TaskStatus.COMPLETED ->
                    result[task.id] = ResolvedTaskQueueInfo(TaskQueuePlacement.COMPLETED)
                isPendingFn(task) ->
                    result[task.id] = ResolvedTaskQueueInfo(TaskQueuePlacement.PENDING_ACCEPTANCE)
                task.isPriority ->
                    result[task.id] = ResolvedTaskQueueInfo(TaskQueuePlacement.ONGOING)
                else -> {
                    val normalIdx = activeNormal.indexOfFirst { it.id == task.id }
                    if (activePriority.isNotEmpty()) {
                        result[task.id] = ResolvedTaskQueueInfo(
                            TaskQueuePlacement.QUEUED,
                            queuePosition = (normalIdx.coerceAtLeast(0) + 1)
                        )
                    } else if (normalIdx <= 0) {
                        result[task.id] = ResolvedTaskQueueInfo(TaskQueuePlacement.ONGOING)
                    } else {
                        result[task.id] = ResolvedTaskQueueInfo(TaskQueuePlacement.QUEUED, queuePosition = normalIdx)
                    }
                }
            }
        }
    }

    // 1. Viewer's own assigned tasks
    val myTasks = allTasks.filter { it.isAssignedToUser(viewerUid) }
    assignPlacementsForGroup(myTasks) { it.needsAcceptanceFrom(viewerUid) }

    // 2. Tasks not assigned to viewerUid (manager overview): resolve per primary assignee
    val otherTasks = allTasks.filter { it.id !in result }
    otherTasks
        .groupBy { it.assigneeUids.firstOrNull() ?: "team_${it.teamId}" }
        .values
        .forEach { groupTasks ->
            assignPlacementsForGroup(groupTasks) { it.isAwaitingAnyAcceptance() }
        }

    return result
}

@IgnoreExtraProperties
data class FeedPost(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val authorUid: String = "",
    val authorName: String = "",
    val teamId: String = "",
    val teamName: String = "",
    val caption: String = "",
    val linkedTaskId: String? = null,
    val fileName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val driveFileId: String = "",
    val driveWebUrl: String = "",
    val storageOwnerEmail: String = "",
    val allowedViewerUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isInlineAttachment(): Boolean =
        driveWebUrl.startsWith("aerm://attachment/") || driveFileId.startsWith("inline_")
}

@IgnoreExtraProperties
data class FeedAttachment(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val postId: String = "",
    val authorUid: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val dataBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class WorkspaceMeeting(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val subject: String = "",
    val description: String = "",
    val platform: String = MeetingPlatform.GOOGLE_MEET.key,
    val meetingLink: String = "",
    val scheduledAtEpochMs: Long = 0L,
    val organizerUid: String = "",
    val organizerName: String = "",
    val scope: String = "all_teams",
    val targetTeamId: String = "all",
    val targetTeamName: String = "All Teams",
    val targetTeamIds: List<String> = emptyList(),
    val targetTeamNames: List<String> = emptyList(),
    val invitedMemberUids: List<String> = emptyList(),
    val invitedMemberNames: List<String> = emptyList(),
    val allowedViewerUids: List<String> = emptyList(),
    val status: String = "scheduled",
    val momSummary: String = "",
    val momFileName: String = "",
    val momMimeType: String = "",
    val momSizeBytes: Long = 0L,
    val hasMomAttachment: Boolean = false,
    val momSubmittedByUid: String = "",
    val momSubmittedByName: String = "",
    val momSubmittedAt: Timestamp? = null,
    @get:PropertyName("isDeleted")
    @field:PropertyName("isDeleted")
    val isDeleted: Boolean = false,
    val deletedByUid: String = "",
    val deletedByName: String = "",
    val deletedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isCompleted(@Suppress("UNUSED_PARAMETER") nowMs: Long = System.currentTimeMillis()): Boolean =
        !isDeleted && status == "completed"

    fun isOngoing(nowMs: Long = System.currentTimeMillis()): Boolean =
        !isDeleted && status != "completed" && scheduledAtEpochMs in 1L..nowMs

    fun isUpcoming(nowMs: Long = System.currentTimeMillis()): Boolean =
        !isDeleted && status != "completed" && (scheduledAtEpochMs <= 0L || scheduledAtEpochMs > nowMs)

    fun hasMom(): Boolean =
        momSummary.isNotBlank() || hasMomAttachment || momFileName.isNotBlank()

    fun resolvedTeamIds(): List<String> = when {
        scope == "all_teams" || targetTeamId == "all" -> emptyList()
        targetTeamIds.isNotEmpty() -> targetTeamIds.distinct()
        targetTeamId.isNotBlank() && targetTeamId != "multi" && targetTeamId != "individual" -> listOf(targetTeamId)
        else -> emptyList()
    }

    fun resolvedTeamNames(): List<String> = when {
        scope == "all_teams" || targetTeamId == "all" -> listOf("All Teams")
        targetTeamNames.isNotEmpty() -> targetTeamNames.distinct()
        targetTeamName.isNotBlank() && scope != "individual" -> listOf(targetTeamName)
        else -> emptyList()
    }

    fun audienceSummary(): String {
        val parts = mutableListOf<String>()
        when (scope) {
            "all_teams" -> parts.add("All Teams")
            "multi_team" -> {
                val names = resolvedTeamNames()
                if (names.isNotEmpty()) parts.add(names.joinToString(", ")) else parts.add(targetTeamName)
            }
            "specific_team" -> parts.add(targetTeamName.ifBlank { "Team" })
        }
        if (invitedMemberNames.isNotEmpty()) {
            val invText = if (invitedMemberNames.size <= 2) {
                invitedMemberNames.joinToString(", ")
            } else {
                "${invitedMemberNames.take(2).joinToString(", ")} +${invitedMemberNames.size - 2}"
            }
            if (scope == "individual") {
                parts.add("Direct: $invText")
            } else {
                parts.add("+ $invText")
            }
        }
        return parts.joinToString(" ").ifBlank { targetTeamName.ifBlank { "Meeting" } }
    }
}

@IgnoreExtraProperties
data class WorkspaceNotification(
    @DocumentId val id: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val recipientUid: String = "",
    val senderUid: String = "",
    val teamId: String = "",
    val type: String = "task",
    val title: String = "",
    val body: String = "",
    val referenceId: String = "",
    @get:PropertyName("isRead")
    @field:PropertyName("isRead")
    val isRead: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class OtpChallenge(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val targetEmail: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val purpose: String = "login",
    val otpHash: String = "",
    val otpSalt: String = "",
    val attempts: Long = 0L,
    val verified: Boolean = false,
    val expiresAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class EmailOutboxRecord(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val workspaceId: String = WorkspaceId.AERM_MAIN.id,
    val recipientEmails: List<String> = emptyList(),
    val subject: String = "",
    val body: String = "",
    val category: String = "task",
    val deliveryStatus: String = "preview_only",
    val errorDetail: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
