# KB Gardens — Android App

Native Android application for **KB Gardens (Khuda Bakhsh Housing Project)**, a gated housing society near DHA Phase 6, Islamabad.

## Tech Stack
- **Package:** `com.kbgardens`
- **Min SDK:** 26 | **Target/Compile SDK:** 37
- **UI:** Jetpack Compose + Material 3, single-Activity (`MainActivity`), Navigation Compose
- **Languages:** Kotlin (UI, ViewModels, Navigation, Coroutines) + Java (`com.kbgardens.data.model`, `com.kbgardens.data.repo`)
- **Backend:** Firebase Auth, Cloud Firestore, Cloud Functions (Node.js 20), Firebase Storage, Cloud Messaging, `kotlinx-coroutines-play-services`, Coil

---

## Implemented Features
- **Authentication & Role Routing:** Email/Password login, Forgot Password reset emails, persisted sessions, missing-profile recovery screen, debug-only (`BuildConfig.DEBUG`) first-admin setup, and `assets/seed_plots.json` plot seeding (`St#1`–`St#11`, `25x50 ft`).
- **Admin Resident Management:** Searchable resident list (name, street, plot), secondary `FirebaseApp` Auth provisioning (keeps admin signed in), editing, and account deactivation (`active = false`).
- **Utility Bills:** Live Firestore listeners sorted by due date, overdue warning highlights, Admin single/bulk create, filters (status, type, street), edit/delete, Resident dashboard summary (Total Due, Overdue count, Next Due Date), `Unpaid` / `Pending` / `Paid` tabs, and Bill Detail.
- **Complaints:** Resident submission with category, description, and compressed optional photo upload to Firebase Storage; live `OPEN` / `IN_PROGRESS` / `RESOLVED` lists; Admin filters, status transitions, reply notes, and `statusHistory` array timeline.
- **Announcements & Push Notifications (FCM):** Admin announcement publishing (`NORMAL` / `IMPORTANT` / `URGENT`), live Resident dashboard announcements feed, automatic `users/{uid}.fcmToken` registration, and Cloud Functions for push notifications and due-date reminders.

---

## Cloud Functions (`functions/`)

Located in `functions/index.js`:
1. `getAdminSetupStatus` / `initializeFirstAdmin` — Secure initial Admin bootstrap.
2. `onAnnouncementCreated` — Firestore trigger sending multicast FCM push notifications to active users whenever an announcement is posted.
3. `onBillCreated` — Firestore trigger sending an FCM push notification to the assigned resident when a bill is created.
4. `onComplaintUpdated` — Firestore trigger sending an FCM push notification to the resident whenever a complaint's `status` changes.
5. `sendDueBillReminders` — Daily scheduled function (`09:00 Asia/Karachi`) sending an FCM reminder 3 days before an `UNPAID` bill's `dueDate` (marked with `reminder3DaySent: true` to prevent duplicate alerts).

---

## Manual Firebase Console & CLI Setup Steps

### 1. Create the Firebase Project & Register Android App
1. Open the [Firebase Console](https://console.firebase.google.com/) and create a project.
2. Register an Android app with package name `com.kbgardens`.
3. Download `google-services.json` and place it at `app/google-services.json`.

### 2. Enable Firebase Services
1. **Authentication:** Enable **Email/Password** under **Build → Authentication → Sign-in method**.
2. **Cloud Firestore:** Create the database in **Production mode**.
3. **Storage:** Enable **Firebase Storage** in the same region.
4. **Cloud Messaging:** Verify **Firebase Cloud Messaging API (V1)** is enabled under **Project Settings → Cloud Messaging**.

### 3. Deploy Rules & Cloud Functions
> **Billing Plan Note:** Deploying Cloud Functions and Cloud Scheduler jobs (`sendDueBillReminders`) requires the **Blaze (pay-as-you-go)** plan in the Firebase Console (usage within monthly free tiers has no charge). You can also test locally for free with the Firebase Emulator Suite.

```bash
# 1. Install Firebase CLI (if not installed)
npm install -g firebase-tools

# 2. Install Cloud Functions dependencies
cd functions
npm install
cd ..

# 3. Log in and select your Firebase project
firebase login
firebase use <your-project-id>

# 4. Deploy Firestore rules, Storage rules, and Cloud Functions
firebase deploy --only firestore:rules,storage,functions
```

> **Note for Scheduled Reminders:** When deploying `sendDueBillReminders` for the first time, Firebase CLI automatically enables the Cloud Scheduler and Cloud Pub/Sub APIs on your project if prompted.

---

## Security Rules Test Checklist (`firestore.rules` & `storage.rules`)

Verify these cases in the **Firebase Emulator Suite** (`firebase emulators:start`) or **Firebase Console Rules Playground**:

### Firestore (`firestore.rules`)
- [ ] **Unauthenticated:** Denied read/write on `users`, `plots`, `bills`, `complaints`, `payments`, `announcements`, `listings` (only `appConfig/bootstrap` allows `get`).
- [ ] **Users:** Resident A can `get` `users/{uidA}`; denied `get` on `users/{uidB}` and denied `list` on `users`. Admin can `get`/`list` all `users`.
- [ ] **Privilege Escalation:** Resident A cannot `create` any `users` doc and cannot `update` `role`, `plotId`, `active`, `uid`, `email`, or `createdAt` on `users/{uidA}` (updating `fcmToken` or `name` succeeds).
- [ ] **Plot-Scoped Reads:** Resident A (`plotId: "st1_p1"`) can read `bills`, `complaints`, and `payments` where `plotId == "st1_p1"`; denied reading documents where `plotId == "st2_p1"`.
- [ ] **Resident Complaint Creation:** Resident A can `create` a complaint with `plotId == "st1_p1"`, `residentUid == uidA`, `status == "OPEN"`; denied if `plotId != "st1_p1"` or `status != "OPEN"`; denied `update`/`delete` on complaints.
- [ ] **Inactive Resident (`active: false`):** Denied reading plot-scoped bills/complaints/payments and denied creating complaints.
- [ ] **Admin-Only Writes:** Only `isAdmin()` (`users/{uid}.role == "admin"`) can write `bills`, `announcements`, `listings`, `plots`, `streets`, `amenities`, and update complaint statuses. Residents can read `announcements` and `listings` but are denied writes.

### Storage (`storage.rules`)
- [ ] **Resident Upload Paths:** Resident A (`plotId: "st1_p1"`) can upload `image/jpeg` (< 5 MB) to `complaints/st1_p1/...` and `receipts/st1_p1/...`; denied uploading to `complaints/st2_p1/...` or `receipts/st2_p1/...`.
- [ ] **Type & Size Limits:** Uploading a non-image (e.g. `application/pdf` or `text/plain`) or an image > 5 MB is denied.
- [ ] **Cross-Plot Read Isolation:** Resident A can read files under `complaints/st1_p1/...` and `receipts/st1_p1/...`, and is denied reading `complaints/st2_p1/...`.
- [ ] **Admin Read Access:** Admin (`users/{uid}.role == "admin"`) can read all files across both `complaints/**` and `receipts/**`.

---

## Building Locally
Run a debug build and unit tests from the project root:
```bash
./gradlew assembleDebug testDebugUnitTest
```
