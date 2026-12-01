import type { VercelRequest, VercelResponse } from '@vercel/node';
import admin from 'firebase-admin';
import { getFirestore, type DocumentReference } from 'firebase-admin/firestore';

const DESIGNATED_OWNER_EMAIL = 'tanujkumar2405@gmail.com';
const DEFAULT_DATABASE_ID = 'ai-studio-android-aerm-e0851636-18b4-4d67-b75a-f616adeca3fe';

function getAdminApp(): admin.app.App {
  if (admin.apps.length > 0 && admin.apps[0]) {
    return admin.apps[0];
  }
  const raw = process.env.FIREBASE_SERVICE_ACCOUNT_JSON?.trim();
  if (!raw) {
    throw new Error('FIREBASE_SERVICE_ACCOUNT_JSON is not configured on the server.');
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
      return res.status(401).json({ error: 'Missing Bearer token' });
    }
    const idToken = authHeader.slice(7).trim();
    if (!idToken) {
      return res.status(401).json({ error: 'Empty Bearer token' });
    }

    const app = getAdminApp();
    const decoded = await app.auth().verifyIdToken(idToken);
    const callerUid = decoded.uid;
    const callerEmail = (decoded.email || '').trim().toLowerCase();

    const databaseId = (process.env.FIRESTORE_DATABASE_ID || DEFAULT_DATABASE_ID).trim();
    const db = getFirestore(app, databaseId);

    // Verify caller is Global Owner or an Active AERM workspace member
    const sysSnap = await db.collection('systemConfig').doc('global').get();
    const ownerUid = String(sysSnap.get('ownerUid') || '').trim();
    const isOwner = callerUid === ownerUid || (callerEmail === DESIGNATED_OWNER_EMAIL && decoded.email_verified === true);

    if (!isOwner) {
      const callerMemberSnap = await db
        .collection('workspaces')
        .doc('aerm_main')
        .collection('memberships')
        .doc(callerUid)
        .get();
      if (!callerMemberSnap.exists) {
        return res.status(403).json({ error: 'Caller is not an AERM workspace member' });
      }
      const status = String(callerMemberSnap.get('accountStatus') || 'active').toLowerCase();
      if (status !== 'active') {
        return res.status(403).json({ error: 'Inactive or suspended accounts cannot dispatch push alerts' });
      }
    }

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

    if (!recipientUids.length || (!title && !messageBody)) {
      return res.status(400).json({ error: 'recipientUids and title/body are required' });
    }

    // Filter out any suspended recipients server-side (Inactive users still receive notifications)
    const eligibleUids: string[] = [];
    for (let i = 0; i < recipientUids.length; i += 30) {
      const chunk = recipientUids.slice(i, i + 30);
      const refs = chunk.map((uid) => db.collection('workspaces').doc('aerm_main').collection('memberships').doc(uid));
      const snaps = await db.getAll(...refs);
      snaps.forEach((snap, idx) => {
        const uid = chunk[idx];
        const status = snap.exists ? String(snap.get('accountStatus') || 'active').toLowerCase() : 'active';
        if (uid === ownerUid || status !== 'suspended') {
          eligibleUids.push(uid);
        }
      });
    }

    if (!eligibleUids.length) {
      return res.status(200).json({ sent: 0, pruned: 0 });
    }

    // Gather all device tokens for eligible recipients
    type TokenEntry = { token: string; ref: DocumentReference };
    const entries: TokenEntry[] = [];
    await Promise.all(
      eligibleUids.map(async (uid) => {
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
    const errorReasons = new Set<string>();

    for (let i = 0; i < entries.length; i += 450) {
      const batch = entries.slice(i, i + 450);
      const result = await messaging.sendEachForMulticast({
        tokens: batch.map((b) => b.token),
        notification: {
          title: title || 'AERM Alert',
          body: messageBody,
        },
        data: {
          title: title || 'AERM Alert',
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
            title: title || 'AERM Alert',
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
          const msg = resp.error?.message || '';
          if (errorReasons.size < 3) {
            errorReasons.add(msg ? `${code}: ${msg}` : code);
          }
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

    return res.status(200).json({
      sent: totalSent,
      targetedDevices: entries.length,
      pruned: staleRefs.length,
      errors: Array.from(errorReasons),
    });
  } catch (err: unknown) {
    const message = err instanceof Error ? err.message : 'Push dispatch failed';
    return res.status(500).json({ error: message });
  }
}
