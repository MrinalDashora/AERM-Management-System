import type { VercelRequest, VercelResponse } from '@vercel/node';
import admin from 'firebase-admin';
import { getFirestore, FieldValue, type DocumentReference } from 'firebase-admin/firestore';

const DESIGNATED_OWNER_EMAIL = 'tanujkumar2405@gmail.com';
const DEFAULT_DATABASE_ID = 'ai-studio-android-aerm-e0851636-18b4-4d67-b75a-f616adeca3fe';

const ALLOWED_NOTIFICATION_TYPES = new Set([
  'task',
  'task_deadline',
  'meeting',
  'meeting_request',
  'announcement',
  'notice',
  'leave_request',
  'member_request',
  'owner_audit',
  'system',
]);

const USER_RATE_LIMIT_PER_MIN = 25;
const WORKSPACE_RATE_LIMIT_PER_MIN = 120;
const IDEMPOTENCY_TTL_MS = 120_000;

const userHits = new Map<string, number[]>();
const workspaceHits: number[] = [];
const recentNotificationIds = new Map<string, number>();

interface MemberScopeRecord {
  uid: string;
  role: string;
  accountStatus: string;
  teamIds: Set<string>;
}

function getAdminApp(): admin.app.App {
  if (admin.apps.length > 0 && admin.apps[0]) {
    return admin.apps[0];
  }
  const raw = process.env.FIREBASE_SERVICE_ACCOUNT_JSON?.trim();
  if (!raw) {
    throw new Error('Server credentials missing');
  }
  const parsed = JSON.parse(raw);
  if (typeof parsed.private_key === 'string') {
    parsed.private_key = parsed.private_key.replace(/\\n/g, '\n');
  }
  return admin.initializeApp({
    credential: admin.credential.cert(parsed),
  });
}

function resolveAllowedOrigin(req: VercelRequest): string | null {
  const origin = typeof req.headers.origin === 'string' ? req.headers.origin.trim() : '';
  if (!origin) return null; // Native Android clients do not send Origin header

  const host = typeof req.headers.host === 'string' ? req.headers.host.trim() : '';
  if (host && (origin === `https://${host}` || origin === `http://${host}`)) {
    return origin;
  }

  const configured = (process.env.ALLOWED_ORIGINS || '')
    .split(',')
    .map((s) => s.trim().replace(/\/+$/, ''))
    .filter(Boolean);

  if (configured.includes(origin.replace(/\/+$/, ''))) {
    return origin;
  }
  return null;
}

function channelForType(type: string): string {
  switch (type) {
    case 'notice':
      return 'aerm_priority_notices';
    case 'meeting':
    case 'meeting_request':
      return 'aerm_meeting_reminders';
    case 'task_deadline':
      return 'aerm_task_deadlines';
    default:
      return 'aerm_alerts';
  }
}

function extractTeamIds(data: FirebaseFirestore.DocumentData | undefined): Set<string> {
  const out = new Set<string>();
  if (!data) return out;
  const primary = typeof data.teamId === 'string' ? data.teamId.trim() : '';
  if (primary && primary !== 'executive') out.add(primary);
  if (Array.isArray(data.teamIds)) {
    data.teamIds.forEach((t: unknown) => {
      if (typeof t === 'string' && t.trim() && t.trim() !== 'executive') {
        out.add(t.trim());
      }
    });
  }
  if (data.teamRoles && typeof data.teamRoles === 'object') {
    Object.keys(data.teamRoles as Record<string, unknown>).forEach((k) => {
      if (k.trim() && k.trim() !== 'executive') out.add(k.trim());
    });
  }
  return out;
}

function sharesAnyTeam(a: Set<string>, b: Set<string>): boolean {
  for (const t of a) {
    if (b.has(t)) return true;
  }
  return false;
}

