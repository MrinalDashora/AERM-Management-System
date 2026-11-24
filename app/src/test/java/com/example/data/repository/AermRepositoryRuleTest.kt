package com.example.data.repository

import com.example.base.FirestoreEmulatorTestBase
import com.example.data.model.AttendanceStatus
import com.example.data.model.MeetingPlatform
import com.example.data.model.MemberRole
import com.example.data.model.TaskStatus
import com.example.data.model.WorkspaceId
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class AermRepositoryRuleTest : FirestoreEmulatorTestBase() {

    private val ownerEmail = AermRepository.DESIGNATED_OWNER_EMAIL

    private suspend fun bootstrapOwnerWithTeams(
        ownerRepo: AermRepository,
        teamNames: List<String> = listOf("Investigation", "Media")
    ) {
        withTimeout(TIMEOUT_MS) { ownerRepo.ensureUserAccount(ownerEmail, "Tanuj Kumar").getOrThrow() }
        withTimeout(TIMEOUT_MS) { ownerRepo.bootstrapAsOwner(ownerEmail, "Tanuj Kumar", "OwnerPass#1").getOrThrow() }
        teamNames.forEach { name ->
            withTimeout(TIMEOUT_MS) {
                ownerRepo.addTeamToWorkspace(WorkspaceId.AERM_MAIN.id, name).getOrThrow()
            }
        }
    }

    @Test
    fun observeTasks_unauthenticatedUser_failsWithPermissionDenied() = runBlocking {
        auth.signOut()
        val repo = AermRepository(firestore, auth)

        val thrown = runCatching {
            withTimeout(FLOW_TIMEOUT_MS) {
                repo.observeTasks(WorkspaceId.AERM_MAIN.id, "any_uid", isAdminOrOwner = true).first()
            }
        }.exceptionOrNull()

        assertNotNull(thrown)
        val unwrapped = checkNotNull(thrown!!.unwrapFirestoreException()) {
            "Expected FirebaseFirestoreException, got $thrown"
        }
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, unwrapped.code)
    }

    @Test
    fun ownerBootstrap_lockedToTanuj_zeroPresetTeams_andStrictTeamIsolation() = runBlocking {
        clearEmulatorDatabase()
        val suffix = UUID.randomUUID().toString().take(6)

        // Non-designated email CANNOT bootstrap as Owner
        val impostorEmail = "impostor_$suffix@aerm.org"
        signInTestUser(impostorEmail)
        val impostorRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { impostorRepo.ensureUserAccount(impostorEmail, "Impostor").getOrThrow() }
        val impostorBoot = withTimeout(TIMEOUT_MS) {
            impostorRepo.bootstrapAsOwner(impostorEmail, "Impostor", "Pass1234")
        }
        assertTrue(impostorBoot.isFailure)

        // Designated Owner bootstraps cleanly with 0 preset teams
        val ownerUid = signInTestUser(ownerEmail)
        val ownerRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { ownerRepo.ensureUserAccount(ownerEmail, "Tanuj Kumar").getOrThrow() }
        withTimeout(TIMEOUT_MS) { ownerRepo.bootstrapAsOwner(ownerEmail, "Tanuj Kumar", "OwnerPass#1").getOrThrow() }

        val initialMeta = withTimeout(FLOW_TIMEOUT_MS) {
            ownerRepo.observeWorkspaceMeta(WorkspaceId.AERM_MAIN.id).first { it != null }
        }
        assertTrue(initialMeta!!.teams().isEmpty())

        // Cannot invite a member before creating at least one team
        val noTeamSlotRes = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                rawMemberId = "AERM-$suffix",
                teamId = "investigation",
                teamName = "Investigation",
                role = MemberRole.MEMBER,
                designation = "Investigator",
                isTechMember = false,
                assignedEmail = "early_$suffix@aerm.org"
            )
        }
        assertTrue(noTeamSlotRes.isFailure)

        // Create Investigation and Media teams dynamically
        withTimeout(TIMEOUT_MS) { ownerRepo.addTeamToWorkspace(WorkspaceId.AERM_MAIN.id, "Investigation").getOrThrow() }
        withTimeout(TIMEOUT_MS) { ownerRepo.addTeamToWorkspace(WorkspaceId.AERM_MAIN.id, "Media").getOrThrow() }

        val memberId = "PF-$suffix"
        val memberEmail = "member_$suffix@aerm.org"
        val invSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                rawMemberId = memberId.lowercase(),
                teamId = "investigation",
                teamName = "Investigation",
                role = MemberRole.MEMBER,
                designation = "Senior Investigator",
                isTechMember = false,
                assignedEmail = memberEmail
            ).getOrThrow()
        }

        // Duplicate ID is blocked immediately
        val dupIdRes = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                rawMemberId = memberId.uppercase(),
                teamId = "media",
                teamName = "Media",
                role = MemberRole.MEMBER,
                designation = "Editor",
                isTechMember = false,
                assignedEmail = "another_$suffix@aerm.org"
            )
        }
        assertTrue(dupIdRes.isFailure)

        // Member registers; designation is locked to slot.designation and phone/aadhaar bounds are enforced
        val memberUid = signInTestUser(memberEmail)
        val memberRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { memberRepo.ensureUserAccount(memberEmail, "Rahul").getOrThrow() }

        val badPhone = withTimeout(TIMEOUT_MS) {
            memberRepo.completeMemberRegistration(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                slot = invSlot,
                fullName = "Rahul Sharma",
                email = memberEmail,
                phoneNumber = "98765432101",
                aadhaarNumber = "",
                password = "InitPass#99"
            )
        }
        assertTrue(badPhone.isFailure)

        val badAadhaar = withTimeout(TIMEOUT_MS) {
            memberRepo.completeMemberRegistration(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                slot = invSlot,
                fullName = "Rahul Sharma",
                email = memberEmail,
                phoneNumber = "9876543210",
                aadhaarNumber = "1234567890123",
                password = "InitPass#99"
            )
        }
        assertTrue(badAadhaar.isFailure)

        val membership = withTimeout(TIMEOUT_MS) {
            memberRepo.completeMemberRegistration(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                slot = invSlot,
                fullName = "Rahul Sharma",
                email = memberEmail,
                phoneNumber = "9876543210",
                aadhaarNumber = "123456789012",
                password = "InitPass#99"
            ).getOrThrow()
        }
        assertEquals("Senior Investigator", membership.designation)
        assertEquals(listOf("investigation"), membership.allTeamIds())
        assertTrue(withTimeout(TIMEOUT_MS) { memberRepo.verifyWorkspacePasscode(memberUid, "InitPass#99").getOrThrow() })

        // Owner creates a task for Investigation, member ticks checkpoints
        signInTestUser(ownerEmail)
        val taskId = withTimeout(TIMEOUT_MS) {
            ownerRepo.createTask(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                title = "Task $suffix",
                description = "Verify checkpoints",
                teamId = "investigation",
                teamName = "Investigation",
                assigneeUids = listOf(memberUid),
                assigneeNames = listOf("Rahul Sharma"),
                allowedViewerUids = listOf(ownerUid, memberUid),
                deadlineEpochMs = System.currentTimeMillis() + 86_400_000L,
                requiredHours = 5L,
                checkpointTitles = listOf("Outline", "Final"),
                createdByName = "Tanuj Kumar",
                notifyTeamMembers = listOf(membership)
            ).getOrThrow()
        }

        signInTestUser(memberEmail)
        val crossTeamDeny = runCatching {
            withTimeout(FLOW_TIMEOUT_MS) {
                memberRepo.observeTasks(
                    workspaceId = WorkspaceId.AERM_MAIN.id,
                    viewerUid = memberUid,
                    isAdminOrOwner = false,
                    teamIds = listOf("media")
                ).first()
            }
        }.exceptionOrNull()
        assertNotNull(crossTeamDeny)
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, crossTeamDeny!!.unwrapFirestoreException()?.code)

        val invTasks = withTimeout(FLOW_TIMEOUT_MS) {
            memberRepo.observeTasks(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                viewerUid = memberUid,
                isAdminOrOwner = false,
                teamIds = listOf("investigation")
            ).first { list -> list.any { it.id == taskId } }
        }
        assertTrue(invTasks.any { it.id == taskId })

        val status1 = withTimeout(TIMEOUT_MS) {
            memberRepo.toggleTaskCheckpoint(WorkspaceId.AERM_MAIN.id, taskId, 0, true).getOrThrow()
        }
        assertEquals(TaskStatus.ONGOING, status1)

        val status2 = withTimeout(TIMEOUT_MS) {
            memberRepo.toggleTaskCheckpoint(WorkspaceId.AERM_MAIN.id, taskId, 1, true).getOrThrow()
        }
        assertEquals(TaskStatus.COMPLETED, status2)
    }

    @Test
    fun multiTeamMembership_multipleHeadsPerTeam_meetingRequests_andZeroTeamsDeletion() = runBlocking {
        clearEmulatorDatabase()
        val suffix = UUID.randomUUID().toString().take(6)
        val head1Email = "head1_$suffix@aerm.org"
        val head2Email = "head2_$suffix@aerm.org"
        val leaderEmail = "leader_$suffix@aerm.org"
        val memEmail = "mem_$suffix@aerm.org"

        val ownerUid = signInTestUser(ownerEmail)
        val ownerRepo = AermRepository(firestore, auth)
        bootstrapOwnerWithTeams(ownerRepo, listOf("Investigation", "Media"))

        // Provision Team Head, a SECOND Team Head in the SAME team, Leader, and Member in Investigation
        val headSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "HED-$suffix", "investigation", "Investigation",
                MemberRole.TEAM_HEAD, "Investigation Head", false, head1Email
            ).getOrThrow()
        }
        // Multiple Team Heads in the same team MUST now succeed!
        val secondHeadSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "HED2-$suffix", "investigation", "Investigation",
                MemberRole.TEAM_HEAD, "Co-Head Investigation", false, head2Email
            ).getOrThrow()
        }

        val leaderSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "LDR-$suffix", "investigation", "Investigation",
                MemberRole.LEADER, "Squad Lead", false, leaderEmail
            ).getOrThrow()
        }
        val memSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "MEM-$suffix", "investigation", "Investigation",
                MemberRole.MEMBER, "Investigator", false, memEmail
            ).getOrThrow()
        }

        // Complete registrations (including both Team Heads in Investigation)
        val headUid = signInTestUser(head1Email)
        val headRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { headRepo.ensureUserAccount(head1Email, "Head One").getOrThrow() }
        val headMem = withTimeout(TIMEOUT_MS) {
            headRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, headSlot, "Head One", head1Email, "9000000001", "", "", "HeadPass!1"
            ).getOrThrow()
        }

        val head2Uid = signInTestUser(head2Email)
        val head2Repo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { head2Repo.ensureUserAccount(head2Email, "Head Two").getOrThrow() }
        val head2Mem = withTimeout(TIMEOUT_MS) {
            head2Repo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, secondHeadSlot, "Head Two", head2Email, "9000000004", "", "", "HeadPass!2"
            ).getOrThrow()
        }
        assertEquals(MemberRole.TEAM_HEAD.key, head2Mem.role)

        val leaderUid = signInTestUser(leaderEmail)
        val leaderRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { leaderRepo.ensureUserAccount(leaderEmail, "Leader One").getOrThrow() }
        val leaderMem = withTimeout(TIMEOUT_MS) {
            leaderRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, leaderSlot, "Leader One", leaderEmail, "9000000002", "", "", "LeaderPass!1"
            ).getOrThrow()
        }

        val memUid = signInTestUser(memEmail)
        val memRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { memRepo.ensureUserAccount(memEmail, "Member One").getOrThrow() }
        val memMem = withTimeout(TIMEOUT_MS) {
            memRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, memSlot, "Member One", memEmail, "9000000003", "", "", "MemberPass!1"
            ).getOrThrow()
        }

        // Owner adds existing member memUid to Media team, promotes memUid to a 3rd Team Head in Investigation & Media, and adds head2Uid to Media too!
        signInTestUser(ownerEmail)
        withTimeout(TIMEOUT_MS) {
            ownerRepo.addExistingMemberToTeam(WorkspaceId.AERM_MAIN.id, memUid, "media").getOrThrow()
        }
        val multiTeamMem = withTimeout(TIMEOUT_MS) {
            ownerRepo.getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, memUid).getOrThrow()
        }
        assertEquals(listOf("investigation", "media"), multiTeamMem!!.allTeamIds())
        withTimeout(TIMEOUT_MS) {
            ownerRepo.promoteMemberRole(WorkspaceId.AERM_MAIN.id, memUid, MemberRole.TEAM_HEAD, false).getOrThrow()
        }
        withTimeout(TIMEOUT_MS) {
            ownerRepo.addExistingMemberToTeam(WorkspaceId.AERM_MAIN.id, head2Uid, "media").getOrThrow()
        }
        // Revert memUid back to Member so rest of test flow matches member permissions
        withTimeout(TIMEOUT_MS) {
            ownerRepo.promoteMemberRole(WorkspaceId.AERM_MAIN.id, memUid, MemberRole.MEMBER, false).getOrThrow()
        }

        // Team Leader submits a Meeting Request -> Investigation Team Head approves -> Meeting appears!
        signInTestUser(leaderEmail)
        val mReqId = withTimeout(TIMEOUT_MS) {
            leaderRepo.submitMeetingRequest(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                teamId = "investigation",
                teamName = "Investigation",
                subject = "Case Review",
                description = "Review open leads",
                platform = MeetingPlatform.GOOGLE_MEET,
                meetingLink = "https://meet.google.com/abc-defg-hij",
                scheduledAtEpochMs = System.currentTimeMillis() + 86_400_000L,
                requestedByName = "Leader One",
                approvers = listOf(headMem)
            ).getOrThrow()
        }
        assertTrue(mReqId.isNotBlank())

        signInTestUser(head1Email)
        val headReqs = withTimeout(FLOW_TIMEOUT_MS) {
            headRepo.observeMeetingRequests(
                WorkspaceId.AERM_MAIN.id, headUid, MemberRole.TEAM_HEAD, headMem.allTeamIds()
            ).first { list -> list.any { it.id == mReqId } }
        }
        val approvedMeetId = withTimeout(TIMEOUT_MS) {
            headRepo.resolveMeetingRequest(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                request = headReqs.first { it.id == mReqId },
                approve = true,
                reviewerName = "Head One",
                recipients = listOf(leaderMem, multiTeamMem),
                workspaceAdminUids = listOf(ownerUid)
            ).getOrThrow()
        }
        assertNotNull(approvedMeetId)

        // Approved meeting syncs in real time to member device
        signInTestUser(memEmail)
        val syncedMeetings = withTimeout(FLOW_TIMEOUT_MS) {
            memRepo.observeMeetings(
                WorkspaceId.AERM_MAIN.id, memUid, isAdminOrOwner = false, teamIds = multiTeamMem.allTeamIds()
            ).first { list -> list.any { it.id == approvedMeetId } }
        }
        assertTrue(syncedMeetings.any { it.id == approvedMeetId })

        // Owner can remove member from one team, then delete all teams down to 0
        signInTestUser(ownerEmail)
        withTimeout(TIMEOUT_MS) {
            ownerRepo.removeMemberFromTeam(WorkspaceId.AERM_MAIN.id, memUid, "media").getOrThrow()
        }
        val afterTeamRemove = withTimeout(TIMEOUT_MS) {
            ownerRepo.getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, memUid).getOrThrow()
        }
        assertEquals(listOf("investigation"), afterTeamRemove!!.allTeamIds())

        withTimeout(TIMEOUT_MS) { ownerRepo.deleteTeamFromWorkspace(WorkspaceId.AERM_MAIN.id, "media").getOrThrow() }
        withTimeout(TIMEOUT_MS) { ownerRepo.deleteTeamFromWorkspace(WorkspaceId.AERM_MAIN.id, "investigation").getOrThrow() }
        val emptyMeta = withTimeout(FLOW_TIMEOUT_MS) {
            ownerRepo.observeWorkspaceMeta(WorkspaceId.AERM_MAIN.id).first { it != null && it.teams().isEmpty() }
        }
        assertTrue(emptyMeta!!.teams().isEmpty())
    }

    @Test
    fun fiveTierMatrix_coreRestrictions_alertsDeletion_andInlineAttachment() = runBlocking {
        clearEmulatorDatabase()
        val suffix = UUID.randomUUID().toString().take(6)
        val coreEmail = "core_$suffix@aerm.org"
        val headEmail = "head_$suffix@aerm.org"
        val leaderEmail = "leader_$suffix@aerm.org"
        val memberEmail = "member_$suffix@aerm.org"

        val ownerUid = signInTestUser(ownerEmail)
        val ownerRepo = AermRepository(firestore, auth)
        bootstrapOwnerWithTeams(ownerRepo, listOf("Investigation", "Media"))

        val coreSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "COR-$suffix", "investigation", "Investigation",
                MemberRole.CORE, "Core Coordinator", false, coreEmail
            ).getOrThrow()
        }
        val headSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "HED-$suffix", "investigation", "Investigation",
                MemberRole.TEAM_HEAD, "Investigation Head", false, headEmail
            ).getOrThrow()
        }
        val leaderSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "LDR-$suffix", "investigation", "Investigation",
                MemberRole.LEADER, "Squad Lead", false, leaderEmail
            ).getOrThrow()
        }
        val memSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "MEM-$suffix", "investigation", "Investigation",
                MemberRole.MEMBER, "Investigator", false, memberEmail
            ).getOrThrow()
        }

        val coreUid = signInTestUser(coreEmail)
        val coreRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { coreRepo.ensureUserAccount(coreEmail, "Core User").getOrThrow() }
        val coreMem = withTimeout(TIMEOUT_MS) {
            coreRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, coreSlot, "Core User", coreEmail, "9000000001", "", "", "CorePass!1"
            ).getOrThrow()
        }

        val headUid = signInTestUser(headEmail)
        val headRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { headRepo.ensureUserAccount(headEmail, "Head User").getOrThrow() }
        val headMem = withTimeout(TIMEOUT_MS) {
            headRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, headSlot, "Head User", headEmail, "9000000002", "", "", "HeadPass!1"
            ).getOrThrow()
        }

        val leaderUid = signInTestUser(leaderEmail)
        val leaderRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { leaderRepo.ensureUserAccount(leaderEmail, "Leader User").getOrThrow() }
        val leaderMem = withTimeout(TIMEOUT_MS) {
            leaderRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, leaderSlot, "Leader User", leaderEmail, "9000000003", "", "", "LeaderPass!1"
            ).getOrThrow()
        }

        val memberUid = signInTestUser(memberEmail)
        val memberRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { memberRepo.ensureUserAccount(memberEmail, "Member User").getOrThrow() }
        val memMem = withTimeout(TIMEOUT_MS) {
            memberRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, memSlot, "Member User", memberEmail, "9000000004", "", "", "MemPass!1"
            ).getOrThrow()
        }

        // Core blocked from creating Core/Admin slots, allowed to create Leader slot
        signInTestUser(coreEmail)
        assertTrue(
            withTimeout(TIMEOUT_MS) {
                coreRepo.createMemberSlot(
                    WorkspaceId.AERM_MAIN.id, "BADCOR-$suffix", "investigation", "Investigation",
                    MemberRole.CORE, "Sneaky Core", false, "badcor@aerm.org"
                )
            }.isFailure
        )
        assertTrue(
            withTimeout(TIMEOUT_MS) {
                coreRepo.createMemberSlot(
                    WorkspaceId.AERM_MAIN.id, "CLD-$suffix", "media", "Media",
                    MemberRole.LEADER, "Media Lead", false, "medialead@aerm.org"
                )
            }.isSuccess
        )

        // Head cannot self-promote to Admin
        signInTestUser(headEmail)
        assertTrue(
            withTimeout(TIMEOUT_MS) {
                headRepo.promoteMemberRole(WorkspaceId.AERM_MAIN.id, headUid, MemberRole.ADMIN, false)
            }.isFailure
        )

        // Leader creates task & updates assignees -> Member sees alert with Assignee name and clears notifications
        signInTestUser(leaderEmail)
        val taskId = withTimeout(TIMEOUT_MS) {
            leaderRepo.createTask(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                title = "Audit Paper $suffix",
                description = "Verify references",
                teamId = "investigation",
                teamName = "Investigation",
                assigneeUids = listOf(memberUid),
                assigneeNames = listOf("Member User"),
                allowedViewerUids = listOf(ownerUid, coreUid, headUid, leaderUid, memberUid),
                deadlineEpochMs = System.currentTimeMillis() + 86_400_000L,
                requiredHours = 4L,
                checkpointTitles = listOf("Draft", "Submit"),
                createdByName = "Leader User",
                notifyTeamMembers = listOf(memMem, leaderMem)
            ).getOrThrow()
        }
        assertTrue(taskId.isNotBlank())

        // Announcements & Attendance
        signInTestUser(coreEmail)
        withTimeout(TIMEOUT_MS) {
            coreRepo.createAnnouncement(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                title = "All Hands Friday",
                body = "Join at 5 PM",
                scope = "all_teams",
                targetTeamId = "all",
                targetTeamName = "All Teams",
                authorName = "Core User",
                authorRole = MemberRole.CORE,
                recipients = listOf(coreMem, headMem, leaderMem, memMem)
            ).getOrThrow()
        }

        signInTestUser(leaderEmail)
        val leaderAnnouncements = withTimeout(FLOW_TIMEOUT_MS) {
            leaderRepo.observeAnnouncements(WorkspaceId.AERM_MAIN.id, leaderUid, MemberRole.LEADER, leaderMem.allTeamIds()).first()
        }
        assertTrue(leaderAnnouncements.isEmpty())

        signInTestUser(memberEmail)
        withTimeout(TIMEOUT_MS) {
            memberRepo.markAttendance(
                WorkspaceId.AERM_MAIN.id, memberUid, "Member User", "investigation", "Investigation",
                "2026-11-16", AttendanceStatus.REMOTE, "Field remote", "Member User"
            ).getOrThrow()
        }
        val myAtt = withTimeout(FLOW_TIMEOUT_MS) {
            memberRepo.observeAttendance(WorkspaceId.AERM_MAIN.id, memberUid, MemberRole.MEMBER, memMem.allTeamIds())
                .first { it.isNotEmpty() }
        }
        assertEquals(AttendanceStatus.REMOTE.key, myAtt.first().status)

        // Live Stream inline attachment upload/download
        val postId = withTimeout(TIMEOUT_MS) {
            memberRepo.publishFeedPostWithInlineAttachment(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                authorName = "Member User",
                teamId = "investigation",
                teamName = "Investigation",
                caption = "Field brief",
                linkedTaskId = taskId,
                fileName = "brief.txt",
                mimeType = "text/plain",
                sizeBytes = 12L,
                dataBase64 = "SGVsbG8gQUVSTSE=",
                storageOwnerEmail = memberEmail,
                workspaceMemberUids = listOf(ownerUid, memberUid)
            ).getOrThrow()
        }
        val attachment = withTimeout(TIMEOUT_MS) {
            memberRepo.getInlineAttachment(WorkspaceId.AERM_MAIN.id, postId).getOrThrow()
        }
        assertNotNull(attachment)
        assertEquals("brief.txt", attachment!!.fileName)

        val memNotifs = withTimeout(FLOW_TIMEOUT_MS) {
            memberRepo.observeNotifications(WorkspaceId.AERM_MAIN.id, memberUid)
                .first { list -> list.any { it.referenceId == taskId } }
        }
        assertTrue(memNotifs.first { it.referenceId == taskId }.body.contains("Assigned to: Member User"))

        withTimeout(TIMEOUT_MS) {
            memberRepo.clearNotifications(WorkspaceId.AERM_MAIN.id, memNotifs.map { it.id }).getOrThrow()
        }
        val afterClear = withTimeout(FLOW_TIMEOUT_MS) {
            memberRepo.observeNotifications(WorkspaceId.AERM_MAIN.id, memberUid).first { it.isEmpty() }
        }
        assertTrue(afterClear.isEmpty())
        assertFalse(memSlot.assignedEmail.isNullOrBlank())
    }

    @Test
    fun adminEditCapabilities_profileUpdate_andTeamRename_workEndToEnd() = runBlocking {
        clearEmulatorDatabase()
        val suffix = UUID.randomUUID().toString().take(6)
        val memEmail = "editmem_$suffix@aerm.org"
        val ownerUid = signInTestUser(ownerEmail)
        val ownerRepo = AermRepository(firestore, auth)
        bootstrapOwnerWithTeams(ownerRepo, listOf("Investigation", "Media"))

        val oldSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "OLD-$suffix", "investigation", "Investigation",
                MemberRole.MEMBER, "Investigator", false, memEmail
            ).getOrThrow()
        }
        val pendingSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "PND-$suffix", "media", "Media",
                MemberRole.MEMBER, "Junior Editor", false, "pending_$suffix@aerm.org"
            ).getOrThrow()
        }

        // Update pending invite slot with ID migration & role update
        withTimeout(TIMEOUT_MS) {
            ownerRepo.updateMemberSlot(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                oldNormalizedId = pendingSlot.memberIdNormalized,
                newRawMemberId = "PND2-$suffix",
                teamId = "investigation",
                role = MemberRole.LEADER,
                designation = "Lead Analyst",
                isTechMember = false,
                assignedEmail = "pending2_$suffix@aerm.org"
            ).getOrThrow()
        }
        val migratedSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.lookupMemberSlot(WorkspaceId.AERM_MAIN.id, "PND2-$suffix").getOrThrow()
        }
        assertNotNull(migratedSlot)
        assertEquals("leader", migratedSlot!!.role)
        assertEquals("Lead Analyst", migratedSlot.designation)

        // Member registers and edits their own profile (empty phone, photoBase64)
        val memUid = signInTestUser(memEmail)
        val memRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { memRepo.ensureUserAccount(memEmail, "Edit Member").getOrThrow() }
        val mem = withTimeout(TIMEOUT_MS) {
            memRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, oldSlot, "Edit Member", memEmail, "9123456789", "", "", "EditPass#1"
            ).getOrThrow()
        }
        withTimeout(TIMEOUT_MS) {
            memRepo.updateMyProfile(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                fullName = "Edit Member Updated",
                phoneNumber = "",
                aadhaarNumber = "123456789012",
                photoBase64 = "ZmFrZV9wbmdfaGVhZGVy"
            ).getOrThrow()
        }
        val updatedProfileMem = withTimeout(TIMEOUT_MS) {
            memRepo.getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, memUid).getOrThrow()
        }
        assertEquals("Edit Member Updated", updatedProfileMem!!.displayName)
        assertEquals("ZmFrZV9wbmdfaGVhZGVy", updatedProfileMem.photoBase64)

        // Owner renames Investigation -> Research Ops & edits member (ID migration + promotion + multi-team)
        signInTestUser(ownerEmail)
        withTimeout(TIMEOUT_MS) {
            ownerRepo.renameTeamInWorkspace(WorkspaceId.AERM_MAIN.id, "investigation", "Research Ops").getOrThrow()
        }
        withTimeout(TIMEOUT_MS) {
            ownerRepo.updateMemberByAdmin(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                targetUid = memUid,
                displayName = "Edit Member Promoted",
                rawMemberId = "NEW-$suffix",
                designation = "Operations Head",
                role = MemberRole.TEAM_HEAD,
                isTechMember = false,
                teamIds = listOf("investigation", "media")
            ).getOrThrow()
        }
        val editedMem = withTimeout(TIMEOUT_MS) {
            ownerRepo.getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, memUid).getOrThrow()
        }
        assertEquals("NEW-${suffix.uppercase()}", editedMem!!.memberIdNormalized)
        assertEquals("team_head", editedMem.role)
        assertEquals(listOf("investigation", "media"), editedMem.allTeamIds())

        // Create & Edit Task, Meeting, FeedPost, Announcement
        val taskId = withTimeout(TIMEOUT_MS) {
            ownerRepo.createTask(
                WorkspaceId.AERM_MAIN.id, "Draft Task", "Desc", "investigation", "Research Ops",
                listOf(memUid), listOf(editedMem.displayName), listOf(ownerUid, memUid),
                System.currentTimeMillis() + 86_400_000L, 4L, listOf("Step 1"), "Tanuj Kumar", listOf(editedMem)
            ).getOrThrow()
        }
        val createdTask = withTimeout(FLOW_TIMEOUT_MS) {
            ownerRepo.observeTasks(WorkspaceId.AERM_MAIN.id, ownerUid, isAdminOrOwner = true)
                .first { list -> list.any { it.id == taskId } }
                .first { it.id == taskId }
        }
        withTimeout(TIMEOUT_MS) {
            ownerRepo.updateTask(
                WorkspaceId.AERM_MAIN.id, createdTask, "Renamed Task", "New Desc", "media", "Media",
                listOf(memUid), listOf(editedMem.displayName), listOf(ownerUid, memUid),
                System.currentTimeMillis() + 172_800_000L, 6L, listOf("Step 1", "Step 2")
            ).getOrThrow()
        }

        val postId = withTimeout(TIMEOUT_MS) {
            ownerRepo.publishFeedPost(
                WorkspaceId.AERM_MAIN.id, "Tanuj Kumar", "investigation", "Research Ops",
                "Initial post", taskId, "brief.pdf", "application/pdf", 10L, "id1", "https://drive.google.com",
                ownerEmail, listOf(ownerUid, memUid)
            ).getOrThrow()
        }
        withTimeout(TIMEOUT_MS) {
            ownerRepo.updateFeedPost(WorkspaceId.AERM_MAIN.id, postId, "Edited post caption", null).getOrThrow()
        }

        val meetId = withTimeout(TIMEOUT_MS) {
            ownerRepo.scheduleMeeting(
                WorkspaceId.AERM_MAIN.id, "Old Meet", "Desc", MeetingPlatform.GOOGLE_MEET,
                "https://meet.google.com/abc-defg-hij", System.currentTimeMillis() + 86_400_000L,
                "Tanuj Kumar", "all_teams", "all", "All Teams", listOf(editedMem), listOf(ownerUid)
            ).getOrThrow()
        }
        withTimeout(TIMEOUT_MS) {
            ownerRepo.updateMeeting(
                WorkspaceId.AERM_MAIN.id, meetId, "Updated Meet", "New Agenda", MeetingPlatform.ZOOM,
                "https://zoom.us/j/123456", System.currentTimeMillis() + 90_000_000L,
                "specific_team", "media", "Media", listOf(editedMem), listOf(ownerUid)
            ).getOrThrow()
        }

        val annId = withTimeout(TIMEOUT_MS) {
            ownerRepo.createAnnouncement(
                WorkspaceId.AERM_MAIN.id, "Old Ann", "Old Body", "all_teams", "all", "All Teams",
                "Tanuj Kumar", MemberRole.OWNER, listOf(editedMem)
            ).getOrThrow()
        }
        withTimeout(TIMEOUT_MS) {
            ownerRepo.updateAnnouncement(
                WorkspaceId.AERM_MAIN.id, annId, "Updated Ann", "Updated Body",
                "specific_team", "investigation", "Research Ops"
            ).getOrThrow()
        }
        assertNotNull(mem)
    }

    @Test
    fun memberSlotAutoDiscovery_andFlexibleIdLookup_workAcrossFormats() = runBlocking {
        clearEmulatorDatabase()
        val suffix = UUID.randomUUID().toString().take(4).uppercase()
        val inviteEmail = "discover_${suffix.lowercase()}@aerm.org"
        val otherEmail = "stranger_${suffix.lowercase()}@aerm.org"

        signInTestUser(ownerEmail)
        val ownerRepo = AermRepository(firestore, auth)
        bootstrapOwnerWithTeams(ownerRepo, listOf("Investigation"))

        val createdSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                rawMemberId = "AERM-$suffix",
                teamId = "investigation",
                teamName = "Investigation",
                role = MemberRole.MEMBER,
                designation = "Field Analyst",
                isTechMember = false,
                assignedEmail = inviteEmail
            ).getOrThrow()
        }
        assertEquals("AERM-$suffix", createdSlot.memberIdNormalized)

        // Invited user discovers slot automatically by email and flexible ID formatting
        val inviteUid = signInTestUser(inviteEmail)
        val inviteRepo = AermRepository(firestore, auth)
        val discovered = withTimeout(TIMEOUT_MS) {
            inviteRepo.findMemberSlotsForUser(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                email = inviteEmail.uppercase(),
                uid = inviteUid
            ).getOrThrow()
        }
        assertEquals(1, discovered.size)
        assertEquals("AERM-$suffix", discovered.first().memberIdNormalized)

        // Flexible lookup tolerates space, underscore, lowercase
        val viaSpace = withTimeout(TIMEOUT_MS) {
            inviteRepo.lookupMemberSlotFlexible(WorkspaceId.AERM_MAIN.id, "aerm $suffix").getOrThrow()
        }
        val viaUnderscore = withTimeout(TIMEOUT_MS) {
            inviteRepo.lookupMemberSlotFlexible(WorkspaceId.AERM_MAIN.id, "aerm_$suffix").getOrThrow()
        }
        assertNotNull(viaSpace)
        assertNotNull(viaUnderscore)
        assertEquals("AERM-$suffix", viaSpace!!.memberIdNormalized)
        assertEquals("AERM-$suffix", viaUnderscore!!.memberIdNormalized)

        // Unrelated user discovers zero slots for their email
        val otherUid = signInTestUser(otherEmail)
        val otherRepo = AermRepository(firestore, auth)
        val otherDiscovered = withTimeout(TIMEOUT_MS) {
            otherRepo.findMemberSlotsForUser(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                email = otherEmail,
                uid = otherUid
            ).getOrThrow()
        }
        assertTrue(otherDiscovered.isEmpty())
    }

    @Test
    fun legacyUserAccount_completeRegistration_andProfileEditing_succeedWithoutPermissionDenied() = runBlocking {
        clearEmulatorDatabase()
        val suffix = UUID.randomUUID().toString().take(5).uppercase()
        val newMemberEmail = "newmember_${suffix.lowercase()}@aerm.org"

        signInTestUser(ownerEmail)
        val ownerRepo = AermRepository(firestore, auth)
        bootstrapOwnerWithTeams(ownerRepo, listOf("Investigation"))

        val slot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                rawMemberId = "AERM-$suffix",
                teamId = "investigation",
                teamName = "Investigation",
                role = MemberRole.MEMBER,
                designation = "Research Analyst",
                isTechMember = false,
                assignedEmail = newMemberEmail
            ).getOrThrow()
        }

        // New member signs in and completes registration + edits all personal details
        val uid = signInTestUser(newMemberEmail)
        val memberRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { memberRepo.ensureUserAccount(newMemberEmail, "Ananya").getOrThrow() }

        val registered = withTimeout(TIMEOUT_MS) {
            memberRepo.completeMemberRegistration(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                slot = slot,
                fullName = "Ananya Verma",
                email = newMemberEmail,
                phoneNumber = "9876543210",
                aadhaarNumber = "123456789012",
                password = "MyNewPass#1"
            ).getOrThrow()
        }
        assertEquals("Research Analyst", registered.designation)
        assertEquals("Ananya Verma", registered.displayName)

        // Update all editable personal details (name, phone, aadhaar, photo, password)
        withTimeout(TIMEOUT_MS) {
            memberRepo.updateMyProfile(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                fullName = "Ananya V. Sharma",
                phoneNumber = "9123456780",
                aadhaarNumber = "998877665544",
                photoBase64 = "iVBORw0KGgo="
            ).getOrThrow()
        }
        withTimeout(TIMEOUT_MS) {
            memberRepo.updateWorkspacePasscode(uid, "UpdatedPass#2").getOrThrow()
        }

        val updatedMem = withTimeout(TIMEOUT_MS) {
            memberRepo.getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, uid).getOrThrow()
        }
        val updatedPii = withTimeout(TIMEOUT_MS) {
            memberRepo.getMemberPrivatePii(WorkspaceId.AERM_MAIN.id, uid).getOrThrow()
        }
        assertNotNull(updatedMem)
        assertNotNull(updatedPii)
        assertEquals("Ananya V. Sharma", updatedMem!!.displayName)
        assertEquals("iVBORw0KGgo=", updatedMem.photoBase64)
        // Designation remains strictly locked to the Admin-assigned value
        assertEquals("Research Analyst", updatedMem.designation)
        assertEquals("Research Analyst", updatedPii!!.designation)
        assertEquals("9123456780", updatedPii.phoneNumber)
        assertEquals("998877665544", updatedPii.aadhaarNumber)
        assertTrue(withTimeout(TIMEOUT_MS) { memberRepo.verifyWorkspacePasscode(uid, "UpdatedPass#2").getOrThrow() })
    }

    @Test
    fun techMemberBooleanDeserialization_andPostLoginMemberListeners_workWithoutPermissionDenied() = runBlocking {
        clearEmulatorDatabase()
        val suffix = UUID.randomUUID().toString().take(5).uppercase()
        val techEmail = "techreg_${suffix.lowercase()}@aerm.org"

        val ownerUid = signInTestUser(ownerEmail)
        val ownerRepo = AermRepository(firestore, auth)
        bootstrapOwnerWithTeams(ownerRepo, listOf("Investigation", "Media"))

        // Verify UserAccount.isGlobalOwner deserializes cleanly as true via @PropertyName
        val ownerAcc = withTimeout(TIMEOUT_MS) { ownerRepo.getUserAccount(ownerUid).getOrThrow() }
        assertNotNull(ownerAcc)
        assertTrue("Expected Owner UserAccount.isGlobalOwner to be true", ownerAcc!!.isGlobalOwner)

        // Create a Tech Member invite slot (isTechMember = true)
        val techSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                rawMemberId = "TECH-$suffix",
                teamId = "investigation",
                teamName = "Investigation",
                role = MemberRole.MEMBER,
                designation = "Platform Engineer",
                isTechMember = true,
                assignedEmail = techEmail
            ).getOrThrow()
        }
        assertTrue("Expected MemberSlot.isTechMember to deserialize as true", techSlot.isTechMember)

        // New Tech Member registers using the slot (previously failed with PERMISSION_DENIED!)
        val techUid = signInTestUser(techEmail)
        val techRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { techRepo.ensureUserAccount(techEmail, "Dev Engineer").getOrThrow() }
        val techMem = withTimeout(TIMEOUT_MS) {
            techRepo.completeMemberRegistration(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                slot = techSlot,
                fullName = "Dev Engineer",
                email = techEmail,
                phoneNumber = "9876543210",
                aadhaarNumber = "123456789012",
                password = "TechPass#1"
            ).getOrThrow()
        }
        assertTrue("Expected WorkspaceMembership.isTechMember to deserialize as true", techMem.isTechMember)

        // Owner creates a task so member gets an unread notification
        signInTestUser(ownerEmail)
        val taskId = withTimeout(TIMEOUT_MS) {
            ownerRepo.createTask(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                title = "Tech Audit $suffix",
                description = "Verify post-login dashboard",
                teamId = "investigation",
                teamName = "Investigation",
                assigneeUids = listOf(techUid),
                assigneeNames = listOf("Dev Engineer"),
                allowedViewerUids = listOf(ownerUid, techUid),
                deadlineEpochMs = System.currentTimeMillis() + 86_400_000L,
                requiredHours = 3L,
                checkpointTitles = listOf("Check 1"),
                createdByName = "Tanuj Kumar",
                notifyTeamMembers = listOf(techMem)
            ).getOrThrow()
        }

        // Switch back to new member and verify EVERY post-login workspace listener + markNotificationRead
        signInTestUser(techEmail)
        val wsMeta = withTimeout(FLOW_TIMEOUT_MS) {
            techRepo.observeWorkspaceMeta(WorkspaceId.AERM_MAIN.id).first { it != null }
        }
        assertNotNull(wsMeta)
        val allMembers = withTimeout(FLOW_TIMEOUT_MS) {
            techRepo.observeWorkspaceMemberships(WorkspaceId.AERM_MAIN.id, techUid).first { it.isNotEmpty() }
        }
        assertTrue(allMembers.any { it.uid == techUid })
        val ownSlots = withTimeout(FLOW_TIMEOUT_MS) {
            techRepo.observeMemberSlots(WorkspaceId.AERM_MAIN.id, techUid, isAdminOrOwner = false).first { it.isNotEmpty() }
        }
        assertTrue(ownSlots.any { it.memberIdNormalized == "TECH-$suffix" && it.isTechMember })
        val tasks = withTimeout(FLOW_TIMEOUT_MS) {
            techRepo.observeTasks(WorkspaceId.AERM_MAIN.id, techUid, isAdminOrOwner = false, teamIds = techMem.allTeamIds())
                .first { list -> list.any { it.id == taskId } }
        }
        assertTrue(tasks.any { it.id == taskId })
        withTimeout(FLOW_TIMEOUT_MS) { techRepo.observeFeedPosts(WorkspaceId.AERM_MAIN.id, techUid).first() }
        withTimeout(FLOW_TIMEOUT_MS) {
            techRepo.observeMeetings(WorkspaceId.AERM_MAIN.id, techUid, isAdminOrOwner = false, teamIds = techMem.allTeamIds()).first()
        }
        withTimeout(FLOW_TIMEOUT_MS) {
            techRepo.observeMeetingRequests(WorkspaceId.AERM_MAIN.id, techUid, MemberRole.MEMBER, techMem.allTeamIds()).first()
        }
        withTimeout(FLOW_TIMEOUT_MS) {
            techRepo.observeAnnouncements(WorkspaceId.AERM_MAIN.id, techUid, MemberRole.MEMBER, techMem.allTeamIds()).first()
        }
        withTimeout(FLOW_TIMEOUT_MS) {
            techRepo.observeAttendance(WorkspaceId.AERM_MAIN.id, techUid, MemberRole.MEMBER, techMem.allTeamIds()).first()
        }
        withTimeout(FLOW_TIMEOUT_MS) { techRepo.observeDepartmentInfos(WorkspaceId.AERM_MAIN.id, techUid).first() }
        withTimeout(FLOW_TIMEOUT_MS) { techRepo.observeEmailOutbox(techUid).first() }

        // Verify WorkspaceNotification.isRead transitions false -> true and deserializes cleanly via @PropertyName
        val notifsBefore = withTimeout(FLOW_TIMEOUT_MS) {
            techRepo.observeNotifications(WorkspaceId.AERM_MAIN.id, techUid).first { list -> list.any { it.referenceId == taskId } }
        }
        val targetNotif = notifsBefore.first { it.referenceId == taskId }
        assertFalse(targetNotif.isRead)
        withTimeout(TIMEOUT_MS) {
            techRepo.markNotificationRead(WorkspaceId.AERM_MAIN.id, targetNotif.id).getOrThrow()
        }
        val notifsAfter = withTimeout(FLOW_TIMEOUT_MS) {
            techRepo.observeNotifications(WorkspaceId.AERM_MAIN.id, techUid)
                .first { list -> list.firstOrNull { it.id == targetNotif.id }?.isRead == true }
        }
        assertTrue(notifsAfter.first { it.id == targetNotif.id }.isRead)
    }

    @Test
    fun directoryDesignationAndAdminPromotion_hierarchyDenial_andLeaveApprovalWorkflow_workEndToEnd() = runBlocking {
        clearEmulatorDatabase()
        val suffix = UUID.randomUUID().toString().take(5).uppercase()
        val adminEmail = "adm_${suffix.lowercase()}@aerm.org"
        val memberEmail = "mem_${suffix.lowercase()}@aerm.org"
        val peerEmail = "peer_${suffix.lowercase()}@aerm.org"

        val ownerUid = signInTestUser(ownerEmail)
        val ownerRepo = AermRepository(firestore, auth)
        bootstrapOwnerWithTeams(ownerRepo, listOf("Investigation", "Media"))

        // Create Admin, Member, and Peer slots
        val adminSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "ADM-$suffix", "investigation", "Investigation",
                MemberRole.ADMIN, "Ops Admin", false, adminEmail
            ).getOrThrow()
        }
        val memSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "MEM-$suffix", "investigation", "Investigation",
                MemberRole.MEMBER, "Analyst", false, memberEmail
            ).getOrThrow()
        }
        val peerSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "PER-$suffix", "media", "Media",
                MemberRole.MEMBER, "Editor", false, peerEmail
            ).getOrThrow()
        }

        // Complete registrations
        val adminUid = signInTestUser(adminEmail)
        val adminRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { adminRepo.ensureUserAccount(adminEmail, "Admin One").getOrThrow() }
        withTimeout(TIMEOUT_MS) {
            adminRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, adminSlot, "Admin One", adminEmail, "9000000011", "", "", "AdmPass#1"
            ).getOrThrow()
        }

        val memberUid = signInTestUser(memberEmail)
        val memberRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { memberRepo.ensureUserAccount(memberEmail, "Member Leave").getOrThrow() }
        withTimeout(TIMEOUT_MS) {
            memberRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, memSlot, "Member Leave", memberEmail, "9000000012", "", "", "MemPass#1"
            ).getOrThrow()
        }

        val peerUid = signInTestUser(peerEmail)
        val peerRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { peerRepo.ensureUserAccount(peerEmail, "Peer Viewer").getOrThrow() }
        withTimeout(TIMEOUT_MS) {
            peerRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, peerSlot, "Peer Viewer", peerEmail, "9000000013", "", "", "PeerPass#1"
            ).getOrThrow()
        }

        // 1. Lower hierarchy (regular Member) attempting to edit Peer gets Access Denied
        signInTestUser(memberEmail)
        val memberEditAttempt = withTimeout(TIMEOUT_MS) {
            memberRepo.updateMemberByAdmin(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                targetUid = peerUid,
                displayName = "Hacked",
                rawMemberId = "PER-$suffix",
                designation = "Fake Admin",
                role = MemberRole.ADMIN,
                isTechMember = false,
                teamIds = listOf("media")
            )
        }
        assertTrue("Lower hierarchy edit must fail", memberEditAttempt.isFailure)
        assertTrue(
            "Expected Access denied message, got: ${memberEditAttempt.exceptionOrNull()?.message}",
            memberEditAttempt.exceptionOrNull()?.message?.contains("Access denied", ignoreCase = true) == true
        )

        // 2. Admin CAN change Peer's designation and promote Peer to Admin, and edit own designation
        signInTestUser(adminEmail)
        withTimeout(TIMEOUT_MS) {
            adminRepo.updateMemberByAdmin(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                targetUid = peerUid,
                displayName = "Peer Viewer",
                rawMemberId = "PER-$suffix",
                designation = "Lead Media Coordinator",
                role = MemberRole.ADMIN,
                isTechMember = false,
                teamIds = listOf("media")
            ).getOrThrow()
        }
        val promotedPeer = withTimeout(TIMEOUT_MS) {
            adminRepo.getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, peerUid).getOrThrow()
        }
        assertEquals("Lead Media Coordinator", promotedPeer!!.designation)
        assertEquals(MemberRole.ADMIN.key, promotedPeer.role)

        // Admin CAN update Owner's designation, and Owner's role stays strictly locked as OWNER (even if a non-owner role is passed)
        withTimeout(TIMEOUT_MS) {
            adminRepo.updateMemberByAdmin(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                targetUid = ownerUid,
                displayName = "Tanuj Kumar",
                rawMemberId = "AERM-OWN01",
                designation = "Founder & Director",
                role = MemberRole.MEMBER,
                isTechMember = false,
                teamIds = emptyList()
            ).getOrThrow()
        }
        val ownerAfterAdminEdit = withTimeout(TIMEOUT_MS) {
            adminRepo.getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, ownerUid).getOrThrow()
        }
        assertEquals("Founder & Director", ownerAfterAdminEdit!!.designation)
        assertEquals(MemberRole.OWNER.key, ownerAfterAdminEdit.role)

        // Admin CAN inspect another member's private PII (email, phone, Aadhaar) for Directory Details sheet
        val adminInspectedPii = withTimeout(TIMEOUT_MS) {
            adminRepo.getMemberPrivatePii(WorkspaceId.AERM_MAIN.id, memberUid).getOrThrow()
        }
        assertTrue("Admin must be able to view member PII", adminInspectedPii != null)
        assertEquals("9000000012", adminInspectedPii!!.phoneNumber)

        // 3. Owner CAN edit own designation, run auto-heal safely, and demote Peer back to Member with updated designation
        signInTestUser(ownerEmail)
        withTimeout(TIMEOUT_MS) {
            ownerRepo.ensureOwnerMembershipRoleSynced(WorkspaceId.AERM_MAIN.id).getOrThrow()
        }
        withTimeout(TIMEOUT_MS) {
            ownerRepo.updateMemberByAdmin(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                targetUid = ownerUid,
                displayName = "Tanuj Kumar",
                rawMemberId = "AERM-OWN01",
                designation = "Founder & Chief Director",
                role = MemberRole.OWNER,
                isTechMember = false,
                teamIds = emptyList()
            ).getOrThrow()
        }
        withTimeout(TIMEOUT_MS) {
            ownerRepo.updateMemberByAdmin(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                targetUid = peerUid,
                displayName = "Peer Viewer",
                rawMemberId = "PER-$suffix",
                designation = "Senior Editor",
                role = MemberRole.MEMBER,
                isTechMember = false,
                teamIds = listOf("media")
            ).getOrThrow()
        }
        val ownerAfter = withTimeout(TIMEOUT_MS) {
            ownerRepo.getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, ownerUid).getOrThrow()
        }
        assertEquals("Founder & Chief Director", ownerAfter!!.designation)

        // Non-Admin (Peer, now back to Member) CANNOT inspect another member's private PII
        signInTestUser(peerEmail)
        val peerInspectAttempt = withTimeout(TIMEOUT_MS) {
            peerRepo.getMemberPrivatePii(WorkspaceId.AERM_MAIN.id, memberUid)
        }
        assertTrue("Non-admin must be denied reading another member's PII", peerInspectAttempt.isFailure)

        // Owner can also update own designation directly from Profile screen
        signInTestUser(ownerEmail)
        withTimeout(TIMEOUT_MS) {
            ownerRepo.updateMyProfile(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                fullName = "Tanuj Kumar",
                phoneNumber = "9876543210",
                aadhaarNumber = "",
                photoBase64 = null,
                designation = "Managing Director & Owner"
            ).getOrThrow()
        }
        val ownerAfterProfile = withTimeout(TIMEOUT_MS) {
            ownerRepo.getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, ownerUid).getOrThrow()
        }
        assertEquals("Managing Director & Owner", ownerAfterProfile!!.designation)

        // 4. Leave Request workflow: Member applies for leave today -> Admin & Owner receive notification -> Admin approves -> Peer sees Member as On Leave today
        val todayKey = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        signInTestUser(memberEmail)
        val leaveId = withTimeout(TIMEOUT_MS) {
            memberRepo.submitLeaveRequest(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                displayName = "Member Leave",
                teamId = "investigation",
                teamName = "Investigation",
                startDateKey = todayKey,
                endDateKey = todayKey,
                reason = "Medical appointment"
            ).getOrThrow()
        }
        assertTrue(leaveId.isNotBlank())

        // Admin receives leave_request notification & approves the leave
        signInTestUser(adminEmail)
        val adminNotifs = withTimeout(FLOW_TIMEOUT_MS) {
            adminRepo.observeNotifications(WorkspaceId.AERM_MAIN.id, adminUid)
                .first { list -> list.any { it.type == "leave_request" && it.referenceId == leaveId } }
        }
        assertTrue(adminNotifs.any { it.type == "leave_request" && it.referenceId == leaveId })

        val pendingList = withTimeout(FLOW_TIMEOUT_MS) {
            adminRepo.observeLeaveRequests(WorkspaceId.AERM_MAIN.id, adminUid, isAdminOrOwner = true)
                .first { list -> list.any { it.id == leaveId } }
        }
        val leaveReq = pendingList.first { it.id == leaveId }
        withTimeout(TIMEOUT_MS) {
            adminRepo.resolveLeaveRequest(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                request = leaveReq,
                approve = true,
                reviewerName = "Admin One"
            ).getOrThrow()
        }

        // Peer (non-admin) observes approved leaves and sees Member Leave is active today ("On Leave" badge!)
        signInTestUser(peerEmail)
        val peerLeaves = withTimeout(FLOW_TIMEOUT_MS) {
            peerRepo.observeLeaveRequests(WorkspaceId.AERM_MAIN.id, peerUid, isAdminOrOwner = false)
                .first { list -> list.any { it.id == leaveId && it.isActiveOn(todayKey) } }
        }
        assertTrue(peerLeaves.any { it.uid == memberUid && it.isActiveOn(todayKey) })
    }

    @Test
    fun maintenanceMode_restrictedExclusivelyToOwnerAndTechTeamHead() = runBlocking {
        clearEmulatorDatabase()
        val suffix = UUID.randomUUID().toString().take(5).uppercase()
        val techHeadEmail = "techhead_${suffix.lowercase()}@aerm.org"
        val techMemberEmail = "techmem_${suffix.lowercase()}@aerm.org"
        val adminEmail = "opsadmin_${suffix.lowercase()}@aerm.org"
        val otherHeadEmail = "invhead_${suffix.lowercase()}@aerm.org"

        signInTestUser(ownerEmail)
        val ownerRepo = AermRepository(firestore, auth)
        bootstrapOwnerWithTeams(ownerRepo, listOf("Tech Team", "Investigation"))

        val techHeadSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "TH-$suffix", "tech_team", "Tech Team",
                MemberRole.TEAM_HEAD, "Head of Technology", true, techHeadEmail
            ).getOrThrow()
        }
        val techMemSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "TM-$suffix", "tech_team", "Tech Team",
                MemberRole.MEMBER, "Backend Engineer", true, techMemberEmail
            ).getOrThrow()
        }
        val adminSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "AD-$suffix", "investigation", "Investigation",
                MemberRole.ADMIN, "Operations Admin", false, adminEmail
            ).getOrThrow()
        }
        val invHeadSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "IH-$suffix", "investigation", "Investigation",
                MemberRole.TEAM_HEAD, "Investigation Head", false, otherHeadEmail
            ).getOrThrow()
        }

        // Complete member registrations
        signInTestUser(techHeadEmail)
        val techHeadRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { techHeadRepo.ensureUserAccount(techHeadEmail, "Tech Head").getOrThrow() }
        val techHeadMem = withTimeout(TIMEOUT_MS) {
            techHeadRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, techHeadSlot, "Tech Head", techHeadEmail, "9000001111", "", "", "Pass#123"
            ).getOrThrow()
        }
        assertTrue(techHeadMem.isTechTeamHead())

        signInTestUser(techMemberEmail)
        val techMemRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { techMemRepo.ensureUserAccount(techMemberEmail, "Tech Member").getOrThrow() }
        val techMem = withTimeout(TIMEOUT_MS) {
            techMemRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, techMemSlot, "Tech Member", techMemberEmail, "9000002222", "", "", "Pass#123"
            ).getOrThrow()
        }
        assertFalse(techMem.isTechTeamHead())

        signInTestUser(adminEmail)
        val adminRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { adminRepo.ensureUserAccount(adminEmail, "Ops Admin").getOrThrow() }
        withTimeout(TIMEOUT_MS) {
            adminRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, adminSlot, "Ops Admin", adminEmail, "9000003333", "", "", "Pass#123"
            ).getOrThrow()
        }

        signInTestUser(otherHeadEmail)
        val otherHeadRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { otherHeadRepo.ensureUserAccount(otherHeadEmail, "Inv Head").getOrThrow() }
        val invHeadMem = withTimeout(TIMEOUT_MS) {
            otherHeadRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, invHeadSlot, "Inv Head", otherHeadEmail, "9000004444", "", "", "Pass#123"
            ).getOrThrow()
        }
        assertFalse(invHeadMem.isTechTeamHead())

        // 1. Tech Team Head SUCCEEDS
        signInTestUser(techHeadEmail)
        assertTrue(withTimeout(TIMEOUT_MS) { techHeadRepo.toggleMaintenanceMode(true, "Tech maintenance") }.isSuccess)

        // 2. Owner SUCCEEDS
        signInTestUser(ownerEmail)
        assertTrue(withTimeout(TIMEOUT_MS) { ownerRepo.toggleMaintenanceMode(false, "") }.isSuccess)

        // 3. Regular Tech Member FAILS
        signInTestUser(techMemberEmail)
        assertTrue(withTimeout(TIMEOUT_MS) { techMemRepo.toggleMaintenanceMode(true, "Denied") }.isFailure)

        // 4. Regular Admin FAILS
        signInTestUser(adminEmail)
        assertTrue(withTimeout(TIMEOUT_MS) { adminRepo.toggleMaintenanceMode(true, "Denied") }.isFailure)

        // 5. Non-Tech Team Head FAILS
        signInTestUser(otherHeadEmail)
        assertTrue(withTimeout(TIMEOUT_MS) { otherHeadRepo.toggleMaintenanceMode(true, "Denied") }.isFailure)
    }

    @Test
    fun perTeamRoleIsolation_preventsCrossTeamAuthorityLeak_endToEnd() = runBlocking {
        clearEmulatorDatabase()
        val suffix = UUID.randomUUID().toString().take(5).uppercase()
        val dualEmail = "duala_${suffix.lowercase()}@aerm.org"
        val mediaMemberEmail = "medm_${suffix.lowercase()}@aerm.org"

        val ownerUid = signInTestUser(ownerEmail)
        val ownerRepo = AermRepository(firestore, auth)
        bootstrapOwnerWithTeams(ownerRepo, listOf("Investigation", "Media", "Tech Team"))

        // Invite Person A as Team Head of Investigation, and a regular Media member
        val dualSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "DUAL-$suffix", "investigation", "Investigation",
                MemberRole.TEAM_HEAD, "Investigation Head", false, dualEmail
            ).getOrThrow()
        }
        val mediaSlot = withTimeout(TIMEOUT_MS) {
            ownerRepo.createMemberSlot(
                WorkspaceId.AERM_MAIN.id, "MED-$suffix", "media", "Media",
                MemberRole.MEMBER, "Media Editor", false, mediaMemberEmail
            ).getOrThrow()
        }

        // Complete registrations
        val dualUid = signInTestUser(dualEmail)
        val dualRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { dualRepo.ensureUserAccount(dualEmail, "Person A").getOrThrow() }
        withTimeout(TIMEOUT_MS) {
            dualRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, dualSlot, "Person A", dualEmail, "9000011111", "", "", "DualPass#1"
            ).getOrThrow()
        }

        val mediaUid = signInTestUser(mediaMemberEmail)
        val mediaRepo = AermRepository(firestore, auth)
        withTimeout(TIMEOUT_MS) { mediaRepo.ensureUserAccount(mediaMemberEmail, "Media Peer").getOrThrow() }
        withTimeout(TIMEOUT_MS) {
            mediaRepo.completeMemberRegistration(
                WorkspaceId.AERM_MAIN.id, mediaSlot, "Media Peer", mediaMemberEmail, "9000011112", "", "", "MedPass#1"
            ).getOrThrow()
        }

        // Owner adds Person A to Media as a regular MEMBER (and Tech Team as MEMBER)
        signInTestUser(ownerEmail)
        withTimeout(TIMEOUT_MS) {
            ownerRepo.addExistingMemberToTeam(WorkspaceId.AERM_MAIN.id, dualUid, "media", MemberRole.MEMBER).getOrThrow()
            ownerRepo.addExistingMemberToTeam(WorkspaceId.AERM_MAIN.id, dualUid, "tech_team", MemberRole.MEMBER).getOrThrow()
        }

        val dualMem = withTimeout(TIMEOUT_MS) {
            ownerRepo.getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, dualUid).getOrThrow()
        }!!
        assertEquals(MemberRole.TEAM_HEAD, dualMem.roleInTeam("investigation"))
        assertEquals(MemberRole.MEMBER, dualMem.roleInTeam("media"))
        assertEquals(MemberRole.MEMBER, dualMem.roleInTeam("tech_team"))
        assertTrue(dualMem.hasMixedTeamRoles())
        assertTrue(dualMem.isHeadOfTeam("investigation"))
        assertFalse(dualMem.isHeadOfTeam("media"))
        assertFalse("Head of Investigation who is Member of Tech Team must NOT be Tech Team Head", dualMem.isTechTeamHead())
        assertEquals(listOf("investigation"), dualMem.headTeamIds())

        // Switch to Person A and verify Firestore rules enforce strict per-team isolation!
        signInTestUser(dualEmail)

        // SUCCEEDS creating task & meeting & announcement in Investigation
        val invTaskResult = withTimeout(TIMEOUT_MS) {
            dualRepo.createTask(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                title = "Inv Case $suffix",
                description = "Allowed in Investigation",
                teamId = "investigation",
                teamName = "Investigation",
                assigneeUids = listOf(dualUid),
                assigneeNames = listOf("Person A"),
                allowedViewerUids = listOf(ownerUid, dualUid),
                deadlineEpochMs = System.currentTimeMillis() + 86_400_000L,
                requiredHours = 2L,
                checkpointTitles = listOf("Step 1"),
                createdByName = "Person A",
                notifyTeamMembers = emptyList()
            )
        }
        assertTrue("Person A must be allowed to create task in Investigation", invTaskResult.isSuccess)

        // FAILS creating task in Media where Person A is only a Member
        val mediaTaskResult = withTimeout(TIMEOUT_MS) {
            dualRepo.createTask(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                title = "Illegal Media Task",
                description = "Must be blocked",
                teamId = "media",
                teamName = "Media",
                assigneeUids = listOf(mediaUid),
                assigneeNames = listOf("Media Peer"),
                allowedViewerUids = listOf(ownerUid, dualUid, mediaUid),
                deadlineEpochMs = System.currentTimeMillis() + 86_400_000L,
                requiredHours = 2L,
                checkpointTitles = listOf("Step 1"),
                createdByName = "Person A",
                notifyTeamMembers = emptyList()
            )
        }
        assertTrue("Person A must NOT be allowed to create task in Media", mediaTaskResult.isFailure)

        // FAILS scheduling meeting in Media
        val mediaMeetResult = withTimeout(TIMEOUT_MS) {
            dualRepo.scheduleMeeting(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                subject = "Illegal Media Meet",
                description = "Blocked",
                platform = MeetingPlatform.GOOGLE_MEET,
                meetingLink = "https://meet.google.com/abc-defg-hij",
                scheduledAtEpochMs = System.currentTimeMillis() + 86_400_000L,
                organizerName = "Person A",
                scope = "specific_team",
                targetTeamId = "media",
                targetTeamName = "Media",
                recipients = emptyList(),
                workspaceAdminUids = listOf(ownerUid)
            )
        }
        assertTrue("Person A must NOT schedule meeting in Media", mediaMeetResult.isFailure)

        // FAILS saving Media department guidelines
        val mediaDeptResult = withTimeout(TIMEOUT_MS) {
            dualRepo.upsertDepartmentInfo(WorkspaceId.AERM_MAIN.id, "media", "Media", "Bad", "SOP", "Person A")
        }
        assertTrue("Person A must NOT edit Media guidelines", mediaDeptResult.isFailure)

        // FAILS toggling Maintenance Mode (only a Member of Tech Team, not Tech Team Head)
        val maintResult = withTimeout(TIMEOUT_MS) {
            dualRepo.toggleMaintenanceMode(true, "Should fail")
        }
        assertTrue("Person A must NOT toggle Maintenance Mode", maintResult.isFailure)

        // Owner updates Person A via updateMemberByAdmin per-team role matrix -> promote to LEADER in Media
        signInTestUser(ownerEmail)
        withTimeout(TIMEOUT_MS) {
            ownerRepo.updateMemberByAdmin(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                targetUid = dualUid,
                displayName = "Person A",
                rawMemberId = "DUAL-$suffix",
                designation = "Investigation Head & Media Leader",
                role = MemberRole.TEAM_HEAD,
                isTechMember = false,
                teamIds = listOf("investigation", "media"),
                teamRoles = mapOf(
                    "investigation" to MemberRole.TEAM_HEAD,
                    "media" to MemberRole.LEADER
                )
            ).getOrThrow()
        }
        val updatedDual = withTimeout(TIMEOUT_MS) {
            ownerRepo.getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, dualUid).getOrThrow()
        }!!
        assertEquals(MemberRole.TEAM_HEAD, updatedDual.roleInTeam("investigation"))
        assertEquals(MemberRole.LEADER, updatedDual.roleInTeam("media"))
        assertTrue(updatedDual.canRequestMeetingForTeam("media"))
        assertFalse(updatedDual.canScheduleMeetingForTeam("media"))
        assertTrue(updatedDual.canScheduleMeetingForTeam("investigation"))

        // Now as LEADER in Media, Person A CAN request a meeting in Media (still CANNOT schedule directly in Media!)
        signInTestUser(dualEmail)
        val mediaReqResult = withTimeout(TIMEOUT_MS) {
            dualRepo.submitMeetingRequest(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                teamId = "media",
                teamName = "Media",
                subject = "Media Shoot Request",
                description = "Please approve",
                platform = MeetingPlatform.GOOGLE_MEET,
                meetingLink = "https://meet.google.com/req-test-123",
                scheduledAtEpochMs = System.currentTimeMillis() + 86_400_000L,
                requestedByName = "Person A",
                approvers = emptyList()
            )
        }
        assertTrue("Person A as Leader in Media must be able to request a Media meeting", mediaReqResult.isSuccess)
    }

    private companion object {
        const val TIMEOUT_MS = 10000L
        const val FLOW_TIMEOUT_MS = 10000L
    }
}

