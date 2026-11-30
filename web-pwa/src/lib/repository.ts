import {
  collection,
  doc,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  deleteDoc,
  writeBatch,
  serverTimestamp,
  arrayUnion,
  runTransaction,
  query,
  where,
} from 'firebase/firestore';
import { auth, db, diagnoseFirestoreConnectivity } from './firebase';
import {
  WORKSPACE_ID,
  DESIGNATED_OWNER_EMAIL,
  ROLE_LABELS,
  belongsToTeam,
  type AccountStatus,
  type AttendanceStatus,
  type LeaveRequest,
  type MeetingPlatform,
  type MeetingRequest,
  type MemberJoinRequest,
  type MemberPrivatePii,
  type MemberRole,
  type MemberSlot,
  type SystemConfig,
  type WorkspaceAnnouncement,
  type WorkspaceMeeting,
  type WorkspaceMembership,
  type WorkspaceMeta,
  type WorkspaceTask,
} from '../types/aerm';

function requireDb() {
  if (!db) throw new Error('Firebase Firestore is not configured.');
  return db;
}

function requireUid(): string {
  const uid = auth?.currentUser?.uid;
  if (!uid) throw new Error('You must be signed in.');
  return uid;
}

function uidPrefix(uid: string): string {
  return uid.slice(0, 8);
}

function randomId(prefix: string): string {
  const bytes = new Uint8Array(8);
  crypto.getRandomValues(bytes);
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
  return `${prefix}_${hex}`;
}

async function resolveOwnerUid(sysConfig: SystemConfig | null): Promise<string> {
  if (sysConfig?.ownerUid) return sysConfig.ownerUid;
  try {
    const snap = await getDoc(doc(requireDb(), 'systemConfig', 'global'));
    return String(snap.get('ownerUid') || '').trim();
  } catch {
    return '';
  }
}