function checkRateLimit(callerUid: string): boolean {
  const now = Date.now();
  const cutoff = now - 60_000;

  while (workspaceHits.length > 0 && workspaceHits[0] < cutoff) {
    workspaceHits.shift();
  }
  if (workspaceHits.length >= WORKSPACE_RATE_LIMIT_PER_MIN) {
    return false;
  }

  const hits = (userHits.get(callerUid) || []).filter((t) => t >= cutoff);
  if (hits.length >= USER_RATE_LIMIT_PER_MIN) {
    userHits.set(callerUid, hits);
    return false;
  }

  hits.push(now);
  userHits.set(callerUid, hits);
  workspaceHits.push(now);
  return true;
}

function isDuplicateNotification(dedupeKey: string): boolean {
  if (!dedupeKey) return false;
  const now = Date.now();
  for (const [k, ts] of recentNotificationIds.entries()) {
    if (now - ts > IDEMPOTENCY_TTL_MS) {
      recentNotificationIds.delete(k);
    }
  }
  if (recentNotificationIds.has(dedupeKey)) {
    return true;
  }
  recentNotificationIds.set(dedupeKey, now);
  return false;
}

function isRecipientAuthorized(params: {
  caller: MemberScopeRecord;
  recipient: MemberScopeRecord;
  ownerUid: string;
  type: string;
  isCallerOwner: boolean;
  verifiedTaskAllowedUids: Set<string> | null;
}): boolean {
  const { caller, recipient, ownerUid, type, isCallerOwner, verifiedTaskAllowedUids } = params;

  // Owner is always allowed to receive workspace alerts and owner-only audit notifications
  if (recipient.uid === ownerUid) {
    return true;
  }

  // Owner, Admin, and Core have org-wide notification scope across active/inactive non-suspended members
  if (isCallerOwner || caller.role === 'owner' || caller.role === 'admin' || caller.role === 'core') {
    return true;
  }

  // Owner audit alerts are strictly restricted to the Owner
  if (type === 'owner_audit') {
    return false;
  }

  const isRecipientOrgAdmin =
    recipient.role === 'owner' || recipient.role === 'admin' || recipient.role === 'core';
  const sameTeam = sharesAnyTeam(caller.teamIds, recipient.teamIds);

  switch (type) {
    case 'announcement':
      // Only Team Head (within own team) or org-wide roles may send announcements
      return caller.role === 'team_head' && sameTeam;

    case 'notice':
      // Team Head or Leader may send notices strictly within their own team(s)
      return (caller.role === 'team_head' || caller.role === 'leader') && sameTeam;

    case 'task':
    case 'task_deadline':
      if (caller.role === 'team_head' || caller.role === 'leader') {
        return sameTeam || recipient.uid === caller.uid;
      }
      // Regular member: may only notify verified creator/co-assignees on a task they belong to, or org admins
      if (verifiedTaskAllowedUids && verifiedTaskAllowedUids.has(recipient.uid)) {
        return true;
      }
      return isRecipientOrgAdmin;

    case 'meeting':
      if (caller.role === 'team_head' || caller.role === 'leader') {
        return sameTeam || isRecipientOrgAdmin;
      }
      return false;

    case 'meeting_request':
      // Any active member may notify Owner/Admin/Core/their Team Head for meeting requests
      return isRecipientOrgAdmin || (sameTeam && (recipient.role === 'team_head' || recipient.role === 'leader'));

    case 'leave_request':
      // Applicant notifies Owner/Admin/Core/Team Head; Team Head notifies member in their team
      if (caller.role === 'team_head' || caller.role === 'leader') {
        return sameTeam || isRecipientOrgAdmin;
      }
      return isRecipientOrgAdmin || (sameTeam && (recipient.role === 'team_head' || recipient.role === 'leader'));

    case 'member_request':
      // Team Head/Leader submitting a member request notifies Owner/Admin/Core
      return (caller.role === 'team_head' || caller.role === 'leader') && isRecipientOrgAdmin;

    case 'system':
      // Non-admin callers may only ping themselves or the Owner for system alerts
      return recipient.uid === caller.uid;

    default:
      return false;
  }
}

