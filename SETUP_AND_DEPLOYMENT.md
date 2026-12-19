# FRIEND SOCIAL — Setup & Production Deployment Guide

## 1. Firebase Provisioned Automatically
- **Authentication:** Google Sign-In via Jetpack Credential Manager (`GetSignInWithGoogleOption`).
- **Cloud Firestore (Enterprise Named Database):** Configured via `app/src/main/res/values/firebase_applet_config.xml` (`firestore_database_id`).
- **Security Rules:** Zero-trust rules defined in `firestore.rules` and verified against `firebase-blueprint.json`.

## 2. Optional External Firebase Services (Manual Firebase Console Setup)
To enable the following beyond Google Sign-In + Firestore:
- **Firebase Storage:** Enable Storage in the Firebase console to upload recorded SD Reels, photos, voice notes, and documents.
- **Firebase Cloud Messaging (FCM):** Enable Cloud Messaging for background push notifications and incoming call alerts.
- **Email/Password Auth:** Enable only if you want email/password registration alongside Google Sign-In.

## 3. Razorpay Payments Backend (Mandatory Before Live Payments)
Never place `RAZORPAY_KEY_SECRET` or `RAZORPAY_WEBHOOK_SECRET` inside the Android APK.
1. Deploy `backend/razorpay_server_reference.js` on Firebase Cloud Functions, Cloud Run, or Node.js 20+.
2. Set server environment variables:
   - `RAZORPAY_KEY_ID`
   - `RAZORPAY_KEY_SECRET`
   - `RAZORPAY_WEBHOOK_SECRET`
   - `FIRESTORE_DATABASE_ID`
3. Configure your Razorpay Webhook URL to `/api/razorpay/webhook` for `payment.captured`.
4. Add your public `RAZORPAY_KEY_ID` and `FRIEND_SOCIAL_BACKEND_URL` in AI Studio **Settings → Secrets** (documented in `.env.example`).

## 4. Real-Time Media Transport (Voice/Video Calls & Live Streaming)
- **Signaling** runs in real time via Firestore (`/calls` and `/live_streams`).
- For live audio/video transport, connect a managed WebRTC/SFU provider such as **LiveKit**, **Agora**, or self-hosted **Coturn (TURN)** and mint short-lived room tokens from your backend.

## 5. Admin Panel Access (RBAC)
- No admin password is stored in frontend code.
- Access is verified server-side by `firestore.rules` via `/admins/{uid}` documents or the verified primary owner email.

## 6. Customer Support
- Official Support Email: `saidull8011003074@gmail.com`

## 7. Building & Rules Verification
- Compile Android app: `./gradlew :app:compileDebugKotlin` or use AI Studio build/export.
- Run local Firestore rules tests:
  ```bash
  firebase emulators:start --only firestore --project demo-no-project
  FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
  ```