export async function dispatchWebPush(params: {
  recipientUids: string[];
  title: string;
  body: string;
  type: string;
  referenceId: string;
  notificationId?: string;
}): Promise<void> {
  const currentUser = auth?.currentUser;
  if (!currentUser || !params.recipientUids.length) return;
  try {
    const idToken = await currentUser.getIdToken();
    await fetch('/api/send-push', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${idToken}`,
      },
      body: JSON.stringify({
        recipientUids: Array.from(new Set(params.recipientUids)).slice(0, 450),
        title: params.title.slice(0, 140),
        body: params.body.slice(0, 600),
        type: params.type,
        referenceId: params.referenceId.slice(0, 128),
        notificationId: params.notificationId?.slice(0, 128),
      }),
    });
  } catch {
    // Non-blocking: Firestore notification document is already saved
  }
}

// ---------------------------------------------------------------------------
// Last Seen Heartbeat & Profile
// ---------------------------------------------------------------------------
export async function touchLastSeen(): Promise<void> {
  const uid = requireUid();
  await updateDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'memberships', uid), {
    lastSeenAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
}

export async function findAssignedSlotsForUser(email: string, uid: string): Promise<MemberSlot[]> {
  const database = requireDb();
  const colRef = collection(database, 'workspaces', WORKSPACE_ID, 'memberSlots');
  const results = new Map<string, MemberSlot>();
  const cleanEmail = email.trim().toLowerCase();

  if (cleanEmail) {
    try {
      const byEmail = await getDocs(query(colRef, where('assignedEmail', '==', cleanEmail)));
      byEmail.docs.forEach((d) => {
        const s = { id: d.id, ...d.data() } as MemberSlot;
        if (!s.claimedByUid || s.claimedByUid === uid) {
          results.set(s.id, s);
        }
      });
    } catch {
      // Non-fatal
    }
  }
  if (uid) {
    try {
      const byUid = await getDocs(query(colRef, where('claimedByUid', '==', uid)));
      byUid.docs.forEach((d) => {
        const s = { id: d.id, ...d.data() } as MemberSlot;
        results.set(s.id, s);
      });
    } catch {
      // Non-fatal
    }
  }
  return Array.from(results.values());
}

export async function claimMemberSlot(params: {
  rawMemberId: string;
  displayName: string;
  email: string;
}): Promise<WorkspaceMembership> {
  const uid = requireUid();
  const database = requireDb();
  const trimmed = params.rawMemberId.trim();
  const normalized = trimmed.toUpperCase().replace(/[^A-Z0-9-]/g, '');
  if (normalized.length < 2) {
    throw new Error('Enter a valid Member ID (at least 2 alphanumeric characters, e.g. AERM-01).');
  }

  const fetchSlot = async () => {
    const primaryRef = doc(database, 'workspaces', WORKSPACE_ID, 'memberSlots', normalized);
    const primarySnap = await getDoc(primaryRef);
    if (primarySnap.exists()) {
      return { ref: primaryRef, snap: primarySnap };
    }
    if (trimmed !== normalized && /^[A-Za-z0-9-]{2,40}$/.test(trimmed)) {
      const exactRef = doc(database, 'workspaces', WORKSPACE_ID, 'memberSlots', trimmed);
      const exactSnap = await getDoc(exactRef);
      if (exactSnap.exists()) {
        return { ref: exactRef, snap: exactSnap };
      }
    }
    return { ref: primaryRef, snap: primarySnap };
  };

  let slotResult: Awaited<ReturnType<typeof fetchSlot>>;
  try {
    slotResult = await fetchSlot();
  } catch (err: unknown) {
    const rawMsg = err instanceof Error ? err.message : 'Could not reach AERM Firestore.';
    if (/offline|unavailable/i.test(rawMsg)) {
      const diag = await diagnoseFirestoreConnectivity().catch(() => null);
      if (diag) throw new Error(diag);
    }
    throw err;
  }
  const slotRef = slotResult.ref;
  const slotSnap = slotResult.snap;
  if (!slotSnap.exists()) {
    throw new Error(
      `Member ID "${trimmed}" was not found in AERM. Check the exact ID in Admin Console -> Invites, or sign in with the Google account already registered on Android.`
    );
  }
  const slot = { id: slotSnap.id, ...slotSnap.data() } as MemberSlot;
  if (slot.claimedByUid && slot.claimedByUid !== uid) {
    throw new Error(`Member ID "${slot.memberIdDisplay || trimmed}" has already been claimed by another account.`);
  }
  if (slot.role === 'owner') {
    throw new Error(`Only ${DESIGNATED_OWNER_EMAIL} can hold the Owner role.`);
  }
  const cleanEmail = params.email.trim().toLowerCase() || (slot.assignedEmail || '').trim().toLowerCase();
  if (slot.assignedEmail && slot.assignedEmail.trim().toLowerCase() !== cleanEmail) {
    throw new Error(`Member ID "${slot.memberIdDisplay}" is assigned to ${slot.assignedEmail}. Sign in with that Google account.`);
  }
  if (!slot.teamId) {
    throw new Error('This invite slot is missing a team assignment. Ask your Admin to update the invite.');
  }

  const slotNormId = (slot.memberIdNormalized || slotSnap.id).trim();
  const slotDisplayId = (slot.memberIdDisplay || slotNormId).trim().slice(0, 40);
  const slotTeamName = (slot.teamName || slot.teamId).trim().slice(0, 80);
  const finalDesignation =
    (slot.designation || '').trim()
      ? slot.designation.slice(0, 100)
      : (ROLE_LABELS[slot.role] || 'Member').slice(0, 100);
  const finalDisplayName =
    params.displayName.trim().slice(0, 100) || cleanEmail.split('@')[0] || 'Member';
  const teamRoles: Record<string, string> =
    slot.role !== 'admin' && slot.role !== 'core' && slot.teamId !== 'executive'
      ? { [slot.teamId]: slot.role }
      : {};
  const allowedViewerUids = Array.from(new Set([uid, ...(slot.workspaceAdminUids || [])])).slice(0, 200);

  const memberRef = doc(database, 'workspaces', WORKSPACE_ID, 'memberships', uid);
  const existingMember = await getDoc(memberRef).catch(() => null);
  const createdAtValue =
    existingMember?.exists() && existingMember.get('createdAt')
      ? existingMember.get('createdAt')
      : serverTimestamp();

  const batch = writeBatch(database);
  batch.update(slotRef, {
    claimedByUid: uid,
    updatedAt: serverTimestamp(),
  });
  batch.set(memberRef, {
    uid,
    workspaceId: WORKSPACE_ID,
    memberIdDisplay: slotDisplayId,
    memberIdNormalized: slotNormId,
    teamId: slot.teamId,
    teamName: slotTeamName,
    teamIds: [slot.teamId],
    teamNames: [slotTeamName],
    teamRoles,
    role: slot.role,
    isTechMember: Boolean(slot.isTechMember),
    accountStatus: 'active',
    designation: finalDesignation,
    displayName: finalDisplayName,
    email: cleanEmail.slice(0, 120),
    allowedViewerUids,
    createdAt: createdAtValue,
    updatedAt: serverTimestamp(),
  });
  await batch.commit();

  return {
    id: uid,
    uid,
    workspaceId: WORKSPACE_ID,
    memberIdDisplay: slotDisplayId,
    memberIdNormalized: slotNormId,
    teamId: slot.teamId,
    teamName: slotTeamName,
    teamIds: [slot.teamId],
    teamNames: [slotTeamName],
    teamRoles,
    role: slot.role,
    isTechMember: Boolean(slot.isTechMember),
    accountStatus: 'active',
    designation: finalDesignation,
    displayName: finalDisplayName,
    email: cleanEmail.slice(0, 120),
    allowedViewerUids,
  };
}

export async function updateMyDisplayName(displayName: string): Promise<void> {
  const uid = requireUid();
  const clean = displayName.trim().slice(0, 100);
  if (!clean) throw new Error('Display name cannot be empty.');
  await updateDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'memberships', uid), {
    displayName: clean,
    updatedAt: serverTimestamp(),
  });
}

export async function loadPrivatePii(memberUid: string): Promise<MemberPrivatePii | null> {
  const snap = await getDoc(
    doc(requireDb(), 'workspaces', WORKSPACE_ID, 'memberships', memberUid, 'private', 'pii')
  );
  return snap.exists() ? (snap.data() as MemberPrivatePii) : null;
}

export async function savePrivatePii(
  membership: WorkspaceMembership,
  input: { fullName: string; phoneNumber: string; aadhaarNumber: string; dateOfBirth: string }
): Promise<void> {
  const ref = doc(
    requireDb(),
    'workspaces',
    WORKSPACE_ID,
    'memberships',
    membership.uid,
    'private',
    'pii'
  );
  const existing = await getDoc(ref);
  const phone = input.phoneNumber.replace(/\D/g, '').slice(0, 10);
  const aadhaar = input.aadhaarNumber.replace(/\D/g, '').slice(0, 12);
  await setDoc(ref, {
    uid: membership.uid,
    workspaceId: WORKSPACE_ID,
    fullName: input.fullName.trim().slice(0, 100) || membership.displayName,
    email: membership.email,
    phoneNumber: phone,
    aadhaarNumber: aadhaar,
    dateOfBirth: input.dateOfBirth.trim().slice(0, 20),
    designation: membership.designation || 'Member',
    teamName: membership.teamName || 'Organization',
    createdAt: existing.exists() && existing.get('createdAt') ? existing.get('createdAt') : serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
}

// ---------------------------------------------------------------------------
// Tasks (Always notifies Owner + Team/Assignees + Instant Push)
// ---------------------------------------------------------------------------
export async function createTask(params: {
  title: string;
  description: string;
  teamId: string;
  teamName: string;
  assigneeUids: string[];
  assigneeNames: string[];
  deadlineEpochMs: number;
  requiredHours: number;
  checkpointTitles: string[];
  isPriority: boolean;
  createdByName: string;
  memberships: WorkspaceMembership[];
  sysConfig: SystemConfig | null;
}): Promise<string> {
  const uid = requireUid();
  const database = requireDb();
  const taskId = randomId('task');
  const cleanCheckpoints = params.checkpointTitles.map((s) => s.trim()).filter(Boolean).slice(0, 30);
  const checkpoints = cleanCheckpoints.length ? cleanCheckpoints : ['Initial Draft', 'Review', 'Completed'];
  const cpIds = checkpoints.map((_, i) => `cp_${i + 1}`);
  const cpFlags = checkpoints.map(() => false);
  const cleanAssignees = Array.from(new Set(params.assigneeUids)).slice(0, 50);
  const nowMs = Date.now();
  const ownerUid = await resolveOwnerUid(params.sysConfig);

  const teamMembers = params.memberships.filter(
    (m) => (m.accountStatus || 'active') !== 'suspended' && (belongsToTeam(m, params.teamId) || cleanAssignees.includes(m.uid))
  );
  const ownerPoolUids = params.memberships
    .filter((m) => m.role === 'owner' || m.email.toLowerCase() === DESIGNATED_OWNER_EMAIL)
    .map((m) => m.uid);
  const viewers = Array.from(new Set([...teamMembers.map((m) => m.uid), ...cleanAssignees, ...ownerPoolUids, uid])).slice(0, 200);

  const batch = writeBatch(database);
  batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'tasks', taskId), {
    workspaceId: WORKSPACE_ID,
    title: params.title.trim().slice(0, 140),
    description: params.description.trim().slice(0, 2000),
    teamId: params.teamId,
    teamName: params.teamName,
    assigneeUids: cleanAssignees,
    assigneeNames: params.assigneeNames.slice(0, 50),
    allowedViewerUids: viewers,
    deadlineEpochMs: Math.max(0, Math.floor(params.deadlineEpochMs)),
    requiredHours: Math.max(0, Math.min(5000, Math.floor(params.requiredHours))),
    status: params.isPriority ? 'ongoing' : 'not_started',
    checkpointIds: cpIds,
    checkpointTitles: checkpoints,
    checkpointDoneFlags: cpFlags,
    acceptedByUids: params.isPriority ? cleanAssignees : [],
    acceptedAtByUid: params.isPriority ? Object.fromEntries(cleanAssignees.map((id) => [id, nowMs])) : {},
    requiresAcceptance: !params.isPriority,
    isPriority: params.isPriority,
    createdByUid: uid,
    createdByName: params.createdByName.trim().slice(0, 100) || 'Member',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });

  const targetUids = Array.from(
    new Set([...teamMembers.map((m) => m.uid), ...ownerPoolUids, ...(ownerUid ? [ownerUid] : [])])
  ).slice(0, 450);

  const notifTitle = params.isPriority
    ? `PRIORITY Task (${params.teamName}): ${params.title.trim()}`.slice(0, 140)
    : `New Task Request (${params.teamName}): ${params.title.trim()}`.slice(0, 140);
  const assigneeLabel = params.assigneeNames.length ? params.assigneeNames.join(', ') : params.teamName;
  const notifBody = params.isPriority
    ? `Priority task auto-accepted in Ongoing • Assigned to: ${assigneeLabel} • By ${params.createdByName}`.slice(0, 600)
    : `Assigned to: ${assigneeLabel} • By ${params.createdByName}. Tap to accept.`.slice(0, 600);

  targetUids.forEach((recipientUid) => {
    const notifId = `task_${taskId}_${recipientUid}`.slice(0, 128);
    batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'notifications', notifId), {
      workspaceId: WORKSPACE_ID,
      recipientUid,
      senderUid: uid,
      teamId: params.teamId,
      type: 'task',
      title: notifTitle,
      body: notifBody,
      referenceId: taskId,
      isRead: false,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  });

  await batch.commit();
  void dispatchWebPush({
    recipientUids: targetUids,
    title: notifTitle,
    body: notifBody,
    type: 'task',
    referenceId: taskId,
    notificationId: `task_${taskId}`,
  });
  return taskId;
}

export async function acceptTask(
  task: WorkspaceTask,
  accepterName: string,
  sysConfig: SystemConfig | null
): Promise<void> {
  const uid = requireUid();
  const database = requireDb();
  const taskRef = doc(database, 'workspaces', WORKSPACE_ID, 'tasks', task.id);

  await runTransaction(database, async (tx) => {
    const snap = await tx.get(taskRef);
    if (!snap.exists()) throw new Error('Task not found.');
    const current = snap.data() as WorkspaceTask;
    if (current.status === 'completed') return;
    const accepted = Array.from(new Set([...(current.acceptedByUids || []), uid])).slice(0, 50);
    const acceptedAt = { ...(current.acceptedAtByUid || {}) };
    if (!acceptedAt[uid]) acceptedAt[uid] = Date.now();
    tx.update(taskRef, {
      acceptedByUids: accepted,
      acceptedAtByUid: acceptedAt,
      status: current.status === 'not_started' ? 'ongoing' : current.status,
      updatedAt: serverTimestamp(),
    });
  });

  const ownerUid = await resolveOwnerUid(sysConfig);
  const targets = Array.from(
    new Set([task.createdByUid, ownerUid].filter((id) => Boolean(id) && id !== uid))
  );
  const title = `Task Accepted: ${task.title}`.slice(0, 140);
  const body = `${accepterName} accepted '${task.title}' (${task.teamName}).`.slice(0, 600);
  for (const recipientUid of targets) {
    const notifId = `task_acc_${task.id}_${uidPrefix(uid)}_${uidPrefix(recipientUid)}`.slice(0, 128);
    await setDoc(doc(database, 'workspaces', WORKSPACE_ID, 'notifications', notifId), {
      workspaceId: WORKSPACE_ID,
      recipientUid,
      senderUid: uid,
      teamId: task.teamId || 'executive',
      type: 'task',
      title,
      body,
      referenceId: task.id,
      isRead: false,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }).catch(() => {});
  }
  if (targets.length) {
    void dispatchWebPush({ recipientUids: targets, title, body, type: 'task', referenceId: task.id });
  }
}

export async function toggleTaskCheckpoint(task: WorkspaceTask, index: number): Promise<void> {
  requireUid();
  const database = requireDb();
  const taskRef = doc(database, 'workspaces', WORKSPACE_ID, 'tasks', task.id);
  await runTransaction(database, async (tx) => {
    const snap = await tx.get(taskRef);
    if (!snap.exists()) throw new Error('Task not found.');
    const cur = snap.data() as WorkspaceTask;
    const flags = [...(cur.checkpointDoneFlags || [])];
    if (index < 0 || index >= flags.length) return;
    flags[index] = !flags[index];
    const doneCount = flags.filter(Boolean).length;
    const status = doneCount === 0 ? 'not_started' : doneCount === flags.length ? 'completed' : 'ongoing';
    tx.update(taskRef, {
      checkpointDoneFlags: flags,
      status,
      updatedAt: serverTimestamp(),
    });
  });
}

export async function deleteTask(taskId: string): Promise<void> {
  requireUid();
  await deleteDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'tasks', taskId));
}

// ---------------------------------------------------------------------------
// Announcements & Priority Notices (All / Team / Individual + Seen By + Owner)
// ---------------------------------------------------------------------------
export async function createAnnouncementOrNotice(params: {
  title: string;
  body: string;
  scope: 'all_teams' | 'specific_team' | 'individual';
  targetTeamId: string;
  targetTeamName: string;
  targetMemberUids: string[];
  targetMemberNames: string[];
  isPriorityNotice: boolean;
  authorName: string;
  authorRole: MemberRole;
  memberships: WorkspaceMembership[];
  sysConfig: SystemConfig | null;
}): Promise<string> {
  const uid = requireUid();
  const database = requireDb();
  const annId = randomId(params.isPriorityNotice ? 'pnotice' : 'ann');
  const ownerUid = await resolveOwnerUid(params.sysConfig);
  const nonSuspended = params.memberships.filter((m) => (m.accountStatus || 'active') !== 'suspended');

  const payload: Record<string, unknown> = {
    workspaceId: WORKSPACE_ID,
    title: params.title.trim().slice(0, 140),
    body: params.body.trim().slice(0, 2000),
    scope: params.scope,
    targetTeamId:
      params.scope === 'all_teams'
        ? 'all'
        : params.scope === 'individual'
        ? 'individual'
        : params.targetTeamId,
    targetTeamName: params.targetTeamName.trim().slice(0, 120) || 'All Teams',
    authorUid: uid,
    authorName: params.authorName.trim().slice(0, 100) || 'Admin',
    authorRole: params.authorRole,
    isPriorityNotice: params.isPriorityNotice,
    seenByUids: [uid],
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };

  let targetMembers: WorkspaceMembership[] = [];
  if (params.scope === 'individual') {
    const picked = Array.from(new Set(params.targetMemberUids)).slice(0, 200);
    payload.targetMemberUids = picked;
    payload.targetMemberNames = params.targetMemberNames.slice(0, 200);
    targetMembers = nonSuspended.filter((m) => picked.includes(m.uid));
  } else if (params.scope === 'specific_team') {
    targetMembers = nonSuspended.filter(
      (m) => belongsToTeam(m, params.targetTeamId) || m.role === 'owner' || m.role === 'admin'
    );
  } else {
    targetMembers = nonSuspended;
  }

  if (!params.isPriorityNotice) {
    targetMembers = targetMembers.filter((m) => m.role !== 'leader');
  }

  const ownerPoolUids = nonSuspended
    .filter((m) => m.role === 'owner' || m.email.toLowerCase() === DESIGNATED_OWNER_EMAIL)
    .map((m) => m.uid);
  const finalNotifUids = Array.from(
    new Set([...targetMembers.map((m) => m.uid), ...ownerPoolUids, ...(ownerUid ? [ownerUid] : [])])
  ).slice(0, 450);

  const notifType = params.isPriorityNotice ? 'notice' : 'announcement';
  const prefix = params.isPriorityNotice ? 'PRIORITY NOTICE' : 'Announcement';
  const notifTitle = `${prefix} (${payload.targetTeamName}): ${params.title.trim()}`.slice(0, 140);
  const notifBody = `By ${params.authorName}: ${params.body.trim().slice(0, 160)}`.slice(0, 600);

  const batch = writeBatch(database);
  batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'announcements', annId), payload);
  finalNotifUids.forEach((recipientUid) => {
    const m = nonSuspended.find((item) => item.uid === recipientUid);
    const notifId = `${params.isPriorityNotice ? 'notice' : 'ann'}_${annId}_${recipientUid}`.slice(0, 128);
    const notifTeamId =
      params.scope === 'specific_team' ? params.targetTeamId : m?.teamId || 'all';
    batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'notifications', notifId), {
      workspaceId: WORKSPACE_ID,
      recipientUid,
      senderUid: uid,
      teamId: notifTeamId.slice(0, 60),
      type: notifType,
      title: notifTitle,
      body: notifBody,
      referenceId: annId,
      isRead: false,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  });

  await batch.commit();
  void dispatchWebPush({
    recipientUids: finalNotifUids,
    title: notifTitle,
    body: notifBody,
    type: notifType,
    referenceId: annId,
    notificationId: `${notifType}_${annId}`,
  });
  return annId;
}

export async function acknowledgePriorityNotice(announcementId: string): Promise<void> {
  const uid = requireUid();
  await updateDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'announcements', announcementId), {
    seenByUids: arrayUnion(uid),
    updatedAt: serverTimestamp(),
  });
}

export async function deleteAnnouncement(announcementId: string): Promise<void> {
  requireUid();
  await deleteDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'announcements', announcementId));
}

// ---------------------------------------------------------------------------
// Live Stream Feed Posts
// ---------------------------------------------------------------------------
export async function createFeedPost(params: {
  caption: string;
  teamId: string;
  teamName: string;
  authorName: string;
  authorEmail: string;
  fileName: string;
  driveWebUrl: string;
  memberships: WorkspaceMembership[];
}): Promise<string> {
  const uid = requireUid();
  const postId = randomId('post');
  const viewers = Array.from(new Set([...params.memberships.map((m) => m.uid), uid])).slice(0, 200);
  await setDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'feedPosts', postId), {
    workspaceId: WORKSPACE_ID,
    authorUid: uid,
    authorName: params.authorName.trim().slice(0, 100) || 'Member',
    teamId: params.teamId || 'executive',
    teamName: params.teamName || 'Organization',
    caption: params.caption.trim().slice(0, 1000),
    fileName: params.fileName.trim().slice(0, 200) || 'Update',
    mimeType: 'text/plain',
    sizeBytes: 0,
    driveFileId: postId,
    driveWebUrl: params.driveWebUrl.trim().slice(0, 500) || 'https://aerm.workspace/update',
    storageOwnerEmail: params.authorEmail.trim().slice(0, 120) || DESIGNATED_OWNER_EMAIL,
    allowedViewerUids: viewers,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  return postId;
}

// ---------------------------------------------------------------------------
// Meetings & Meeting Requests (Owner always notified + Instant Push)
// ---------------------------------------------------------------------------
export async function scheduleMeeting(params: {
  subject: string;
  description: string;
  platform: MeetingPlatform;
  meetingLink: string;
  scheduledAtEpochMs: number;
  scope: 'all_teams' | 'specific_team' | 'individual';
  targetTeamId: string;
  targetTeamName: string;
  invitedMemberUids: string[];
  invitedMemberNames: string[];
  organizerName: string;
  memberships: WorkspaceMembership[];
  workspaceAdminUids: string[];
  sysConfig: SystemConfig | null;
}): Promise<string> {
  const uid = requireUid();
  const database = requireDb();
  const meetingId = randomId('meet');
  const ownerUid = await resolveOwnerUid(params.sysConfig);
  const nonSuspended = params.memberships.filter((m) => (m.accountStatus || 'active') !== 'suspended');

  const targetMembers =
    params.scope === 'all_teams'
      ? nonSuspended
      : params.scope === 'specific_team'
      ? nonSuspended.filter((m) => belongsToTeam(m, params.targetTeamId))
      : nonSuspended.filter((m) => params.invitedMemberUids.includes(m.uid));

  const viewers = Array.from(
    new Set([...targetMembers.map((m) => m.uid), ...params.invitedMemberUids, ...params.workspaceAdminUids, uid])
  ).slice(0, 200);

  const targetTeamId =
    params.scope === 'all_teams'
      ? 'all'
      : params.scope === 'individual'
      ? 'individual'
      : params.targetTeamId;

  const batch = writeBatch(database);
  batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'meetings', meetingId), {
    workspaceId: WORKSPACE_ID,
    subject: params.subject.trim().slice(0, 140),
    description: params.description.trim().slice(0, 1000),
    platform: params.platform,
    meetingLink: params.meetingLink.trim().slice(0, 500),
    scheduledAtEpochMs: Math.max(0, Math.floor(params.scheduledAtEpochMs)),
    organizerUid: uid,
    organizerName: params.organizerName.trim().slice(0, 100) || 'Organizer',
    scope: params.scope,
    targetTeamId,
    targetTeamName: params.targetTeamName.trim().slice(0, 160) || 'All Teams',
    targetTeamIds: params.scope === 'specific_team' ? [params.targetTeamId] : [],
    targetTeamNames: params.scope === 'specific_team' ? [params.targetTeamName] : [],
    invitedMemberUids: params.invitedMemberUids.slice(0, 100),
    invitedMemberNames: params.invitedMemberNames.slice(0, 100),
    allowedViewerUids: viewers,
    status: 'scheduled',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });

  const ownerPoolUids = nonSuspended
    .filter((m) => m.role === 'owner' || m.email.toLowerCase() === DESIGNATED_OWNER_EMAIL)
    .map((m) => m.uid);
  const notifUids = Array.from(
    new Set([...targetMembers.map((m) => m.uid), ...params.invitedMemberUids, ...ownerPoolUids, ...(ownerUid ? [ownerUid] : [])])
  ).slice(0, 450);

  const notifTitle = `Meeting: ${params.subject.trim()}`.slice(0, 140);
  const notifBody = `Scheduled by ${params.organizerName} (${params.targetTeamName}).`.slice(0, 600);
  notifUids.forEach((recipientUid) => {
    const m = nonSuspended.find((x) => x.uid === recipientUid);
    const notifId = `meet_${meetingId}_${recipientUid}`.slice(0, 128);
    batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'notifications', notifId), {
      workspaceId: WORKSPACE_ID,
      recipientUid,
      senderUid: uid,
      teamId: params.scope === 'specific_team' ? params.targetTeamId : m?.teamId || 'all',
      type: 'meeting',
      title: notifTitle,
      body: notifBody,
      referenceId: meetingId,
      isRead: false,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  });

  await batch.commit();
  void dispatchWebPush({
    recipientUids: notifUids,
    title: notifTitle,
    body: notifBody,
    type: 'meeting',
    referenceId: meetingId,
    notificationId: `meet_${meetingId}`,
  });
  return meetingId;
}

export async function saveMeetingMom(meeting: WorkspaceMeeting, momSummary: string, actorName: string): Promise<void> {
  const uid = requireUid();
  await updateDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'meetings', meeting.id), {
    status: 'completed',
    momSummary: momSummary.trim().slice(0, 4000),
    momSubmittedByUid: uid,
    momSubmittedByName: actorName.trim().slice(0, 100),
    momSubmittedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
}

export async function submitMeetingRequest(params: {
  subject: string;
  description: string;
  platform: MeetingPlatform;
  meetingLink: string;
  scheduledAtEpochMs: number;
  teamId: string;
  teamName: string;
  requestedByName: string;
  memberships: WorkspaceMembership[];
  sysConfig: SystemConfig | null;
}): Promise<string> {
  const uid = requireUid();
  const database = requireDb();
  const requestId = randomId('mreq');
  const ownerUid = await resolveOwnerUid(params.sysConfig);

  const approverUids = Array.from(
    new Set([
      ...params.memberships
        .filter((m) => (m.accountStatus || 'active') !== 'suspended' && (m.role === 'owner' || m.role === 'admin' || (m.role === 'team_head' && belongsToTeam(m, params.teamId))))
        .map((m) => m.uid),
      ...(ownerUid ? [ownerUid] : []),
    ])
  ).slice(0, 50);

  const title = `Meeting Request (${params.teamName}): ${params.subject.trim()}`.slice(0, 140);
  const body = `${params.requestedByName} requested a meeting. Review in Meets.`.slice(0, 600);

  const batch = writeBatch(database);
  batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'meetingRequests', requestId), {
    workspaceId: WORKSPACE_ID,
    requestedByUid: uid,
    requestedByName: params.requestedByName.trim().slice(0, 100),
    teamId: params.teamId,
    teamName: params.teamName,
    subject: params.subject.trim().slice(0, 140),
    description: params.description.trim().slice(0, 1000),
    platform: params.platform,
    meetingLink: params.meetingLink.trim().slice(0, 500),
    scheduledAtEpochMs: Math.max(0, Math.floor(params.scheduledAtEpochMs)),
    status: 'pending',
    reviewedByUid: '',
    reviewedByName: '',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });

  approverUids.forEach((recipientUid) => {
    const notifId = `mreq_${requestId}_${recipientUid}`.slice(0, 128);
    batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'notifications', notifId), {
      workspaceId: WORKSPACE_ID,
      recipientUid,
      senderUid: uid,
      teamId: params.teamId,
      type: 'meeting_request',
      title,
      body,
      referenceId: requestId,
      isRead: false,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  });

  await batch.commit();
  void dispatchWebPush({ recipientUids: approverUids, title, body, type: 'meeting_request', referenceId: requestId });
  return requestId;
}

export async function resolveMeetingRequest(params: {
  request: MeetingRequest;
  approve: boolean;
  reviewerName: string;
  memberships: WorkspaceMembership[];
  workspaceAdminUids: string[];
  sysConfig: SystemConfig | null;
}): Promise<void> {
  const reviewerUid = requireUid();
  const database = requireDb();
  let createdMeetingId = '';
  if (params.approve) {
    createdMeetingId = await scheduleMeeting({
      subject: params.request.subject,
      description: params.request.description,
      platform: params.request.platform,
      meetingLink: params.request.meetingLink,
      scheduledAtEpochMs: params.request.scheduledAtEpochMs,
      scope: 'specific_team',
      targetTeamId: params.request.teamId,
      targetTeamName: params.request.teamName,
      invitedMemberUids: params.request.invitedMemberUids || [],
      invitedMemberNames: params.request.invitedMemberNames || [],
      organizerName: params.request.requestedByName || params.reviewerName,
      memberships: params.memberships,
      workspaceAdminUids: params.workspaceAdminUids,
      sysConfig: params.sysConfig,
    });
  }

  await updateDoc(doc(database, 'workspaces', WORKSPACE_ID, 'meetingRequests', params.request.id), {
    status: params.approve ? 'approved' : 'rejected',
    reviewedByUid: reviewerUid,
    reviewedByName: params.reviewerName.trim().slice(0, 100),
    reviewedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });

  const ownerUid = await resolveOwnerUid(params.sysConfig);
  const targets = Array.from(
    new Set([params.request.requestedByUid, ownerUid].filter((id) => Boolean(id) && id !== reviewerUid))
  );
  const title = (params.approve ? `Meeting Request Approved: ${params.request.subject}` : `Meeting Request Declined: ${params.request.subject}`).slice(0, 140);
  const body = `${params.reviewerName} ${params.approve ? 'approved' : 'declined'} meeting request for ${params.request.teamName}.`.slice(0, 600);
  for (const recipientUid of targets) {
    const notifId = `mreq_dec_${params.request.id}_${uidPrefix(recipientUid)}`.slice(0, 128);
    await setDoc(doc(database, 'workspaces', WORKSPACE_ID, 'notifications', notifId), {
      workspaceId: WORKSPACE_ID,
      recipientUid,
      senderUid: reviewerUid,
      teamId: params.request.teamId,
      type: 'meeting_request',
      title,
      body,
      referenceId: createdMeetingId || params.request.id,
      isRead: false,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }).catch(() => {});
  }
  if (targets.length) {
    void dispatchWebPush({
      recipientUids: targets,
      title,
      body,
      type: 'meeting_request',
      referenceId: createdMeetingId || params.request.id,
    });
  }
}

// ---------------------------------------------------------------------------
// Attendance & Leave Requests
// ---------------------------------------------------------------------------
export async function markAttendance(params: {
  target: WorkspaceMembership;
  dateKey: string;
  status: AttendanceStatus;
  note: string;
  markedByName: string;
}): Promise<void> {
  const uid = requireUid();
  const database = requireDb();
  const docId = `${params.dateKey}_${params.target.uid}`;
  const ref = doc(database, 'workspaces', WORKSPACE_ID, 'attendance', docId);
  const existing = await getDoc(ref);
  await setDoc(ref, {
    workspaceId: WORKSPACE_ID,
    uid: params.target.uid,
    displayName: params.target.displayName,
    teamId: params.target.teamId || 'executive',
    teamName: params.target.teamName || 'Organization',
    dateKey: params.dateKey,
    status: params.status,
    note: params.note.trim().slice(0, 300),
    markedByUid: uid,
    markedByName: params.markedByName.trim().slice(0, 100),
    createdAt: existing.exists() && existing.get('createdAt') ? existing.get('createdAt') : serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
}

export async function submitLeaveRequest(params: {
  membership: WorkspaceMembership;
  startDateKey: string;
  endDateKey: string;
  reason: string;
  memberships: WorkspaceMembership[];
  sysConfig: SystemConfig | null;
}): Promise<string> {
  const uid = requireUid();
  const database = requireDb();
  const requestId = randomId('leave');
  const safeEnd = params.endDateKey >= params.startDateKey ? params.endDateKey : params.startDateKey;
  const ownerUid = await resolveOwnerUid(params.sysConfig);
  const adminUids = Array.from(
    new Set([
      ...params.memberships.filter((m) => m.role === 'owner' || m.role === 'admin').map((m) => m.uid),
      ...(ownerUid ? [ownerUid] : []),
    ])
  ).slice(0, 25);

  const title = `Leave Request: ${params.membership.displayName}`.slice(0, 140);
  const body = `${params.membership.displayName} (${params.membership.teamName}) requested leave (${params.startDateKey} to ${safeEnd}). ${params.reason.trim()}`.slice(0, 600);

  const batch = writeBatch(database);
  batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'leaveRequests', requestId), {
    workspaceId: WORKSPACE_ID,
    uid,
    displayName: params.membership.displayName,
    teamId: params.membership.teamId || 'executive',
    teamName: params.membership.teamName || 'Organization',
    startDateKey: params.startDateKey,
    endDateKey: safeEnd,
    reason: params.reason.trim().slice(0, 500),
    status: 'pending',
    reviewedByUid: '',
    reviewedByName: '',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });

  adminUids.forEach((recipientUid) => {
    const notifId = randomId('notif');
    batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'notifications', notifId), {
      workspaceId: WORKSPACE_ID,
      recipientUid,
      senderUid: uid,
      teamId: params.membership.teamId || 'executive',
      type: 'leave_request',
      title,
      body,
      referenceId: requestId,
      isRead: false,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  });

  await batch.commit();
  void dispatchWebPush({ recipientUids: adminUids, title, body, type: 'leave_request', referenceId: requestId });
  return requestId;
}

export async function resolveLeaveRequest(params: {
  request: LeaveRequest;
  approve: boolean;
  reviewerName: string;
  sysConfig: SystemConfig | null;
}): Promise<void> {
  const reviewerUid = requireUid();
  const database = requireDb();
  const ownerUid = await resolveOwnerUid(params.sysConfig);
  const targets = Array.from(
    new Set([params.request.uid, ...(ownerUid && ownerUid !== reviewerUid ? [ownerUid] : [])])
  );
  const title = params.approve ? 'Leave Approved' : 'Leave Declined';
  const body = `${params.request.displayName}'s leave (${params.request.startDateKey} to ${params.request.endDateKey}) was ${params.approve ? 'approved' : 'declined'} by ${params.reviewerName}.`.slice(0, 600);

  const batch = writeBatch(database);
  batch.update(doc(database, 'workspaces', WORKSPACE_ID, 'leaveRequests', params.request.id), {
    status: params.approve ? 'approved' : 'declined',
    reviewedByUid: reviewerUid,
    reviewedByName: params.reviewerName.trim().slice(0, 100),
    reviewedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  targets.forEach((recipientUid) => {
    batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'notifications', randomId('notif')), {
      workspaceId: WORKSPACE_ID,
      recipientUid,
      senderUid: reviewerUid,
      teamId: params.request.teamId || 'executive',
      type: 'leave_request',
      title,
      body,
      referenceId: params.request.id,
      isRead: false,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  });
  await batch.commit();
  void dispatchWebPush({ recipientUids: targets, title, body, type: 'leave_request', referenceId: params.request.id });
}

// ---------------------------------------------------------------------------
// Admin Console Operations (Teams, Account Status, Invites, System Controls)
// ---------------------------------------------------------------------------
export async function saveWorkspaceTeams(
  meta: WorkspaceMeta,
  teamIds: string[],
  teamNames: string[]
): Promise<void> {
  requireUid();
  await updateDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID), {
    teamIds,
    teamNames,
    updatedAt: serverTimestamp(),
  });
}

export async function updateMemberAccountStatus(
  memberUid: string,
  status: AccountStatus
): Promise<void> {
  requireUid();
  await updateDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'memberships', memberUid), {
    accountStatus: status,
    updatedAt: serverTimestamp(),
  });
}

