import { initializeApp, type FirebaseApp } from 'firebase/app';
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithRedirect,
  signOut as firebaseSignOut,
  type Auth,
} from 'firebase/auth';
import {
  getFirestore,
  initializeFirestore,
  enableNetwork,
  doc,
  getDoc,
  setDoc,
  deleteDoc,
  serverTimestamp,
  type Firestore,
} from 'firebase/firestore';
import { getMessaging, getToken, isSupported, onMessage, type Messaging } from 'firebase/messaging';

function cleanToken(raw: string | undefined): string {
  if (!raw) return '';
  const firstToken = raw.trim().split(/[\s\r\n]+/)[0] || '';
  return firstToken.replace(/^["']+|["',;]+$/g, '').trim();
}

const DEFAULT_PROJECT_ID = 'gen-lang-client-0870955340';
const DEFAULT_DATABASE_ID = 'ai-studio-android-aerm-e0851636-18b4-4d67-b75a-f616adeca3fe';

const rawDbId = cleanToken(import.meta.env.VITE_FIRESTORE_DATABASE_ID as string | undefined);
export const FIRESTORE_DATABASE_ID =
  !rawDbId || rawDbId === '(default)' || rawDbId === 'default' || !/^[a-z0-9-]+$/i.test(rawDbId)
    ? DEFAULT_DATABASE_ID
    : rawDbId;

const rawProjectId = cleanToken(import.meta.env.VITE_FIREBASE_PROJECT_ID as string | undefined);
const resolvedProjectId =
  rawProjectId && /^[a-z][a-z0-9-]{3,35}$/i.test(rawProjectId)
    ? rawProjectId
    : DEFAULT_PROJECT_ID;

const rawAuthDomain = cleanToken(import.meta.env.VITE_FIREBASE_AUTH_DOMAIN as string | undefined);
const resolvedAuthDomain =
  rawAuthDomain && rawAuthDomain.includes('.') && !rawAuthDomain.includes('=')
    ? rawAuthDomain
    : `${resolvedProjectId}.firebaseapp.com`;

const rawStorageBucket = cleanToken(import.meta.env.VITE_FIREBASE_STORAGE_BUCKET as string | undefined);
const resolvedStorageBucket =
  rawStorageBucket && rawStorageBucket.includes('.') && !rawStorageBucket.includes('=')
    ? rawStorageBucket
    : `${resolvedProjectId}.firebasestorage.app`;

const rawSenderId = cleanToken(import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID as string | undefined);
const resolvedSenderId = /^\d+$/.test(rawSenderId) ? rawSenderId : '498955654782';

const firebaseConfig = {
  apiKey: cleanToken(import.meta.env.VITE_FIREBASE_API_KEY as string | undefined),
  authDomain: resolvedAuthDomain,
  projectId: resolvedProjectId,
  storageBucket: resolvedStorageBucket,
  messagingSenderId: resolvedSenderId,
  appId: cleanToken(import.meta.env.VITE_FIREBASE_APP_ID as string | undefined),
};

export const firebaseProjectId = firebaseConfig.projectId;
export const isFirebaseConfigured = Boolean(firebaseConfig.apiKey && firebaseConfig.appId);

let appInstance: FirebaseApp | null = null;
let authInstance: Auth | null = null;
let dbInstance: Firestore | null = null;

if (isFirebaseConfigured) {
  appInstance = initializeApp(firebaseConfig);
  authInstance = getAuth(appInstance);
  // CRITICAL: Connect to the exact named Firestore database shared with AERM Android.
  // Force HTTP long-polling so Adblock Plus (ABP), Safari ITP, proxies, and QUIC firewalls
  // cannot stall Firestore WebChannel into "Failed to get document because the client is offline."
  try {
    dbInstance = initializeFirestore(
      appInstance,
      { experimentalForceLongPolling: true },
      FIRESTORE_DATABASE_ID
    );
  } catch {
    dbInstance = getFirestore(appInstance, FIRESTORE_DATABASE_ID);
  }
  if (dbInstance) {
    enableNetwork(dbInstance).catch(() => {});
  }
}

export const firebaseApp = appInstance;
export const auth = authInstance;
export const db = dbInstance;

/**
 * Runs a direct authenticated REST probe against Cloud Firestore to explain
 * why the Web SDK reported "client is offline" (AdBlocker, wrong project/db ID,
 * API key restriction, or App Check).
 */
export async function diagnoseFirestoreConnectivity(): Promise<string | null> {
  if (typeof navigator !== 'undefined' && navigator.onLine === false) {
    return 'Your device appears offline. Check your internet connection and tap Retry Sync.';
  }
  const currentUser = auth?.currentUser;
  if (!currentUser) return null;
  try {
    const idToken = await currentUser.getIdToken();
    const url =
      `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(firebaseConfig.projectId)}` +
      `/databases/${encodeURIComponent(FIRESTORE_DATABASE_ID)}/documents/systemConfig/global`;
    const res = await fetch(url, {
      method: 'GET',
      headers: {
        Authorization: `Bearer ${idToken}`,
      },
    });
    if (res.ok || res.status === 404) {
      // Server IS reachable over HTTPS; browser extension or proxy is likely interfering with SDK transport
      return null;
    }
    const bodyText = await res.text().catch(() => '');
    let googleMsg = '';
    try {
      const parsed = JSON.parse(bodyText) as { error?: { message?: string; status?: string } };
      googleMsg = parsed?.error?.message || parsed?.error?.status || '';
    } catch {
      googleMsg = bodyText.slice(0, 180);
    }
    return `Firestore server returned HTTP ${res.status} (${googleMsg || 'Access blocked'}) for project "${firebaseConfig.projectId}" / db "${FIRESTORE_DATABASE_ID}".`;
  } catch {
    return 'Browser extension (like Adblock Plus / ABP) or network firewall is blocking firestore.googleapis.com. Pause Adblock Plus for this site or test in Incognito, then tap Retry Sync.';
  }
}

const googleProvider = new GoogleAuthProvider();
googleProvider.setCustomParameters({ prompt: 'select_account' });

export function isIosDevice(): boolean {
  if (typeof navigator === 'undefined') return false;
  return /iPad|iPhone|iPod/.test(navigator.userAgent) ||
    (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
}

export function isStandalonePwa(): boolean {
  if (typeof window === 'undefined') return false;
  const nav = window.navigator as Navigator & { standalone?: boolean };
  return window.matchMedia('(display-mode: standalone)').matches || nav.standalone === true;
}

export async function signInWithGoogle(): Promise<void> {
  if (!auth) throw new Error('Firebase Web App is not configured yet.');
  try {
    await signInWithPopup(auth, googleProvider);
  } catch (err: unknown) {
    const code = (err as { code?: string })?.code || '';
    if (code === 'auth/popup-blocked' || code === 'auth/operation-not-supported-in-this-environment') {
      await signInWithRedirect(auth, googleProvider);
      return;
    }
    throw err;
  }
}

export async function signOutClean(uid?: string): Promise<void> {
  if (uid) {
    await unregisterWebPushToken(uid).catch(() => {});
  }
  if (auth) {
    await firebaseSignOut(auth);
  }
}

async function sha256Prefix(input: string): Promise<string> {
  const data = new TextEncoder().encode(input);
  const digest = await crypto.subtle.digest('SHA-256', data);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('')
    .slice(0, 24);
}

const LOCAL_TOKEN_DOC_KEY = 'aerm_web_push_doc_id';

export async function registerWebPushToken(uid: string): Promise<{ enabled: boolean; reason?: string }> {
  if (!firebaseApp || !db) return { enabled: false, reason: 'Firebase not configured' };
  const vapidKey = cleanToken(import.meta.env.VITE_FIREBASE_VAPID_KEY as string | undefined);
  if (!vapidKey) {
    return { enabled: false, reason: 'Add VITE_FIREBASE_VAPID_KEY in Vercel to enable Web Push.' };
  }
  if (typeof window === 'undefined' || !('Notification' in window) || !('serviceWorker' in navigator)) {
    return { enabled: false, reason: 'Push notifications require iOS 16.4+ Home Screen PWA or a modern browser.' };
  }
  if (isIosDevice() && !isStandalonePwa()) {
    return { enabled: false, reason: 'Tap Share -> Add to Home Screen on iPhone first to enable Lock Screen alerts.' };
  }
  const supported = await isSupported().catch(() => false);
  if (!supported) {
    return { enabled: false, reason: 'Web Push is not supported in this browser context.' };
  }

  const permission = Notification.permission === 'granted'
    ? 'granted'
    : await Notification.requestPermission();
  if (permission !== 'granted') {
    return { enabled: false, reason: 'Notification permission was denied.' };
  }

  const swReg = await navigator.serviceWorker.register('/firebase-messaging-sw.js', { scope: '/' });
  await navigator.serviceWorker.ready;

  const messaging: Messaging = getMessaging(firebaseApp);
  const token = await getToken(messaging, {
    vapidKey,
    serviceWorkerRegistration: swReg,
  });
  if (!token || token.length < 16) {
    return { enabled: false, reason: 'Could not obtain Web Push token.' };
  }

  const prefix = isIosDevice() ? 'ios' : 'web';
  const docId = `${prefix}_${await sha256Prefix(token)}`;
  const ref = doc(db, 'users', uid, 'pushTokens', docId);
  const existing = await getDoc(ref);
  await setDoc(ref, {
    uid,
    token,
    platform: isIosDevice() ? 'web_ios' : 'web',
    deviceLabel: isIosDevice() ? 'iPhone / iPad PWA' : 'Web Browser PWA',
    createdAt: existing.exists() && existing.get('createdAt') ? existing.get('createdAt') : serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  localStorage.setItem(LOCAL_TOKEN_DOC_KEY, docId);

  onMessage(messaging, (payload) => {
    const title = payload.data?.title || payload.notification?.title || 'AERM Alert';
    const body = payload.data?.body || payload.notification?.body || '';
    if (Notification.permission === 'granted' && body) {
      swReg.showNotification(title, { body, icon: '/icon-192.png' }).catch(() => {});
    }
  });

  return { enabled: true };
}

export async function unregisterWebPushToken(uid: string): Promise<void> {
  if (!db) return;
  const docId = localStorage.getItem(LOCAL_TOKEN_DOC_KEY);
  if (!docId) return;
  await deleteDoc(doc(db, 'users', uid, 'pushTokens', docId)).catch(() => {});
  localStorage.removeItem(LOCAL_TOKEN_DOC_KEY);
}
