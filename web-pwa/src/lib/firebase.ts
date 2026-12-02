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
  persistentLocalCache,
  persistentMultipleTabManager,
  memoryLocalCache,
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
  !rawDbId || !rawDbId.startsWith('ai-studio-') || !/^[a-z0-9-]+$/i.test(rawDbId)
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
  // 1) Enable persistent IndexedDB cache so page reloads reuse cached docs instead of
  //    re-reading every collection from Firestore (massive Spark quota savings).
  // 2) Auto-detect long-polling: uses fast low-latency WebChannel by default (preventing
  //    browser console delays & timeouts) and automatically falls back to HTTP long-polling
  //    only when corporate proxies, Safari ITP, or ad-blockers interfere.
  try {
    dbInstance = initializeFirestore(
      appInstance,
      {
        experimentalAutoDetectLongPolling: true,
        localCache: persistentLocalCache({
          tabManager: persistentMultipleTabManager(),
        }),
      },
      FIRESTORE_DATABASE_ID
    );
  } catch {
    try {
      dbInstance = initializeFirestore(
        appInstance,
        {
          experimentalAutoDetectLongPolling: true,
          localCache: memoryLocalCache(),
        },
        FIRESTORE_DATABASE_ID
      );
    } catch {
      dbInstance = getFirestore(appInstance, FIRESTORE_DATABASE_ID);
    }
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
 * why the Web SDK reported "client is offline" or timed out.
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
      return null;
    }
    const bodyText = await res.text().catch(() => '');
    let googleMsg = '';
    try {
      const parsed = JSON.parse(bodyText) as { error?: { message?: string; status?: string } };
      googleMsg = parsed?.error?.message || parsed?.error?.status || '';
    } catch {
      googleMsg = bodyText.slice(0, 120);
    }
    if (res.status === 429 || /quota|resource_exhausted/i.test(googleMsg)) {
      return '[resource-exhausted] Daily database quota exceeded.';
    }
    return `Could not connect to AERM server (HTTP ${res.status}). Pause any Ad Blocker or VPN and tap Retry Sync.`;
  } catch {
    return 'A browser extension (like Adblock Plus) or network firewall is blocking AERM sync. Pause Ad Blocker for this site and tap Retry Sync.';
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

let foregroundMessageBound = false;

export async function registerWebPushToken(
  uid: string,
  options?: { silent?: boolean }
): Promise<{ enabled: boolean; reason?: string }> {
  if (!firebaseApp || !db) return { enabled: false, reason: 'Firebase not configured' };
  const vapidKey = cleanToken(import.meta.env.VITE_FIREBASE_VAPID_KEY as string | undefined);
  if (!vapidKey) {
    return {
      enabled: false,
      reason: 'Push key (VITE_FIREBASE_VAPID_KEY) is not set yet in Vercel Environment Variables.',
    };
  }
  if (typeof window === 'undefined' || !('Notification' in window) || !('serviceWorker' in navigator)) {
    return {
      enabled: false,
      reason: 'Lock-screen push requires iOS 16.4+ Home Screen PWA or a modern desktop/Android browser.',
    };
  }
  if (isIosDevice() && !isStandalonePwa()) {
    return {
      enabled: false,
      reason: 'Tap Share -> Add to Home Screen on iPhone first to enable Lock Screen alerts.',
    };
  }
  const supported = await isSupported().catch(() => false);
  if (!supported) {
    return { enabled: false, reason: 'Web Push is not supported in this browser context.' };
  }

  const appId = firebaseConfig.appId || '';
  if (/:android:/i.test(appId) || /:ios:/i.test(appId)) {
    return {
      enabled: false,
      reason:
        'Push setup mismatch: VITE_FIREBASE_APP_ID in Vercel is set to an Android/iOS App ID instead of a Firebase Web App ID (1:498955654782:web:...). Create/copy a Web App ID from Firebase Console -> Project Settings -> Your Apps, update Vercel, and Redeploy.',
    };
  }
  if (!/^1:\d+:web:[a-z0-9]+$/i.test(appId)) {
    return {
      enabled: false,
      reason:
        'Invalid VITE_FIREBASE_APP_ID format in Vercel. It must look like 1:498955654782:web:xxxxxxxx (no quotes or spaces). Update it in Vercel and Redeploy.',
    };
  }
  const appIdSender = appId.split(':')[1] || '';
  if (appIdSender && firebaseConfig.messagingSenderId && appIdSender !== firebaseConfig.messagingSenderId) {
    return {
      enabled: false,
      reason: `Project mismatch: VITE_FIREBASE_MESSAGING_SENDER_ID (${firebaseConfig.messagingSenderId}) does not match VITE_FIREBASE_APP_ID sender (${appIdSender}). Copy all Web SDK keys from the same Firebase Web App and Redeploy.`,
    };
  }

  let permission: NotificationPermission = Notification.permission;
  if (permission !== 'granted') {
    if (options?.silent) {
      return { enabled: false, reason: 'Notification permission not granted yet.' };
    }
    permission = await Notification.requestPermission();
  }
  if (permission !== 'granted') {
    return { enabled: false, reason: 'Notification permission was denied in browser settings.' };
  }

  try {
    const swReg = await navigator.serviceWorker.register('/firebase-messaging-sw.js', { scope: '/' });
    await swReg.update().catch(() => {});
    const activeReg = await navigator.serviceWorker.ready;

    const messaging: Messaging = getMessaging(firebaseApp);
    const token = await getToken(messaging, {
      vapidKey,
      serviceWorkerRegistration: activeReg,
    });
    if (!token || token.length < 16) {
      return { enabled: false, reason: 'Could not obtain Web Push token from browser.' };
    }

    const prefix = isIosDevice() ? 'ios' : 'web';
    const docId = `${prefix}_${await sha256Prefix(token)}`;
    const ref = doc(db, 'users', uid, 'pushTokens', docId);
    const existing = await getDoc(ref).catch(() => null);
    await setDoc(ref, {
      uid,
      token,
      platform: isIosDevice() ? 'web_ios' : 'web',
      deviceLabel: isIosDevice() ? 'iPhone / iPad PWA' : 'Web Browser PWA',
      createdAt: existing?.exists() && existing.get('createdAt') ? existing.get('createdAt') : serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    localStorage.setItem(LOCAL_TOKEN_DOC_KEY, docId);

    if (!foregroundMessageBound) {
      foregroundMessageBound = true;
      onMessage(messaging, (payload) => {
        const title = payload.data?.title || payload.notification?.title || 'AERM Alert';
        const body = payload.data?.body || payload.notification?.body || '';
        const type = payload.data?.type || 'system';
        const referenceId = payload.data?.referenceId || '';
        if (Notification.permission === 'granted' && body) {
          swReg
            .showNotification(title, {
              body,
              icon: '/icon-192.png',
              badge: '/icon-192.png',
              tag: payload.data?.notificationId || referenceId || 'aerm-alert',
              data: {
                url: `/?notifType=${encodeURIComponent(type)}&ref=${encodeURIComponent(referenceId)}`,
                type,
                referenceId,
              },
            })
            .catch(() => {});
        }
      });
    }

    return { enabled: true };
  } catch (err: unknown) {
    const rawMsg = err instanceof Error ? err.message : 'Push notification registration failed.';
    if (/installations\/request-failed|400 INVALID_ARGUMENT/i.test(rawMsg)) {
      return {
        enabled: false,
        reason:
          'Firebase rejected Web Push registration (400 INVALID_ARGUMENT). In Vercel Env Vars, verify VITE_FIREBASE_APP_ID is your Firebase Web App ID (1:498955654782:web:..., NOT Android), VITE_FIREBASE_API_KEY has no API restrictions blocking Installations/FCM, and Redeploy Vercel.',
      };
    }
    return {
      enabled: false,
      reason: rawMsg,
    };
  }
}

export async function unregisterWebPushToken(uid: string): Promise<void> {
  if (!db) return;
  const docId = localStorage.getItem(LOCAL_TOKEN_DOC_KEY);
  if (!docId) return;
  await deleteDoc(doc(db, 'users', uid, 'pushTokens', docId)).catch(() => {});
  localStorage.removeItem(LOCAL_TOKEN_DOC_KEY);
}