export async function updateMemberRoleAndTeam(params: {
  member: WorkspaceMembership;
  role: MemberRole;
  teamId: string;
  teamName: string;
  designation: string;
}): Promise<void> {
  requireUid();
  await updateDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'memberships', params.member.uid), {
    role: params.role,
    teamId: params.teamId,
    teamName: params.teamName,
    teamIds: Array.from(new Set([params.teamId, ...(params.member.teamIds || [])])).slice(0, 10),
    teamNames: Array.from(new Set([params.teamName, ...(params.member.teamNames || [])])).slice(0, 10),
    designation: params.designation.trim().slice(0, 100) || params.member.designation,
    updatedAt: serverTimestamp(),
  });
}

export async function createMemberSlot(params: {
  rawMemberId: string;
  teamId: string;
  teamName: string;
  role: MemberRole;
  designation: string;
  assignedEmail: string;
  isTechMember: boolean;
  workspaceAdminUids: string[];
}): Promise<void> {
  const uid = requireUid();
  const normalized = params.rawMemberId.trim().toUpperCase().replace(/[^A-Z0-9-]/g, '');
  if (normalized.length < 2) throw new Error('Member ID must be at least 2 alphanumeric characters.');
  await setDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'memberSlots', normalized), {
    workspaceId: WORKSPACE_ID,
    memberIdDisplay: params.rawMemberId.trim().slice(0, 40),
    memberIdNormalized: normalized,
    teamId: params.teamId,
    teamName: params.teamName,
    role: params.role,
    designation: params.designation.trim().slice(0, 100) || 'Member',
    isTechMember: params.isTechMember,
    assignedEmail: params.assignedEmail.trim().toLowerCase() || null,
    claimedByUid: '',
    createdByUid: uid,
    workspaceAdminUids: params.workspaceAdminUids.slice(0, 50),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
}

