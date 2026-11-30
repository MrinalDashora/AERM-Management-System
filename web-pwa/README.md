# AERM iOS Web PWA & Instant Push API (Vercel)

This folder is **100% isolated** from the Android app (`/app`) so Android Gradle builds and GitHub APK releases never mix with Web code, while both platforms share the exact same Firebase Auth, named Cloud Firestore database, and security rules in real time.

## One-Time Setup Checklist (5 Minutes)

1. **Firebase Console -> Add Web App**
   - Open Firebase Console for project `gen-lang-client-0870955340`.
   - Click **Project Settings -> Your Apps -> Add Web App** (`</>`), name it `AERM Web PWA`, and copy the Web App config (`apiKey`, `appId`, etc.).
   - In **Project Settings -> Cloud Messaging -> Web Push certificates**, click **Generate key pair** and copy the **VAPID Key**.
   - In **Project Settings -> Service Accounts**, click **Generate new private key** to download the Admin JSON file.
   - In **Authentication -> Settings -> Authorized domains**, add your Vercel domain (e.g. `aerm-web.vercel.app` and your custom domain).

2. **Deploy to Vercel**
   - Import this GitHub repository into [Vercel](https://vercel.com).
   - Set **Root Directory** to `web-pwa`.
   - Add the Environment Variables listed in `web-pwa/.env.example`:
     - `VITE_FIREBASE_API_KEY`
     - `VITE_FIREBASE_AUTH_DOMAIN` (`gen-lang-client-0870955340.firebaseapp.com`)
     - `VITE_FIREBASE_PROJECT_ID` (`gen-lang-client-0870955340`)
     - `VITE_FIREBASE_STORAGE_BUCKET` (`gen-lang-client-0870955340.firebasestorage.app`)
     - `VITE_FIREBASE_MESSAGING_SENDER_ID` (`498955654782`)
     - `VITE_FIREBASE_APP_ID`
     - `VITE_FIREBASE_VAPID_KEY`
     - `VITE_FIRESTORE_DATABASE_ID` (`ai-studio-android-aerm-e0851636-18b4-4d67-b75a-f616adeca3fe`)
     - `FIREBASE_SERVICE_ACCOUNT_JSON` (server-only — paste entire Service Account JSON on one line)
     - `FIRESTORE_DATABASE_ID` (`ai-studio-android-aerm-e0851636-18b4-4d67-b75a-f616adeca3fe`)
     - `ALLOWED_ORIGINS` (`https://your-domain.com,https://your-app.vercel.app`)
   - Click **Deploy**.

3. **Connect Android App to Live Instant Push**
   - Open AERM on Android -> **Admin Console -> System -> Instant Push & iOS Web App URL (Vercel)**.
   - Paste your deployed Vercel HTTPS URL (e.g. `https://aerm.yourdomain.com`) and tap **Save Instant Push URL**.
   - Instantly, both Android and iPhone PWAs will send and receive WhatsApp-style closed-app FCM push notifications with zero battery-setting changes!

4. **iPhone Installation (iOS 16.4+)**
   - Open your Vercel URL in **Safari** on iPhone -> tap **Share -> Add to Home Screen** -> launch AERM from the Home Screen -> tap **Enable Instant Alerts**.