export default async function handler(req: VercelRequest, res: VercelResponse) {
  const allowedOrigin = resolveAllowedOrigin(req);
  if (allowedOrigin) {
    res.setHeader('Access-Control-Allow-Origin', allowedOrigin);
    res.setHeader('Vary', 'Origin');
  }
  res.setHeader('Access-Control-Allow-Methods', 'POST, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Authorization, Content-Type');

  if (req.method === 'OPTIONS') {
    return res.status(204).end();
  }
  if (req.method !== 'POST') {
    return res.status(405).json({ error: 'Method not allowed' });
  }

  // Reject cross-origin browser requests from unapproved domains
  if (req.headers.origin && !allowedOrigin) {
    return res.status(403).json({ error: 'Origin not allowed' });
  }

  try {
    const authHeader = typeof req.headers.authorization === 'string' ? req.headers.authorization : '';
    if (!authHeader.startsWith('Bearer ')) {
      return res.status(401).json({ error: 'Authentication required' });
    }
    const idToken = authHeader.slice(7).trim();
    if (!idToken) {
      return res.status(401).json({ error: 'Authentication required' });
    }

    const app = getAdminApp();
    const decoded = await app.auth().verifyIdToken(idToken);
    const callerUid = decoded.uid;
    const callerEmail = (decoded.email || '').trim().toLowerCase();

    const databaseId = (process.env.FIRESTORE_DATABASE_ID || DEFAULT_DATABASE_ID).trim();
    const db = getFirestore(app, databaseId);

    // Rate limiting check
    if (!checkRateLimit(callerUid)) {
      return res.status(429).json({ error: 'Too many notification requests. Please slow down.' });
    }

    // Verify caller is Global Owner or an Active AERM workspace member
    const sysSnap = await db.collection('systemConfig').doc('global').get();
    const ownerUid = String(sysSnap.get('ownerUid') || '').trim();
    const isOwner = callerUid === ownerUid || (callerEmail === DESIGNATED_OWNER_EMAIL && decoded.email_verified === true);

    const callerMemberSnap = await db
      .collection('workspaces')
      .doc('aerm_main')
      .collection('memberships')
      .doc(callerUid)
      .get();

    if (!isOwner) {
      if (!callerMemberSnap.exists) {
        return res.status(403).json({ error: 'Access denied' });
      }
      const status = String(callerMemberSnap.get('accountStatus') || 'active').toLowerCase();
      if (status !== 'active') {
        return res.status(403).json({ error: 'Account is not active' });
      }
    }

    const callerRecord: MemberScopeRecord = {
      uid: callerUid,
      role: isOwner ? 'owner' : String(callerMemberSnap.get('role') || 'member').toLowerCase(),
      accountStatus: 'active',
      teamIds: extractTeamIds(callerMemberSnap.data()),
    };

    const body = typeof req.body === 'string' ? JSON.parse(req.body) : req.body || {};
    const rawRecipients = Array.isArray(body.recipientUids) ? body.recipientUids : [];
    const recipientUids: string[] = Array.from(
      new Set<string>(
        rawRecipients
          .filter((u: unknown): u is string => typeof u === 'string' && /^[a-zA-Z0-9_-]{1,128}$/.test(u.trim()))
          .map((u: string) => u.trim())
      )
    ).slice(0, 450);

    const title = String(body.title || '').trim().slice(0, 140);
    const messageBody = String(body.body || '').trim().slice(0, 600);
    const type = String(body.type || 'system').trim().toLowerCase().slice(0, 40);
    const referenceId = String(body.referenceId || '').trim().slice(0, 128);
    const notificationId = String(body.notificationId || '').trim().slice(0, 128);

    if (!ALLOWED_NOTIFICATION_TYPES.has(type)) {
      return res.status(400).json({ error: 'Unsupported notification type' });
    }
    if (!recipientUids.length || (!title && !messageBody)) {
      return res.status(400).json({ error: 'Recipients and message content are required' });
    }

    // Strict role gate for notification types that regular members cannot originate
    if (type === 'announcement' && !['owner', 'admin', 'core', 'team_head'].includes(callerRecord.role)) {
      return res.status(403).json({ error: 'Insufficient permissions for announcement alerts' });
    }
    if (type === 'notice' && !['owner', 'admin', 'core', 'team_head', 'leader'].includes(callerRecord.role)) {
      return res.status(403).json({ error: 'Insufficient permissions for priority notices' });
    }

    // Idempotency guard against duplicate deliveries
    if (notificationId && isDuplicateNotification(`${callerUid}:${notificationId}`)) {
      return res.status(200).json({ sent: 0, pruned: 0, deduplicated: true });
    }

    // For member-initiated task notifications, verify task membership server-side
    let verifiedTaskAllowedUids: Set<string> | null = null;
    if ((type === 'task' || type === 'task_deadline') && callerRecord.role === 'member' && referenceId) {
      const taskSnap = await db.collection('workspaces').doc('aerm_main').collection('tasks').doc(referenceId).get();
      if (taskSnap.exists) {
        const assignees = Array.isArray(taskSnap.get('assigneeUids')) ? (taskSnap.get('assigneeUids') as string[]) : [];
        const viewers = Array.isArray(taskSnap.get('allowedViewerUids')) ? (taskSnap.get('allowedViewerUids') as string[]) : [];
        const createdBy = String(taskSnap.get('createdByUid') || '').trim();
        if (assignees.includes(callerUid) || viewers.includes(callerUid) || createdBy === callerUid) {
          verifiedTaskAllowedUids = new Set<string>([createdBy, ...assignees].filter(Boolean));
        }
      }
    }

    // Verify EVERY recipient against real workspace membership, non-suspended status, and caller scope
    const authorizedUids: string[] = [];
    for (let i = 0; i < recipientUids.length; i += 30) {
      const chunk = recipientUids.slice(i, i + 30);
      const refs = chunk.map((uid) => db.collection('workspaces').doc('aerm_main').collection('memberships').doc(uid));
      const snaps = await db.getAll(...refs);
      snaps.forEach((snap, idx) => {
        const uid = chunk[idx];
        // Reject unknown UIDs unless explicitly the configured Global Owner
        if (!snap.exists && uid !== ownerUid) {
          return;
        }
        const status = snap.exists ? String(snap.get('accountStatus') || 'active').toLowerCase() : 'active';
        if (uid !== ownerUid && status === 'suspended') {
          return;
        }
        const recipientRecord: MemberScopeRecord = {
          uid,
          role: uid === ownerUid ? 'owner' : String(snap.get('role') || 'member').toLowerCase(),
          accountStatus: status,
          teamIds: extractTeamIds(snap.data()),
        };
        if (
          isRecipientAuthorized({
            caller: callerRecord,
            recipient: recipientRecord,
            ownerUid,
            type,
            isCallerOwner: isOwner,
            verifiedTaskAllowedUids,
          })
        ) {
          authorizedUids.push(uid);
        }
      });
    }

    if (!authorizedUids.length) {
      return res.status(403).json({ error: 'No authorized recipients for this alert' });
    }

    // Gather all device tokens for authorized recipients
    type TokenEntry = { token: string; ref: DocumentReference };
    const entries: TokenEntry[] = [];
    await Promise.all(
      authorizedUids.map(async (uid) => {
        const snap = await db.collection('users').doc(uid).collection('pushTokens').limit(10).get();
        snap.docs.forEach((doc) => {
          const tok = String(doc.get('token') || '').trim();
          if (tok.length >= 16) {
            entries.push({ token: tok, ref: doc.ref });
          }
        });
      })
    );

    if (!entries.length) {
      return res.status(200).json({ sent: 0, pruned: 0 });
    }

    const messaging = app.messaging();
    const channelId = channelForType(type);
    const hostHeader = typeof req.headers.host === 'string' ? req.headers.host.trim() : '';
    const baseHttpsOrigin =
      allowedOrigin && allowedOrigin.startsWith('https://')
        ? allowedOrigin.replace(/\/+$/, '')
        : hostHeader && !hostHeader.startsWith('localhost') && !hostHeader.startsWith('127.0.0.1')
        ? `https://${hostHeader}`
        : '';
    const deepPath = `/?notifType=${encodeURIComponent(type)}&ref=${encodeURIComponent(referenceId)}`;
    const absoluteDeepLink = baseHttpsOrigin ? `${baseHttpsOrigin}${deepPath}` : '';

    let totalSent = 0;
    const staleRefs: DocumentReference[] = [];

    for (let i = 0; i < entries.length; i += 450) {
      const batch = entries.slice(i, i + 450);
      const result = await messaging.sendEachForMulticast({
        tokens: batch.map((b) => b.token),
        notification: {
          title: title || 'AMS Alert',
          body: messageBody,
        },
        data: {
          title: title || 'AMS Alert',
          body: messageBody,
          type,
          referenceId,
          notificationId: notificationId || `${type}_${referenceId || Date.now()}`,
        },
        android: {
          priority: 'high',
          notification: {
            channelId,
            sound: 'default',
            priority: 'high',
            defaultVibrateTimings: true,
          },
        },
        apns: {
          headers: {
            'apns-priority': '10',
          },
          payload: {
            aps: {
              sound: 'default',
              badge: 1,
            },
          },
        },
        webpush: {
          headers: {
            Urgency: 'high',
            TTL: '86400',
          },
          notification: {
            title: title || 'AMS Alert',
            body: messageBody,
            icon: baseHttpsOrigin ? `${baseHttpsOrigin}/icon-192.png` : '/icon-192.png',
            badge: baseHttpsOrigin ? `${baseHttpsOrigin}/icon-192.png` : '/icon-192.png',
            tag: notificationId || `${type}_${referenceId || Date.now()}`,
            renotify: true,
            data: {
              url: deepPath,
              type,
              referenceId,
            },
          },
          ...(absoluteDeepLink ? { fcmOptions: { link: absoluteDeepLink } } : {}),
        },
      });

      totalSent += result.successCount;
      result.responses.forEach((resp, idx) => {
        if (!resp.success) {
          const code = resp.error?.code || 'unknown';
          if (
            code === 'messaging/registration-token-not-registered' ||
            code === 'messaging/invalid-registration-token'
          ) {
            staleRefs.push(batch[idx].ref);
          }
        }
      });
    }

    if (staleRefs.length > 0) {
      const cleanupBatch = db.batch();
      staleRefs.slice(0, 450).forEach((ref) => cleanupBatch.delete(ref));
      await cleanupBatch.commit().catch(() => {});
    }

    // Write lightweight server-side audit log
    await db
      .collection('workspaces')
      .doc('aerm_main')
      .collection('pushAuditLogs')
      .add({
        callerUid,
        callerRole: callerRecord.role,
        type,
        referenceId,
        requestedCount: recipientUids.length,
        authorizedCount: authorizedUids.length,
        sentCount: totalSent,
        createdAt: FieldValue.serverTimestamp(),
      })
      .catch(() => {});

    return res.status(200).json({
      sent: totalSent,
      targetedDevices: entries.length,
      pruned: staleRefs.length,
    });
  } catch (err: unknown) {
    console.error('[send-push] internal failure:', err instanceof Error ? err.message : 'unknown');
    return res.status(500).json({ error: 'Unable to dispatch notification right now.' });
  }
}
