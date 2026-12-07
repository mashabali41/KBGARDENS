# KB Gardens — Android App

Native Android application for **KB Gardens (Khuda Bakhsh Housing Project)**, a gated housing society near DHA Phase 6, Islamabad.

## Tech Stack
- **Package:** `com.kbgardens`
- **Min SDK:** 26 | **Target/Compile SDK:** 37
- **UI:** Jetpack Compose + Material 3, single-Activity (`MainActivity`), Navigation Compose
- **Languages:** Kotlin (UI, ViewModels, Navigation, Coroutines) + Java (`com.kbgardens.data.model`, `com.kbgardens.data.repo`)
- **Backend:** Firebase Auth, Cloud Firestore, Cloud Functions (Node.js 20), Firebase Storage, Cloud Messaging, `kotlinx-coroutines-play-services`, Coil

---

## First Admin Setup & Security Architecture

On first launch, the app checks `appConfig/bootstrap` (and the `getAdminSetupStatus` Cloud Function) to determine whether an administrator already exists:
1. **No Admin Exists:** Displays the **Create First Admin** screen (`Full Name`, `Email`, `Password`, `Confirm Password`).
2. **Server-Side Provisioning:** Creates the Firebase Auth user and calls the protected `initializeFirstAdmin` Cloud Function (`functions/index.js`). Inside a Firestore transaction, the function verifies no admin exists, writes `users/{uid}` (`name`, `email`, `role: "admin"`, `active: true`, `createdAt`), locks `appConfig/bootstrap` (`adminInitialized: true`), and sets custom Auth claims (`role: "admin"`) via the Firebase Admin SDK.
3. **Permanent Lock & Rules:** `firestore.rules` blocks all client-side `users` document creation (`allow create: if false`) and forbids modifying `role`, `uid`, `email`, `plotId`, `active`, or `createdAt` from clients. Once the first Admin is created, all subsequent launches go straight to **Login**.

---

## Manual Firebase Console & CLI Setup Steps

### 1. Create the Firebase Project & Register Android App
1. Open the [Firebase Console](https://console.firebase.google.com/) and create a project (e.g., `kb-gardens-islamabad`).
2. Add an Android app with package name `com.kbgardens`.
3. Download `google-services.json` and place it at:
   ```text
   app/google-services.json
   ```
   > **Note:** `app/build.gradle.kts` automatically applies `com.google.gms.google-services` once `app/google-services.json` is present.

### 2. Enable Firebase Services
1. **Authentication:** Go to **Build → Authentication → Get started**, enable **Email/Password**, and save. (Do not create an Admin user manually—register the first Admin from the app on first launch.)
2. **Cloud Firestore:** Go to **Build → Firestore Database → Create database**, select a nearby region (`asia-south1` or `asia-southeast1`), and start in **Production mode**.
3. **Storage:** Go to **Build → Storage → Get started** in the same region.
4. **Cloud Messaging:** Ensure Firebase Cloud Messaging API (V1) is active under **Project Settings → Cloud Messaging**.

### 3. Deploy Firestore Security Rules & Cloud Functions
Deploying Cloud Functions requires the **Blaze (pay-as-you-go)** plan in Firebase Console (free-tier usage applies within Firebase Spark/Blaze free quotas). You can also test locally for free with the Firebase Emulator Suite.

```bash
# Install dependencies for Cloud Functions
cd functions
npm install
cd ..

# Log in and select your Firebase project
firebase login
firebase use <your-project-id>

# Deploy Firestore security rules and Cloud Functions
firebase deploy --only firestore:rules,functions
```

---

## Building Locally
Run a debug build and unit tests from the project root:
```bash
./gradlew assembleDebug testDebugUnitTest
```
