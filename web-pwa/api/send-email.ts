import type { VercelRequest, VercelResponse } from '@vercel/node';
import admin from 'firebase-admin';
import { getFirestore, FieldValue } from 'firebase-admin/firestore';
import net from 'node:net';
import tls from 'node:tls';

const DESIGNATED_OWNER_EMAIL = 'tanujkumar2405@gmail.com';
const DEFAULT_DATABASE_ID = 'ai-studio-android-aerm-e0851636-18b4-4d67-b75a-f616adeca3fe';
const USER_RATE_LIMIT_PER_MIN = 10;
const WORKSPACE_RATE_LIMIT_PER_MIN = 40;

const userWindowMap = new Map<string, number[]>();
const workspaceWindow: number[] = [];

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
  if (!origin) return null;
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

function checkRateLimit(callerUid: string): boolean {
  const now = Date.now();
  const cutoff = now - 60_000;

  while (workspaceWindow.length > 0 && workspaceWindow[0] < cutoff) {
    workspaceWindow.shift();
  }
  if (workspaceWindow.length >= WORKSPACE_RATE_LIMIT_PER_MIN) {
    return false;
  }

  const hits = (userWindowMap.get(callerUid) || []).filter((ts) => ts >= cutoff);
  if (hits.length >= USER_RATE_LIMIT_PER_MIN) {
    userWindowMap.set(callerUid, hits);
    return false;
  }

  hits.push(now);
  userWindowMap.set(callerUid, hits);
  workspaceWindow.push(now);
  return true;
}

