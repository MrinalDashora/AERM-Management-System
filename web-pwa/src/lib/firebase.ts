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
  doc,
  getDoc,
  setDoc,
  deleteDoc,
  serverTimestamp,
  type Firestore,
} from 'firebase/firestore';
import { getMessaging, getToken, isSupported, onMessage, type Messaging } from 'firebase/messaging';

export const FIRESTORE_DATABASE_ID =
  (import.meta.env.VITE_FIRESTORE_DATABASE_ID as string | undefined)?.trim() ||
  'ai-studio-android-aerm-e0851636-18b4-4d67-b75a-f616adeca3fe';

const firebaseConfig = {
  apiKey: (import.meta.env.VITE_FIREBASE_API_KEY as string | undefined)?.trim() || '',
  authDomain:
    (import.meta.env.VITE_FIREBASE_AUTH_DOMAIN as string | undefined)?.trim() ||
    'gen-lang-client-0870955340.firebaseapp.com',
  projectId:
    (import.meta.env.VITE_FIREBASE_PROJECT_ID as string | undefined)?.trim() ||
    'gen-lang-client-0870955340',
  storageBucket:
    (import.meta.env.VITE_FIREBASE_STORAGE_BUCKET as string | undefined)?.trim() ||
    'gen-lang-client-0870955340.firebasestorage.app',
  messagingSenderId:
    (import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID as string | undefined)?.trim() ||
    '498955654782',
  appId: (import.meta.env.VITE_FIREBASE_APP_ID as string | undefined)?.trim() || '',
};

export const isFirebaseConfigured = Boolean(firebaseConfig.apiKey && firebaseConfig.appId);

let appInstance: FirebaseApp | null = null;
let authInstance: Auth | null = null;
let dbInstance: Firestore | null = null;

if (isFirebaseConfigured) {
  appInstance = initializeApp(firebaseConfig);
  authInstance = getAuth(appInstance);
  // CRITICAL: Connect to the exact named Firestore database shared with AERM Android
  // Auto-detect long polling prevents hangs behind AdBlockers, corporate proxies, or Safari ITP.
  try {
    dbInstance = initializeFirestore(
      appInstance,
      { experimentalAutoDetectLongPolling: true },
      FIRESTORE_DATABASE_ID
    );
  } catch {
    dbInstance = getFirestore(appInstance, FIRESTORE_DATABASE_ID);
  }
}

export const firebaseApp = appInstance;
export const auth = authInstance;
export const db = dbInstance;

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
  const vapidKey = (import.meta.env.VITE_FIREBASE_VAPID_KEY as string | undefined)?.trim();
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
