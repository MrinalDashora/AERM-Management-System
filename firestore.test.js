const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const OWNER_EMAIL = "tanujkumar2405@gmail.com";
const OWNER_UID = "owner_uid_01";
const TECH_UID = "tech_uid_02";
const INV_HEAD_UID = "inv_head_03";
const INV_MEMBER_UID = "inv_mem_04";
const MEDIA_MEMBER_UID = "med_mem_05";
const OTHER_EMAIL_UID = "other_email_06";

const pastTs = () => new Date(Date.now() - 5000);

function ownerDb() {
  return testEnv
    .authenticatedContext(OWNER_UID, { email: OWNER_EMAIL, email_verified: true })
    .firestore();
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

async function seedOrganization() {
  const ts = pastTs();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("systemConfig").doc("global").set({
      ownerUid: OWNER_UID,
      ownerEmail: OWNER_EMAIL,
      maintenanceMode: false,
      maintenanceMessage: "",
      techMemberUids: [TECH_UID],
      createdAt: ts,
      updatedAt: ts,
    });

    await db.collection("workspaces").doc("aerm_main").set({
      workspaceId: "aerm_main",
      name: "AERM",
      teamIds: ["investigation", "media"],
      teamNames: ["Investigation", "Media"],
      adminUids: [OWNER_UID],
      createdAt: ts,
      updatedAt: ts,
    });

    const allViewers = [
      OWNER_UID,
      TECH_UID,
      INV_HEAD_UID,
      INV_MEMBER_UID,
      MEDIA_MEMBER_UID,
    ];

    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(OWNER_UID).set({
      uid: OWNER_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-OWN01",
      memberIdNormalized: "AERM-OWN01",
      teamId: "executive",
      teamName: "Organization",
      teamIds: [],
      teamNames: [],
      role: "owner",
      isTechMember: false,
      designation: "Founder & Owner",
      displayName: "Tanuj Kumar",
      email: OWNER_EMAIL,
      allowedViewerUids: allViewers,
      createdAt: ts,
      updatedAt: ts,
    });

    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(TECH_UID).set({
      uid: TECH_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-TECH01",
      memberIdNormalized: "AERM-TECH01",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation"],
      teamNames: ["Investigation"],
      role: "member",
      isTechMember: true,
      designation: "Platform Engineer",
      displayName: "Tech Member",
      email: "tech@aerm.org",
      allowedViewerUids: allViewers,
      createdAt: ts,
      updatedAt: ts,
    });

    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(INV_HEAD_UID).set({
      uid: INV_HEAD_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-IV001",
      memberIdNormalized: "AERM-IV001",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation"],
      teamNames: ["Investigation"],
      role: "team_head",
      isTechMember: false,
      designation: "Investigation Head",
      displayName: "Investigation Head",
      email: "invhead@aerm.org",
      allowedViewerUids: allViewers,
      createdAt: ts,
      updatedAt: ts,
    });

    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(INV_MEMBER_UID).set({
      uid: INV_MEMBER_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-PF001",
      memberIdNormalized: "AERM-PF001",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation"],
      teamNames: ["Investigation"],
      role: "member",
      isTechMember: false,
      designation: "Investigator",
      displayName: "Rahul",
      email: "rahul@aerm.org",
      allowedViewerUids: allViewers,
      createdAt: ts,
      updatedAt: ts,
    });

    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(MEDIA_MEMBER_UID).set({
      uid: MEDIA_MEMBER_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-MD001",
      memberIdNormalized: "AERM-MD001",
      teamId: "media",
      teamName: "Media",
      teamIds: ["media"],
      teamNames: ["Media"],
      role: "member",
      isTechMember: false,
      designation: "Editor",
      displayName: "Media Member",
      email: "media@aerm.org",
      allowedViewerUids: allViewers,
      createdAt: ts,
      updatedAt: ts,
    });

    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(INV_MEMBER_UID)
      .collection("private").doc("pii").set({
        uid: INV_MEMBER_UID,
        workspaceId: "aerm_main",
        fullName: "Rahul Sharma",
        email: "rahul@aerm.org",
        phoneNumber: "9876543210",
        aadhaarNumber: "123456789012",
        dateOfBirth: "",
        designation: "Investigator",
        teamName: "Investigation",
        createdAt: ts,
        updatedAt: ts,
      });
  });
}

test("Unauthenticated caller cannot read systemConfig or workspace tasks", async () => {
  await seedOrganization();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("systemConfig").doc("global").get());
  await assertFails(unauthDb.collection("workspaces").doc("aerm_main").collection("tasks").get());
});