function isValidEmail(email: string): boolean {
  return /^[^\s@<>()[\]\\,;:"\r\n]+@[^\s@<>()[\]\\,;:"\r\n]+\.[^\s@<>()[\]\\,;:"\r\n]{2,}$/.test(email);
}

function sanitizeHeader(value: string, maxLen: number): string {
  return value.replace(/[\r\n\0]+/g, ' ').trim().slice(0, maxLen);
}

class SmtpLineReader {
  private buffer = '';
  private queue: string[] = [];
  private waiter: ((line: string) => void) | null = null;
  private rejecter: ((err: Error) => void) | null = null;

  constructor(socket: net.Socket) {
    socket.on('data', (chunk) => {
      this.buffer += chunk.toString('utf8');
      let idx = this.buffer.indexOf('\n');
      while (idx !== -1) {
        const line = this.buffer.slice(0, idx).replace(/\r$/, '');
        this.buffer = this.buffer.slice(idx + 1);
        if (this.waiter) {
          const resolve = this.waiter;
          this.waiter = null;
          this.rejecter = null;
          resolve(line);
        } else {
          this.queue.push(line);
        }
        idx = this.buffer.indexOf('\n');
      }
    });
    socket.on('error', (err) => {
      if (this.rejecter) {
        const rej = this.rejecter;
        this.waiter = null;
        this.rejecter = null;
        rej(err);
      }
    });
    socket.on('close', () => {
      if (this.rejecter) {
        const rej = this.rejecter;
        this.waiter = null;
        this.rejecter = null;
        rej(new Error('SMTP connection closed'));
      }
    });
  }

  private nextLine(): Promise<string> {
    if (this.queue.length > 0) {
      return Promise.resolve(this.queue.shift()!);
    }
    return new Promise((resolve, reject) => {
      this.waiter = resolve;
      this.rejecter = reject;
    });
  }

  async expectCode(expected: number[]): Promise<void> {
    let last = '';
    while (true) {
      const line = await this.nextLine();
      last = line;
      if (line.length === 3 || (line.length >= 4 && line[3] === ' ')) {
        break;
      }
    }
    const code = Number.parseInt(last.slice(0, 3), 10);
    if (!expected.includes(code)) {
      throw new Error(`SMTP rejected command with code ${code}`);
    }
  }
}

async function sendViaSmtp(params: {
  host: string;
  port: number;
  username: string;
  password: string;
  recipients: string[];
  subject: string;
  body: string;
}): Promise<void> {
  const { host, port, username, password, recipients, subject, body } = params;
  const connectOpts = { host, port, servername: host };

  const socket: net.Socket = await new Promise((resolve, reject) => {
    const sock =
      port === 465
        ? tls.connect(connectOpts, () => resolve(sock))
        : net.connect({ host, port }, () => resolve(sock));
    sock.setTimeout(15_000, () => {
      sock.destroy(new Error('SMTP socket timeout'));
    });
    sock.once('error', reject);
  });

  const writeCmd = (sock: net.Socket, cmd: string): Promise<void> =>
    new Promise((resolve, reject) => {
      sock.write(`${cmd}\r\n`, 'utf8', (err) => (err ? reject(err) : resolve()));
    });

  let activeSocket: net.Socket = socket;
  try {
    let reader = new SmtpLineReader(activeSocket);
    await reader.expectCode([220]);
    await writeCmd(activeSocket, 'EHLO aerm.workspace');
    await reader.expectCode([250]);

    if (port !== 465) {
      await writeCmd(activeSocket, 'STARTTLS');
      await reader.expectCode([220]);
      activeSocket = await new Promise<tls.TLSSocket>((resolve, reject) => {
        const tlsSock = tls.connect({ socket: activeSocket, servername: host }, () => resolve(tlsSock));
        tlsSock.setTimeout(15_000, () => tlsSock.destroy(new Error('SMTP TLS timeout')));
        tlsSock.once('error', reject);
      });
      reader = new SmtpLineReader(activeSocket);
      await writeCmd(activeSocket, 'EHLO aerm.workspace');
      await reader.expectCode([250]);
    }

    await writeCmd(activeSocket, 'AUTH LOGIN');
    await reader.expectCode([334]);
    await writeCmd(activeSocket, Buffer.from(username, 'utf8').toString('base64'));
    await reader.expectCode([334]);
    await writeCmd(activeSocket, Buffer.from(password, 'utf8').toString('base64'));
    await reader.expectCode([235]);

    await writeCmd(activeSocket, `MAIL FROM:<${username}>`);
    await reader.expectCode([250]);

    for (const rcpt of recipients) {
      await writeCmd(activeSocket, `RCPT TO:<${rcpt}>`);
      await reader.expectCode([250, 251]);
    }

    await writeCmd(activeSocket, 'DATA');
    await reader.expectCode([354]);

    const safeBody = body
      .replace(/\r\n/g, '\n')
      .split('\n')
      .map((line) => (line.startsWith('.') ? `.${line}` : line))
      .join('\r\n');

    const displayedTo = recipients.length === 1 ? recipients[0] : `AERM Team <${username}>`;
    const mime = [
      `From: AERM Workspace <${username}>`,
      `To: ${displayedTo}`,
      `Subject: ${subject}`,
      'MIME-Version: 1.0',
      'Content-Type: text/plain; charset=UTF-8',
      'Content-Transfer-Encoding: 8bit',
      '',
      safeBody,
      '.',
      '',
    ].join('\r\n');

    await new Promise<void>((resolve, reject) => {
      activeSocket.write(mime, 'utf8', (err) => (err ? reject(err) : resolve()));
    });
    await reader.expectCode([250]);
    await writeCmd(activeSocket, 'QUIT').catch(() => {});
  } finally {
    activeSocket.destroy();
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

  if (req.method === 'OPTIONS') return res.status(204).end();
  if (req.method !== 'POST') return res.status(405).json({ error: 'Method not allowed' });
  if (req.headers.origin && !allowedOrigin) return res.status(403).json({ error: 'Origin not allowed' });

  try {
    const authHeader = typeof req.headers.authorization === 'string' ? req.headers.authorization : '';
    if (!authHeader.startsWith('Bearer ')) {
      return res.status(401).json({ error: 'Authentication required' });
    }
    const idToken = authHeader.slice(7).trim();
    if (!idToken) {
      return res.status(401).json({ error: 'Authentication required' });
    }

    const smtpEmail = (process.env.SMTP_EMAIL || '').trim();
    const smtpPass = (process.env.SMTP_APP_PASSWORD || '').replace(/\s+/g, '');
    const smtpHost = (process.env.SMTP_HOST || 'smtp.gmail.com').trim();
    const smtpPort = Number.parseInt((process.env.SMTP_PORT || '465').trim(), 10) || 465;

    if (!smtpEmail || !smtpPass || !isValidEmail(smtpEmail)) {
      return res.status(503).json({
        configured: false,
        error: 'Server email delivery is not configured.',
      });
    }

    const app = getAdminApp();
    const decoded = await app.auth().verifyIdToken(idToken);
    const callerUid = decoded.uid;
    const callerEmail = (decoded.email || '').trim().toLowerCase();

    const databaseId = (process.env.FIRESTORE_DATABASE_ID || DEFAULT_DATABASE_ID).trim();
    const db = getFirestore(app, databaseId);

    // Authorize caller: only active Owner, Admin, Core, Team Head, or Leader may dispatch workspace emails
    const sysSnap = await db.collection('systemConfig').doc('global').get();
    const ownerUid = String(sysSnap.get('ownerUid') || '').trim();
    const isOwner = callerUid === ownerUid || (callerEmail === DESIGNATED_OWNER_EMAIL && decoded.email_verified === true);

    let callerRole = isOwner ? 'owner' : 'member';
    if (!isOwner) {
      const callerSnap = await db
        .collection('workspaces')
        .doc('aerm_main')
        .collection('memberships')
        .doc(callerUid)
        .get();
      if (!callerSnap.exists) {
        return res.status(403).json({ error: 'Access denied' });
      }
      const status = String(callerSnap.get('accountStatus') || 'active').toLowerCase();
      callerRole = String(callerSnap.get('role') || 'member').toLowerCase();
      if (status !== 'active') {
        return res.status(403).json({ error: 'Account is not active' });
      }
    }

    const canSendWorkspaceEmail = ['owner', 'admin', 'core', 'team_head', 'leader'].includes(callerRole);
    const body = typeof req.body === 'string' ? JSON.parse(req.body) : req.body || {};
    const rawRecipients = Array.isArray(body.recipients) ? body.recipients : [];
    const recipients = Array.from(
      new Set<string>(
        rawRecipients
          .filter((r: unknown): r is string => typeof r === 'string')
          .map((r: string) => r.trim().toLowerCase())
          .filter((r: string) => isValidEmail(r))
      )
    ).slice(0, 100);

    const subject = sanitizeHeader(String(body.subject || ''), 180);
    const textBody = String(body.body || '').trim().slice(0, 8000);

    if (!recipients.length || !subject || !textBody) {
      return res.status(400).json({ error: 'Valid recipients, subject, and body are required' });
    }

    // Non-privileged members may email themselves (Welcome / Password alerts) or verified workspace Owner/Admins/Core (Leave / Meeting requests)
    if (!canSendWorkspaceEmail) {
      const adminSnap = await db
        .collection('workspaces')
        .doc('aerm_main')
        .collection('memberships')
        .where('role', 'in', ['owner', 'admin', 'core'])
        .get();
      const allowedTargetEmails = new Set<string>([callerEmail, DESIGNATED_OWNER_EMAIL]);
      const ownerEmailFromSys = String(sysSnap.get('ownerEmail') || '').trim().toLowerCase();
      if (ownerEmailFromSys) allowedTargetEmails.add(ownerEmailFromSys);
      adminSnap.docs.forEach((d) => {
        const em = String(d.get('email') || '').trim().toLowerCase();
        if (em) allowedTargetEmails.add(em);
      });
      const allPermitted = recipients.every((r) => allowedTargetEmails.has(r));
      if (!allPermitted) {
        return res.status(403).json({ error: 'Insufficient permissions to email external recipients' });
      }
    }

    if (!checkRateLimit(callerUid)) {
      return res.status(429).json({ error: 'Email rate limit exceeded. Please try again shortly.' });
    }

    await sendViaSmtp({
      host: smtpHost,
      port: smtpPort,
      username: smtpEmail,
      password: smtpPass,
      recipients,
      subject,
      body: textBody,
    });

    // Server-side audit record
    await db
      .collection('workspaces')
      .doc('aerm_main')
      .collection('emailAuditLogs')
      .add({
        callerUid,
        callerRole,
        recipientCount: recipients.length,
        subject: subject.slice(0, 100),
        createdAt: FieldValue.serverTimestamp(),
      })
      .catch(() => {});

    return res.status(200).json({ sent: true, recipientCount: recipients.length });
  } catch (err) {
    console.error('[send-email] failure:', err instanceof Error ? err.message : 'unknown');
    return res.status(500).json({ error: 'Unable to send email right now.' });
  }
}