export async function deleteMemberSlot(slotId: string): Promise<void> {
  requireUid();
  await deleteDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'memberSlots', slotId));
}

export async function resolveMemberJoinRequest(params: {
  request: MemberJoinRequest;
  approve: boolean;
  reviewerName: string;
  workspaceAdminUids: string[];
  sysConfig: SystemConfig | null;
}): Promise<void> {
  const reviewerUid = requireUid();
  const database = requireDb();
  if (params.approve) {
    await createMemberSlot({
      rawMemberId: params.request.memberIdDisplay,
      teamId: params.request.teamId,
      teamName: params.request.teamName,
      role: params.request.requestedRole,
      designation: params.request.designation,
      assignedEmail: params.request.assignedEmail,
      isTechMember: false,
      workspaceAdminUids: params.workspaceAdminUids,
    });
  }
  await updateDoc(doc(database, 'workspaces', WORKSPACE_ID, 'memberRequests', params.request.id), {
    status: params.approve ? 'approved' : 'rejected',
    reviewedByUid: reviewerUid,
    reviewedByName: params.reviewerName.trim().slice(0, 100),
    reviewedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  const ownerUid = await resolveOwnerUid(params.sysConfig);
  const targets = Array.from(
    new Set([params.request.requestedByUid, ownerUid].filter((id) => Boolean(id) && id !== reviewerUid))
  );
  const title = `${params.approve ? 'Member Request Approved' : 'Member Request Declined'}: ${params.request.memberIdDisplay}`.slice(0, 140);
  const body = `${params.reviewerName} ${params.approve ? 'approved' : 'declined'} ${params.request.memberIdDisplay} (${params.request.teamName}).`.slice(0, 600);
  for (const recipientUid of targets) {
    await setDoc(doc(database, 'workspaces', WORKSPACE_ID, 'notifications', randomId('memreq')), {
      workspaceId: WORKSPACE_ID,
      recipientUid,
      senderUid: reviewerUid,
      teamId: params.request.teamId || 'executive',
      type: 'member_request',
      title,
      body,
      referenceId: params.request.id,
      isRead: false,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }).catch(() => {});
  }
  if (targets.length) {
    void dispatchWebPush({ recipientUids: targets, title, body, type: 'member_request', referenceId: params.request.id });
  }
}

export async function updateMaintenanceMode(enabled: boolean, message: string): Promise<void> {
  requireUid();
  await updateDoc(doc(requireDb(), 'systemConfig', 'global'), {
    maintenanceMode: enabled,
    maintenanceMessage: message.trim().slice(0, 500),
    updatedAt: serverTimestamp(),
  });
}

async function resolveDirectApkDownloadUrl(rawUrl: string): Promise<string> {
  const trimmed = rawUrl.trim();
  if (!trimmed) return '';
  const normalized = /^https?:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
  const pathNoQuery = normalized.split('?')[0].split('#')[0];
  if (pathNoQuery.toLowerCase().endsWith('.apk')) return normalized;

  const driveMatch = normalized.match(/drive\.google\.com\/(?:file\/d\/|open\?id=|uc\?(?:[^#]*&)?id=)([a-zA-Z0-9_-]{10,})/i);
  if (driveMatch?.[1]) {
    return `https://drive.usercontent.google.com/download?id=${driveMatch[1]}&export=download&confirm=t`;
  }

  const tagMatch = normalized.match(/^https?:\/\/github\.com\/([^/]+)\/([^/]+)\/releases\/(?:tag|expanded_assets)\/([^/?#]+)/i);
  const latestMatch = normalized.match(/^https?:\/\/github\.com\/([^/]+)\/([^/]+)(?:\/releases(?:\/latest)?)?\/?(?:\?.*)?$/i);
  const apiUrl = tagMatch
    ? `https://api.github.com/repos/${tagMatch[1]}/${tagMatch[2]}/releases/tags/${tagMatch[3]}`
    : latestMatch
      ? `https://api.github.com/repos/${latestMatch[1]}/${latestMatch[2]}/releases/latest`
      : '';
  if (apiUrl) {
    try {
      const resp = await fetch(apiUrl, { headers: { Accept: 'application/vnd.github+json' } });
      if (resp.ok) {
        const data = (await resp.json()) as { assets?: Array<{ name?: string; browser_download_url?: string }> };
        const apkAsset = data.assets?.find(
          (a) => a.name?.toLowerCase().endsWith('.apk') && a.browser_download_url
        );
        if (apkAsset?.browser_download_url) {
          return apkAsset.browser_download_url.trim();
        }
      }
    } catch {
      // Fallback to normalized URL
    }
  }
  return normalized;
}

export async function updateSystemOtaAndPush(params: {
  pushApiBaseUrl: string;
  latestVersionName: string;
  latestVersionCode: number;
  minSupportedVersionCode: number;
  mandatoryUpdate: boolean;
  apkDownloadUrl: string;
  releaseNotes: string;
}): Promise<void> {
  requireUid();
  const cleanPushUrl = params.pushApiBaseUrl.trim().replace(/\/+$/, '').slice(0, 500);
  if (cleanPushUrl && !cleanPushUrl.startsWith('https://')) {
    throw new Error('Push API / Web App URL must start with https://');
  }
  const resolvedApkUrl = (await resolveDirectApkDownloadUrl(params.apkDownloadUrl)).slice(0, 500);
  await updateDoc(doc(requireDb(), 'systemConfig', 'global'), {
    pushApiBaseUrl: cleanPushUrl,
    latestVersionName: params.latestVersionName.trim().slice(0, 40),
    latestVersionCode: Math.max(0, Math.floor(params.latestVersionCode)),
    minSupportedVersionCode: Math.max(0, Math.floor(params.minSupportedVersionCode)),
    mandatoryUpdate: params.mandatoryUpdate,
    apkDownloadUrl: resolvedApkUrl,
    releaseNotes: params.releaseNotes.trim().slice(0, 2000),
    updatedAt: serverTimestamp(),
  });
}

export async function markNotificationRead(notificationId: string): Promise<void> {
  requireUid();
  await updateDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'notifications', notificationId), {
    isRead: true,
    updatedAt: serverTimestamp(),
  });
}

export async function markAllNotificationsRead(ids: string[]): Promise<void> {
  requireUid();
  const database = requireDb();
  const batch = writeBatch(database);
  ids.slice(0, 400).forEach((id) => {
    batch.update(doc(database, 'workspaces', WORKSPACE_ID, 'notifications', id), {
      isRead: true,
      updatedAt: serverTimestamp(),
    });
  });
  await batch.commit();
}

export async function exportWorkspaceBackupJson(): Promise<string> {
  requireUid();
  const database = requireDb();
  const [sysSnap, wsSnap, membersSnap, tasksSnap, meetingsSnap, annsSnap] = await Promise.all([
    getDoc(doc(database, 'systemConfig', 'global')),
    getDoc(doc(database, 'workspaces', WORKSPACE_ID)),
    getDocs(collection(database, 'workspaces', WORKSPACE_ID, 'memberships')),
    getDocs(collection(database, 'workspaces', WORKSPACE_ID, 'tasks')),
    getDocs(collection(database, 'workspaces', WORKSPACE_ID, 'meetings')),
    getDocs(collection(database, 'workspaces', WORKSPACE_ID, 'announcements')),
  ]);
  return JSON.stringify(
    {
      exportedAt: new Date().toISOString(),
      workspaceId: WORKSPACE_ID,
      systemConfig: sysSnap.exists() ? sysSnap.data() : null,
      workspace: wsSnap.exists() ? wsSnap.data() : null,
      memberships: membersSnap.docs.map((d) => ({ id: d.id, ...d.data() })),
      tasks: tasksSnap.docs.map((d) => ({ id: d.id, ...d.data() })),
      meetings: meetingsSnap.docs.map((d) => ({ id: d.id, ...d.data() })),
      announcements: annsSnap.docs.map((d) => ({ id: d.id, ...d.data() })),
    },
    null,
    2
  );
}