test("Owner lock: ONLY verified tanujkumar2405@gmail.com can create systemConfig/global; MIRA workspace denied", async () => {
  const ts = pastTs();
  const intruderDb = testEnv
    .authenticatedContext(OTHER_EMAIL_UID, { email: "intruder@aerm.org", email_verified: true })
    .firestore();
  const unverifiedOwnerDb = testEnv
    .authenticatedContext(OWNER_UID, { email: OWNER_EMAIL, email_verified: false })
    .firestore();

  // Intruder email denied
  await assertFails(
    intruderDb.collection("systemConfig").doc("global").set({
      ownerUid: OTHER_EMAIL_UID,
      ownerEmail: "intruder@aerm.org",
      maintenanceMode: false,
      maintenanceMessage: "",
      techMemberUids: [OTHER_EMAIL_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Unverified email denied
  await assertFails(
    unverifiedOwnerDb.collection("systemConfig").doc("global").set({
      ownerUid: OWNER_UID,
      ownerEmail: OWNER_EMAIL,
      maintenanceMode: false,
      maintenanceMessage: "",
      techMemberUids: [OWNER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Verified tanujkumar2405@gmail.com succeeds and initializes aerm_main with 0 preset teams
  const oDb = ownerDb();
  await assertSucceeds(
    oDb.collection("systemConfig").doc("global").set({
      ownerUid: OWNER_UID,
      ownerEmail: OWNER_EMAIL,
      maintenanceMode: false,
      maintenanceMessage: "",
      techMemberUids: [OWNER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    oDb.collection("workspaces").doc("aerm_main").set({
      workspaceId: "aerm_main",
      name: "AERM",
      teamIds: [],
      teamNames: [],
      adminUids: [OWNER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Legacy MIRA workspace is permanently blocked
  await assertFails(
    oDb.collection("workspaces").doc("mira").set({
      workspaceId: "mira",
      name: "MIRA",
      teamIds: [],
      teamNames: [],
      adminUids: [OWNER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Maintenance mode toggled ONLY by Owner & Tech Team Head; Admin/Tech Member/other Head blocked; Owner immutable", async () => {
  await seedOrganization();
  const TECH_HEAD_UID = "tech_head_uid_09";
  const ADMIN_UID = "admin_uid_10";
  const ts = pastTs();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(TECH_HEAD_UID).set({
      uid: TECH_HEAD_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-TH01",
      memberIdNormalized: "AERM-TH01",
      teamId: "tech_team",
      teamName: "Tech Team",
      teamIds: ["tech_team"],
      teamNames: ["Tech Team"],
      role: "team_head",
      isTechMember: true,
      designation: "Tech Team Head",
      displayName: "Tech Lead",
      email: "techhead@aerm.org",
      allowedViewerUids: [OWNER_UID, TECH_HEAD_UID, ADMIN_UID],
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-AD01",
      memberIdNormalized: "AERM-AD01",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation"],
      teamNames: ["Investigation"],
      role: "admin",
      isTechMember: false,
      designation: "Operations Admin",
      displayName: "Ops Admin",
      email: "admin@aerm.org",
      allowedViewerUids: [OWNER_UID, TECH_HEAD_UID, ADMIN_UID],
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const techHeadDb = testEnv.authenticatedContext(TECH_HEAD_UID).firestore();
  const regularTechMemberDb = testEnv.authenticatedContext(TECH_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const invHeadDb = testEnv.authenticatedContext(INV_HEAD_UID).firestore();
  const oDb = ownerDb();

  // 1. Tech Team Head CAN enable Maintenance Mode
  await assertSucceeds(
    techHeadDb.collection("systemConfig").doc("global").update({
      maintenanceMode: true,
      maintenanceMessage: "Scheduled DB upgrade",
      updatedAt: ts,
    })
  );

  // 2. Owner CAN toggle Maintenance Mode off
  await assertSucceeds(
    oDb.collection("systemConfig").doc("global").update({
      maintenanceMode: false,
      maintenanceMessage: "",
      updatedAt: ts,
    })
  );

  // 3. Tech Team Member (isTechMember=true) CAN toggle Maintenance Mode, but CANNOT modify OTA app updates
  await assertSucceeds(
    regularTechMemberDb.collection("systemConfig").doc("global").update({
      maintenanceMode: true,
      maintenanceMessage: "Tech team maintenance window",
      updatedAt: ts,
    })
  );
  await assertFails(
    regularTechMemberDb.collection("systemConfig").doc("global").update({
      latestVersionCode: 99,
      mandatoryUpdate: true,
      updatedAt: ts,
    })
  );

  // 4. Non-Tech Admin (non-Owner) is DENIED Maintenance Mode
  await assertFails(
    adminDb.collection("systemConfig").doc("global").update({
      maintenanceMode: true,
      maintenanceMessage: "Unauthorized admin toggle",
      updatedAt: ts,
    })
  );

  // 5. Non-Tech Team Head (Investigation) is DENIED Maintenance Mode AND OTA updates
  await assertFails(
    invHeadDb.collection("systemConfig").doc("global").update({
      maintenanceMode: true,
      maintenanceMessage: "Unauthorized inv head toggle",
      updatedAt: ts,
    })
  );

  // 6. Owner cannot be transferred or deleted
  await assertFails(
    oDb.collection("systemConfig").doc("global").update({
      ownerUid: TECH_HEAD_UID,
      ownerEmail: "techhead@aerm.org",
      updatedAt: ts,
    })
  );
  await assertFails(oDb.collection("systemConfig").doc("global").delete());
});

test("Strict inter-team isolation & multi-team membership access", async () => {
  await seedOrganization();
  const ts = pastTs();
  const invHeadDb = testEnv.authenticatedContext(INV_HEAD_UID).firestore();
  const oDb = ownerDb();

  await assertSucceeds(
    invHeadDb.collection("workspaces").doc("aerm_main").collection("tasks").doc("inv_task_1").set({
      workspaceId: "aerm_main",
      title: "Investigation Brief",
      description: "Field verification",
      teamId: "investigation",
      teamName: "Investigation",
      assigneeUids: [INV_MEMBER_UID],
      assigneeNames: ["Rahul"],
      allowedViewerUids: [OWNER_UID, INV_HEAD_UID, INV_MEMBER_UID],
      deadlineEpochMs: Date.now() + 86400000,
      requiredHours: 8,
      status: "not_started",
      checkpointIds: ["cp1", "cp2"],
      checkpointTitles: ["Gather", "Submit"],
      checkpointDoneFlags: [false, false],
      createdByUid: INV_HEAD_UID,
      createdByName: "Investigation Head",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Media member cannot read Investigation task
  const mediaDb = testEnv.authenticatedContext(MEDIA_MEMBER_UID).firestore();
  await assertFails(
    mediaDb.collection("workspaces").doc("aerm_main").collection("tasks").doc("inv_task_1").get()
  );

  // Admin adds Media member to Investigation as a multi-team member -> now Media member CAN read Investigation task
  await assertSucceeds(
    oDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(MEDIA_MEMBER_UID).update({
      teamIds: ["media", "investigation"],
      teamNames: ["Media", "Investigation"],
      updatedAt: pastTs(),
    })
  );
  await assertSucceeds(
    mediaDb.collection("workspaces").doc("aerm_main").collection("tasks").doc("inv_task_1").get()
  );

  // Investigation member ticks own checkpoint; cannot tamper title
  const invMemberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();
  await assertSucceeds(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("tasks").doc("inv_task_1").update({
      checkpointDoneFlags: [true, false],
      status: "ongoing",
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("tasks").doc("inv_task_1").update({
      title: "Tampered",
      updatedAt: pastTs(),
    })
  );
});

test("Immutable designation/role/ID on self-update and strict Phone (<=10) & Aadhaar (<=12) limits", async () => {
  await seedOrganization();
  const ts = pastTs();
  const invMemberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();
  const mediaDb = testEnv.authenticatedContext(MEDIA_MEMBER_UID).firestore();

  // Member cannot change designation, ID, or role
  await assertFails(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(INV_MEMBER_UID).update({
      designation: "Director",
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(INV_MEMBER_UID).update({
      memberIdDisplay: "CUSTOM-999",
      memberIdNormalized: "CUSTOM-999",
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(INV_MEMBER_UID).update({
      role: "admin",
      updatedAt: pastTs(),
    })
  );

  // Phone > 10 digits or Aadhaar > 12 digits rejected
  await assertFails(
    mediaDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(MEDIA_MEMBER_UID)
      .collection("private").doc("pii").set({
        uid: MEDIA_MEMBER_UID,
        workspaceId: "aerm_main",
        fullName: "Media Member",
        email: "media@aerm.org",
        phoneNumber: "98765432101", // 11 digits invalid
        aadhaarNumber: "123456789012",
        dateOfBirth: "",
        designation: "Editor",
        teamName: "Media",
        createdAt: ts,
        updatedAt: ts,
      })
  );
  await assertFails(
    mediaDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(MEDIA_MEMBER_UID)
      .collection("private").doc("pii").set({
        uid: MEDIA_MEMBER_UID,
        workspaceId: "aerm_main",
        fullName: "Media Member",
        email: "media@aerm.org",
        phoneNumber: "9876543210",
        aadhaarNumber: "1234567890123", // 13 digits invalid
        dateOfBirth: "",
        designation: "Editor",
        teamName: "Media",
        createdAt: ts,
        updatedAt: ts,
      })
  );
  await assertSucceeds(
    mediaDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(MEDIA_MEMBER_UID)
      .collection("private").doc("pii").set({
        uid: MEDIA_MEMBER_UID,
        workspaceId: "aerm_main",
        fullName: "Media Member",
        email: "media@aerm.org",
        phoneNumber: "9876543210",
        aadhaarNumber: "",
        dateOfBirth: "",
        designation: "Editor",
        teamName: "Media",
        createdAt: ts,
        updatedAt: ts,
      })
  );
});

test("Admin can dynamically delete all teams down to 0 and delete members", async () => {
  await seedOrganization();
  const oDb = ownerDb();
  const memberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();

  await assertFails(
    memberDb.collection("workspaces").doc("aerm_main").update({
      teamIds: [],
      teamNames: [],
      updatedAt: pastTs(),
    })
  );

  // Owner CAN clear teams down to 0 dynamically
  await assertSucceeds(
    oDb.collection("workspaces").doc("aerm_main").update({
      teamIds: [],
      teamNames: [],
      updatedAt: pastTs(),
    })
  );

  // Owner deletes a member cleanly
  await assertSucceeds(
    oDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(INV_MEMBER_UID)
      .collection("private").doc("pii").delete()
  );
  await assertSucceeds(
    oDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(INV_MEMBER_UID).delete()
  );
});

test("Meeting requests: Team Leader requests for own team; Team Head / Admin approves; cross-team isolated", async () => {
  await seedOrganization();
  const ts = pastTs();
  const LEADER_UID = "inv_leader_07";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("workspaces").doc("aerm_main").collection("memberships").doc(LEADER_UID).set({
      uid: LEADER_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-LDR07",
      memberIdNormalized: "AERM-LDR07",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation"],
      teamNames: ["Investigation"],
      role: "leader",
      isTechMember: false,
      designation: "Squad Lead",
      displayName: "Leader 07",
      email: "leader07@aerm.org",
      allowedViewerUids: [OWNER_UID, INV_HEAD_UID, LEADER_UID],
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const leaderDb = testEnv.authenticatedContext(LEADER_UID).firestore();
  const invHeadDb = testEnv.authenticatedContext(INV_HEAD_UID).firestore();
  const mediaDb = testEnv.authenticatedContext(MEDIA_MEMBER_UID).firestore();

  // Leader CANNOT request a meeting for Media team
  await assertFails(
    leaderDb.collection("workspaces").doc("aerm_main").collection("meetingRequests").doc("mreq_bad").set({
      workspaceId: "aerm_main",
      requestedByUid: LEADER_UID,
      requestedByName: "Leader 07",
      teamId: "media",
      teamName: "Media",
      subject: "Media Takeover",
      description: "",
      platform: "google_meet",
      meetingLink: "https://meet.google.com/abc-defg-hij",
      scheduledAtEpochMs: Date.now() + 86400000,
      status: "pending",
      reviewedByUid: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Leader CAN request for own Investigation team
  await assertSucceeds(
    leaderDb.collection("workspaces").doc("aerm_main").collection("meetingRequests").doc("mreq_inv_1").set({
      workspaceId: "aerm_main",
      requestedByUid: LEADER_UID,
      requestedByName: "Leader 07",
      teamId: "investigation",
      teamName: "Investigation",
      subject: "Case Sync",
      description: "Weekly progress",
      platform: "google_meet",
      meetingLink: "https://meet.google.com/abc-defg-hij",
      scheduledAtEpochMs: Date.now() + 86400000,
      status: "pending",
      reviewedByUid: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Media user cannot read Investigation's meeting request
  await assertFails(
    mediaDb.collection("workspaces").doc("aerm_main").collection("meetingRequests").doc("mreq_inv_1").get()
  );

  // Leader cannot self-approve own meeting request
  await assertFails(
    leaderDb.collection("workspaces").doc("aerm_main").collection("meetingRequests").doc("mreq_inv_1").update({
      status: "approved",
      reviewedByUid: LEADER_UID,
      updatedAt: pastTs(),
    })
  );

  // Investigation Team Head CAN approve Investigation meeting request
  await assertSucceeds(
    invHeadDb.collection("workspaces").doc("aerm_main").collection("meetingRequests").doc("mreq_inv_1").update({
      status: "approved",
      reviewedByUid: INV_HEAD_UID,
      updatedAt: pastTs(),
    })
  );
});

test("Late-joining member reads pre-existing team tasks and all_teams meetings seamlessly", async () => {
  await seedOrganization();
  const ts = pastTs();
  const LATE_UID = "late_inv_uid_09";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc("aerm_main").collection("tasks").doc("preexisting_task").set({
      workspaceId: "aerm_main",
      title: "Pre-existing Investigation Task",
      description: "Created before new hire joined",
      teamId: "investigation",
      teamName: "Investigation",
      assigneeUids: [INV_MEMBER_UID],
      assigneeNames: ["Rahul"],
      allowedViewerUids: [OWNER_UID, INV_MEMBER_UID],
      deadlineEpochMs: Date.now() + 86400000,
      requiredHours: 4,
      status: "not_started",
      checkpointIds: ["cp1"],
      checkpointTitles: ["Step 1"],
      checkpointDoneFlags: [false],
      createdByUid: OWNER_UID,
      createdByName: "Tanuj Kumar",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workspaces").doc("aerm_main").collection("meetings").doc("preexisting_meet").set({
      workspaceId: "aerm_main",
      subject: "All Hands Briefing",
      description: "Org update",
      platform: "google_meet",
      meetingLink: "https://meet.google.com/abc-defg-hij",
      scheduledAtEpochMs: Date.now() + 86400000,
      organizerUid: OWNER_UID,
      organizerName: "Tanuj Kumar",
      scope: "all_teams",
      targetTeamId: "all",
      targetTeamName: "All Teams",
      allowedViewerUids: [OWNER_UID],
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(LATE_UID).set({
      uid: LATE_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-LATE09",
      memberIdNormalized: "AERM-LATE09",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation"],
      teamNames: ["Investigation"],
      role: "member",
      isTechMember: false,
      designation: "Analyst",
      displayName: "Late Joiner",
      email: "late@aerm.org",
      allowedViewerUids: [OWNER_UID, LATE_UID],
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const lateDb = testEnv.authenticatedContext(LATE_UID).firestore();
  await assertSucceeds(
    lateDb.collection("workspaces").doc("aerm_main").collection("tasks")
      .where("teamId", "==", "investigation").get()
  );
  await assertSucceeds(
    lateDb.collection("workspaces").doc("aerm_main").collection("meetings")
      .where("targetTeamId", "in", ["all", "investigation"]).get()
  );
});

test("5-tier RBAC hierarchy: roles, announcements, attendance, departments, memberRequests, inline attachment", async () => {
  await seedOrganization();
  const ts = pastTs();
  const CORE_UID = "tier_core_41";
  const LEADER_UID = "tier_leader_42";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(CORE_UID).set({
      uid: CORE_UID, workspaceId: "aerm_main", memberIdDisplay: "AERM-COR41", memberIdNormalized: "AERM-COR41",
      teamId: "investigation", teamName: "Investigation", teamIds: ["investigation"], teamNames: ["Investigation"],
      role: "core", isTechMember: false, designation: "Core", displayName: "Core 41", email: "c41@aerm.org",
      allowedViewerUids: [OWNER_UID, CORE_UID], createdAt: ts, updatedAt: ts,
    });
    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(LEADER_UID).set({
      uid: LEADER_UID, workspaceId: "aerm_main", memberIdDisplay: "AERM-LDR42", memberIdNormalized: "AERM-LDR42",
      teamId: "investigation", teamName: "Investigation", teamIds: ["investigation"], teamNames: ["Investigation"],
      role: "leader", isTechMember: false, designation: "Leader", displayName: "Leader 42", email: "l42@aerm.org",
      allowedViewerUids: [OWNER_UID, LEADER_UID], createdAt: ts, updatedAt: ts,
    });
  });

  const oDb = ownerDb();
  const coreDb = testEnv.authenticatedContext(CORE_UID).firestore();
  const headDb = testEnv.authenticatedContext(INV_HEAD_UID).firestore();
  const leaderDb = testEnv.authenticatedContext(LEADER_UID).firestore();
  const memberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();

  // Head CANNOT promote self to Admin; Core CANNOT create Core or Admin slots
  await assertFails(
    headDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(INV_HEAD_UID).update({
      role: "admin", updatedAt: pastTs(),
    })
  );
  await assertFails(
    coreDb.collection("workspaces").doc("aerm_main").collection("memberSlots").doc("AERM-BADCOR").set({
      workspaceId: "aerm_main", memberIdDisplay: "AERM-BADCOR", memberIdNormalized: "AERM-BADCOR",
      teamId: "investigation", teamName: "Investigation", role: "core", designation: "Core 2",
      isTechMember: false, assignedEmail: "badcor@aerm.org", claimedByUid: "", createdByUid: CORE_UID,
      workspaceAdminUids: [OWNER_UID], createdAt: ts, updatedAt: ts,
    })
  );
  await assertSucceeds(
    coreDb.collection("workspaces").doc("aerm_main").collection("memberSlots").doc("AERM-OKHED").set({
      workspaceId: "aerm_main", memberIdDisplay: "AERM-OKHED", memberIdNormalized: "AERM-OKHED",
      teamId: "media", teamName: "Media", role: "team_head", designation: "Media Head",
      isTechMember: false, assignedEmail: "okhed@aerm.org", claimedByUid: "", createdByUid: CORE_UID,
      workspaceAdminUids: [OWNER_UID], createdAt: ts, updatedAt: ts,
    })
  );

  // Feed post + inline attachment
  const postRef = memberDb.collection("workspaces").doc("aerm_main").collection("feedPosts").doc("post_1");
  await assertSucceeds(
    postRef.set({
      workspaceId: "aerm_main", authorUid: INV_MEMBER_UID, authorName: "Rahul",
      teamId: "investigation", teamName: "Investigation", caption: "Uploaded doc",
      fileName: "report.pdf", mimeType: "application/pdf", sizeBytes: 128,
      driveFileId: "inline_post_1", driveWebUrl: "aerm://attachment/post_1",
      storageOwnerEmail: "rahul@aerm.org", allowedViewerUids: [OWNER_UID, INV_MEMBER_UID],
      createdAt: ts, updatedAt: ts,
    })
  );
  await assertSucceeds(
    postRef.collection("attachment").doc("file").set({
      workspaceId: "aerm_main", postId: "post_1", authorUid: INV_MEMBER_UID,
      fileName: "report.pdf", mimeType: "application/pdf", sizeBytes: 128,
      dataBase64: "SGVsbG8=", createdAt: ts, updatedAt: ts,
    })
  );

  // Announcements & Attendance
  await assertSucceeds(
    coreDb.collection("workspaces").doc("aerm_main").collection("announcements").doc("ann_all").set({
      workspaceId: "aerm_main", title: "Townhall", body: "5 PM", scope: "all_teams",
      targetTeamId: "all", targetTeamName: "All Teams", authorUid: CORE_UID, authorName: "Core 41",
      authorRole: "core", createdAt: ts, updatedAt: ts,
    })
  );
  await assertFails(leaderDb.collection("workspaces").doc("aerm_main").collection("announcements").get());
  await assertSucceeds(
    memberDb.collection("workspaces").doc("aerm_main").collection("attendance").doc(`2026-11-16_${INV_MEMBER_UID}`).set({
      workspaceId: "aerm_main", uid: INV_MEMBER_UID, displayName: "Rahul",
      teamId: "investigation", teamName: "Investigation", dateKey: "2026-11-16", status: "present", note: "",
      markedByUid: INV_MEMBER_UID, markedByName: "Rahul", createdAt: ts, updatedAt: ts,
    })
  );

  // Departments & MemberJoinRequests
  await assertSucceeds(
    headDb.collection("workspaces").doc("aerm_main").collection("departments").doc("investigation").set({
      workspaceId: "aerm_main", teamId: "investigation", teamName: "Investigation",
      description: "Primary unit", guidelines: "Submit daily logs",
      updatedByUid: INV_HEAD_UID, updatedByName: "Investigation Head", createdAt: ts, updatedAt: ts,
    })
  );
  await assertSucceeds(
    headDb.collection("workspaces").doc("aerm_main").collection("memberRequests").doc("req_1").set({
      workspaceId: "aerm_main", requestedByUid: INV_HEAD_UID, requestedByName: "Investigation Head",
      teamId: "investigation", teamName: "Investigation", memberIdDisplay: "AERM-NEW99", memberIdNormalized: "AERM-NEW99",
      assignedEmail: "newhire@aerm.org", designation: "Junior Investigator", requestedRole: "member",
      status: "pending", reviewedByUid: "", createdAt: ts, updatedAt: ts,
    })
  );
  await assertSucceeds(
    oDb.collection("workspaces").doc("aerm_main").collection("memberRequests").doc("req_1").update({
      status: "approved", reviewedByUid: OWNER_UID, updatedAt: pastTs(),
    })
  );
});

test("Owner UID reclaim succeeds ONLY for verified tanujkumar2405@gmail.com", async () => {
  await seedOrganization();
  const ts = pastTs();
  const newOwnerUid = "reclaimed_owner_uid_99";
  const reclaimedOwnerDb = testEnv
    .authenticatedContext(newOwnerUid, { email: OWNER_EMAIL, email_verified: true })
    .firestore();
  const intruderDb = testEnv
    .authenticatedContext(OTHER_EMAIL_UID, { email: "spoof@aerm.org", email_verified: true })
    .firestore();

  // Spoofed email cannot reclaim systemConfig/global
  await assertFails(
    intruderDb.collection("systemConfig").doc("global").update({
      ownerUid: OTHER_EMAIL_UID,
      updatedAt: ts,
    })
  );

  // Verified tanujkumar2405@gmail.com cannot transfer ownerEmail away either
  await assertFails(
    reclaimedOwnerDb.collection("systemConfig").doc("global").update({
      ownerUid: newOwnerUid,
      ownerEmail: "spoof@aerm.org",
      techMemberUids: [TECH_UID, newOwnerUid],
      updatedAt: ts,
    })
  );

  // Verified tanujkumar2405@gmail.com with matching new ownerUid & same ownerEmail succeeds
  await assertSucceeds(
    reclaimedOwnerDb.collection("systemConfig").doc("global").update({
      ownerUid: newOwnerUid,
      ownerEmail: OWNER_EMAIL,
      techMemberUids: [TECH_UID, newOwnerUid],
      updatedAt: ts,
    })
  );
});

test("Profile edit: photoBase64 on user/membership & empty phoneNumber in private/pii allowed; role tamper denied", async () => {
  await seedOrganization();
  const ts = pastTs();
  const invMemberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(INV_MEMBER_UID).set({
      uid: INV_MEMBER_UID,
      email: "rahul@aerm.org",
      displayName: "Rahul",
      isGlobalOwner: false,
      passcodeHash: "abc",
      passcodeSalt: "def",
      passcodeVersion: 1,
      activeWorkspaceId: "aerm_main",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // Member updates photoBase64 + displayName on user & membership and clears phone in pii
  await assertSucceeds(
    invMemberDb.collection("users").doc(INV_MEMBER_UID).update({
      displayName: "Rahul Kumar",
      photoBase64: "AAAA",
      updatedAt: pastTs(),
    })
  );
  await assertSucceeds(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(INV_MEMBER_UID).update({
      displayName: "Rahul Kumar",
      photoBase64: "AAAA",
      updatedAt: pastTs(),
    })
  );
  await assertSucceeds(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(INV_MEMBER_UID)
      .collection("private").doc("pii").update({
        fullName: "Rahul Kumar",
        phoneNumber: "",
        aadhaarNumber: "123456789012",
        updatedAt: pastTs(),
      })
  );

  // Oversized photoBase64 or role tamper on membership rejected
  await assertFails(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("memberships").doc(INV_MEMBER_UID).update({
      role: "admin",
      photoBase64: "BBBB",
      updatedAt: pastTs(),
    })
  );
});

test("Core edit invite slot scoping & author FeedPost edit restrictions", async () => {
  await seedOrganization();
  const ts = pastTs();
  const CORE_UID = "tier_core_51";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(CORE_UID).set({
      uid: CORE_UID, workspaceId: "aerm_main", memberIdDisplay: "AERM-COR51", memberIdNormalized: "AERM-COR51",
      teamId: "investigation", teamName: "Investigation", teamIds: ["investigation"], teamNames: ["Investigation"],
      role: "core", isTechMember: false, designation: "Core", displayName: "Core 51", email: "c51@aerm.org",
      allowedViewerUids: [OWNER_UID, CORE_UID], createdAt: ts, updatedAt: ts,
    });
    await db.collection("workspaces").doc("aerm_main").collection("memberSlots").doc("AERM-ADMIN-SLOT").set({
      workspaceId: "aerm_main", memberIdDisplay: "AERM-ADMIN-SLOT", memberIdNormalized: "AERM-ADMIN-SLOT",
      teamId: "investigation", teamName: "Investigation", role: "member", designation: "Scout",
      isTechMember: false, assignedEmail: "scout@aerm.org", claimedByUid: "", createdByUid: OWNER_UID,
      workspaceAdminUids: [OWNER_UID], createdAt: ts, updatedAt: ts,
    });
  });

  const coreDb = testEnv.authenticatedContext(CORE_UID).firestore();
  const invMemberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();
  const mediaDb = testEnv.authenticatedContext(MEDIA_MEMBER_UID).firestore();

  // Core creates and updates own unclaimed member/leader/team_head slot
  await assertSucceeds(
    coreDb.collection("workspaces").doc("aerm_main").collection("memberSlots").doc("AERM-CORE-OWN").set({
      workspaceId: "aerm_main", memberIdDisplay: "AERM-CORE-OWN", memberIdNormalized: "AERM-CORE-OWN",
      teamId: "investigation", teamName: "Investigation", role: "member", designation: "Analyst",
      isTechMember: false, assignedEmail: "a@aerm.org", claimedByUid: "", createdByUid: CORE_UID,
      workspaceAdminUids: [OWNER_UID], createdAt: ts, updatedAt: ts,
    })
  );
  await assertSucceeds(
    coreDb.collection("workspaces").doc("aerm_main").collection("memberSlots").doc("AERM-CORE-OWN").update({
      role: "leader",
      designation: "Senior Analyst",
      updatedAt: pastTs(),
    })
  );

  // Core CANNOT promote own invite slot to "core" or "admin" or edit Admin's slot
  await assertFails(
    coreDb.collection("workspaces").doc("aerm_main").collection("memberSlots").doc("AERM-CORE-OWN").update({
      role: "core",
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    coreDb.collection("workspaces").doc("aerm_main").collection("memberSlots").doc("AERM-ADMIN-SLOT").update({
      designation: "Hijacked",
      updatedAt: pastTs(),
    })
  );

  // FeedPost edit: Author can edit caption; unrelated non-admin member cannot
  const postRef = invMemberDb.collection("workspaces").doc("aerm_main").collection("feedPosts").doc("post_edit_1");
  await assertSucceeds(
    postRef.set({
      workspaceId: "aerm_main", authorUid: INV_MEMBER_UID, authorName: "Rahul",
      teamId: "investigation", teamName: "Investigation", caption: "Initial caption",
      fileName: "notes.txt", mimeType: "text/plain", sizeBytes: 42,
      driveFileId: "inline_pe1", driveWebUrl: "aerm://attachment/post_edit_1",
      storageOwnerEmail: "rahul@aerm.org", allowedViewerUids: [OWNER_UID, INV_MEMBER_UID],
      createdAt: ts, updatedAt: ts,
    })
  );
  await assertSucceeds(
    postRef.update({ caption: "Updated caption", linkedTaskId: "task_123", updatedAt: pastTs() })
  );
  await assertFails(
    mediaDb.collection("workspaces").doc("aerm_main").collection("feedPosts").doc("post_edit_1")
      .update({ caption: "Tampered by other", updatedAt: pastTs() })
  );
});

test("memberSlots email-scoped auto-discovery: invited user can list/get own slot; others denied", async () => {
  await seedOrganization();
  const ts = pastTs();
  const NEWHIRE_UID = "newhire_uid_77";
  const OTHER_UID = "other_uid_78";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc("aerm_main").collection("memberSlots").doc("AERM-77").set({
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-77",
      memberIdNormalized: "AERM-77",
      teamId: "investigation",
      teamName: "Investigation",
      role: "member",
      designation: "Field Researcher",
      isTechMember: false,
      assignedEmail: "newhire@aerm.org",
      claimedByUid: "",
      createdByUid: OWNER_UID,
      workspaceAdminUids: [OWNER_UID],
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const newHireDb = testEnv
    .authenticatedContext(NEWHIRE_UID, { email: "NewHire@aerm.org", email_verified: true })
    .firestore();
  const otherDb = testEnv
    .authenticatedContext(OTHER_UID, { email: "other@aerm.org", email_verified: true })
    .firestore();

  // Invited user CAN query memberSlots scoped to their lowercased email and get the doc
  const snap = await assertSucceeds(
    newHireDb.collection("workspaces").doc("aerm_main").collection("memberSlots")
      .where("assignedEmail", "==", "newhire@aerm.org")
      .get()
  );
  if (snap.size !== 1 || snap.docs[0].id !== "AERM-77") {
    throw new Error(`Expected 1 slot AERM-77, got ${snap.size}`);
  }
  await assertSucceeds(
    newHireDb.collection("workspaces").doc("aerm_main").collection("memberSlots").doc("AERM-77").get()
  );

  // Another user CANNOT query newhire's email slot or list all memberSlots
  await assertFails(
    otherDb.collection("workspaces").doc("aerm_main").collection("memberSlots")
      .where("assignedEmail", "==", "newhire@aerm.org")
      .get()
  );
  await assertFails(
    otherDb.collection("workspaces").doc("aerm_main").collection("memberSlots").get()
  );
});

test("Legacy users/{uid} with hasMiraAccess/old activeWorkspaceId succeeds during registration & profile edit; pii designation locked", async () => {
  await seedOrganization();
  const ts = pastTs();
  const LEGACY_UID = "legacy_user_88";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(LEGACY_UID).set({
      uid: LEGACY_UID,
      email: "legacy@aerm.org",
      displayName: "Legacy User",
      isGlobalOwner: false,
      hasMiraAccess: false,
      passcodeHash: "",
      passcodeSalt: "",
      passcodeVersion: 0,
      activeWorkspaceId: "aerm",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workspaces").doc("aerm_main").collection("memberSlots").doc("AERM-LEG88").set({
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-LEG88",
      memberIdNormalized: "AERM-LEG88",
      teamId: "investigation",
      teamName: "Investigation",
      role: "member",
      designation: "Field Investigator",
      isTechMember: false,
      assignedEmail: "legacy@aerm.org",
      claimedByUid: "",
      createdByUid: OWNER_UID,
      workspaceAdminUids: [OWNER_UID],
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const legacyDb = testEnv
    .authenticatedContext(LEGACY_UID, { email: "legacy@aerm.org", email_verified: true })
    .firestore();

  const fieldDeleteSentinel = (() => {
    const basePath = require.resolve("@firebase/rules-unit-testing");
    for (const mod of ["firebase/compat/app"]) {
      try {
        const m = require(require.resolve(mod, { paths: [basePath] }));
        require(require.resolve("firebase/compat/firestore", { paths: [basePath] }));
        const appMod = m.default || m;
        if (appMod && appMod.firestore && appMod.firestore.FieldValue) {
          return appMod.firestore.FieldValue.delete();
        }
      } catch (_) {}
    }
    if (legacyDb.app && legacyDb.app.firebase_ && legacyDb.app.firebase_.firestore && legacyDb.app.firebase_.firestore.FieldValue) {
      return legacyDb.app.firebase_.firestore.FieldValue.delete();
    }
    throw new Error("Could not resolve compat FieldValue.delete()");
  })();

  // Registration batch: claim slot + create membership + create private/pii + update legacy users/{uid} scrubbing hasMiraAccess
  const batch = legacyDb.batch();
  const wsRef = legacyDb.collection("workspaces").doc("aerm_main");
  batch.update(wsRef.collection("memberSlots").doc("AERM-LEG88"), {
    claimedByUid: LEGACY_UID,
    updatedAt: pastTs(),
  });
  batch.set(wsRef.collection("memberships").doc(LEGACY_UID), {
    uid: LEGACY_UID,
    workspaceId: "aerm_main",
    memberIdDisplay: "AERM-LEG88",
    memberIdNormalized: "AERM-LEG88",
    teamId: "investigation",
    teamName: "Investigation",
    teamIds: ["investigation"],
    teamNames: ["Investigation"],
    role: "member",
    isTechMember: false,
    designation: "Field Investigator",
    displayName: "Legacy Verified",
    email: "legacy@aerm.org",
    allowedViewerUids: [LEGACY_UID, OWNER_UID],
    createdAt: pastTs(),
    updatedAt: pastTs(),
  });
  batch.set(wsRef.collection("memberships").doc(LEGACY_UID).collection("private").doc("pii"), {
    uid: LEGACY_UID,
    workspaceId: "aerm_main",
    fullName: "Legacy Verified",
    email: "legacy@aerm.org",
    phoneNumber: "9876543210",
    aadhaarNumber: "123456789012",
    dateOfBirth: "",
    designation: "Field Investigator",
    teamName: "Investigation",
    createdAt: pastTs(),
    updatedAt: pastTs(),
  });
  batch.update(legacyDb.collection("users").doc(LEGACY_UID), {
    displayName: "Legacy Verified",
    passcodeHash: "hash123",
    passcodeSalt: "salt123",
    passcodeVersion: 1,
    activeWorkspaceId: "aerm_main",
    hasMiraAccess: fieldDeleteSentinel,
    updatedAt: pastTs(),
  });
  await assertSucceeds(batch.commit());

  // Non-admin user CAN edit personal details (fullName, phoneNumber, aadhaarNumber) on private/pii
  await assertSucceeds(
    wsRef.collection("memberships").doc(LEGACY_UID).collection("private").doc("pii").update({
      fullName: "Legacy Renamed",
      phoneNumber: "9111222333",
      aadhaarNumber: "998877665544",
      updatedAt: pastTs(),
    })
  );

  // Non-admin user CANNOT tamper with designation on private/pii
  await assertFails(
    wsRef.collection("memberships").doc(LEGACY_UID).collection("private").doc("pii").update({
      designation: "Chief Director",
      updatedAt: pastTs(),
    })
  );
});

test("Arbitrary legacy fields on users/{uid} and memberSlots/{slotId} heal cleanly during registration; isGlobalOwner escalation denied", async () => {
  await seedOrganization();
  const ts = pastTs();
  const OLD_UID = "very_legacy_user_91";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(OLD_UID).set({
      uid: OLD_UID,
      email: "olduser@aerm.org",
      displayName: "Old User",
      isGlobalOwner: false,
      hasMiraAccess: true,
      dobHash: "legacy_dob_hash",
      dobSalt: "legacy_dob_salt",
      dateOfBirth: "01012000",
      phoneNumber: "9999999999",
      role: "member",
      passcodeHash: "",
      passcodeSalt: "",
      passcodeVersion: 0,
      activeWorkspaceId: "mira_old",
      createdAt: ts,
      updatedAt: ts,
    });
    // Legacy slot with extra unexpected key and omitted isTechMember
    await db.collection("workspaces").doc("aerm_main").collection("memberSlots").doc("AERM-OLD91").set({
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-OLD91",
      memberIdNormalized: "AERM-OLD91",
      teamId: "investigation",
      teamName: "Investigation",
      role: "member",
      designation: "Researcher",
      assignedEmail: "olduser@aerm.org",
      claimedByUid: "",
      createdByUid: OWNER_UID,
      workspaceAdminUids: [OWNER_UID],
      legacyInviteFlag: true,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const oldDb = testEnv
    .authenticatedContext(OLD_UID, { email: "olduser@aerm.org", email_verified: true })
    .firestore();

  // Privilege escalation (isGlobalOwner: true) while healing legacy user doc MUST FAIL
  await assertFails(
    oldDb.collection("users").doc(OLD_UID).set({
      uid: OLD_UID,
      email: "olduser@aerm.org",
      displayName: "Hacker",
      isGlobalOwner: true,
      passcodeHash: "h1",
      passcodeSalt: "s1",
      passcodeVersion: 1,
      activeWorkspaceId: "aerm_main",
      createdAt: ts,
      updatedAt: pastTs(),
    })
  );

  // Canonical registration batch: claim legacy slot + create membership + create pii + heal legacy user doc
  const wsRef = oldDb.collection("workspaces").doc("aerm_main");
  const batch = oldDb.batch();
  batch.update(wsRef.collection("memberSlots").doc("AERM-OLD91"), {
    claimedByUid: OLD_UID,
    updatedAt: pastTs(),
  });
  batch.set(wsRef.collection("memberships").doc(OLD_UID), {
    uid: OLD_UID,
    workspaceId: "aerm_main",
    memberIdDisplay: "AERM-OLD91",
    memberIdNormalized: "AERM-OLD91",
    teamId: "investigation",
    teamName: "Investigation",
    teamIds: ["investigation"],
    teamNames: ["Investigation"],
    role: "member",
    isTechMember: false,
    designation: "Researcher",
    displayName: "Old User Healed",
    email: "olduser@aerm.org",
    allowedViewerUids: [OLD_UID, OWNER_UID],
    createdAt: pastTs(),
    updatedAt: pastTs(),
  });
  batch.set(wsRef.collection("memberships").doc(OLD_UID).collection("private").doc("pii"), {
    uid: OLD_UID,
    workspaceId: "aerm_main",
    fullName: "Old User Healed",
    email: "olduser@aerm.org",
    phoneNumber: "9876543210",
    aadhaarNumber: "",
    dateOfBirth: "",
    designation: "Researcher",
    teamName: "Investigation",
    createdAt: pastTs(),
    updatedAt: pastTs(),
  });
  batch.set(oldDb.collection("users").doc(OLD_UID), {
    uid: OLD_UID,
    email: "olduser@aerm.org",
    displayName: "Old User Healed",
    isGlobalOwner: false,
    passcodeHash: "newhash91",
    passcodeSalt: "newsalt91",
    passcodeVersion: 1,
    activeWorkspaceId: "aerm_main",
    createdAt: ts,
    updatedAt: pastTs(),
  });
  await assertSucceeds(batch.commit());
});

test("Tech Member slot registration requires matching isTechMember == true", async () => {
  await seedOrganization();
  const ts = pastTs();
  const NEW_TECH_UID = "new_tech_uid_95";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("workspaces").doc("aerm_main").collection("memberSlots").doc("AERM-TECH95").set({
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-TECH95",
      memberIdNormalized: "AERM-TECH95",
      teamId: "investigation",
      teamName: "Investigation",
      role: "member",
      designation: "Systems Engineer",
      isTechMember: true,
      assignedEmail: "tech95@aerm.org",
      claimedByUid: "",
      createdByUid: OWNER_UID,
      workspaceAdminUids: [OWNER_UID],
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const techDb = testEnv.authenticatedContext(NEW_TECH_UID, { email: "tech95@aerm.org", email_verified: true }).firestore();
  const wsRef = techDb.collection("workspaces").doc("aerm_main");

  // Mismatched isTechMember: false MUST FAIL
  await assertFails(
    wsRef.collection("memberships").doc(NEW_TECH_UID).set({
      uid: NEW_TECH_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-TECH95",
      memberIdNormalized: "AERM-TECH95",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation"],
      teamNames: ["Investigation"],
      role: "member",
      isTechMember: false,
      designation: "Systems Engineer",
      displayName: "Tech 95",
      email: "tech95@aerm.org",
      allowedViewerUids: [NEW_TECH_UID, OWNER_UID],
      createdAt: pastTs(),
      updatedAt: pastTs(),
    })
  );

  // Matching isTechMember: true MUST SUCCEED
  await assertSucceeds(
    wsRef.collection("memberships").doc(NEW_TECH_UID).set({
      uid: NEW_TECH_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-TECH95",
      memberIdNormalized: "AERM-TECH95",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation"],
      teamNames: ["Investigation"],
      role: "member",
      isTechMember: true,
      designation: "Systems Engineer",
      displayName: "Tech 95",
      email: "tech95@aerm.org",
      allowedViewerUids: [NEW_TECH_UID, OWNER_UID],
      createdAt: pastTs(),
      updatedAt: pastTs(),
    })
  );
});

test("Leave requests: member applies & notifies Admin/Owner; non-admin cannot approve or spoof notifications; approved leave visible workspace-wide while pending stays private", async () => {
  await seedOrganization();
  const ts = pastTs();
  const ADMIN_UID = "admin_leave_uid_01";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc("aerm_main").update({
      adminUids: [OWNER_UID, ADMIN_UID],
      updatedAt: ts,
    });
    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-ADM01",
      memberIdNormalized: "AERM-ADM01",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation"],
      teamNames: ["Investigation"],
      role: "admin",
      isTechMember: false,
      designation: "Operations Admin",
      displayName: "Admin User",
      email: "admin@aerm.org",
      allowedViewerUids: [OWNER_UID, ADMIN_UID, INV_MEMBER_UID, MEDIA_MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const memberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();
  const mediaDb = testEnv.authenticatedContext(MEDIA_MEMBER_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const wsPath = (db) => db.collection("workspaces").doc("aerm_main");

  // 1. Member submits a pending leave request
  await assertSucceeds(
    wsPath(memberDb).collection("leaveRequests").doc("leave_req_1").set({
      workspaceId: "aerm_main",
      uid: INV_MEMBER_UID,
      displayName: "Rahul",
      teamId: "investigation",
      teamName: "Investigation",
      startDateKey: "2026-11-22",
      endDateKey: "2026-11-23",
      reason: "Family event",
      status: "pending",
      reviewedByUid: "",
      reviewedByName: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Member CAN notify Admin & Owner with type == 'leave_request', but CANNOT notify another regular member
  await assertSucceeds(
    wsPath(memberDb).collection("notifications").doc("notif_leave_owner").set({
      workspaceId: "aerm_main",
      recipientUid: OWNER_UID,
      senderUid: INV_MEMBER_UID,
      teamId: "investigation",
      type: "leave_request",
      title: "Leave Request • Rahul",
      body: "Rahul requested leave for 2026-11-22 to 2026-11-23.",
      referenceId: "leave_req_1",
      isRead: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsPath(memberDb).collection("notifications").doc("notif_leave_admin").set({
      workspaceId: "aerm_main",
      recipientUid: ADMIN_UID,
      senderUid: INV_MEMBER_UID,
      teamId: "investigation",
      type: "leave_request",
      title: "Leave Request • Rahul",
      body: "Rahul requested leave for 2026-11-22 to 2026-11-23.",
      referenceId: "leave_req_1",
      isRead: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    wsPath(memberDb).collection("notifications").doc("notif_leave_peer").set({
      workspaceId: "aerm_main",
      recipientUid: MEDIA_MEMBER_UID,
      senderUid: INV_MEMBER_UID,
      teamId: "investigation",
      type: "leave_request",
      title: "Spoof",
      body: "Not an admin",
      referenceId: "leave_req_1",
      isRead: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 3. Pending leave request stays private from unrelated members
  await assertFails(wsPath(mediaDb).collection("leaveRequests").doc("leave_req_1").get());

  // 4. Member CANNOT self-approve own leave request; Team Head also cannot approve
  await assertFails(
    wsPath(memberDb).collection("leaveRequests").doc("leave_req_1").update({
      status: "approved",
      reviewedByUid: INV_MEMBER_UID,
      reviewedByName: "Rahul",
      updatedAt: pastTs(),
    })
  );

  // 5. Admin approves the leave request -> now visible to all workspace members for "On Leave" badge!
  await assertSucceeds(
    wsPath(adminDb).collection("leaveRequests").doc("leave_req_1").update({
      status: "approved",
      reviewedByUid: ADMIN_UID,
      reviewedByName: "Admin User",
      updatedAt: pastTs(),
    })
  );
  await assertSucceeds(
    wsPath(mediaDb).collection("leaveRequests").where("status", "==", "approved").get()
  );
  await assertSucceeds(wsPath(mediaDb).collection("leaveRequests").doc("leave_req_1").get());
});

test("Directory RBAC & PII Inspector: Owner & Admin can edit designations (Owner role locked & un-deletable) and inspect member PII; lower hierarchy denied", async () => {
  await seedOrganization();
  const ts = pastTs();
  const ADMIN_UID = "admin_dir_uid_02";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc("aerm_main").update({
      adminUids: [OWNER_UID, ADMIN_UID],
      updatedAt: ts,
    });
    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-ADM02",
      memberIdNormalized: "AERM-ADM02",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation"],
      teamNames: ["Investigation"],
      role: "admin",
      isTechMember: false,
      designation: "Director of Ops",
      displayName: "Admin Two",
      email: "admin2@aerm.org",
      allowedViewerUids: [OWNER_UID, ADMIN_UID, INV_MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workspaces").doc("aerm_main")
      .collection("memberships").doc(INV_MEMBER_UID)
      .collection("private").doc("pii").set({
        uid: INV_MEMBER_UID,
        fullName: "Inv Member",
        email: "invmember@aerm.org",
        phoneNumber: "9999888877",
        aadhaarNumber: "123456789012",
        dateOfBirth: "1998-05-12",
        designation: "Investigator",
        createdAt: ts,
        updatedAt: ts,
      });
  });

  const oDb = ownerDb();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const headDb = testEnv.authenticatedContext(INV_HEAD_UID).firestore();
  const wsPath = (db) => db.collection("workspaces").doc("aerm_main");

  // 1. Admin CAN update another non-Owner member's designation and promote them to Admin
  await assertSucceeds(
    wsPath(adminDb).collection("memberships").doc(INV_MEMBER_UID).update({
      designation: "Lead Operations Officer",
      role: "admin",
      updatedAt: pastTs(),
    })
  );

  // 2. Admin CAN update own designation while keeping own role == 'admin'
  await assertSucceeds(
    wsPath(adminDb).collection("memberships").doc(ADMIN_UID).update({
      designation: "Chief Operations Admin",
      updatedAt: pastTs(),
    })
  );

  // 3. Admin CAN update Owner's designation when Owner role remains locked to 'owner'
  await assertSucceeds(
    wsPath(adminDb).collection("memberships").doc(OWNER_UID).update({
      designation: "Founder & Director",
      role: "owner",
      updatedAt: pastTs(),
    })
  );

  // 4. Admin CANNOT demote Owner's role or delete Owner's membership
  await assertFails(
    wsPath(adminDb).collection("memberships").doc(OWNER_UID).update({
      role: "admin",
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    wsPath(adminDb).collection("memberships").doc(OWNER_UID).update({
      role: "member",
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    wsPath(adminDb).collection("memberships").doc(OWNER_UID).delete()
  );

  // 5. Admin & Owner CAN read another member's private PII for Directory inspection; Team Head CANNOT
  await assertSucceeds(
    wsPath(adminDb).collection("memberships").doc(INV_MEMBER_UID).collection("private").doc("pii").get()
  );
  await assertSucceeds(
    wsPath(oDb).collection("memberships").doc(INV_MEMBER_UID).collection("private").doc("pii").get()
  );
  await assertFails(
    wsPath(headDb).collection("memberships").doc(INV_MEMBER_UID).collection("private").doc("pii").get()
  );

  // 6. Owner CAN edit own designation and anyone else's designation/role
  await assertSucceeds(
    wsPath(oDb).collection("memberships").doc(OWNER_UID).update({
      designation: "Executive Founder",
      updatedAt: pastTs(),
    })
  );
  await assertSucceeds(
    wsPath(oDb).collection("memberships").doc(ADMIN_UID).update({
      designation: "Senior Admin",
      role: "core",
      updatedAt: pastTs(),
    })
  );

  // 7. Lower hierarchy (Team Head) CANNOT edit another member's designation or role
  await assertFails(
    wsPath(headDb).collection("memberships").doc(INV_MEMBER_UID).update({
      designation: "Unauthorized Title",
      updatedAt: pastTs(),
    })
  );
});

test("Per-Team Role Isolation: Team Head in Team A who is Member in Team B has ZERO Team Head authority in Team B or Tech Maintenance", async () => {
  await seedOrganization();
  const ts = pastTs();
  const DUAL_UID = "dual_role_person_a";
  const MEDIA_LEADER_UID = "media_leader_uid_99";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const ws = db.collection("workspaces").doc("aerm_main");
    await ws.update({
      teamIds: ["investigation", "media", "tech_team"],
      teamNames: ["Investigation", "Media", "Tech Team"],
      updatedAt: ts,
    });
    // Person A: team_head in 'investigation', member in 'media', member in 'tech_team'
    await ws.collection("memberships").doc(DUAL_UID).set({
      uid: DUAL_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-DUAL1",
      memberIdNormalized: "AERM-DUAL1",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation", "media", "tech_team"],
      teamNames: ["Investigation", "Media", "Tech Team"],
      role: "team_head",
      teamRoles: {
        investigation: "team_head",
        media: "member",
        tech_team: "member",
      },
      isTechMember: false,
      designation: "Investigation Head & Media Contributor",
      displayName: "Person A",
      email: "persona@aerm.org",
      allowedViewerUids: [OWNER_UID, DUAL_UID],
      createdAt: ts,
      updatedAt: ts,
    });
    await ws.collection("memberships").doc(MEDIA_LEADER_UID).set({
      uid: MEDIA_LEADER_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-ML99",
      memberIdNormalized: "AERM-ML99",
      teamId: "media",
      teamName: "Media",
      teamIds: ["media"],
      teamNames: ["Media"],
      role: "leader",
      teamRoles: { media: "leader" },
      isTechMember: false,
      designation: "Media Leader",
      displayName: "Media Leader",
      email: "mleader@aerm.org",
      allowedViewerUids: [OWNER_UID, MEDIA_LEADER_UID],
      createdAt: ts,
      updatedAt: ts,
    });
    // Seed a Media task assigned to Person A so we can test member checkpoint toggle vs head task edit/delete
    await ws.collection("tasks").doc("media_task_1").set({
      workspaceId: "aerm_main",
      title: "Media Storyboard",
      description: "Draft visuals",
      teamId: "media",
      teamName: "Media",
      assigneeUids: [DUAL_UID],
      assigneeNames: ["Person A"],
      allowedViewerUids: [OWNER_UID, DUAL_UID],
      status: "not_started",
      deadlineEpochMs: Date.now() + 86400000,
      requiredHours: 2,
      checkpointIds: ["cp0"],
      checkpointTitles: ["Draft sketch"],
      checkpointDoneFlags: [false],
      createdByUid: OWNER_UID,
      createdByName: "Owner",
      createdAt: ts,
      updatedAt: ts,
    });
    // Seed pending meeting requests in both Investigation and Media
    await ws.collection("meetingRequests").doc("mreq_inv").set({
      workspaceId: "aerm_main",
      teamId: "investigation",
      teamName: "Investigation",
      subject: "Inv Sync",
      description: "Case review",
      platform: "google_meet",
      meetingLink: "https://meet.google.com/inv-sync",
      scheduledAtEpochMs: Date.now() + 86400000,
      requestedByUid: INV_MEMBER_UID,
      requestedByName: "Inv Member",
      status: "pending",
      reviewedByUid: "",
      createdAt: ts,
      updatedAt: ts,
    });
    await ws.collection("meetingRequests").doc("mreq_media").set({
      workspaceId: "aerm_main",
      teamId: "media",
      teamName: "Media",
      subject: "Media Sync",
      description: "Shoot plan",
      platform: "google_meet",
      meetingLink: "https://meet.google.com/media-sync",
      scheduledAtEpochMs: Date.now() + 86400000,
      requestedByUid: MEDIA_LEADER_UID,
      requestedByName: "Media Leader",
      status: "pending",
      reviewedByUid: "",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const dualDb = testEnv.authenticatedContext(DUAL_UID).firestore();
  const ws = dualDb.collection("workspaces").doc("aerm_main");

  // 1. Person A CANNOT tamper with own teamRoles
  await assertFails(
    ws.collection("memberships").doc(DUAL_UID).update({
      teamRoles: { investigation: "team_head", media: "team_head", tech_team: "team_head" },
      updatedAt: pastTs(),
    })
  );

  // 2. Tasks: SUCCEEDS creating task in Investigation; FAILS creating/deleting/re-assigning task in Media
  await assertSucceeds(
    ws.collection("tasks").doc("inv_task_dual").set({
      workspaceId: "aerm_main",
      title: "Investigation Audit",
      description: "Check logs",
      teamId: "investigation",
      teamName: "Investigation",
      assigneeUids: [INV_MEMBER_UID],
      assigneeNames: ["Inv Member"],
      allowedViewerUids: [OWNER_UID, DUAL_UID, INV_MEMBER_UID],
      status: "not_started",
      deadlineEpochMs: Date.now() + 86400000,
      requiredHours: 3,
      checkpointIds: ["cp0"],
      checkpointTitles: ["Step 1"],
      checkpointDoneFlags: [false],
      createdByUid: DUAL_UID,
      createdByName: "Person A",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    ws.collection("tasks").doc("media_task_illegal").set({
      workspaceId: "aerm_main",
      title: "Illegal Media Task",
      description: "Should fail",
      teamId: "media",
      teamName: "Media",
      assigneeUids: [MEDIA_MEMBER_UID],
      assigneeNames: ["Media Member"],
      allowedViewerUids: [OWNER_UID, DUAL_UID, MEDIA_MEMBER_UID],
      status: "not_started",
      deadlineEpochMs: Date.now() + 86400000,
      requiredHours: 2,
      checkpointIds: ["cp0"],
      checkpointTitles: ["Step 1"],
      checkpointDoneFlags: [false],
      createdByUid: DUAL_UID,
      createdByName: "Person A",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(ws.collection("tasks").doc("media_task_1").delete());
  await assertFails(
    ws.collection("tasks").doc("media_task_1").update({
      title: "Hijacked Title",
      updatedAt: pastTs(),
    })
  );
  // Person A CAN still check off their own assigned checkpoint in Media as a regular Member!
  await assertSucceeds(
    ws.collection("tasks").doc("media_task_1").update({
      checkpointDoneFlags: [true],
      status: "completed",
      updatedAt: pastTs(),
    })
  );

  // 3. Meetings: SUCCEEDS scheduling in Investigation; FAILS scheduling in Media
  await assertSucceeds(
    ws.collection("meetings").doc("meet_inv_dual").set({
      workspaceId: "aerm_main",
      subject: "Inv Standup",
      description: "Daily check",
      platform: "google_meet",
      meetingLink: "https://meet.google.com/inv-standup",
      scheduledAtEpochMs: Date.now() + 86400000,
      scope: "specific_team",
      targetTeamId: "investigation",
      targetTeamName: "Investigation",
      organizerUid: DUAL_UID,
      organizerName: "Person A",
      allowedViewerUids: [OWNER_UID, DUAL_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    ws.collection("meetings").doc("meet_media_illegal").set({
      workspaceId: "aerm_main",
      subject: "Illegal Media Meet",
      description: "Denied",
      platform: "google_meet",
      meetingLink: "https://meet.google.com/media-nope",
      scheduledAtEpochMs: Date.now() + 86400000,
      scope: "specific_team",
      targetTeamId: "media",
      targetTeamName: "Media",
      organizerUid: DUAL_UID,
      organizerName: "Person A",
      allowedViewerUids: [OWNER_UID, DUAL_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 4. Meeting Requests: SUCCEEDS approving Investigation request; FAILS reading or approving Media request
  await assertSucceeds(
    ws.collection("meetingRequests").doc("mreq_inv").update({
      status: "approved",
      reviewedByUid: DUAL_UID,
      updatedAt: pastTs(),
    })
  );
  await assertFails(ws.collection("meetingRequests").doc("mreq_media").get());
  await assertFails(
    ws.collection("meetingRequests").doc("mreq_media").update({
      status: "approved",
      reviewedByUid: DUAL_UID,
      updatedAt: pastTs(),
    })
  );

  // 5. Department Guidelines & Member Join Requests: SUCCEEDS for Investigation; FAILS for Media
  await assertSucceeds(
    ws.collection("departments").doc("investigation").set({
      workspaceId: "aerm_main",
      teamId: "investigation",
      teamName: "Investigation",
      description: "Inv SOP",
      guidelines: "Follow protocol",
      updatedByUid: DUAL_UID,
      updatedByName: "Person A",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    ws.collection("departments").doc("media").set({
      workspaceId: "aerm_main",
      teamId: "media",
      teamName: "Media",
      description: "Illegal SOP",
      guidelines: "Denied",
      updatedByUid: DUAL_UID,
      updatedByName: "Person A",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    ws.collection("memberRequests").doc("mjr_inv_dual").set({
      workspaceId: "aerm_main",
      requestedByUid: DUAL_UID,
      requestedByName: "Person A",
      teamId: "investigation",
      teamName: "Investigation",
      memberIdDisplay: "AERM-INV55",
      memberIdNormalized: "AERM-INV55",
      assignedEmail: "inv55@aerm.org",
      designation: "Analyst",
      requestedRole: "member",
      status: "pending",
      reviewedByUid: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    ws.collection("memberRequests").doc("mjr_media_illegal").set({
      workspaceId: "aerm_main",
      requestedByUid: DUAL_UID,
      requestedByName: "Person A",
      teamId: "media",
      teamName: "Media",
      memberIdDisplay: "AERM-MED55",
      memberIdNormalized: "AERM-MED55",
      assignedEmail: "med55@aerm.org",
      designation: "Editor",
      requestedRole: "member",
      status: "pending",
      reviewedByUid: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 6. Announcements: SUCCEEDS posting to Investigation; FAILS posting to Media
  await assertSucceeds(
    ws.collection("announcements").doc("ann_inv_dual").set({
      workspaceId: "aerm_main",
      title: "Inv Update",
      body: "Good work team",
      scope: "specific_team",
      targetTeamId: "investigation",
      targetTeamName: "Investigation",
      authorUid: DUAL_UID,
      authorName: "Person A",
      authorRole: "team_head",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    ws.collection("announcements").doc("ann_media_illegal").set({
      workspaceId: "aerm_main",
      title: "Media Update",
      body: "Should fail",
      scope: "specific_team",
      targetTeamId: "media",
      targetTeamName: "Media",
      authorUid: DUAL_UID,
      authorName: "Person A",
      authorRole: "team_head",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 7. OTA Updates: Person A (Team Head in Investigation, Member in Tech Team) CANNOT modify OTA app updates
  await assertFails(
    dualDb.collection("systemConfig").doc("global").update({
      latestVersionCode: 10,
      mandatoryUpdate: true,
      updatedAt: pastTs(),
    })
  );
  // Person A IS in Tech Team -> CAN toggle Maintenance Mode
  await assertSucceeds(
    dualDb.collection("systemConfig").doc("global").update({
      maintenanceMode: true,
      maintenanceMessage: "Tech team scheduled maintenance",
      updatedAt: pastTs(),
    })
  );
});

test("Strict author-only announcement editing & inline announcement attachments", async () => {
  await seedOrganization();
  const ts = pastTs();
  const oDb = ownerDb();
  const headDb = testEnv.authenticatedContext(INV_HEAD_UID).firestore();
  const invMemberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();
  const mediaDb = testEnv.authenticatedContext(MEDIA_MEMBER_UID).firestore();

  const headAnnRef = headDb.collection("workspaces").doc("aerm_main").collection("announcements").doc("ann_with_file");

  // Investigation Head creates announcement with inline file metadata + attachment doc
  await assertSucceeds(
    headAnnRef.set({
      workspaceId: "aerm_main",
      title: "Field Protocol PDF",
      body: "Please review the attached SOP.",
      scope: "specific_team",
      targetTeamId: "investigation",
      targetTeamName: "Investigation",
      authorUid: INV_HEAD_UID,
      authorName: "Investigation Head",
      authorRole: "team_head",
      fileName: "protocol.pdf",
      mimeType: "application/pdf",
      sizeBytes: 256,
      hasInlineAttachment: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    headAnnRef.collection("attachment").doc("file").set({
      workspaceId: "aerm_main",
      postId: "ann_with_file",
      authorUid: INV_HEAD_UID,
      fileName: "protocol.pdf",
      mimeType: "application/pdf",
      sizeBytes: 256,
      dataBase64: "JVBERi0xLjQK",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Author CAN edit own announcement
  await assertSucceeds(
    headAnnRef.update({
      title: "Field Protocol PDF (v2)",
      body: "Updated SOP notes.",
      updatedAt: pastTs(),
    })
  );

  // Even Owner/Admin CANNOT edit another author's announcement!
  await assertFails(
    oDb.collection("workspaces").doc("aerm_main").collection("announcements").doc("ann_with_file").update({
      title: "Owner Hijacked Title",
      body: "Edited by Owner",
      updatedAt: pastTs(),
    })
  );

  // Investigation member CAN read the announcement attachment; Media member CANNOT read Investigation announcement attachment
  await assertSucceeds(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("announcements").doc("ann_with_file")
      .collection("attachment").doc("file").get()
  );
  await assertFails(
    mediaDb.collection("workspaces").doc("aerm_main").collection("announcements").doc("ann_with_file")
      .collection("attachment").doc("file").get()
  );

  // Owner CAN still delete another author's announcement & attachment
  await assertSucceeds(
    oDb.collection("workspaces").doc("aerm_main").collection("announcements").doc("ann_with_file")
      .collection("attachment").doc("file").delete()
  );
  await assertSucceeds(
    oDb.collection("workspaces").doc("aerm_main").collection("announcements").doc("ann_with_file").delete()
  );
});

test("Task accept-only workflow & multi-team/individual meetings + approval audit trail", async () => {
  await seedOrganization();
  const ts = pastTs();
  const oDb = ownerDb();
  const headDb = testEnv.authenticatedContext(INV_HEAD_UID).firestore();
  const invMemberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();
  const mediaDb = testEnv.authenticatedContext(MEDIA_MEMBER_UID).firestore();

  // 1. Task created with requiresAcceptance=true; assigned member accepts it
  const taskRef = headDb.collection("workspaces").doc("aerm_main").collection("tasks").doc("task_accept_1");
  await assertSucceeds(
    taskRef.set({
      workspaceId: "aerm_main",
      title: "Site Inspection",
      description: "Inspect sector 4",
      teamId: "investigation",
      teamName: "Investigation",
      assigneeUids: [INV_MEMBER_UID],
      assigneeNames: ["Rahul"],
      allowedViewerUids: [OWNER_UID, INV_HEAD_UID, INV_MEMBER_UID],
      deadlineEpochMs: Date.now() + 86400000,
      requiredHours: 4,
      status: "not_started",
      checkpointIds: ["cp1"],
      checkpointTitles: ["Photos"],
      checkpointDoneFlags: [false],
      requiresAcceptance: true,
      acceptedByUids: [],
      acceptedAtByUid: {},
      createdByUid: INV_HEAD_UID,
      createdByName: "Investigation Head",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Assigned member CAN accept the task and notify assignor
  await assertSucceeds(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("tasks").doc("task_accept_1").update({
      acceptedByUids: [INV_MEMBER_UID],
      acceptedAtByUid: { [INV_MEMBER_UID]: Date.now() },
      status: "ongoing",
      updatedAt: pastTs(),
    })
  );
  await assertSucceeds(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("notifications").doc("notif_accept_1").set({
      workspaceId: "aerm_main",
      recipientUid: INV_HEAD_UID,
      senderUid: INV_MEMBER_UID,
      teamId: "investigation",
      type: "task",
      title: "Task Accepted",
      body: "Rahul accepted 'Site Inspection'.",
      referenceId: "task_accept_1",
      isRead: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Owner creates a multi_team + individual meeting; Team Head CANNOT create multi_team meeting
  await assertSucceeds(
    oDb.collection("workspaces").doc("aerm_main").collection("meetings").doc("meet_multi_1").set({
      workspaceId: "aerm_main",
      subject: "Joint Cross-Team Briefing",
      description: "Investigation + Media + Owner",
      platform: "google_meet",
      meetingLink: "https://meet.google.com/joint-briefing",
      scheduledAtEpochMs: Date.now() + 3600000,
      organizerUid: OWNER_UID,
      organizerName: "Tanuj Kumar",
      scope: "multi_team",
      targetTeamId: "multi",
      targetTeamName: "Investigation, Media",
      targetTeamIds: ["investigation", "media"],
      targetTeamNames: ["Investigation", "Media"],
      invitedMemberUids: [INV_MEMBER_UID],
      invitedMemberNames: ["Rahul"],
      allowedViewerUids: [OWNER_UID, INV_HEAD_UID, INV_MEMBER_UID, MEDIA_MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    headDb.collection("workspaces").doc("aerm_main").collection("meetings").doc("meet_multi_illegal").set({
      workspaceId: "aerm_main",
      subject: "Illegal Multi-Team",
      description: "",
      platform: "google_meet",
      meetingLink: "https://meet.google.com/illegal-multi",
      scheduledAtEpochMs: Date.now() + 3600000,
      organizerUid: INV_HEAD_UID,
      organizerName: "Investigation Head",
      scope: "multi_team",
      targetTeamId: "multi",
      targetTeamName: "Investigation, Media",
      targetTeamIds: ["investigation", "media"],
      targetTeamNames: ["Investigation", "Media"],
      invitedMemberUids: [],
      invitedMemberNames: [],
      allowedViewerUids: [OWNER_UID, INV_HEAD_UID, MEDIA_MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 3. Team Head CAN create an individual meeting inviting Owner & Rahul; Media member CANNOT read it
  await assertSucceeds(
    headDb.collection("workspaces").doc("aerm_main").collection("meetings").doc("meet_indiv_1").set({
      workspaceId: "aerm_main",
      subject: "1-on-1 Escalation with Owner",
      description: "Quick review",
      platform: "google_meet",
      meetingLink: "https://meet.google.com/one-on-one",
      scheduledAtEpochMs: Date.now() + 7200000,
      organizerUid: INV_HEAD_UID,
      organizerName: "Investigation Head",
      scope: "individual",
      targetTeamId: "individual",
      targetTeamName: "Individual (Tanuj Kumar, Rahul)",
      targetTeamIds: [],
      targetTeamNames: [],
      invitedMemberUids: [OWNER_UID, INV_MEMBER_UID],
      invitedMemberNames: ["Tanuj Kumar", "Rahul"],
      allowedViewerUids: [OWNER_UID, INV_HEAD_UID, INV_MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("meetings")
      .where("allowedViewerUids", "array-contains", INV_MEMBER_UID).get()
  );
  await assertFails(
    mediaDb.collection("workspaces").doc("aerm_main").collection("meetings").doc("meet_indiv_1").get()
  );

  // 4. Approval audit trail fields (reviewedByName, reviewedAt) allowed on memberRequests & leaveRequests
  await assertSucceeds(
    headDb.collection("workspaces").doc("aerm_main").collection("memberRequests").doc("mreq_audit_1").set({
      workspaceId: "aerm_main",
      requestedByUid: INV_HEAD_UID,
      requestedByName: "Investigation Head",
      teamId: "investigation",
      teamName: "Investigation",
      memberIdDisplay: "AERM-AUD01",
      memberIdNormalized: "AERM-AUD01",
      assignedEmail: "audit01@aerm.org",
      designation: "Analyst",
      requestedRole: "member",
      status: "pending",
      reviewedByUid: "",
      reviewedByName: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    oDb.collection("workspaces").doc("aerm_main").collection("memberRequests").doc("mreq_audit_1").update({
      status: "approved",
      reviewedByUid: OWNER_UID,
      reviewedByName: "Tanuj Kumar",
      reviewedAt: pastTs(),
      updatedAt: pastTs(),
    })
  );
});

test("Operations Upgrade: Priority Tasks, Meeting MOM & Soft-Delete, Leave Cancellation, and OTA Release Config", async () => {
  await seedOrganization();
  const ts = pastTs();
  const TECH_HEAD_UID = "tech_head_ota_1";
  const ADMIN_UID = "admin_ops_2";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(TECH_HEAD_UID).set({
      uid: TECH_HEAD_UID, workspaceId: "aerm_main", memberIdDisplay: "AERM-THO1", memberIdNormalized: "AERM-THO1",
      teamId: "tech_team", teamName: "Tech Team", teamIds: ["tech_team"], teamNames: ["Tech Team"],
      role: "team_head", isTechMember: true, designation: "Tech Team Head", displayName: "Tech Head",
      email: "techhead@aerm.org", allowedViewerUids: [OWNER_UID, TECH_HEAD_UID], createdAt: ts, updatedAt: ts,
    });
    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(ADMIN_UID).set({
      uid: ADMIN_UID, workspaceId: "aerm_main", memberIdDisplay: "AERM-ADO2", memberIdNormalized: "AERM-ADO2",
      teamId: "investigation", teamName: "Investigation", teamIds: ["investigation"], teamNames: ["Investigation"],
      role: "admin", isTechMember: false, designation: "Admin", displayName: "Ops Admin",
      email: "opsadmin@aerm.org", allowedViewerUids: [OWNER_UID, ADMIN_UID], createdAt: ts, updatedAt: ts,
    });
  });

  const oDb = ownerDb();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const techHeadDb = testEnv.authenticatedContext(TECH_HEAD_UID).firestore();
  const headDb = testEnv.authenticatedContext(INV_HEAD_UID).firestore();
  const invMemberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();
  const mediaDb = testEnv.authenticatedContext(MEDIA_MEMBER_UID).firestore();

  // 1. Priority Tasks: Owner/Admin can create isPriority=true auto-accepted tasks; Team Head CANNOT
  await assertSucceeds(
    adminDb.collection("workspaces").doc("aerm_main").collection("tasks").doc("prio_task_1").set({
      workspaceId: "aerm_main",
      title: "Urgent Audit Report",
      description: "Priority deliverable",
      teamId: "investigation",
      teamName: "Investigation",
      assigneeUids: [INV_MEMBER_UID],
      assigneeNames: ["Rahul"],
      allowedViewerUids: [OWNER_UID, ADMIN_UID, INV_MEMBER_UID],
      deadlineEpochMs: Date.now() + 86400000,
      requiredHours: 4,
      status: "ongoing",
      checkpointIds: ["cp1"],
      checkpointTitles: ["Complete Audit"],
      checkpointDoneFlags: [false],
      acceptedByUids: [INV_MEMBER_UID],
      acceptedAtByUid: { [INV_MEMBER_UID]: Date.now() },
      requiresAcceptance: false,
      isPriority: true,
      createdByUid: ADMIN_UID,
      createdByName: "Ops Admin",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    headDb.collection("workspaces").doc("aerm_main").collection("tasks").doc("illegal_prio_task").set({
      workspaceId: "aerm_main",
      title: "Illegal Priority",
      description: "",
      teamId: "investigation",
      teamName: "Investigation",
      assigneeUids: [INV_MEMBER_UID],
      assigneeNames: ["Rahul"],
      allowedViewerUids: [OWNER_UID, INV_HEAD_UID, INV_MEMBER_UID],
      deadlineEpochMs: Date.now() + 86400000,
      requiredHours: 2,
      status: "ongoing",
      checkpointIds: ["cp1"],
      checkpointTitles: ["Step 1"],
      checkpointDoneFlags: [false],
      requiresAcceptance: false,
      isPriority: true,
      createdByUid: INV_HEAD_UID,
      createdByName: "Investigation Head",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Meeting MOM Submission & Soft-Delete
  const meetRef = headDb.collection("workspaces").doc("aerm_main").collection("meetings").doc("meet_mom_1");
  await assertSucceeds(
    meetRef.set({
      workspaceId: "aerm_main",
      subject: "Sprint Retrospective",
      description: "Review milestones",
      platform: "google_meet",
      meetingLink: "https://meet.google.com/sprint-retro",
      scheduledAtEpochMs: Date.now() - 3600000,
      organizerUid: INV_HEAD_UID,
      organizerName: "Investigation Head",
      scope: "specific_team",
      targetTeamId: "investigation",
      targetTeamName: "Investigation",
      targetTeamIds: ["investigation"],
      targetTeamNames: ["Investigation"],
      invitedMemberUids: [],
      invitedMemberNames: [],
      allowedViewerUids: [OWNER_UID, INV_HEAD_UID, INV_MEMBER_UID],
      status: "scheduled",
      isDeleted: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Regular member cannot submit MOM or soft-delete
  await assertFails(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("meetings").doc("meet_mom_1").update({
      status: "completed",
      momSummary: "Unauthorized MOM",
      momSubmittedByUid: INV_MEMBER_UID,
      momSubmittedByName: "Rahul",
      momSubmittedAt: pastTs(),
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("meetings").doc("meet_mom_1").update({
      isDeleted: true,
      deletedByUid: INV_MEMBER_UID,
      deletedByName: "Rahul",
      deletedAt: pastTs(),
      updatedAt: pastTs(),
    })
  );

  // Organizer submits MOM file + marks Completed; team member reads MOM file; Media member denied
  await assertSucceeds(
    meetRef.collection("mom").doc("file").set({
      workspaceId: "aerm_main",
      postId: "meet_mom_1",
      authorUid: INV_HEAD_UID,
      fileName: "retro_mom.pdf",
      mimeType: "application/pdf",
      sizeBytes: 256,
      dataBase64: "JVBERi0xLjQK",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    meetRef.update({
      status: "completed",
      momSummary: "Action items assigned to team.",
      momFileName: "retro_mom.pdf",
      momMimeType: "application/pdf",
      momSizeBytes: 256,
      hasMomAttachment: true,
      momSubmittedByUid: INV_HEAD_UID,
      momSubmittedByName: "Investigation Head",
      momSubmittedAt: pastTs(),
      updatedAt: pastTs(),
    })
  );
  await assertSucceeds(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("meetings").doc("meet_mom_1")
      .collection("mom").doc("file").get()
  );
  await assertFails(
    mediaDb.collection("workspaces").doc("aerm_main").collection("meetings").doc("meet_mom_1")
      .collection("mom").doc("file").get()
  );

  // Owner soft-deletes meeting with Deleted By audit trail
  await assertSucceeds(
    oDb.collection("workspaces").doc("aerm_main").collection("meetings").doc("meet_mom_1").update({
      isDeleted: true,
      deletedByUid: OWNER_UID,
      deletedByName: "Tanuj Kumar",
      deletedAt: pastTs(),
      updatedAt: pastTs(),
    })
  );

  // 3. Approved Leave Cancellation: ONLY Admin/Owner can cancel an approved leave; Team Head & Member denied
  const leaveRef = invMemberDb.collection("workspaces").doc("aerm_main").collection("leaveRequests").doc("leave_cancel_1");
  await assertSucceeds(
    leaveRef.set({
      workspaceId: "aerm_main",
      uid: INV_MEMBER_UID,
      displayName: "Rahul",
      teamId: "investigation",
      teamName: "Investigation",
      startDateKey: "2026-11-24",
      endDateKey: "2026-11-26",
      reason: "Family event",
      status: "pending",
      reviewedByUid: "",
      reviewedByName: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    adminDb.collection("workspaces").doc("aerm_main").collection("leaveRequests").doc("leave_cancel_1").update({
      status: "approved",
      reviewedByUid: ADMIN_UID,
      reviewedByName: "Ops Admin",
      reviewedAt: pastTs(),
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    headDb.collection("workspaces").doc("aerm_main").collection("leaveRequests").doc("leave_cancel_1").update({
      status: "cancelled",
      cancelledByUid: INV_HEAD_UID,
      cancelledByName: "Investigation Head",
      cancelledAt: pastTs(),
      updatedAt: pastTs(),
    })
  );
  await assertSucceeds(
    adminDb.collection("workspaces").doc("aerm_main").collection("leaveRequests").doc("leave_cancel_1").update({
      status: "cancelled",
      cancelledByUid: ADMIN_UID,
      cancelledByName: "Ops Admin",
      cancelledAt: pastTs(),
      updatedAt: pastTs(),
    })
  );

  // 4. OTA Release Config on systemConfig/global: STRICTLY Owner & Admin ONLY; Tech Team Head denied on OTA; non-tech Admin denied on maintenanceMode; non-tech Head denied on both
  await assertFails(
    techHeadDb.collection("systemConfig").doc("global").update({
      otaManifestUrl: "https://raw.githubusercontent.com/aerm/ams/main/version.json",
      latestVersionName: "1.3",
      latestVersionCode: 5,
      minSupportedVersionCode: 5,
      mandatoryUpdate: true,
      releaseNotes: "Unauthorized tech head OTA",
      apkDownloadUrl: "https://github.com/aerm/ams/releases/download/v1.3/ams.apk",
      apkSha256: "abcdef1234567890",
      updatedAt: pastTs(),
    })
  );
  await assertSucceeds(
    adminDb.collection("systemConfig").doc("global").update({
      otaManifestUrl: "https://raw.githubusercontent.com/aerm/ams/main/version.json",
      latestVersionName: "1.3",
      latestVersionCode: 5,
      minSupportedVersionCode: 5,
      mandatoryUpdate: true,
      releaseNotes: "Admin authorized OTA release",
      apkDownloadUrl: "https://github.com/aerm/ams/releases/download/v1.3/ams.apk",
      apkSha256: "abcdef1234567890",
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    adminDb.collection("systemConfig").doc("global").update({
      maintenanceMode: true,
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    headDb.collection("systemConfig").doc("global").update({
      latestVersionCode: 6,
      mandatoryUpdate: true,
      updatedAt: pastTs(),
    })
  );

  // 5. Large multi-chunk MOM file (>700 KB) + chunk_1 write/read & outsider denial
  await assertSucceeds(
    meetRef.collection("mom").doc("file").set({
      workspaceId: "aerm_main",
      postId: "meet_mom_1",
      authorUid: INV_HEAD_UID,
      fileName: "full_board_mom.pdf",
      mimeType: "application/pdf",
      sizeBytes: 2500000,
      dataBase64: "JVBERi0xLjQK",
      chunkCount: 2,
      chunkIndex: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    meetRef.collection("mom").doc("chunk_1").set({
      workspaceId: "aerm_main",
      postId: "meet_mom_1",
      authorUid: INV_HEAD_UID,
      fileName: "full_board_mom.pdf",
      mimeType: "application/pdf",
      sizeBytes: 2500000,
      dataBase64: "Q0hVTksx",
      chunkCount: 2,
      chunkIndex: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    meetRef.update({
      momFileName: "full_board_mom.pdf",
      momSizeBytes: 2500000,
      updatedAt: pastTs(),
    })
  );
  await assertSucceeds(
    invMemberDb.collection("workspaces").doc("aerm_main").collection("meetings").doc("meet_mom_1")
      .collection("mom").doc("chunk_1").get()
  );
  await assertFails(
    mediaDb.collection("workspaces").doc("aerm_main").collection("meetings").doc("meet_mom_1")
      .collection("mom").doc("chunk_1").get()
  );
});

test("Backup Restore: Admin/Owner can restore missing historical docs authored by others; regular members denied", async () => {
  await seedOrganization();
  const ts = pastTs();
  const ADMIN_UID = "backup_admin_91";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc("aerm_main").collection("memberships").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-ADM91",
      memberIdNormalized: "AERM-ADM91",
      teamId: "executive",
      teamName: "Executive",
      teamIds: ["executive"],
      teamNames: ["Executive"],
      role: "admin",
      isTechMember: false,
      designation: "Operations Admin",
      displayName: "Backup Admin",
      email: "backup.admin@aerm.org",
      allowedViewerUids: [OWNER_UID, ADMIN_UID],
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const invMemberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();
  const wsAdmin = adminDb.collection("workspaces").doc("aerm_main");
  const wsMember = invMemberDb.collection("workspaces").doc("aerm_main");

  // 1. Admin restores a historical task originally created by INV_HEAD_UID
  await assertSucceeds(
    wsAdmin.collection("tasks").doc("restored_task_1").set({
      workspaceId: "aerm_main",
      teamId: "investigation",
      teamName: "Investigation",
      title: "Restored Historical Task",
      description: "Migrated cleanly from full JSON backup",
      createdByUid: INV_HEAD_UID,
      createdByName: "Investigation Head",
      assigneeUids: [INV_MEMBER_UID],
      assigneeNames: ["Rahul"],
      status: "completed",
      isPriority: true,
      deadlineEpochMs: Date.now() - 86400000,
      requiredHours: 4,
      checkpointIds: ["cp_1", "cp_2"],
      checkpointTitles: ["Audit", "Report"],
      checkpointDoneFlags: [true, true],
      allowedViewerUids: [OWNER_UID, ADMIN_UID, INV_HEAD_UID, INV_MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Regular member cannot forge a task authored by someone else
  await assertFails(
    wsMember.collection("tasks").doc("forged_task_1").set({
      workspaceId: "aerm_main",
      teamId: "investigation",
      teamName: "Investigation",
      title: "Forged Task",
      description: "Denied",
      createdByUid: INV_HEAD_UID,
      createdByName: "Investigation Head",
      assigneeUids: [INV_MEMBER_UID],
      assigneeNames: ["Rahul"],
      status: "pending",
      isPriority: false,
      deadlineEpochMs: Date.now() + 86400000,
      requiredHours: 2,
      checkpointIds: ["cp_f1"],
      checkpointTitles: ["Step 1"],
      checkpointDoneFlags: [false],
      allowedViewerUids: [OWNER_UID, INV_HEAD_UID, INV_MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Admin restores a historical meeting + MOM chunks originally organized/authored by INV_HEAD_UID
  await assertSucceeds(
    wsAdmin.collection("meetings").doc("restored_meet_1").set({
      workspaceId: "aerm_main",
      scope: "specific_team",
      targetTeamId: "investigation",
      targetTeamName: "Investigation",
      targetTeamIds: ["investigation"],
      targetTeamNames: ["Investigation"],
      invitedMemberUids: [],
      invitedMemberNames: [],
      subject: "Restored Q3 Sync",
      description: "Restored historical meeting record",
      platform: "google_meet",
      meetingLink: "https://meet.google.com/rst-q3-sync",
      scheduledAtEpochMs: Date.now() - 7200000,
      organizerUid: INV_HEAD_UID,
      organizerName: "Investigation Head",
      status: "completed",
      isDeleted: false,
      momFileName: "q3_mom.pdf",
      momMimeType: "application/pdf",
      momSizeBytes: 120000,
      allowedViewerUids: [OWNER_UID, ADMIN_UID, INV_HEAD_UID, INV_MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsAdmin.collection("meetings").doc("restored_meet_1").collection("mom").doc("file").set({
      workspaceId: "aerm_main",
      postId: "restored_meet_1",
      authorUid: INV_HEAD_UID,
      fileName: "q3_mom.pdf",
      mimeType: "application/pdf",
      sizeBytes: 120000,
      dataBase64: "JVBERi0xLjQK",
      chunkCount: 1,
      chunkIndex: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 3. Admin restores a historical approved leave request belonging to INV_MEMBER_UID
  await assertSucceeds(
    wsAdmin.collection("leaveRequests").doc("restored_leave_1").set({
      workspaceId: "aerm_main",
      uid: INV_MEMBER_UID,
      displayName: "Rahul",
      teamId: "investigation",
      teamName: "Investigation",
      startDateKey: "2026-10-10",
      endDateKey: "2026-10-12",
      reason: "Medical recovery",
      status: "approved",
      reviewedByUid: OWNER_UID,
      reviewedByName: "Owner",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Regular member cannot directly create an already-approved leave
  await assertFails(
    wsMember.collection("leaveRequests").doc("forged_leave_1").set({
      workspaceId: "aerm_main",
      uid: INV_MEMBER_UID,
      displayName: "Rahul",
      teamId: "investigation",
      teamName: "Investigation",
      startDateKey: "2026-11-10",
      endDateKey: "2026-11-12",
      reason: "Self-approved attempt",
      status: "approved",
      reviewedByUid: OWNER_UID,
      reviewedByName: "Owner",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 4. Admin restores a historical feedPost (with Google Drive link) + attachment authored by INV_MEMBER_UID
  await assertSucceeds(
    wsAdmin.collection("feedPosts").doc("restored_post_1").set({
      workspaceId: "aerm_main",
      authorUid: INV_MEMBER_UID,
      authorName: "Rahul",
      teamId: "investigation",
      teamName: "Investigation",
      caption: "Field evidence uploaded to Drive",
      fileName: "evidence_pack.pdf",
      mimeType: "application/pdf",
      sizeBytes: 42000,
      driveFileId: "1AbCdEfGhIjKlMnOpQrStUv",
      driveWebUrl: "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUv/view",
      storageOwnerEmail: "rahul@aerm.org",
      allowedViewerUids: [OWNER_UID, ADMIN_UID, INV_MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsAdmin.collection("feedPosts").doc("restored_post_1").collection("attachment").doc("file").set({
      workspaceId: "aerm_main",
      postId: "restored_post_1",
      authorUid: INV_MEMBER_UID,
      fileName: "evidence_pack.pdf",
      mimeType: "application/pdf",
      sizeBytes: 42000,
      dataBase64: "JVBERi0xLjQK",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Regular member cannot forge a feedPost authored by someone else
  await assertFails(
    wsMember.collection("feedPosts").doc("forged_post_1").set({
      workspaceId: "aerm_main",
      authorUid: INV_HEAD_UID,
      authorName: "Investigation Head",
      teamId: "investigation",
      teamName: "Investigation",
      caption: "Impersonated post",
      fileName: "fake.pdf",
      mimeType: "application/pdf",
      sizeBytes: 120,
      driveFileId: "inline_fake",
      driveWebUrl: "aerm://attachment/forged_post_1",
      storageOwnerEmail: "head@aerm.org",
      allowedViewerUids: [OWNER_UID, INV_MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 5. Admin restores a historical announcement + attachment authored by INV_HEAD_UID
  await assertSucceeds(
    wsAdmin.collection("announcements").doc("restored_ann_1").set({
      workspaceId: "aerm_main",
      scope: "specific_team",
      targetTeamId: "investigation",
      targetTeamName: "Investigation",
      title: "Restored Notice",
      body: "Historical team guideline",
      authorUid: INV_HEAD_UID,
      authorName: "Investigation Head",
      authorRole: "team_head",
      fileName: "notice.pdf",
      mimeType: "application/pdf",
      sizeBytes: 5120,
      hasInlineAttachment: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsAdmin.collection("announcements").doc("restored_ann_1").collection("attachment").doc("file").set({
      workspaceId: "aerm_main",
      postId: "restored_ann_1",
      authorUid: INV_HEAD_UID,
      fileName: "notice.pdf",
      mimeType: "application/pdf",
      sizeBytes: 5120,
      dataBase64: "JVBERi0xLjQK",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("OTA Auto-Email Broadcast: app_update emailOutbox (up to 50 recipients) and system update notifications succeed for Owner/Admin; invalid payloads & member spoofs denied", async () => {
  await seedOrganization();
  const ts = pastTs();
  const oDb = ownerDb();
  const memberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();

  const batchRecipients = Array.from({ length: 30 }, (_, i) => `member${i}@aerm.org`);
  const oversizedRecipients = Array.from({ length: 51 }, (_, i) => `member${i}@aerm.org`);

  // 1. Owner logs an app_update emailOutbox batch with 30 recipients
  await assertSucceeds(
    oDb.collection("emailOutbox").doc("ota_mail_batch_1").set({
      senderUid: OWNER_UID,
      workspaceId: "aerm_main",
      recipientEmails: batchRecipients,
      subject: "AERM AMS Update Available (v1.2) - Please Update the App",
      body: "Please update the app using the Google Drive link: https://drive.google.com/file/d/abc123/view",
      category: "app_update",
      deliveryStatus: "sent",
      errorDetail: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Oversized recipient list (>50) is rejected
  await assertFails(
    oDb.collection("emailOutbox").doc("ota_mail_batch_oversized").set({
      senderUid: OWNER_UID,
      workspaceId: "aerm_main",
      recipientEmails: oversizedRecipients,
      subject: "AERM AMS Update Available (v1.2) - Please Update the App",
      body: "Please update the app.",
      category: "app_update",
      deliveryStatus: "sent",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 3. Owner broadcasts in-app 'system' update notification to a member; regular member cannot spoof it
  await assertSucceeds(
    oDb.collection("workspaces").doc("aerm_main").collection("notifications").doc("notif_ota_v12").set({
      workspaceId: "aerm_main",
      recipientUid: INV_MEMBER_UID,
      senderUid: OWNER_UID,
      teamId: "all",
      type: "system",
      title: "App Update Available (v1.2)",
      body: "Please update the AERM AMS app using the latest download link.",
      referenceId: "https://drive.google.com/file/d/abc123/view",
      isRead: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    memberDb.collection("workspaces").doc("aerm_main").collection("notifications").doc("notif_ota_spoof").set({
      workspaceId: "aerm_main",
      recipientUid: MEDIA_MEMBER_UID,
      senderUid: INV_MEMBER_UID,
      teamId: "all",
      type: "system",
      title: "Fake Update",
      body: "Spoofed update link",
      referenceId: "https://evil.example.com/app.apk",
      isRead: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Account Status RBAC (Active/Inactive/Suspended), self lastSeenAt tracking, and Priority Notices (individual targeting & seenByUids self-acknowledge)", async () => {
  await seedOrganization();
  const ts = pastTs();
  const ADMIN_UID = "admin_status_uid_25";
  const LEADER_UID = "leader_notice_uid_25";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const ws = db.collection("workspaces").doc("aerm_main");
    await ws.update({
      adminUids: [OWNER_UID, ADMIN_UID],
      updatedAt: ts,
    });
    await ws.collection("memberships").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-ADM25",
      memberIdNormalized: "AERM-ADM25",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation"],
      teamNames: ["Investigation"],
      role: "admin",
      isTechMember: false,
      designation: "Admin",
      displayName: "Ops Admin",
      email: "admin25@aerm.org",
      accountStatus: "active",
      allowedViewerUids: [OWNER_UID, ADMIN_UID, INV_MEMBER_UID, MEDIA_MEMBER_UID, LEADER_UID],
      createdAt: ts,
      updatedAt: ts,
    });
    await ws.collection("memberships").doc(LEADER_UID).set({
      uid: LEADER_UID,
      workspaceId: "aerm_main",
      memberIdDisplay: "AERM-LDR25",
      memberIdNormalized: "AERM-LDR25",
      teamId: "investigation",
      teamName: "Investigation",
      teamIds: ["investigation"],
      teamNames: ["Investigation"],
      role: "leader",
      isTechMember: false,
      designation: "Squad Leader",
      displayName: "Leader 25",
      email: "leader25@aerm.org",
      accountStatus: "active",
      allowedViewerUids: [OWNER_UID, ADMIN_UID, LEADER_UID],
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const oDb = ownerDb();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const memberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();
  const mediaDb = testEnv.authenticatedContext(MEDIA_MEMBER_UID).firestore();
  const leaderDb = testEnv.authenticatedContext(LEADER_UID).firestore();
  const ws = (db) => db.collection("workspaces").doc("aerm_main");

  // 1. Member CAN self-update lastSeenAt, CANNOT self-change accountStatus
  await assertSucceeds(
    ws(memberDb).collection("memberships").doc(INV_MEMBER_UID).update({
      lastSeenAt: pastTs(),
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    ws(memberDb).collection("memberships").doc(INV_MEMBER_UID).update({
      accountStatus: "inactive",
      updatedAt: pastTs(),
    })
  );

  // 2. Admin CAN toggle member between active and inactive
  await assertSucceeds(
    ws(adminDb).collection("memberships").doc(INV_MEMBER_UID).update({
      accountStatus: "inactive",
      updatedAt: pastTs(),
    })
  );
  await assertSucceeds(
    ws(adminDb).collection("memberships").doc(INV_MEMBER_UID).update({
      accountStatus: "active",
      updatedAt: pastTs(),
    })
  );

  // 3. Admin CANNOT suspend a member, and CANNOT modify Owner's status
  await assertFails(
    ws(adminDb).collection("memberships").doc(INV_MEMBER_UID).update({
      accountStatus: "suspended",
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    ws(adminDb).collection("memberships").doc(OWNER_UID).update({
      accountStatus: "inactive",
      updatedAt: pastTs(),
    })
  );

  // 4. Owner CAN suspend a member; Admin CANNOT reactivate a suspended member; Owner CAN reactivate
  await assertSucceeds(
    ws(oDb).collection("memberships").doc(INV_MEMBER_UID).update({
      accountStatus: "suspended",
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    ws(adminDb).collection("memberships").doc(INV_MEMBER_UID).update({
      accountStatus: "active",
      updatedAt: pastTs(),
    })
  );
  await assertSucceeds(
    ws(oDb).collection("memberships").doc(INV_MEMBER_UID).update({
      accountStatus: "active",
      updatedAt: pastTs(),
    })
  );

  // 5. Priority Notice targeted to specific individuals (INV_MEMBER_UID & LEADER_UID)
  await assertSucceeds(
    ws(adminDb).collection("announcements").doc("pnotice_indiv_1").set({
      workspaceId: "aerm_main",
      scope: "individual",
      targetTeamId: "individual",
      targetTeamName: "2 Selected Members",
      title: "Urgent Shift Handover",
      body: "Please confirm receipt before 6 PM.",
      authorUid: ADMIN_UID,
      authorName: "Ops Admin",
      authorRole: "admin",
      isPriorityNotice: true,
      targetMemberUids: [INV_MEMBER_UID, LEADER_UID],
      targetMemberNames: ["Rahul", "Leader 25"],
      seenByUids: [ADMIN_UID],
      fileName: "",
      mimeType: "",
      sizeBytes: 0,
      hasInlineAttachment: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Targeted member & leader CAN query via whereArrayContains('targetMemberUids', uid)
  const leaderNotices = await assertSucceeds(
    ws(leaderDb).collection("announcements").where("targetMemberUids", "array-contains", LEADER_UID).get()
  );
  if (leaderNotices.size !== 1) {
    throw new Error(`Expected 1 priority notice for leader, got ${leaderNotices.size}`);
  }
  // Unfiltered announcements list by Leader STILL FAILS
  await assertFails(ws(leaderDb).collection("announcements").get());

  // Untargeted member CANNOT read individual priority notice
  await assertFails(ws(mediaDb).collection("announcements").doc("pnotice_indiv_1").get());

  // Targeted member CAN self-acknowledge (append ONLY their own UID to seenByUids), CANNOT tamper title or remove existing readers
  await assertSucceeds(
    ws(memberDb).collection("announcements").doc("pnotice_indiv_1").update({
      seenByUids: [ADMIN_UID, INV_MEMBER_UID],
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    ws(memberDb).collection("announcements").doc("pnotice_indiv_1").update({
      title: "Tampered Notice",
      seenByUids: [ADMIN_UID, INV_MEMBER_UID],
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    ws(memberDb).collection("announcements").doc("pnotice_indiv_1").update({
      seenByUids: [INV_MEMBER_UID],
      updatedAt: pastTs(),
    })
  );

  // Admin CAN send 'notice' type notification and 'notice' emailOutbox
  await assertSucceeds(
    ws(adminDb).collection("notifications").doc("notif_pnotice_1").set({
      workspaceId: "aerm_main",
      recipientUid: LEADER_UID,
      senderUid: ADMIN_UID,
      teamId: "individual",
      type: "notice",
      title: "PRIORITY NOTICE: Urgent Shift Handover",
      body: "Please confirm receipt before 6 PM.",
      referenceId: "pnotice_indiv_1",
      isRead: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Push tokens are strictly self-owned, pushApiBaseUrl is Admin/Owner-only, and members can notify Owner", async () => {
  await seedOrganization();
  const ts = pastTs();
  const memberDb = testEnv.authenticatedContext(INV_MEMBER_UID).firestore();
  const otherDb = testEnv.authenticatedContext(MEDIA_MEMBER_UID).firestore();
  const oDb = ownerDb();

  // Member CAN register & update their own push token
  const tokenDoc = memberDb.collection("users").doc(INV_MEMBER_UID).collection("pushTokens").doc("tok_android_1");
  await assertSucceeds(
    tokenDoc.set({
      uid: INV_MEMBER_UID,
      token: "fcm_valid_registration_token_1234567890",
      platform: "android",
      deviceLabel: "Pixel 8",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(tokenDoc.get());
  await assertSucceeds(
    tokenDoc.update({
      token: "fcm_rotated_registration_token_9876543210",
      updatedAt: pastTs(),
    })
  );

  // Other user CANNOT read, list, create, update, or delete another user's push token
  await assertFails(
    otherDb.collection("users").doc(INV_MEMBER_UID).collection("pushTokens").doc("tok_android_1").get()
  );
  await assertFails(
    otherDb.collection("users").doc(INV_MEMBER_UID).collection("pushTokens").get()
  );
  await assertFails(
    otherDb.collection("users").doc(INV_MEMBER_UID).collection("pushTokens").doc("tok_spoof").set({
      uid: INV_MEMBER_UID,
      token: "fcm_spoofed_token_1234567890",
      platform: "web_ios",
      deviceLabel: "iPhone",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    otherDb.collection("users").doc(INV_MEMBER_UID).collection("pushTokens").doc("tok_android_1").delete()
  );

  // Invalid platform or short token rejected
  await assertFails(
    memberDb.collection("users").doc(INV_MEMBER_UID).collection("pushTokens").doc("tok_bad").set({
      uid: INV_MEMBER_UID,
      token: "short",
      platform: "android",
      deviceLabel: "Bad",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Owner CAN update pushApiBaseUrl on systemConfig/global; regular member CANNOT
  await assertSucceeds(
    oDb.collection("systemConfig").doc("global").update({
      pushApiBaseUrl: "https://aerm-app.vercel.app",
      updatedAt: pastTs(),
    })
  );
  await assertFails(
    memberDb.collection("systemConfig").doc("global").update({
      pushApiBaseUrl: "https://evil.example.com",
      updatedAt: pastTs(),
    })
  );

  // Regular workspace member CAN notify Owner on valid workspace events (e.g. task / meeting / notice)
  await assertSucceeds(
    memberDb.collection("workspaces").doc("aerm_main").collection("notifications").doc("notif_owner_copy_1").set({
      workspaceId: "aerm_main",
      recipientUid: OWNER_UID,
      senderUid: INV_MEMBER_UID,
      teamId: "investigation",
      type: "task",
      title: "Task Accepted: Audit",
      body: "Member accepted Audit task.",
      referenceId: "task_123",
      isRead: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Member CAN delete own token on sign-out
  await assertSucceeds(tokenDoc.delete());
});







