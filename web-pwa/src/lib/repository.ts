import {
  collection,
  doc,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  deleteDoc,
  deleteField,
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
  ROLE_RANK,
  belongsToTeam,
  type AccountStatus,
  type AttendanceStatus,
  type DownloadedDocument,
  type LeaveRequest,
  type MeetingPlatform,
  type MeetingRequest,
  type MemberJoinRequest,
  type MemberPrivatePii,
  type MemberRole,
  type MemberSlot,
  type SystemConfig,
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

/**
 * Owner-exclusive live activity alert: notifies ONLY the Organization Owner whenever
 * any other member or admin updates profile/DOB, clears a checkpoint, changes account status,
 * allots/updates teams, or adds/removes members — always naming who performed the action.
 */
async function notifyOwnerActivity(params: {
  title: string;
  body: string;
  teamId?: string;
  referenceId?: string;
  sysConfig?: SystemConfig | null;
}): Promise<void> {
  try {
    const actorUid = auth?.currentUser?.uid;
    if (!actorUid) return;
    const ownerUid = await resolveOwnerUid(params.sysConfig ?? null);
    if (!ownerUid || ownerUid === actorUid) return;
    const notifId = randomId('ownact');
    const safeTitle = params.title.trim().slice(0, 140) || 'Workspace Activity';
    const safeBody = params.body.trim().slice(0, 600) || safeTitle;
    const safeRef = (params.referenceId || '').trim().slice(0, 128);
    await setDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'notifications', notifId), {
      workspaceId: WORKSPACE_ID,
      recipientUid: ownerUid,
      senderUid: actorUid,
      teamId: (params.teamId || 'executive').trim().slice(0, 60) || 'executive',
      type: 'system',
      title: safeTitle,
      body: safeBody,
      referenceId: safeRef,
      isRead: false,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    void dispatchWebPush({
      recipientUids: [ownerUid],
      title: safeTitle,
      body: safeBody,
      type: 'owner_audit',
      referenceId: safeRef,
      notificationId: notifId,
    });
  } catch {
    // Non-blocking audit alert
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

export interface EmailDispatchOutcome {
  sent: boolean;
  configured: boolean;
  error?: string;
}

export async function dispatchWorkspaceEmail(params: {
  recipients: string[];
  subject: string;
  body: string;
}): Promise<EmailDispatchOutcome> {
  const currentUser = auth?.currentUser;
  const cleanRecipients = Array.from(
    new Set(
      params.recipients
        .map((e) => e.trim().toLowerCase())
        .filter((e) => e.includes('@') && !/[\r\n]/.test(e))
    )
  ).slice(0, 100);
  if (!currentUser || !cleanRecipients.length) {
    return { sent: false, configured: true, error: 'No valid recipients' };
  }
  try {
    const idToken = await currentUser.getIdToken();
    const res = await fetch('/api/send-email', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${idToken}`,
      },
      body: JSON.stringify({
        recipients: cleanRecipients,
        subject: params.subject.replace(/[\r\n]+/g, ' ').trim().slice(0, 180),
        body: params.body.trim().slice(0, 8000),
      }),
    });
    if (res.ok) {
      return { sent: true, configured: true };
    }
    const data = await res.json().catch(() => ({}));
    if (res.status === 503) {
      return {
        sent: false,
        configured: false,
        error: data?.error || 'Server email delivery is not configured yet.',
      };
    }
    return {
      sent: false,
      configured: true,
      error: data?.error || `Email server responded HTTP ${res.status}`,
    };
  } catch (err: unknown) {
    return {
      sent: false,
      configured: true,
      error: err instanceof Error ? err.message : 'Email request failed',
    };
  }
}

function buildSlotInviteEmailPayload(params: {
  recipientEmail: string;
  memberIdDisplay: string;
  teamName: string;
  role: MemberRole;
  designation: string;
  requestedByName?: string;
  approvedByName?: string;
  createdByName?: string;
}): { subject: string; body: string } {
  const appUrl =
    typeof window !== 'undefined' && window.location?.origin
      ? window.location.origin
      : 'https://aerm-management-system-ten.vercel.app';
  const roleLabel = ROLE_LABELS[params.role] || params.role;
  const attributionLines: string[] = [];
  if (params.requestedByName && params.approvedByName) {
    attributionLines.push(`- Requested by: ${params.requestedByName}`);
    attributionLines.push(`- Approved by: ${params.approvedByName}`);
  } else if (params.approvedByName) {
    attributionLines.push(`- Approved by: ${params.approvedByName}`);
  } else if (params.createdByName) {
    attributionLines.push(`- Added by: ${params.createdByName}`);
  }
  const attributionSection = attributionLines.length
    ? `\n\nApproval & Invite Details:\n${attributionLines.join('\n')}`
    : '';
  return {
    subject: `AERM Invitation: Your ID (${params.memberIdDisplay}) & Designation`,
    body: [
      'Welcome to AERM,',
      '',
      'Your profile has been pre-assigned in AERM:',
      `- Email: ${params.recipientEmail}`,
      `- AERM ID: ${params.memberIdDisplay}`,
      `- Designation: ${params.designation}`,
      `- Department / Team: ${params.teamName}`,
      `- Role: ${roleLabel}`,
      '',
      `Open AERM App: ${appUrl}`,
      '',
      `Sign in with Google (${params.recipientEmail}), enter your AERM ID (${params.memberIdDisplay}), and activate your account.`,
    ].join('\n') + attributionSection,
  };
}

export async function resendMemberSlotInviteEmail(slot: MemberSlot): Promise<EmailDispatchOutcome> {
  const email = (slot.assignedEmail || '').trim().toLowerCase();
  if (!email.includes('@')) {
    return { sent: false, configured: true, error: 'This invite slot has no email address.' };
  }
  const { subject, body } = buildSlotInviteEmailPayload({
    recipientEmail: email,
    memberIdDisplay: slot.memberIdDisplay,
    teamName: slot.teamName,
    role: slot.role,
    designation: slot.designation || ROLE_LABELS[slot.role] || 'Member',
    requestedByName: slot.requestedByName,
    approvedByName: slot.approvedByName,
    createdByName: slot.createdByName,
  });
  return dispatchWorkspaceEmail({ recipients: [email], subject, body });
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

  const slotRequestedBy = (slot.requestedByName || '').trim().slice(0, 100);
  const slotApprovedBy = (slot.approvedByName || '').trim().slice(0, 100);
  const slotCreatedBy = (slot.createdByName || '').trim().slice(0, 100);
  const membershipDoc: Record<string, unknown> = {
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
  };
  if (slotRequestedBy) membershipDoc.requestedByName = slotRequestedBy;
  if (slotApprovedBy) membershipDoc.approvedByName = slotApprovedBy;
  if (slotCreatedBy) membershipDoc.addedByName = slotCreatedBy;

  const batch = writeBatch(database);
  batch.update(slotRef, {
    claimedByUid: uid,
    updatedAt: serverTimestamp(),
  });
  batch.set(memberRef, membershipDoc);
  await batch.commit();

  const onboardingNote =
    slotRequestedBy && slotApprovedBy
      ? `Requested by ${slotRequestedBy} • Approved by ${slotApprovedBy}`
      : slotCreatedBy
      ? `Added by ${slotCreatedBy}`
      : '';

  if (cleanEmail.includes('@')) {
    const appUrl =
      typeof window !== 'undefined' && window.location?.origin
        ? window.location.origin
        : 'https://aerm-management-system-ten.vercel.app';
    void dispatchWorkspaceEmail({
      recipients: [cleanEmail],
      subject: `Welcome to AERM — Account Activated (${slotDisplayId})`,
      body: [
        `Dear ${finalDisplayName},`,
        '',
        `Welcome to AERM (${slotTeamName} — ${finalDesignation}).`,
        'Your account is now active:',
        `- Email: ${cleanEmail}`,
        `- AERM ID: ${slotDisplayId}`,
        `- Department / Team: ${slotTeamName}`,
        `- Designation: ${finalDesignation}`,
        `- App Link: ${appUrl}`,
        onboardingNote ? `\nOnboarding Details:\n- ${onboardingNote}` : '',
      ]
        .filter(Boolean)
        .join('\n'),
    });
  }

  void notifyOwnerActivity({
    title: `New Member Joined: ${finalDisplayName}`,
    body: `${finalDisplayName} (${slotDisplayId}) activated their account in ${slotTeamName}${onboardingNote ? ` • ${onboardingNote}` : ''}.`,
    teamId: slot.teamId,
    referenceId: uid,
  });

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
    requestedByName: slotRequestedBy || undefined,
    approvedByName: slotApprovedBy || undefined,
    addedByName: slotCreatedBy || undefined,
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

/**
 * Compresses an uploaded image file to a crisp 256x256 JPEG base64 string (< 200 KB)
 * matching Android's `photoBase64` Firestore schema (max 255,000 chars).
 */
export async function compressImageFileToBase64(file: File): Promise<string> {
  if (!file.type.startsWith('image/')) {
    throw new Error('Please choose a valid image file (JPG, PNG, or WebP).');
  }
  const dataUrl = await new Promise<string>((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result || ''));
    reader.onerror = () => reject(new Error('Could not read the selected image.'));
    reader.readAsDataURL(file);
  });
  const img = await new Promise<HTMLImageElement>((resolve, reject) => {
    const el = new Image();
    el.onload = () => resolve(el);
    el.onerror = () => reject(new Error('Could not decode the selected image.'));
    el.src = dataUrl;
  });

  const maxSide = 256;
  const scale = Math.min(1, maxSide / Math.max(img.width || 1, img.height || 1));
  const targetW = Math.max(1, Math.round(img.width * scale));
  const targetH = Math.max(1, Math.round(img.height * scale));
  const canvas = document.createElement('canvas');
  canvas.width = targetW;
  canvas.height = targetH;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Image processing is not supported in this browser.');
  ctx.fillStyle = '#ffffff';
  ctx.fillRect(0, 0, targetW, targetH);
  ctx.drawImage(img, 0, 0, targetW, targetH);

  let quality = 0.82;
  let encoded = '';
  while (quality >= 0.35) {
    const out = canvas.toDataURL('image/jpeg', quality);
    const commaIdx = out.indexOf(',');
    encoded = commaIdx >= 0 ? out.slice(commaIdx + 1) : out;
    if (encoded.length <= 240_000) break;
    quality -= 0.12;
  }
  if (!encoded || encoded.length > 255_000) {
    throw new Error('Image is too large even after compression. Please pick a smaller image.');
  }
  return encoded;
}

export async function updateMyProfilePhoto(photoBase64: string | null): Promise<void> {
  const uid = requireUid();
  const database = requireDb();
  if (photoBase64 && photoBase64.length > 255_000) {
    throw new Error('Profile photo exceeds the 255 KB limit.');
  }
  const memberRef = doc(database, 'workspaces', WORKSPACE_ID, 'memberships', uid);
  await updateDoc(memberRef, {
    photoBase64: photoBase64 ? photoBase64 : deleteField(),
    updatedAt: serverTimestamp(),
  });
  // Keep /users/{uid} synced if it exists
  const userRef = doc(database, 'users', uid);
  await updateDoc(userRef, {
    photoBase64: photoBase64 ? photoBase64 : deleteField(),
    updatedAt: serverTimestamp(),
  }).catch(() => {});
}

// ---------------------------------------------------------------------------
// Base64 Binary Helpers & Document Downloads (100% compatible with AERM Android)
// ---------------------------------------------------------------------------
function uint8ArrayToBase64(bytes: Uint8Array): string {
  const chunk = 0x8000;
  let binary = '';
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunk));
  }
  return btoa(binary);
}

function base64ToUint8Array(base64: string): Uint8Array {
  const cleaned = base64.replace(/\s+/g, '');
  const binary = atob(cleaned);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

function base64ChunksToBlob(chunks: string[], mimeType: string): Blob {
  const parts: BlobPart[] = chunks
    .filter((c) => Boolean(c && c.trim()))
    .map((c) => base64ToUint8Array(c) as unknown as BlobPart);
  return new Blob(parts, { type: mimeType || 'application/octet-stream' });
}

async function fileToBase64Chunks(file: File, maxTotalBytes: number, chunkSizeBytes = 512 * 1024): Promise<{
  fileName: string;
  mimeType: string;
  sizeBytes: number;
  chunks: string[];
}> {
  if (file.size <= 0) throw new Error('Selected file is empty.');
  if (file.size > maxTotalBytes) {
    const mb = Math.round(maxTotalBytes / (1024 * 1024));
    throw new Error(
      mb >= 1
        ? `File is too large (max ${mb} MB).`
        : `File is too large (max ${Math.round(maxTotalBytes / 1024)} KB).`
    );
  }
  const buffer = await file.arrayBuffer();
  const bytes = new Uint8Array(buffer);
  const chunks: string[] = [];
  for (let offset = 0; offset < bytes.length; offset += chunkSizeBytes) {
    const slice = bytes.subarray(offset, Math.min(offset + chunkSizeBytes, bytes.length));
    chunks.push(uint8ArrayToBase64(slice));
  }
  return {
    fileName: file.name.trim().slice(0, 200) || 'document',
    mimeType: (file.type || 'application/octet-stream').trim().slice(0, 120),
    sizeBytes: bytes.length,
    chunks,
  };
}

export function triggerBrowserDownload(documentObj: DownloadedDocument): void {
  const a = document.createElement('a');
  a.href = documentObj.blobUrl;
  a.download = documentObj.fileName || 'document';
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
}

export async function downloadMeetingMomFile(meetingId: string): Promise<DownloadedDocument> {
  requireUid();
  const database = requireDb();
  const momCol = collection(database, 'workspaces', WORKSPACE_ID, 'meetings', meetingId, 'mom');
  const firstSnap = await getDoc(doc(momCol, 'file'));
  if (!firstSnap.exists()) {
    throw new Error('No MOM file document is attached to this meeting yet.');
  }
  const firstChunk = String(firstSnap.get('dataBase64') || '');
  if (!firstChunk) {
    throw new Error('Attached MOM document is empty.');
  }
  const fileName = String(firstSnap.get('fileName') || 'meeting_mom');
  const mimeType = String(firstSnap.get('mimeType') || 'application/octet-stream');
  const sizeBytes = Number(firstSnap.get('sizeBytes') || 0);
  const chunkCount = Math.max(1, Math.min(100, Number(firstSnap.get('chunkCount') || 1)));

  const chunks: string[] = [firstChunk];
  if (chunkCount > 1) {
    const indices = Array.from({ length: chunkCount - 1 }, (_, i) => i + 1);
    for (let i = 0; i < indices.length; i += 5) {
      const group = indices.slice(i, i + 5);
      const snaps = await Promise.all(group.map((idx) => getDoc(doc(momCol, `chunk_${idx}`))));
      snaps.forEach((s) => {
        const data = String(s.get('dataBase64') || '');
        if (data) chunks.push(data);
      });
    }
  }
  const blob = base64ChunksToBlob(chunks, mimeType);
  const blobUrl = URL.createObjectURL(blob);
  return { fileName, mimeType, sizeBytes: sizeBytes || blob.size, blob, blobUrl };
}

export async function downloadAnnouncementAttachment(announcementId: string): Promise<DownloadedDocument> {
  requireUid();
  const database = requireDb();
  const snap = await getDoc(
    doc(database, 'workspaces', WORKSPACE_ID, 'announcements', announcementId, 'attachment', 'file')
  );
  if (!snap.exists()) {
    throw new Error('No document attachment found on this notice.');
  }
  const dataBase64 = String(snap.get('dataBase64') || '');
  if (!dataBase64) throw new Error('Attachment file is empty.');
  const fileName = String(snap.get('fileName') || 'notice_attachment');
  const mimeType = String(snap.get('mimeType') || 'application/octet-stream');
  const sizeBytes = Number(snap.get('sizeBytes') || 0);
  const blob = base64ChunksToBlob([dataBase64], mimeType);
  const blobUrl = URL.createObjectURL(blob);
  return { fileName, mimeType, sizeBytes: sizeBytes || blob.size, blob, blobUrl };
}

export async function downloadFeedAttachment(postId: string): Promise<DownloadedDocument> {
  requireUid();
  const database = requireDb();
  const snap = await getDoc(
    doc(database, 'workspaces', WORKSPACE_ID, 'feedPosts', postId, 'attachment', 'file')
  );
  if (!snap.exists()) {
    throw new Error('No inline document found on this update.');
  }
  const dataBase64 = String(snap.get('dataBase64') || '');
  if (!dataBase64) throw new Error('Attachment file is empty.');
  const fileName = String(snap.get('fileName') || 'attachment');
  const mimeType = String(snap.get('mimeType') || 'application/octet-stream');
  const sizeBytes = Number(snap.get('sizeBytes') || 0);
  const blob = base64ChunksToBlob([dataBase64], mimeType);
  const blobUrl = URL.createObjectURL(blob);
  return { fileName, mimeType, sizeBytes: sizeBytes || blob.size, blob, blobUrl };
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
  const actorName = input.fullName.trim() || membership.displayName || 'Member';
  const dobNote = input.dateOfBirth.trim() ? ` (DOB: ${input.dateOfBirth.trim()})` : '';
  void notifyOwnerActivity({
    title: `Profile Updated: ${actorName}`,
    body: `${actorName} updated their personal profile details${dobNote}.`,
    teamId: membership.teamId,
    referenceId: membership.uid,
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
  teamIds?: string[];
  teamNames?: string[];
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
  const cpCompletedBy = checkpoints.map(() => '');
  const cleanAssignees = Array.from(new Set(params.assigneeUids)).slice(0, 50);
  const nowMs = Date.now();
  const ownerUid = await resolveOwnerUid(params.sysConfig);

  const selectedTeamIds = Array.from(
    new Set((params.teamIds && params.teamIds.length ? params.teamIds : [params.teamId]).map((t) => t.trim()).filter(Boolean))
  ).slice(0, 30);
  const selectedTeamNames = (params.teamNames && params.teamNames.length ? params.teamNames : [params.teamName])
    .map((n) => n.trim())
    .filter(Boolean)
    .slice(0, 30);
  const primaryTeamId = selectedTeamIds[0] || params.teamId;
  const resolvedTeamName = (selectedTeamNames.join(', ') || params.teamName || primaryTeamId).slice(0, 120);

  const teamMembers = params.memberships.filter(
    (m) =>
      (m.accountStatus || 'active') !== 'suspended' &&
      (selectedTeamIds.some((tid) => belongsToTeam(m, tid)) || cleanAssignees.includes(m.uid))
  );
  const ownerPoolUids = params.memberships
    .filter((m) => m.role === 'owner' || m.email.toLowerCase() === DESIGNATED_OWNER_EMAIL)
    .map((m) => m.uid);
  const viewers = Array.from(
    new Set([...teamMembers.map((m) => m.uid), ...cleanAssignees, ...ownerPoolUids, ...(ownerUid ? [ownerUid] : []), uid])
  ).slice(0, 200);

  const batch = writeBatch(database);
  batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'tasks', taskId), {
    workspaceId: WORKSPACE_ID,
    title: params.title.trim().slice(0, 140),
    description: params.description.trim().slice(0, 2000),
    teamId: primaryTeamId,
    teamName: resolvedTeamName,
    teamIds: selectedTeamIds,
    teamNames: selectedTeamNames,
    assigneeUids: cleanAssignees,
    assigneeNames: params.assigneeNames.slice(0, 50),
    allowedViewerUids: viewers,
    deadlineEpochMs: Math.max(0, Math.floor(params.deadlineEpochMs)),
    requiredHours: Math.max(0, Math.min(5000, Math.floor(params.requiredHours))),
    status: params.isPriority ? 'ongoing' : 'not_started',
    checkpointIds: cpIds,
    checkpointTitles: checkpoints,
    checkpointDoneFlags: cpFlags,
    checkpointCompletedBy: cpCompletedBy,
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
    ? `PRIORITY Task (${resolvedTeamName}): ${params.title.trim()}`.slice(0, 140)
    : `New Task Request (${resolvedTeamName}): ${params.title.trim()}`.slice(0, 140);
  const assigneeLabel = params.assigneeNames.length ? params.assigneeNames.join(', ') : resolvedTeamName;
  const notifBody = params.isPriority
    ? `Priority task auto-accepted in Ongoing • Assigned to: ${assigneeLabel} • By ${params.createdByName}`.slice(0, 600)
    : `Assigned to: ${assigneeLabel} • By ${params.createdByName}. Tap to accept.`.slice(0, 600);

  targetUids.forEach((recipientUid) => {
    const notifId = `task_${taskId}_${recipientUid}`.slice(0, 128);
    batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'notifications', notifId), {
      workspaceId: WORKSPACE_ID,
      recipientUid,
      senderUid: uid,
      teamId: primaryTeamId,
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
  const taskEmails = Array.from(
    new Set(
      params.memberships
        .filter((m) => targetUids.includes(m.uid) && m.accountStatus !== 'suspended' && m.email?.includes('@'))
        .map((m) => m.email.trim().toLowerCase())
    )
  );
  if (taskEmails.length) {
    const dueStr = params.deadlineEpochMs > 0 ? new Date(params.deadlineEpochMs).toLocaleString() : 'Not specified';
    void dispatchWorkspaceEmail({
      recipients: taskEmails,
      subject: notifTitle,
      body: [
        `Task: ${params.title.trim()}`,
        `Department: ${resolvedTeamName}`,
        `Assigned to: ${assigneeLabel}`,
        `Created by: ${params.createdByName}`,
        `Deadline: ${dueStr}`,
        params.description.trim() ? `\nDetails:\n${params.description.trim()}` : '',
      ]
        .filter(Boolean)
        .join('\n'),
    });
  }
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

export async function toggleTaskCheckpoint(
  task: WorkspaceTask,
  index: number,
  actorName?: string
): Promise<void> {
  requireUid();
  const database = requireDb();
  const taskRef = doc(database, 'workspaces', WORKSPACE_ID, 'tasks', task.id);
  const cleanActor = (actorName || auth?.currentUser?.displayName || 'Member').trim().slice(0, 80);
  let nextDone = false;
  let cpTitle = `Checkpoint ${index + 1}`;
  let nextStatus = 'ongoing';
  await runTransaction(database, async (tx) => {
    const snap = await tx.get(taskRef);
    if (!snap.exists()) throw new Error('Task not found.');
    const cur = snap.data() as WorkspaceTask;
    const titles = Array.isArray(cur.checkpointTitles) ? cur.checkpointTitles : [];
    const expectedLen = Math.max(titles.length, (cur.checkpointDoneFlags || []).length);
    if (index < 0 || index >= expectedLen) return;
    const flags = Array.from({ length: expectedLen }, (_, i) => Boolean(cur.checkpointDoneFlags?.[i]));
    const completedBy = Array.from({ length: expectedLen }, (_, i) =>
      String(cur.checkpointCompletedBy?.[i] || '')
    );
    flags[index] = !flags[index];
    nextDone = flags[index];
    cpTitle = titles[index] || cpTitle;
    completedBy[index] = flags[index] ? cleanActor : '';
    const doneCount = flags.filter(Boolean).length;
    nextStatus = doneCount === 0 ? 'not_started' : doneCount === flags.length ? 'completed' : 'ongoing';
    tx.update(taskRef, {
      checkpointDoneFlags: flags,
      checkpointCompletedBy: completedBy,
      status: nextStatus,
      updatedAt: serverTimestamp(),
    });
  });
  void notifyOwnerActivity({
    title: `Checkpoint ${nextDone ? 'Cleared' : 'Updated'}: ${task.title}`,
    body: `${cleanActor} ${nextDone ? 'cleared' : 'reopened'} '${cpTitle}' on '${task.title}'.`,
    teamId: task.teamId,
    referenceId: task.id,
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
  scope: 'all_teams' | 'specific_team' | 'multi_team' | 'individual';
  targetTeamId: string;
  targetTeamName: string;
  targetTeamIds?: string[];
  targetTeamNames?: string[];
  targetMemberUids: string[];
  targetMemberNames: string[];
  isPriorityNotice: boolean;
  authorName: string;
  authorRole: MemberRole;
  memberships: WorkspaceMembership[];
  sysConfig: SystemConfig | null;
  attachmentFile?: File | null;
}): Promise<string> {
  const uid = requireUid();
  const database = requireDb();
  const annId = randomId(params.isPriorityNotice ? 'pnotice' : 'ann');
  const ownerUid = await resolveOwnerUid(params.sysConfig);
  const nonSuspended = params.memberships.filter((m) => (m.accountStatus || 'active') !== 'suspended');

  let preparedAttachment: { fileName: string; mimeType: string; sizeBytes: number; base64: string } | null = null;
  if (params.attachmentFile) {
    const prepared = await fileToBase64Chunks(params.attachmentFile, 680_000, 700_000);
    if (prepared.chunks[0] && prepared.chunks[0].length <= 940_000) {
      preparedAttachment = {
        fileName: prepared.fileName,
        mimeType: prepared.mimeType,
        sizeBytes: prepared.sizeBytes,
        base64: prepared.chunks[0],
      };
    } else {
      throw new Error('Notice attachment must be under 680 KB.');
    }
  }

  const cleanMultiIds = Array.from(
    new Set((params.targetTeamIds || []).map((t) => t.trim()).filter((t) => t && t !== 'all' && t !== 'executive'))
  ).slice(0, 30);
  const cleanMultiNames = (params.targetTeamNames || []).map((n) => n.trim()).filter(Boolean).slice(0, 30);

  const effectiveScope: 'all_teams' | 'specific_team' | 'multi_team' | 'individual' =
    params.scope === 'multi_team'
      ? cleanMultiIds.length > 1
        ? 'multi_team'
        : cleanMultiIds.length === 1
        ? 'specific_team'
        : 'all_teams'
      : params.scope;

  const resolvedTargetTeamId =
    effectiveScope === 'all_teams'
      ? 'all'
      : effectiveScope === 'individual'
      ? 'individual'
      : effectiveScope === 'multi_team'
      ? cleanMultiIds[0] || 'multi'
      : cleanMultiIds[0] || params.targetTeamId;

  const resolvedTargetTeamName =
    effectiveScope === 'all_teams'
      ? 'All Teams'
      : effectiveScope === 'multi_team'
      ? (cleanMultiNames.join(', ') || `${cleanMultiIds.length} Teams`).slice(0, 160)
      : (cleanMultiNames[0] || params.targetTeamName || 'Team').trim().slice(0, 160);

  const payload: Record<string, unknown> = {
    workspaceId: WORKSPACE_ID,
    title: params.title.trim().slice(0, 140),
    body: params.body.trim().slice(0, 2000),
    scope: effectiveScope,
    targetTeamId: resolvedTargetTeamId,
    targetTeamName: resolvedTargetTeamName,
    authorUid: uid,
    authorName: params.authorName.trim().slice(0, 100) || 'Admin',
    authorRole: params.authorRole,
    isPriorityNotice: params.isPriorityNotice,
    seenByUids: [uid],
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };

  let targetMembers: WorkspaceMembership[] = [];
  if (effectiveScope === 'individual') {
    const picked = Array.from(new Set(params.targetMemberUids)).slice(0, 200);
    payload.targetMemberUids = picked;
    payload.targetMemberNames = params.targetMemberNames.slice(0, 200);
    targetMembers = nonSuspended.filter((m) => picked.includes(m.uid));
  } else if (effectiveScope === 'multi_team') {
    payload.targetTeamIds = cleanMultiIds;
    payload.targetTeamNames = cleanMultiNames;
    targetMembers = nonSuspended.filter(
      (m) => cleanMultiIds.some((tid) => belongsToTeam(m, tid)) || m.role === 'owner' || m.role === 'admin'
    );
    const memberUids = Array.from(
      new Set([...targetMembers.map((m) => m.uid), uid, ...(ownerUid ? [ownerUid] : [])])
    ).slice(0, 200);
    payload.targetMemberUids = memberUids;
  } else if (effectiveScope === 'specific_team') {
    payload.targetTeamIds = [resolvedTargetTeamId];
    payload.targetTeamNames = [resolvedTargetTeamName];
    targetMembers = nonSuspended.filter(
      (m) => belongsToTeam(m, resolvedTargetTeamId) || m.role === 'owner' || m.role === 'admin'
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
  if (preparedAttachment) {
    payload.fileName = preparedAttachment.fileName;
    payload.mimeType = preparedAttachment.mimeType;
    payload.sizeBytes = preparedAttachment.sizeBytes;
    payload.hasInlineAttachment = true;
    batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'announcements', annId, 'attachment', 'file'), {
      workspaceId: WORKSPACE_ID,
      postId: annId,
      authorUid: uid,
      fileName: preparedAttachment.fileName,
      mimeType: preparedAttachment.mimeType,
      sizeBytes: preparedAttachment.sizeBytes,
      dataBase64: preparedAttachment.base64,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  }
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
  const annEmails = Array.from(
    new Set(
      nonSuspended
        .filter((m) => finalNotifUids.includes(m.uid) && m.email?.includes('@'))
        .map((m) => m.email.trim().toLowerCase())
    )
  );
  if (annEmails.length) {
    void dispatchWorkspaceEmail({
      recipients: annEmails,
      subject: notifTitle,
      body: [
        params.title.trim(),
        '',
        params.body.trim(),
        '',
        `Posted by: ${params.authorName}`,
        `Audience: ${resolvedTargetTeamName}`,
      ].join('\n'),
    });
  }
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
// Live Stream Feed Posts (with optional inline file attachment)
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
  attachmentFile?: File | null;
}): Promise<string> {
  const uid = requireUid();
  const database = requireDb();
  const postId = randomId('post');
  const viewers = Array.from(new Set([...params.memberships.map((m) => m.uid), uid])).slice(0, 200);

  if (params.attachmentFile) {
    const prepared = await fileToBase64Chunks(params.attachmentFile, 680_000, 700_000);
    if (!prepared.chunks[0] || prepared.chunks[0].length > 940_000) {
      throw new Error('Attachment must be under 680 KB.');
    }
    const batch = writeBatch(database);
    batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'feedPosts', postId), {
      workspaceId: WORKSPACE_ID,
      authorUid: uid,
      authorName: params.authorName.trim().slice(0, 100) || 'Member',
      teamId: params.teamId || 'executive',
      teamName: params.teamName || 'Organization',
      caption: params.caption.trim().slice(0, 1000),
      fileName: prepared.fileName,
      mimeType: prepared.mimeType,
      sizeBytes: prepared.sizeBytes,
      driveFileId: `inline_${postId}`,
      driveWebUrl: `aerm://attachment/${postId}`,
      storageOwnerEmail: params.authorEmail.trim().slice(0, 120) || DESIGNATED_OWNER_EMAIL,
      allowedViewerUids: viewers,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'feedPosts', postId, 'attachment', 'file'), {
      workspaceId: WORKSPACE_ID,
      postId,
      authorUid: uid,
      fileName: prepared.fileName,
      mimeType: prepared.mimeType,
      sizeBytes: prepared.sizeBytes,
      dataBase64: prepared.chunks[0],
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    await batch.commit();
    return postId;
  }

  await setDoc(doc(database, 'workspaces', WORKSPACE_ID, 'feedPosts', postId), {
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
// Meetings & Meeting Requests (Multi-Team + Chunked MOM + Instant Push)
// ---------------------------------------------------------------------------
export async function scheduleMeeting(params: {
  subject: string;
  description: string;
  platform: MeetingPlatform;
  meetingLink: string;
  scheduledAtEpochMs: number;
  scope: 'all_teams' | 'specific_team' | 'multi_team' | 'individual';
  targetTeamId: string;
  targetTeamName: string;
  targetTeamIds?: string[];
  targetTeamNames?: string[];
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

  const cleanMultiIds = Array.from(
    new Set((params.targetTeamIds || []).map((t) => t.trim()).filter((t) => t && t !== 'all' && t !== 'executive'))
  ).slice(0, 30);
  const cleanMultiNames = (params.targetTeamNames || []).map((n) => n.trim()).filter(Boolean).slice(0, 30);

  const effectiveScope: 'all_teams' | 'specific_team' | 'multi_team' | 'individual' =
    params.scope === 'multi_team'
      ? cleanMultiIds.length > 1
        ? 'multi_team'
        : cleanMultiIds.length === 1
        ? 'specific_team'
        : 'individual'
      : params.scope;

  const targetTeamId =
    effectiveScope === 'all_teams'
      ? 'all'
      : effectiveScope === 'multi_team'
      ? 'multi'
      : effectiveScope === 'individual'
      ? 'individual'
      : cleanMultiIds[0] || params.targetTeamId;

  const finalTeamIds =
    effectiveScope === 'multi_team'
      ? cleanMultiIds
      : effectiveScope === 'specific_team'
      ? [targetTeamId]
      : [];
  const finalTeamNames =
    effectiveScope === 'multi_team'
      ? cleanMultiNames
      : effectiveScope === 'specific_team'
      ? [cleanMultiNames[0] || params.targetTeamName]
      : [];

  const targetMembers =
    effectiveScope === 'all_teams'
      ? nonSuspended
      : effectiveScope === 'multi_team'
      ? nonSuspended.filter((m) => finalTeamIds.some((tid) => belongsToTeam(m, tid)))
      : effectiveScope === 'specific_team'
      ? nonSuspended.filter((m) => belongsToTeam(m, targetTeamId))
      : nonSuspended.filter((m) => params.invitedMemberUids.includes(m.uid));

  const viewers = Array.from(
    new Set([...targetMembers.map((m) => m.uid), ...params.invitedMemberUids, ...params.workspaceAdminUids, uid])
  ).slice(0, 200);

  const resolvedTeamLabel =
    effectiveScope === 'all_teams'
      ? 'All Teams'
      : effectiveScope === 'multi_team'
      ? finalTeamNames.join(', ').slice(0, 160) || `${finalTeamIds.length} Teams`
      : params.targetTeamName.trim().slice(0, 160) || 'Team';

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
    scope: effectiveScope,
    targetTeamId,
    targetTeamName: resolvedTeamLabel,
    targetTeamIds: finalTeamIds,
    targetTeamNames: finalTeamNames,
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
  const notifBody = `Scheduled by ${params.organizerName} (${resolvedTeamLabel}).`.slice(0, 600);
  notifUids.forEach((recipientUid) => {
    const m = nonSuspended.find((x) => x.uid === recipientUid);
    const notifId = `meet_${meetingId}_${recipientUid}`.slice(0, 128);
    batch.set(doc(database, 'workspaces', WORKSPACE_ID, 'notifications', notifId), {
      workspaceId: WORKSPACE_ID,
      recipientUid,
      senderUid: uid,
      teamId: effectiveScope === 'specific_team' ? targetTeamId : m?.teamId || 'all',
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
  const meetingEmails = Array.from(
    new Set(
      nonSuspended
        .filter((m) => notifUids.includes(m.uid) && m.email?.includes('@'))
        .map((m) => m.email.trim().toLowerCase())
    )
  );
  if (meetingEmails.length) {
    const whenStr = params.scheduledAtEpochMs > 0 ? new Date(params.scheduledAtEpochMs).toLocaleString() : 'TBD';
    void dispatchWorkspaceEmail({
      recipients: meetingEmails,
      subject: `Meeting Invite: ${params.subject.trim()}`,
      body: [
        `Meeting: ${params.subject.trim()}`,
        `Organizer: ${params.organizerName}`,
        `Participants: ${resolvedTeamLabel}`,
        `Date & Time: ${whenStr}`,
        `Platform: ${params.platform}`,
        params.meetingLink.trim() ? `Join Link: ${params.meetingLink.trim()}` : '',
        params.description.trim() ? `\nAgenda:\n${params.description.trim()}` : '',
      ]
        .filter(Boolean)
        .join('\n'),
    });
  }
  return meetingId;
}

export async function saveMeetingMom(
  meeting: WorkspaceMeeting,
  momSummary: string,
  actorName: string,
  file?: File | null
): Promise<void> {
  const uid = requireUid();
  const database = requireDb();
  const cleanSummary = momSummary.trim().slice(0, 4000);
  const cleanActor = actorName.trim().slice(0, 100) || 'Organizer';

  const meetingRef = doc(database, 'workspaces', WORKSPACE_ID, 'meetings', meeting.id);
  const momCol = collection(database, 'workspaces', WORKSPACE_ID, 'meetings', meeting.id, 'mom');

  if (file) {
    const prepared = await fileToBase64Chunks(file, 25 * 1024 * 1024, 512 * 1024);
    const totalChunks = prepared.chunks.length;

    // Write additional chunks first (groups of 5 to stay well under Firestore 10 MiB batch cap)
    if (totalChunks > 1) {
      const extraIndices = Array.from({ length: totalChunks - 1 }, (_, i) => i + 1);
      for (let i = 0; i < extraIndices.length; i += 5) {
        const group = extraIndices.slice(i, i + 5);
        const chunkBatch = writeBatch(database);
        group.forEach((idx) => {
          chunkBatch.set(doc(momCol, `chunk_${idx}`), {
            workspaceId: WORKSPACE_ID,
            postId: meeting.id,
            authorUid: uid,
            fileName: prepared.fileName,
            mimeType: prepared.mimeType,
            sizeBytes: prepared.sizeBytes,
            dataBase64: prepared.chunks[idx],
            chunkCount: totalChunks,
            chunkIndex: idx,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
        });
        await chunkBatch.commit();
      }
    }

    const batch = writeBatch(database);
    batch.update(meetingRef, {
      status: 'completed',
      momSummary: cleanSummary,
      momFileName: prepared.fileName,
      momMimeType: prepared.mimeType,
      momSizeBytes: prepared.sizeBytes,
      hasMomAttachment: true,
      momSubmittedByUid: uid,
      momSubmittedByName: cleanActor,
      momSubmittedAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    batch.set(doc(momCol, 'file'), {
      workspaceId: WORKSPACE_ID,
      postId: meeting.id,
      authorUid: uid,
      fileName: prepared.fileName,
      mimeType: prepared.mimeType,
      sizeBytes: prepared.sizeBytes,
      dataBase64: prepared.chunks[0],
      chunkCount: totalChunks,
      chunkIndex: 0,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    await batch.commit();
    return;
  }

  if (!cleanSummary && !meeting.hasMomAttachment) {
    throw new Error('Attach a MOM file or enter MOM notes before saving.');
  }

  await updateDoc(meetingRef, {
    status: 'completed',
    momSummary: cleanSummary,
    momSubmittedByUid: uid,
    momSubmittedByName: cleanActor,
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
  const applicantSnap = await getDoc(doc(database, 'workspaces', WORKSPACE_ID, 'memberships', params.request.uid)).catch(() => null);
  const applicantEmail = String(applicantSnap?.get('email') || '').trim().toLowerCase();
  if (applicantEmail.includes('@')) {
    void dispatchWorkspaceEmail({
      recipients: [applicantEmail],
      subject: `${title} (${params.request.startDateKey} to ${params.request.endDateKey})`,
      body: `Hello ${params.request.displayName},\n\n${body}`,
    });
  }
}

export async function cancelLeaveRequest(requestId: string, actorName: string): Promise<void> {
  const uid = requireUid();
  await updateDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'leaveRequests', requestId), {
    status: 'cancelled',
    cancelledByUid: uid,
    cancelledByName: actorName.trim().slice(0, 100) || 'Member',
    cancelledAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
}

// ---------------------------------------------------------------------------
// Department Guidelines & Admin Console Operations
// ---------------------------------------------------------------------------
export async function upsertDepartmentInfo(params: {
  teamId: string;
  teamName: string;
  description: string;
  guidelines: string;
  updatedByName: string;
}): Promise<void> {
  const uid = requireUid();
  const database = requireDb();
  const ref = doc(database, 'workspaces', WORKSPACE_ID, 'departments', params.teamId);
  const existing = await getDoc(ref).catch(() => null);
  await setDoc(ref, {
    workspaceId: WORKSPACE_ID,
    teamId: params.teamId.trim().slice(0, 60),
    teamName: params.teamName.trim().slice(0, 80) || params.teamId,
    description: params.description.trim().slice(0, 1000),
    guidelines: params.guidelines.trim().slice(0, 4000),
    updatedByUid: uid,
    updatedByName: params.updatedByName.trim().slice(0, 100) || 'Admin',
    createdAt: existing?.exists() && existing.get('createdAt') ? existing.get('createdAt') : serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
}

export async function saveWorkspaceTeams(
  _meta: WorkspaceMeta,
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
  status: AccountStatus,
  meta?: { memberName?: string; actorName?: string; teamId?: string }
): Promise<void> {
  requireUid();
  await updateDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'memberships', memberUid), {
    accountStatus: status,
    updatedAt: serverTimestamp(),
  });
  const actor = (meta?.actorName || auth?.currentUser?.displayName || 'Admin').trim();
  const target = (meta?.memberName || memberUid).trim();
  const verb = status === 'active' ? 'Activated' : status === 'suspended' ? 'Suspended' : 'Inactivated';
  void notifyOwnerActivity({
    title: `Member ${verb}: ${target}`,
    body: `${actor} marked ${target} as ${status.toUpperCase()}.`,
    teamId: meta?.teamId,
    referenceId: memberUid,
  });
  if (status !== 'suspended') {
    const memberSnap = await getDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'memberships', memberUid)).catch(() => null);
    const memberEmail = String(memberSnap?.get('email') || '').trim().toLowerCase();
    if (memberEmail.includes('@')) {
      void dispatchWorkspaceEmail({
        recipients: [memberEmail],
        subject: `AERM Account Status Updated: ${verb}`,
        body: `Hello ${target},\n\nYour AERM account status has been updated to ${status.toUpperCase()} by ${actor}.`,
      });
    }
  }
}

export async function updateMemberRoleAndTeam(params: {
  member: WorkspaceMembership;
  role: MemberRole;
  teamId: string;
  teamName: string;
  teamIds?: string[];
  teamNames?: string[];
  teamRoles?: Record<string, MemberRole>;
  designation: string;
  actorName?: string;
}): Promise<void> {
  requireUid();
  const isOrgWide = params.role === 'owner' || params.role === 'admin' || params.role === 'core';
  const finalTeamIds = (
    params.teamIds && params.teamIds.length > 0 ? params.teamIds : [params.teamId]
  ).slice(0, 10);
  const finalTeamNames = (
    params.teamNames && params.teamNames.length > 0 ? params.teamNames : [params.teamName]
  ).slice(0, 10);

  let resolvedTeamRoles: Record<string, string> = {};
  let resolvedTopRole: MemberRole = params.role;

  if (!isOrgWide) {
    finalTeamIds.forEach((tid) => {
      const explicit = params.teamRoles?.[tid];
      resolvedTeamRoles[tid] =
        explicit === 'team_head' || explicit === 'leader' || explicit === 'member'
          ? explicit
          : params.role;
    });
    const ranked = Object.values(resolvedTeamRoles)
      .map((r) => r as MemberRole)
      .sort((a, b) => (ROLE_RANK[a] ?? 9) - (ROLE_RANK[b] ?? 9));
    if (ranked.length > 0) {
      resolvedTopRole = ranked[0];
    }
  }

  await updateDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'memberships', params.member.uid), {
    role: resolvedTopRole,
    teamId: finalTeamIds[0] || params.teamId,
    teamName: finalTeamNames[0] || params.teamName,
    teamIds: finalTeamIds,
    teamNames: finalTeamNames,
    teamRoles: resolvedTeamRoles,
    designation: params.designation.trim().slice(0, 100) || params.member.designation,
    updatedAt: serverTimestamp(),
  });
  const actor = (params.actorName || auth?.currentUser?.displayName || 'Admin').trim();
  void notifyOwnerActivity({
    title: `Team / Role Updated: ${params.member.displayName}`,
    body: `${actor} updated ${params.member.displayName} → ${finalTeamNames.join(', ')} (${ROLE_LABELS[resolvedTopRole] || resolvedTopRole}).`,
    teamId: finalTeamIds[0] || params.teamId,
    referenceId: params.member.uid,
  });
  if (params.member.accountStatus !== 'suspended' && params.member.email?.includes('@')) {
    void dispatchWorkspaceEmail({
      recipients: [params.member.email],
      subject: `AERM Team / Role Updated (${finalTeamNames.join(', ')})`,
      body: `Hello ${params.member.displayName},\n\n${actor} updated your AERM assignment:\n- Departments: ${finalTeamNames.join(', ')}\n- Role: ${ROLE_LABELS[resolvedTopRole] || resolvedTopRole}\n- Designation: ${params.designation.trim() || params.member.designation}`,
    });
  }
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
  actorName?: string;
  requestedByName?: string;
  approvedByName?: string;
}): Promise<EmailDispatchOutcome | null> {
  const uid = requireUid();
  const normalized = params.rawMemberId.trim().toUpperCase().replace(/[^A-Z0-9-]/g, '');
  if (normalized.length < 2) throw new Error('Member ID must be at least 2 alphanumeric characters.');
  const actor = (params.actorName || auth?.currentUser?.displayName || 'Admin').trim().slice(0, 100);
  const cleanRequestedBy = (params.requestedByName || '').trim().slice(0, 100);
  const cleanApprovedBy = (params.approvedByName || '').trim().slice(0, 100);
  const cleanEmail = params.assignedEmail.trim().toLowerCase();
  const cleanDesig = params.designation.trim().slice(0, 100) || ROLE_LABELS[params.role] || 'Member';

  const slotDoc: Record<string, unknown> = {
    workspaceId: WORKSPACE_ID,
    memberIdDisplay: params.rawMemberId.trim().slice(0, 40),
    memberIdNormalized: normalized,
    teamId: params.teamId,
    teamName: params.teamName,
    role: params.role,
    designation: cleanDesig,
    isTechMember: params.isTechMember,
    assignedEmail: cleanEmail || null,
    claimedByUid: '',
    createdByUid: uid,
    createdByName: actor,
    workspaceAdminUids: params.workspaceAdminUids.slice(0, 50),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
  if (cleanRequestedBy) slotDoc.requestedByName = cleanRequestedBy;
  if (cleanApprovedBy) slotDoc.approvedByName = cleanApprovedBy;

  await setDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'memberSlots', normalized), slotDoc);

  const ownerNote =
    cleanRequestedBy && cleanApprovedBy
      ? `${cleanApprovedBy} approved & added ${params.rawMemberId.trim()} (${ROLE_LABELS[params.role] || params.role} • ${params.teamName})${cleanEmail ? ` for ${cleanEmail}` : ''} — Requested by ${cleanRequestedBy}.`
      : `${actor} added member ID ${params.rawMemberId.trim()} (${ROLE_LABELS[params.role] || params.role} • ${params.teamName})${cleanEmail ? ` for ${cleanEmail}` : ''}.`;

  void notifyOwnerActivity({
    title: cleanRequestedBy ? `Member Approved: ${params.rawMemberId.trim()}` : `Member Added: ${params.rawMemberId.trim()}`,
    body: ownerNote,
    teamId: params.teamId,
    referenceId: normalized,
  });

  if (cleanEmail.includes('@')) {
    const { subject, body } = buildSlotInviteEmailPayload({
      recipientEmail: cleanEmail,
      memberIdDisplay: params.rawMemberId.trim().slice(0, 40),
      teamName: params.teamName,
      role: params.role,
      designation: cleanDesig,
      requestedByName: cleanRequestedBy || undefined,
      approvedByName: cleanApprovedBy || undefined,
      createdByName: actor,
    });
    return dispatchWorkspaceEmail({ recipients: [cleanEmail], subject, body });
  }
  return null;
}

export async function deleteMemberSlot(slotId: string, actorName?: string): Promise<void> {
  requireUid();
  await deleteDoc(doc(requireDb(), 'workspaces', WORKSPACE_ID, 'memberSlots', slotId));
  const actor = (actorName || auth?.currentUser?.displayName || 'Admin').trim();
  void notifyOwnerActivity({
    title: `Member Invite Removed: ${slotId}`,
    body: `${actor} removed member invite slot ${slotId}.`,
    referenceId: slotId,
  });
}

export async function resolveMemberJoinRequest(params: {
  request: MemberJoinRequest;
  approve: boolean;
  reviewerName: string;
  workspaceAdminUids: string[];
  sysConfig: SystemConfig | null;
}): Promise<EmailDispatchOutcome | null> {
  const reviewerUid = requireUid();
  const database = requireDb();
  const cleanReviewer = params.reviewerName.trim().slice(0, 100) || 'Admin';
  const cleanRequester = (params.request.requestedByName || 'Department Head').trim().slice(0, 100);
  let emailOutcome: EmailDispatchOutcome | null = null;

  if (params.approve) {
    emailOutcome = await createMemberSlot({
      rawMemberId: params.request.memberIdDisplay,
      teamId: params.request.teamId,
      teamName: params.request.teamName,
      role: params.request.requestedRole,
      designation: params.request.designation,
      assignedEmail: params.request.assignedEmail,
      isTechMember: false,
      workspaceAdminUids: params.workspaceAdminUids,
      actorName: cleanReviewer,
      requestedByName: cleanRequester,
      approvedByName: cleanReviewer,
    });
  }
  await updateDoc(doc(database, 'workspaces', WORKSPACE_ID, 'memberRequests', params.request.id), {
    status: params.approve ? 'approved' : 'rejected',
    reviewedByUid: reviewerUid,
    reviewedByName: cleanReviewer,
    reviewedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  const ownerUid = await resolveOwnerUid(params.sysConfig);
  const targets = Array.from(
    new Set([params.request.requestedByUid, ownerUid].filter((id) => Boolean(id) && id !== reviewerUid))
  );
  const title = `${params.approve ? 'Member Approved' : 'Member Request Declined'}: ${params.request.memberIdDisplay}`.slice(0, 140);
  const body = `${cleanReviewer} ${params.approve ? 'approved' : 'declined'} ${params.request.memberIdDisplay} (${params.request.teamName}) • Requested by ${cleanRequester}.`.slice(0, 600);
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
  if (params.request.requestedByUid) {
    const reqSnap = await getDoc(doc(database, 'workspaces', WORKSPACE_ID, 'memberships', params.request.requestedByUid)).catch(() => null);
    const reqEmail = String(reqSnap?.get('email') || '').trim().toLowerCase();
    if (reqEmail.includes('@')) {
      const statusWord = params.approve ? 'Approved' : 'Declined';
      void dispatchWorkspaceEmail({
        recipients: [reqEmail],
        subject: `Member Request ${statusWord}: ${params.request.memberIdDisplay}`,
        body: `Hello ${cleanRequester},\n\nYour member request for ${params.request.assignedEmail} (ID: ${params.request.memberIdDisplay}, ${params.request.teamName}) was ${statusWord}.\n- Requested by: ${cleanRequester}\n- ${statusWord} by: ${cleanReviewer}`,
      });
    }
  }
  return emailOutcome;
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

export async function sendSelfTestPush(
  uid: string
): Promise<{ sent: number; targetedDevices: number; errors: string[] }> {
  const currentUser = auth?.currentUser;
  if (!currentUser) throw new Error('Please sign in first.');
  const idToken = await currentUser.getIdToken();
  const res = await fetch('/api/send-push', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${idToken}`,
    },
    body: JSON.stringify({
      recipientUids: [uid],
      title: 'AERM Lock-Screen Push Test',
      body: 'Push notifications are active on this device! Tap to open AERM.',
      type: 'system',
      referenceId: 'push_test',
      notificationId: `push_test_${Date.now()}`,
    }),
  });
  const data = (await res.json().catch(() => ({}))) as {
    sent?: number;
    targetedDevices?: number;
    errors?: string[];
    error?: string;
  };
  if (!res.ok) {
    throw new Error(data.error || `Push server returned HTTP ${res.status}`);
  }
  return {
    sent: data.sent || 0,
    targetedDevices: data.targetedDevices || 0,
    errors: Array.isArray(data.errors) ? data.errors : [],
  };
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
