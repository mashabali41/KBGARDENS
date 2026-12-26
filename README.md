# KB Gardens — Smart Housing Society App (Complete Feature & Backend Guide)

Native Android application and backend for **KB Gardens (Khuda Bakhsh Housing Project)** near DHA Phase 6, Islamabad. Built with **Jetpack Compose (Material 3)**, **Kotlin ViewModels & Coroutines**, **Java Firebase Repositories**, **Cloud Firestore & Security Rules**, **Node.js 20 Cloud Functions / Standalone Safepay Server**, **ML Kit On-Device OCR**, **Firebase AI Logic (Gemini 2.5 Flash)**, and **Firebase Cloud Messaging (FCM)**.

---

## Table of Contents

1. [Architecture Overview](#architecture-overview)
2. [Every App Feature — End-to-End Flow & File-by-File Code Guide](#every-app-feature--end-to-end-flow--file-by-file-code-guide)
   - [1. App Startup, Firebase Init & App Check](#1-app-startup-firebase-init--app-check)
   - [2. Authentication, Session Persistence, REST Fallback & Role Routing](#2-authentication-session-persistence-rest-fallback--role-routing)
   - [3. Runtime English/Urdu RTL Localization & Light/Dark Theme](#3-runtime-englishurdu-rtl-localization--lightdark-theme)
   - [4. Automatic & Manual Plot Seeding (St#1–St#11)](#4-automatic--manual-plot-seeding-st1st11)
   - [5. Admin Resident Provisioning, Plot Assignment & Deactivation](#5-admin-resident-provisioning-plot-assignment--deactivation)
   - [6. Resident Dashboard](#6-resident-dashboard)
   - [7. Utility Billing (Single, Bulk, Filters, Swipe Actions & >40% Anomaly Detection)](#7-utility-billing-single-bulk-filters-swipe-actions--40-anomaly-detection)
   - [8. Online Bill Payment (Safepay / HMAC Hosted Gateway, Chrome Custom Tabs & Webhook/Status Sync)](#8-online-bill-payment-safepay--hmac-hosted-gateway-chrome-custom-tabs--webhookstatus-sync)
   - [9. Manual Bill Payment (Account Settings, ML Kit Receipt OCR, JPEG Compression & Lottie)](#9-manual-bill-payment-account-settings-ml-kit-receipt-ocr-jpeg-compression--lottie)
   - [10. Admin Payment Verification Queue, Resident Ledger & A4 PDF Receipt Export](#10-admin-payment-verification-queue-resident-ledger--a4-pdf-receipt-export)
   - [11. Complaints & Maintenance Tracking with AI Triage](#11-complaints--maintenance-tracking-with-ai-triage)
   - [12. Society Announcements & Real-Time Feed](#12-society-announcements--real-time-feed)
   - [13. Interactive Society Master Plan Map & For-Sale Plot Management](#13-interactive-society-map--for-sale-plot-management)
   - [14. Investment Plan, Questionnaire Recommender & Listing Inquiries](#14-investment-plan-questionnaire-recommender--listing-inquiries)
   - [15. Bilingual Gemini AI Assistant & Resident Guide](#15-bilingual-gemini-ai-assistant--resident-guide)
   - [16. Push Notifications (FCM) & Daily Scheduled Bill Reminders](#16-push-notifications-fcm--daily-scheduled-bill-reminders)
3. [Complete File-by-File Code Map](#complete-file-by-file-code-map)
4. [Local Setup & Bootstrap](#local-setup--bootstrap)
5. [Build, ProGuard/R8 & Testing](#build-proguardr8--testing)
6. [Payment Gateway Deployment (Spark Free Plan vs Blaze Plan)](#payment-gateway-deployment-spark-free-plan-or-blaze)
7. [Verification Checklists](#verification-checklists)

---

## Architecture Overview

- **Package:** `com.kbgardens` | **Min SDK:** `26` | **Compile / Target SDK:** `37` | **Java:** `17`
- **Single-Activity Compose UI:** [`MainActivity`](app/src/main/java/com/kbgardens/MainActivity.kt) hosts [`KbNavGraph`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt) with a 5-tab Material 3 bottom navigation bar (`Home`, `Bills`, `Complaints`, `Map`, `Invest`) shared across Resident and Admin roles.
- **Presentation & Pure-Kotlin Logic (`app/src/main/java/com/kbgardens/ui/`):**
  - `StateFlow` + `Channel` ViewModels consuming Play Services `Task<T>` via `kotlinx-coroutines-play-services` (`await()`) and Firestore snapshot listeners wrapped in `callbackFlow`.
  - Unit-tested pure-Kotlin engines: [`BillAnomalyDetector`](app/src/main/java/com/kbgardens/ui/bills/BillAnomalyDetector.kt), [`ReceiptOcrHelper`](app/src/main/java/com/kbgardens/ui/payments/ReceiptOcrHelper.kt), [`ComplaintTriageHelper`](app/src/main/java/com/kbgardens/ui/complaints/ComplaintTriageHelper.kt), [`KbAiAssistantService`](app/src/main/java/com/kbgardens/ui/ai/KbAiAssistantService.kt), and [`InvestmentRecommender`](app/src/main/java/com/kbgardens/ui/invest/InvestmentRecommender.kt).
- **Data Layer (`app/src/main/java/com/kbgardens/data/`):**
  - **Models (`data/model/`):** Firestore Java POJOs (`User`, `Plot`, `Bill`, `Payment`, `PaymentAccountSettings`, `Complaint`, `Announcement`, `Listing`, `ListingInquiry`).
  - **Repositories (`data/repo/`):** Java Firebase repositories (`AuthRepository`, `FirestoreRepository`, `ResidentRepository`, `BillRepository`, `PaymentRepository`, `ComplaintRepository`, `AnnouncementRepository`, `SocietyMapRepository`, `ListingRepository`, `ImageCompressionHelper`) plus Kotlin REST fallback (`FirestoreUserRestClient`).
- **Backend Infrastructure:**
  - **Cloud Firestore + Rules ([`firestore.rules`](firestore.rules)):** Primary database and strict role/plot-scoped authorization layer. Receipt and complaint photos are compressed client-side into bounded `data:image/jpeg;base64,...` data URIs so no Firebase Storage bucket is required on the free Spark plan (`storage.rules` is also included if Storage is enabled later).
  - **Firebase Cloud Functions ([`functions/index.js`](functions/index.js)) & Standalone Spark Payment Server ([`functions/server.js`](functions/server.js)):** Shared payment service ([`functions/paymentService.js`](functions/paymentService.js)) and swappable gateway adapters ([`SafepayGateway.js`](functions/gateway/SafepayGateway.js), [`HmacHostedGateway.js`](functions/gateway/HmacHostedGateway.js)), plus FCM push triggers and scheduled 3-day due-date reminders.
  - **Web Backend Scaffold (`web/backend/`):** Partial Python/MongoDB scaffold (`config.py`, `db.py` schema/indexes/idempotent seed script `seed_db.py`, `security.py` PBKDF2 + HS256 JWT auth helpers). The Android app connects directly to Firebase + Node.js payment services; `web/backend/` currently contains database/auth foundations without HTTP route handlers yet.

---

## Every App Feature — End-to-End Flow & File-by-File Code Guide

### 1. App Startup, Firebase Init & App Check

**What it does:** Initializes Firebase safely when the app process starts, installs variant-appropriate Firebase App Check attestation (Debug token in debug builds, Play Integrity in release builds), ensures the Android notification channel exists, and launches edge-to-edge Compose UI.

**Start-to-End Flow & Code Locations:**
1. **Manifest & Application Entry:** [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) registers `android:name="com.kbgardens.KbGardensApplication"` and default FCM channel metadata (`kb_gardens_alerts`).
2. **Firebase & App Check Initialization:** [`KbGardensApplication.onCreate()`](app/src/main/java/com/kbgardens/KbGardensApplication.kt) checks `FirebaseApp.getApps(this)`, calls `Firebase.initialize(this)`, and invokes `AppCheckInstaller.install()`.
3. **Build-Variant App Check Providers:**
   - Debug: [`app/src/debug/java/com/kbgardens/AppCheckInstaller.kt`](app/src/debug/java/com/kbgardens/AppCheckInstaller.kt) installs `DebugAppCheckProviderFactory.getInstance()` (using `debugImplementation(libs.firebase.appcheck.debug)` in [`app/build.gradle.kts`](app/build.gradle.kts)).
   - Release: [`app/src/release/java/com/kbgardens/AppCheckInstaller.kt`](app/src/release/java/com/kbgardens/AppCheckInstaller.kt) installs `PlayIntegrityAppCheckProviderFactory.getInstance()`.
4. **Notification Channel & Activity Setup:** [`MainActivity.onCreate()`](app/src/main/java/com/kbgardens/MainActivity.kt) calls `KbNotificationHelper.ensureNotificationChannel(this)` ([`KbNotificationHelper.kt`](app/src/main/java/com/kbgardens/notifications/KbNotificationHelper.kt)), calls `enableEdgeToEdge()`, and renders `KbNavGraph` wrapped in `ProvideKbLocalizationAndTheme`.

---

### 2. Authentication, Session Persistence, REST Fallback & Role Routing

**What it does:** Keeps signed-in residents and admins logged in across app restarts, validates email/password login, supports Forgot Password reset emails, blocks deactivated accounts (`active == false`), handles missing `users/{uid}` profiles safely, recovers from mobile gRPC failures using a direct Firestore HTTPS REST fallback, and routes users to `AdminHomeScreen` or `ResidentHomeScreen`.

**Start-to-End Flow & Code Locations:**
1. **Splash & Startup Session Check:**
   - [`KbNavGraph.kt`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt) starts at `KbRoutes.SPLASH` ([`SplashScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/SplashScreen.kt)).
   - [`AuthViewModel.init`](app/src/main/java/com/kbgardens/ui/auth/AuthViewModel.kt) runs `bootstrapSession(withSplashDelay = true)` (1100 ms splash delay), verifies `google-services.json` via `authRepository.isFirebaseConfigured()`, and checks `authRepository.currentFirebaseUser`.
2. **Sign-In & Forgot Password UI:**
   - [`LoginScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/LoginScreen.kt) binds email/password inputs and Forgot Password dialog to [`AuthViewModel`](app/src/main/java/com/kbgardens/ui/auth/AuthViewModel.kt) (`signIn()`, `sendPasswordReset()`).
   - `AuthViewModel.signIn()` validates email regex and non-empty password, then calls `authRepository.signIn(email, password)`.
3. **Backend Auth & Profile Resolution:**
   - [`AuthRepository.java`](app/src/main/java/com/kbgardens/data/repo/AuthRepository.java) calls `FirebaseAuth.signInWithEmailAndPassword()`, then `loadUserProfileWithRestFallback(firebaseUser)`.
   - Primary lookup calls [`FirestoreRepository.getUserProfile(uid)`](app/src/main/java/com/kbgardens/data/repo/FirestoreRepository.java) reading `users/{uid}` into [`User.java`](app/src/main/java/com/kbgardens/data/model/User.java) and normalizing `role` to lowercase.
   - **REST Fallback:** If Firestore gRPC fails with `UNAVAILABLE` or `DEADLINE_EXCEEDED`, `AuthRepository` fetches the Firebase ID token (`getIdToken(false)`) and invokes [`FirestoreUserRestClient.fetchUserProfileAsync()`](app/src/main/java/com/kbgardens/data/repo/FirestoreUserRestClient.kt), which sends an authenticated `GET` to `https://firestore.googleapis.com/v1/projects/{projectId}/databases/(default)/documents/users/{uid}` and parses Firestore typed JSON fields (`stringValue`, `booleanValue`, `integerValue`).
   - If `users/{uid}` does not exist (`MissingUserProfileException`), `AuthViewModel` sets `AppDestinationState.MissingUserProfile` and [`KbNavGraph.kt`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt) navigates to [`MissingProfileErrorScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/MissingProfileErrorScreen.kt).
   - If `user.isActive() == false` or `role` is not `admin`/`resident`, `AuthRepository`/`AuthViewModel` signs out immediately and shows an error.
4. **Role Routing, FCM Sync & Bootstrap Security:**
   - `KbNavGraph` observes `uiState.destinationState` and routes `admin` → `KbRoutes.ADMIN_HOME` or `resident` → `KbRoutes.RESIDENT_HOME`, clearing the back stack.
   - On authenticated launch/login, `AuthViewModel` calls `syncFcmTokenBestEffort()` (`AuthRepository.syncCurrentUserFcmToken()` → `FirebaseMessaging.getInstance().getToken()` → `FirestoreRepository.updateUserFcmToken()`) and, if `admin`, triggers `seedPlotsIfNeeded()`.
   - [`firestore.rules`](firestore.rules) enforces `allow get: if isSignedIn() && (request.auth.uid == userId || isAdmin())` on `users/{userId}` and prevents users from modifying `role`, `uid`, `email`, `plotId`, `active`, or `createdAt` on their own document.
   - Optional Cloud Function helpers [`getAdminSetupStatus`](functions/index.js) and [`initializeFirstAdmin`](functions/index.js) (transactional admin creation + `setCustomUserClaims({ role: "admin" })`) also exist in `functions/index.js` alongside [`AuthRepository.checkAdminExists()`](app/src/main/java/com/kbgardens/data/repo/AuthRepository.java).

---

### 3. Runtime English/Urdu RTL Localization & Light/Dark Theme

**What it does:** Allows residents and admins to switch between **English (LTR)** and **Urdu (RTL)** and between **System / Light / Dark** themes instantaneously without restarting the Activity, persisting choices across launches.

**Start-to-End Flow & Code Locations:**
1. **Persistence:** [`AppPreferencesViewModel.kt`](app/src/main/java/com/kbgardens/ui/settings/AppPreferencesViewModel.kt) reads and writes `language_code` (`en` / `ur`) and `theme_mode` (`system` / `light` / `dark`) in `SharedPreferences` (`kb_gardens_prefs`).
2. **UI Triggers:** [`ResidentHomeScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/ResidentHomeScreen.kt) and [`AdminHomeScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminHomeScreen.kt) render `LanguageAndThemeTopActions` and `AppearanceAndLanguageDialog` (defined in [`UiFeedbackComponents.kt`](app/src/main/java/com/kbgardens/ui/screens/UiFeedbackComponents.kt)).
3. **Runtime Resource & Layout Direction Override:**
   - [`MainActivity.kt`](app/src/main/java/com/kbgardens/MainActivity.kt) updates system bar light/dark contrast via `enableEdgeToEdge(...)` and wraps the app in [`ProvideKbLocalizationAndTheme`](app/src/main/java/com/kbgardens/ui/settings/KbLocalization.kt).
   - `KbLocalization.kt` builds a localized `Resources` context via `createLocalizedResources()` (`Configuration.setLocale` + `setLayoutDirection`) and provides `LocalKbResources`, `LocalAppLanguage`, and `LocalLayoutDirection` (`LayoutDirection.Rtl` for Urdu, `LayoutDirection.Ltr` for English) via `CompositionLocalProvider`.
   - Screens fetch localized text via `kbString(R.string.*)` backed by [`strings.xml`](app/src/main/res/values/strings.xml) and [`values-ur/strings.xml`](app/src/main/res/values-ur/strings.xml).
4. **Material 3 Theme:** [`Theme.kt`](app/src/main/java/com/kbgardens/ui/theme/Theme.kt), [`Color.kt`](app/src/main/java/com/kbgardens/ui/theme/Color.kt), [`Type.kt`](app/src/main/java/com/kbgardens/ui/theme/Type.kt), and [`Shape.kt`](app/src/main/java/com/kbgardens/ui/theme/Shape.kt) define the KB Gardens emerald green, leaf green, gold, and cream palettes.

---

### 4. Automatic & Manual Plot Seeding (St#1–St#11)

**What it does:** Automatically populates Cloud Firestore's `plots` collection with 44 society plots (`St#1` through `St#11`, 4 plots per street, `25x50 ft`, `5.0 Marla`) if empty when an admin signs in, and provides a manual "Verify / Seed Plots" button on the Admin dashboard.

**Start-to-End Flow & Code Locations:**
1. **Asset Source:** [`app/src/main/assets/seed_plots.json`](app/src/main/assets/seed_plots.json) defines plot IDs (`st1_p1`..`st11_p4`), numbers, streets, dimensions, `areaMarla`, and initial status (`VACANT` or `FOR_SALE`).
2. **Triggers:** [`AuthViewModel.seedPlotsIfNeeded()`](app/src/main/java/com/kbgardens/ui/auth/AuthViewModel.kt) runs automatically on admin bootstrap/sign-in and when tapped in [`AdminHomeScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminHomeScreen.kt); [`AdminResidentsViewModel`](app/src/main/java/com/kbgardens/ui/admin/AdminResidentsViewModel.kt), [`AdminBillsViewModel`](app/src/main/java/com/kbgardens/ui/bills/AdminBillsViewModel.kt), and [`SocietyMapViewModel`](app/src/main/java/com/kbgardens/ui/map/SocietyMapViewModel.kt) also call it on load.
3. **Backend Write:** [`FirestoreRepository.seedPlotsFromAssetsIfNeeded()`](app/src/main/java/com/kbgardens/data/repo/FirestoreRepository.java) checks `plots.limit(1).get()`. If empty, it parses `seed_plots.json` into [`Plot.java`](app/src/main/java/com/kbgardens/data/model/Plot.java) objects and commits them in a single `WriteBatch` (`plots/{plotId}`).
4. **Security Rules:** [`firestore.rules`](firestore.rules) permits writes to `plots/{plotId}` only when `isAdmin()` is true.

---

### 5. Admin Resident Provisioning, Plot Assignment & Deactivation

**What it does:** Enables admins to search residents by name/email/street/plot, create new resident Firebase Auth + Firestore accounts **without signing out the admin**, edit resident details and reassign plots atomically, deactivate/reactivate accounts, and open a resident's payment ledger.

**Start-to-End Flow & Code Locations:**
1. **UI:** [`AdminResidentsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminResidentsScreen.kt) displays the searchable resident list, Add/Edit Resident dialog (with street `St#1`–`St#11` and available plot dropdowns), Toggle Active confirmation dialog, and a button navigating to [`AdminResidentPaymentsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminResidentPaymentsScreen.kt).
2. **ViewModel & Validation:** [`AdminResidentsViewModel.kt`](app/src/main/java/com/kbgardens/ui/admin/AdminResidentsViewModel.kt) loads residents and plots concurrently (`async`), filters selectable plots (`isPlotSelectable`), validates name/email/phone (10–15 digits)/plot/password (>=8 chars) in `validateResidentForm()`, and triggers CRUD actions.
3. **Backend Multi-App Account Provisioning:**
   - [`ResidentRepository.createResident()`](app/src/main/java/com/kbgardens/data/repo/ResidentRepository.java) first checks `plots/{plotId}` to confirm the plot is not already occupied.
   - It creates or retrieves a secondary `FirebaseApp` named `"kb-gardens-resident-provisioning"` (`getOrCreateSecondaryApp()`) and calls `FirebaseAuth.getInstance(secondaryApp).createUserWithEmailAndPassword(email, temporaryPassword)` — this prevents Firebase Auth's default instance from replacing the admin's active session.
   - It executes a Firestore `WriteBatch` writing `users/{uid}` (`role: "resident"`, `active: true`, `plotId`) and merging `plots/{plotId}` (`status: "OCCUPIED"`, `residentUid`, `residentName`). If the batch fails, it rolls back by deleting the newly created Auth user (`createdUser.delete()`), then signs out `secondaryAuth`.
4. **Plot Reassignment & Deactivation:**
   - `ResidentRepository.updateResident()` verifies the target plot isn't occupied by another resident, then atomically updates `users/{uid}`, clears `previousPlotId` back to `VACANT` (if changed), and sets `newPlotId` to `OCCUPIED` in one `WriteBatch`.
   - `ResidentRepository.setResidentActive(uid, active)` updates `users/{uid}.active`.
5. **Security Rules:** [`firestore.rules`](firestore.rules) restricts `users/{userId}` listing/creation to `isAdmin()` with `role == 'resident'`, and blocks inactive residents (`active == false`) across all resident rules (`isActiveResident()`) and in `AuthRepository.signIn()`.

---

### 6. Resident Dashboard

**What it does:** Displays a live summary of the resident's financial and society status: assigned plot badge, Total Due (PKR), Overdue bill count, Next Due Date, Pending verification total, >40% Bill Anomaly banner, top 3 upcoming/overdue bills, open complaint count badge, 2×2 Quick Services grid (AI Assistant, Complaints, Society Map, Payment History), live Society Announcements feed, pull-to-refresh, and language/theme toggles.

**Start-to-End Flow & Code Locations:**
1. **Shared ViewModel Wiring:** [`KbNavGraph.kt`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt) binds `authenticatedResident` (`uid` and `plotId`) to `ResidentBillsViewModel.observePlotBills()`, `ResidentPaymentsViewModel.observeForResident()`, `ResidentComplaintsViewModel.observeForUser()`, and `AnnouncementsViewModel.observeForSignedInUser()`.
2. **UI & Aggregation:** [`ResidentHomeScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/ResidentHomeScreen.kt) reads:
   - `ResidentBillsViewModel.uiState` ([`ResidentBillsViewModel.kt`](app/src/main/java/com/kbgardens/ui/bills/ResidentBillsViewModel.kt)), where `computeSummary()` calculates `totalDuePkr`, `pendingTotalPkr`, `overdueCount`, and `nextDueDateMillis` from live Firestore snapshots.
   - `BillAnomalyDetector.findAnomalousBills()` for the warning banner (`BillAnomalyBanner` in [`BillUiComponents.kt`](app/src/main/java/com/kbgardens/ui/screens/BillUiComponents.kt)).
   - `ResidentComplaintsViewModel` for `openComplaintsCount` and `AnnouncementsViewModel` for top 5 notices (`AnnouncementCard`).
   - `PullToRefreshBox` refreshes bills, complaints, and announcements streams simultaneously.

---

### 7. Utility Billing (Single, Bulk, Filters, Swipe Actions & >40% Anomaly Detection)

**What it does:**
- **Admin:** Real-time list of all society bills filterable by Status (`UNPAID`, `PENDING`, `PAID`), Utility Type (`WATER`, `ELECTRICITY`, `GAS`, `MAINTENANCE`), and Street (`St#1`–`St#11`); single bill creation/editing with live >40% anomaly warnings; bulk bill creation across all plots or a chosen street (optionally occupied plots only); swipe-to-edit / swipe-to-delete; and pull-to-refresh.
- **Resident:** Live `Unpaid` / `Pending` / `Paid` tabs with shimmer loading placeholders, swipe-to-pay / swipe-for-PDF-receipt / swipe-for-details (`SwipeableBillCard`), bill detail screen ([`BillDetailScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/BillDetailScreen.kt)), and anomaly alert banners.

**Start-to-End Flow & Code Locations:**
1. **Real-Time Firestore Streams:**
   - [`BillRepository.java`](app/src/main/java/com/kbgardens/data/repo/BillRepository.java) attaches `addSnapshotListener` in `listenToAllBills()` (Admin, ordered by `dueDate`) and `listenToBillsForPlot(plotId)` (Resident, filtered by `whereEqualTo("plotId", plotId)` and sorted locally to avoid composite-index dependency).
   - [`AdminBillsViewModel.kt`](app/src/main/java/com/kbgardens/ui/bills/AdminBillsViewModel.kt) and [`ResidentBillsViewModel.kt`](app/src/main/java/com/kbgardens/ui/bills/ResidentBillsViewModel.kt) wrap these listeners in Kotlin `callbackFlow`s.
2. **Single & Bulk Bill Creation/Editing/Deletion:**
   - [`AdminBillsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminBillsScreen.kt) opens `SingleBillFormDialog` or `BulkBillFormDialog`.
   - `AdminBillsViewModel` validates `amount > 0`, `YYYY-MM` regex, and plot/target selection.
   - `BillRepository.createBill()` writes a [`Bill.java`](app/src/main/java/com/kbgardens/data/model/Bill.java) document (`status: "UNPAID"`) to `bills/{billId}`.
   - `BillRepository.bulkCreateBills()` chunks writes into Firestore `WriteBatch` commits of max `450` operations (`MAX_BATCH_WRITES`) under Firestore's 500-op limit.
   - `BillRepository.updateBill()` updates fields and sets/clears `paidAt`; `deleteBill()` removes the document.
3. **>40% 3-Month Rolling Average Anomaly Detection:**
   - [`BillAnomalyDetector.kt`](app/src/main/java/com/kbgardens/ui/bills/BillAnomalyDetector.kt) runs both on existing bills (`findAnomalousBills()`) and live as the admin types a proposed amount (`analyzeProposedAmount()`).
   - It gathers up to 3 strictly prior bills (`take(3)`) for the same `plotId` and `utilityType`, computes their mean, and flags a `BillAnomalyAlert` if `amountPkr > average * 1.40` (`ANOMALY_MULTIPLIER_THRESHOLD`).
4. **UI Components & Security Rules:**
   - [`ResidentBillsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/ResidentBillsScreen.kt), [`BillDetailScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/BillDetailScreen.kt), [`BillUiComponents.kt`](app/src/main/java/com/kbgardens/ui/screens/BillUiComponents.kt), and [`BillFormatters.kt`](app/src/main/java/com/kbgardens/ui/bills/BillFormatters.kt) handle overdue checks (`dueDate < todayUtcMidnight`), shimmer loading (`ShimmerListPlaceholder`), and swipe gestures.
   - [`firestore.rules`](firestore.rules) enforces `isAdmin()` for create/delete/full-update, and restricts residents to reading their own `plotId` bills (`matchesResidentPlot`).
   - Backend trigger [`onBillCreated`](functions/index.js) sends an FCM push notification to the resident on new bill creation.

---

### 8. Online Bill Payment (Stripe Checkout, Chrome Custom Tabs & Webhook/Status Sync — Plus Swappable Safepay / HMAC Adapters)

**What it does:** Lets residents pay an `UNPAID` bill online via **Stripe Checkout** (default; supports Test `sk_test_...` and Live `sk_live_...` keys in `PKR`) or swap to **Safepay** / a generic HMAC hosted gateway behind the `PaymentGateway` interface (`functions/gateway/`). Opens checkout in an in-app **Chrome Custom Tab**, listens to `payments/{paymentId}` in real time for webhook confirmation, supports manual "Check Payment Status" reconciliation against Stripe's Checkout Session API (`/v1/checkout/sessions/{id}`), and transitions both the payment and bill atomically to `PAID` with a generated receipt number. Works on both the **free Firebase Spark plan** (`functions/server.js`) and **Firebase Blaze Cloud Functions** (`functions/index.js`).

**Start-to-End Flow & Code Locations:**
1. **Initiating Checkout (Android Client):**
   - On [`PayBillScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/PayBillScreen.kt) ("Pay Online" tab), tapping **Proceed to Online Checkout** calls [`ResidentPaymentsViewModel.startOnlineGatewayPayment(billId)`](app/src/main/java/com/kbgardens/ui/payments/ResidentPaymentsViewModel.kt).
   - [`PaymentRepository.createGatewayPayment(billId, gatewayServerUrl)`](app/src/main/java/com/kbgardens/data/repo/PaymentRepository.java) routes to:
     - **Spark Mode:** If `appConfig/paymentSettings.gatewayServerUrl` is configured, sends an HTTP `POST <gatewayServerUrl>/createPayment` with `Authorization: Bearer <firebaseIdToken>` and `{ "billId": "..." }`.
     - **Blaze Mode:** Otherwise calls Firebase Callable Function `createPayment`.
2. **Backend Session Creation ([`paymentService.js`](functions/paymentService.js) + [`gateway/StripeGateway.js`](functions/gateway/StripeGateway.js)):**
   - [`server.js`](functions/server.js) (`authenticateBearer()` via `admin.auth().verifyIdToken()`) or [`index.js`](functions/index.js) (`onCall` `request.auth`) verifies the user's Firebase UID.
   - `createPaymentForResident()` reads `users/{uid}` and `bills/{billId}` from Firestore, verifies `user.active === true`, `user.role === "resident"`, `bill.plotId === user.plotId`, `bill.status === "UNPAID"`, and reads the **authoritative `amountPkr` from Firestore** (never trusting client amounts).
   - [`createPaymentGateway()`](functions/gateway/index.js) defaults to [`StripeGateway`](functions/gateway/StripeGateway.js) (or instantiates [`SafepayGateway`](functions/gateway/SafepayGateway.js) / [`HmacHostedGateway`](functions/gateway/HmacHostedGateway.js) when configured). `StripeGateway.createCheckoutSession()` `POST`s form-urlencoded `mode=payment`, `currency=pkr`, `unit_amount` in paisa (`Math.round(amountPkr * 100)`), `metadata[paymentId|billId|plotId]`, and `success_url` (`{CHECKOUT_SESSION_ID}`) to `https://api.stripe.com/v1/checkout/sessions`.
   - Inside a Firestore transaction, `createPaymentForResident()` re-checks `bill.status === "UNPAID"` and writes `payments/{paymentId}` with `method: "GATEWAY"`, `status: "PENDING"`, `gatewaySessionId`, and `checkoutUrl`.
3. **In-App Checkout & Live Listener:**
   - `ResidentPaymentsViewModel` calls `observeActiveGatewayPayment(paymentId)` (`PaymentRepository.listenToPayment()` snapshot listener on `payments/{paymentId}`) and emits `GatewayCheckoutLaunchEvent`.
   - `PayBillScreen.launchCheckoutInCustomTab()` opens `checkoutUrl` in a green-themed `CustomTabsIntent` (falling back to `Intent.ACTION_VIEW`).
   - Upon redirect, `/paymentReturn` (`renderPaymentReturnHtml()`) displays a mobile-friendly HTML page telling the user to return to the app.
4. **Cryptographic Webhook Verification & Atomic Settlement:**
   - Stripe sends `POST /paymentGatewayWebhook` to [`index.js`](functions/index.js) or [`server.js`](functions/server.js) → `processGatewayWebhook()`.
   - [`StripeGateway.verifyAndParseWebhook()`](functions/gateway/StripeGateway.js) verifies `Stripe-Signature` (`t=...`, `v1=...`) within a 5-minute window via timing-safe HMAC-SHA256 (`crypto.timingSafeEqual` over `${timestamp}.${rawBody}`) using `PAYMENT_GATEWAY_WEBHOOK_SECRET` (`whsec_...`), maps `checkout.session.completed` / `checkout.session.async_payment_succeeded` (`payment_status === "paid"` → `PAID`), `checkout.session.async_payment_failed` / `payment_intent.payment_failed` (`FAILED`), `checkout.session.expired` (`CANCELLED`), and acknowledges informational events cleanly with HTTP 200 `{ received: true, ignored: true }`.
   - `applyGatewaySettlement()` runs a Firestore transaction: verifies `amountPkr` matches the stored payment within `0.01`, generates receipt number `KBG-YYYYMMDD-<6CHARS>`, sets `payments/{paymentId}.status = "PAID"` (or `"FAILED"`), and updates `bills/{billId}.status = "PAID"` + `paidAt`.
5. **Active Reconciliation Fallback:**
   - If the resident returns before the webhook arrives, tapping **Check Payment Status** invokes `ResidentPaymentsViewModel.verifyActiveGatewayStatus()` → `verifyPaymentStatus` Cloud Function or `POST /verifyPaymentStatus` → `verifyPaymentStatusForCaller()` → `StripeGateway.fetchPaymentStatus()` calling `GET https://api.stripe.com/v1/checkout/sessions/{id}` and running `applyGatewaySettlement()`.
   - Once `payments/{paymentId}` transitions to `PAID`, `PayBillScreen` immediately renders the Lottie celebration view (`PaymentSuccessLottieView`) with PDF receipt Download/Share buttons.

---

### 9. Manual Bill Payment (Account Settings, ML Kit Receipt OCR, JPEG Compression & Lottie)

**What it does:** Lets admins configure society Bank Transfer, Raast, Mobile Wallet, payment instructions, and optional Online Gateway Server URL; lets residents copy account details, upload a transfer receipt photo, auto-extract Transaction ID & PKR Amount using **on-device ML Kit OCR**, compress the photo into a Firestore-safe JPEG data URI (no Firebase Storage needed), submit atomically, and see a Lottie success animation.

**Start-to-End Flow & Code Locations:**
1. **Admin Account Settings:**
   - [`AdminPaymentSettingsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminPaymentSettingsScreen.kt) + [`AdminPaymentSettingsViewModel.kt`](app/src/main/java/com/kbgardens/ui/payments/AdminPaymentSettingsViewModel.kt) validate bank/Raast/wallet/HTTPS URL fields and call [`PaymentRepository.savePaymentSettings()`](app/src/main/java/com/kbgardens/data/repo/PaymentRepository.java), writing [`PaymentAccountSettings.java`](app/src/main/java/com/kbgardens/data/model/PaymentAccountSettings.java) to `appConfig/paymentSettings`.
   - [`firestore.rules`](firestore.rules) allows `read: if isSignedIn()` and `write: if isAdmin()` on `appConfig/paymentSettings`.
2. **Resident Account View & Clipboard Copy:**
   - [`PayBillScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/PayBillScreen.kt) ("Manual Receipt" tab) renders `PaymentAccountDetailsCard` ([`PaymentUiComponents.kt`](app/src/main/java/com/kbgardens/ui/screens/PaymentUiComponents.kt)) from the live `listenToPaymentSettings()` stream, with copy-to-clipboard buttons.
3. **On-Device ML Kit OCR Auto-Fill:**
   - Picking an image via `ActivityResultContracts.PickVisualMedia` calls [`ResidentPaymentsViewModel.onReceiptImageSelected(uri)`](app/src/main/java/com/kbgardens/ui/payments/ResidentPaymentsViewModel.kt).
   - [`ReceiptOcrHelper.recognizeFromUri()`](app/src/main/java/com/kbgardens/ui/payments/ReceiptOcrHelper.kt) builds `InputImage.fromFilePath()`, runs `TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)`, and runs `parseReceiptText()` with regexes (`LABELED_TID_REGEX`, `STANDALONE_TID_REGEX` ignoring `03...` Pakistani mobile numbers, and PKR amount regexes) to pre-fill `transactionId` and `amountText` (plus mismatch hint if scanned amount differs from bill total).
4. **Client-Side Image Compression & Atomic Firestore Submission:**
   - On **Submit Payment for Verification**, `ResidentPaymentsViewModel.submitPayment()` calls [`PaymentRepository.submitManualPayment()`](app/src/main/java/com/kbgardens/data/repo/PaymentRepository.java).
   - [`ImageCompressionHelper.compressToFirestoreDataUri()`](app/src/main/java/com/kbgardens/data/repo/ImageCompressionHelper.java) decodes with `inSampleSize`, downscales to max `800 px` (fallback `540 px`), compresses JPEG at stepped qualities (`72/56/42`, fallback `52/38/28`) until `<= 240 KB` raw bytes, and Base64-encodes it as `data:image/jpeg;base64,...`.
   - `PaymentRepository` runs a Firestore transaction: verifies `bills/{billId}.status == "UNPAID"`, updates `bills/{billId}.status = "PENDING"`, and creates `payments/{paymentId}` (`status: "PENDING"`).
   - [`firestore.rules`](firestore.rules) permits residents to create `PENDING` payments for their own `plotId` and update `bills/{billId}` ONLY from `UNPAID` → `PENDING` affecting only the `status` field.
5. **Lottie Confirmation:** On callback success, `PayBillScreen` displays `PaymentSuccessLottieView` playing [`res/raw/payment_success.json`](app/src/main/res/raw/payment_success.json) via `lottie-compose`.

---

### 10. Admin Payment Verification Queue, Resident Ledger & A4 PDF Receipt Export

**What it does:** Gives admins a live queue (`Pending`, `Approved`, `Paid`, `Rejected`, `Failed`, `All`) with search, full-screen receipt image zoom inspection, atomic Approve (issues receipt number & marks bill `PAID`) or Reject (requires reason & reverts bill to `UNPAID`), a per-resident payment history screen, and native **A4 PDF receipt generation/download/share/view** for both residents and admins.

**Start-to-End Flow & Code Locations:**
1. **Admin Queue & Per-Resident History:**
   - [`AdminPaymentsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminPaymentsScreen.kt) and [`AdminResidentPaymentsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminResidentPaymentsScreen.kt) observe [`AdminPaymentsViewModel.kt`](app/src/main/java/com/kbgardens/ui/payments/AdminPaymentsViewModel.kt) (`PaymentRepository.listenToAllPayments()`).
   - `AdminPaymentReviewDialog` and `ReceiptImagePreviewDialog` ([`PaymentUiComponents.kt`](app/src/main/java/com/kbgardens/ui/screens/PaymentUiComponents.kt)) render Coil `AsyncImage` from the `data:image/jpeg;base64,...` `receiptUrl`.
2. **Atomic Approve / Reject Transactions:**
   - **Approve:** [`PaymentRepository.approvePayment()`](app/src/main/java/com/kbgardens/data/repo/PaymentRepository.java) runs a Firestore transaction verifying `payment.status == "PENDING"`, generates `receiptNumber = buildReceiptNumber(paymentId, now)` (`KBG-YYYYMMDD-<6CHARS>`), updates `payments/{paymentId}` (`status: "APPROVED"`, `reviewedBy`, `reviewedByName`, `reviewedAt`, `receiptNumber`, `receiptGeneratedAt`), and sets `bills/{billId}` to `status: "PAID"`, `paidAt`.
   - **Reject:** `PaymentRepository.rejectPayment()` validates non-empty reason, runs a transaction updating `payments/{paymentId}` (`status: "REJECTED"`, `rejectionReason`), and reverts `bills/{billId}` to `status: "UNPAID"`, `paidAt: 0`.
   - Residents immediately see rejection reasons on [`ResidentBillsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/ResidentBillsScreen.kt), [`BillDetailScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/BillDetailScreen.kt), and [`ResidentPaymentHistoryScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/ResidentPaymentHistoryScreen.kt) with a **Resubmit** button.
3. **A4 PDF Receipt Generation, Save, View & Share:**
   - [`PdfReceiptGenerator.kt`](app/src/main/java/com/kbgardens/ui/payments/PdfReceiptGenerator.kt) validates `PaymentFormatters.isSettled(payment)` (`APPROVED` or `PAID`), draws an A4 (`595×842 pt`) branded receipt using `android.graphics.pdf.PdfDocument`, and:
     - **Download:** On Android 10+ (API 29+), writes directly to `MediaStore.Downloads` (`Downloads/KB Gardens/KB_Gardens_Receipt_<no>.pdf`) without legacy storage permissions; on API 26–28, writes to `getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)`.
     - **Share / Open:** Writes to `cacheDir/receipts/`, exposes a `content://` URI via `FileProvider` configured in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) (`${applicationId}.fileprovider`) and [`res/xml/file_paths.xml`](app/src/main/res/xml/file_paths.xml), and launches `Intent.ACTION_SEND` or `Intent.ACTION_VIEW` (`application/pdf`).

---

### 11. Complaints & Maintenance Tracking with AI Triage

**What it does:**
- **Resident:** View own plot's complaints filtered by status (`OPEN`, `IN_PROGRESS`, `RESOLVED`), view full `statusHistory` timeline and admin remarks, create new complaints with category (`WATER`, `ELECTRICITY`, `GAS`, `SEWERAGE`, `SECURITY`, `ROAD`, `OTHER`), urgency (`LOW`, `MEDIUM`, `HIGH`, `URGENT`), optional compressed photo attachment, and automatic/manual **Gemini + on-device AI triage suggestions** with safety guidance tips.
- **Admin:** Live feed of all society complaints filterable by status/category/street, view AI-suggested category/urgency badges, update status (`OPEN` → `IN_PROGRESS` → `RESOLVED`) with mandatory resolution remarks, and append entries to `statusHistory`.

**Start-to-End Flow & Code Locations:**
1. **AI Triage Engine (Gemini + On-Device Fallback):**
   - As the resident types in [`ResidentComplaintsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/ResidentComplaintsScreen.kt), [`ResidentComplaintsViewModel.onDescriptionChanged()`](app/src/main/java/com/kbgardens/ui/complaints/ResidentComplaintsViewModel.kt) debounces 700 ms (or runs immediately via `requestAiTriageNow()`) and calls [`ComplaintTriageHelper.suggestTriage(description)`](app/src/main/java/com/kbgardens/ui/complaints/ComplaintTriageHelper.kt).
   - `ComplaintTriageHelper` calls `Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel("gemini-2.5-flash")` (8-second timeout) requesting JSON `{ category, urgency, reason, guidanceTip }` supporting English & Urdu.
   - If offline, timed out, or unconfigured, `fallbackTriage()` runs deterministic English/Urdu keyword rules (`SOURCE_ON_DEVICE`) and provides `defaultGuidanceTip()`. Unless the resident manually overrode the dropdowns, category and urgency auto-populate.
2. **Submission & Photo Compression:**
   - `ResidentComplaintsViewModel.submitComplaint()` calls [`ComplaintRepository.submitComplaint()`](app/src/main/java/com/kbgardens/data/repo/ComplaintRepository.java).
   - If `photoUri != null`, `ImageCompressionHelper.compressToFirestoreDataUri()` encodes the photo (`<= 240 KB` JPEG) into `photoUrl`.
   - Saves [`Complaint.java`](app/src/main/java/com/kbgardens/data/model/Complaint.java) to `complaints/{complaintId}` with `status: "OPEN"`, initial `StatusHistoryEntry`, `urgency`, and `aiSuggestedCategory` / `aiSuggestedUrgency` / `aiTriageReason`.
3. **Admin Triage & History Append:**
   - [`AdminComplaintsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminComplaintsScreen.kt) + [`AdminComplaintsViewModel.kt`](app/src/main/java/com/kbgardens/ui/complaints/AdminComplaintsViewModel.kt) stream `ComplaintRepository.listenToAllComplaints()`.
   - `AdminComplaintsViewModel.saveComplaintUpdate()` validates that status or reply changed (and requires a reply note when setting `RESOLVED`), then calls `ComplaintRepository.updateComplaintStatus()`, which uses `FieldValue.arrayUnion(historyEntry)` to append to `statusHistory` while updating `status`, `adminRemarks`, and `updatedAt`.
   - Shared UI cards and timeline components live in [`ComplaintUiComponents.kt`](app/src/main/java/com/kbgardens/ui/screens/ComplaintUiComponents.kt) and [`ComplaintFormatters.kt`](app/src/main/java/com/kbgardens/ui/complaints/ComplaintFormatters.kt).
4. **Security Rules & Push Notifications:**
   - [`firestore.rules`](firestore.rules) restricts residents to creating `OPEN` complaints for their own `plotId` (`residentUid == request.auth.uid`) and only allows `isAdmin()` to update/delete complaints.
   - [`onComplaintUpdated`](functions/index.js) triggers an FCM notification to the resident whenever `status` changes.

---

### 12. Society Announcements & Real-Time Feed

**What it does:** Admins publish society notices with priority (`NORMAL`, `IMPORTANT`, `URGENT`) and delete announcements; all signed-in users see a live priority-pinned feed on the Resident dashboard.

**Start-to-End Flow & Code Locations:**
1. **UI & ViewModel:** [`AdminAnnouncementsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminAnnouncementsScreen.kt) and [`ResidentHomeScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/ResidentHomeScreen.kt) share [`AnnouncementsViewModel.kt`](app/src/main/java/com/kbgardens/ui/announcements/AnnouncementsViewModel.kt).
2. **Backend Repository & Sorting:**
   - [`AnnouncementRepository.java`](app/src/main/java/com/kbgardens/data/repo/AnnouncementRepository.java) streams `announcements` ordered by `createdAt` descending (`listenToAnnouncements()`), creates [`Announcement.java`](app/src/main/java/com/kbgardens/data/model/Announcement.java) documents (`pinned = true` when `URGENT`), and deletes by ID (`deleteAnnouncement()`).
   - `AnnouncementsViewModel.sortForDisplay()` pins `isPinned` / `URGENT` announcements to the top, followed by newest `createdAt`.
3. **Security Rules & Push Broadcast:**
   - [`firestore.rules`](firestore.rules) allows `read: if isSignedIn()` and `write: if isAdmin()` on `announcements/{announcementId}`.
   - [`onAnnouncementCreated`](functions/index.js) broadcasts an FCM alert to all active users when a new announcement is created.

---

### 13. Interactive Society Map & For-Sale Plot Management

**What it does:** Renders the zoomable/pannable KB Gardens master plan (`society_map.png`) with pinch-to-zoom, double-tap zoom, zoom +/-/reset FABs, filter chips (`All`, `Amenities`, `For Sale`, and Admin `All Plots`), quick amenity chips, tappable amenity markers (`Main Gate`, `Commercial Parking`, `Dispensary`, `Jamia Masjid`, `School`, `Fitness & Gym`, `Library`) opening detail bottom sheets, resident own-plot & `AVAILABLE_FOR_SALE` plot highlights, and Admin controls to toggle plots `AVAILABLE_FOR_SALE` with asking price & notes.

**Start-to-End Flow & Code Locations:**
1. **Local Map Assets:**
   - [`app/src/main/assets/society_map.png`](app/src/main/assets/society_map.png) provides the master plan image.
   - [`app/src/main/assets/society_map_markers.json`](app/src/main/assets/society_map_markers.json) defines normalized `(0.0..1.0)` `(x, y)` coordinates, timings, and descriptions for 7 amenities and all 44 plot positions (`st1_p1`..`st11_p4`).
2. **UI & Gestures:** [`SocietyMapScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/SocietyMapScreen.kt) decodes the map bitmap via [`SocietyMapViewModel`](app/src/main/java/com/kbgardens/ui/map/SocietyMapViewModel.kt) (max 2560 px sampling), handles `detectTransformGestures` + `detectTapGestures` (`1f..4.5f` scale), scales markers with inverse square-root pin sizing (`1f / sqrt(zoomScale)`), and renders `ModalBottomSheet`s for amenities, plot details, and admin plot search/management.
3. **Backend Plot Streaming & Sale Status Transaction:**
   - [`SocietyMapRepository.java`](app/src/main/java/com/kbgardens/data/repo/SocietyMapRepository.java) parses `society_map_markers.json` into [`SocietyMapModels.kt`](app/src/main/java/com/kbgardens/ui/map/SocietyMapModels.kt).
   - For Admins, `listenToAllPlots()` streams all `plots` documents.
   - For Residents, `listenToResidentMapPlots()` adheres strictly to [`firestore.rules`](firestore.rules) by combining two compliant listeners: `plots.whereIn("status", ["AVAILABLE_FOR_SALE", "FOR_SALE"])` + `plots/{residentPlotId}`.
   - `SocietyMapRepository.updatePlotSaleStatus()` runs a Firestore transaction preventing `OCCUPIED` plots from being marked for sale, and toggles `status` (`AVAILABLE_FOR_SALE` ↔ `VACANT`), `salePricePkr`, and `saleNotes`.

---

### 14. Investment Plan, Questionnaire Recommender & Listing Inquiries

**What it does:**
- **Resident:** Filter admin-entered property listings (`ALL`, `LIVE`, `RENT`, `RESALE`, `FOR_SALE_PLOTS`), view fullscreen zoomable master plan reference, complete a **Budget / Goal (`LIVE` / `RENT` / `RESALE`) / Timeline (1–25 yrs) / Property Type** questionnaire to get transparent plain-language ranked recommendations (strictly using admin-entered data with no invented ROI and a visible **"Not financial advice"** notice), submit direct inquiries to Administration, and track inquiry status (`NEW`, `CONTACTED`, `CLOSED`).
- **Admin:** Full CRUD on listings (street, plot, dimensions, area Marla, price PKR, Residential/Commercial, purpose, installment terms, status `AVAILABLE`/`RESERVED`/`SOLD`, admin-entered est. monthly rent, possession status, description) and reply/update status on resident inquiries.

**Start-to-End Flow & Code Locations:**
1. **UI & State:** [`InvestScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/InvestScreen.kt) + [`InvestViewModel.kt`](app/src/main/java/com/kbgardens/ui/invest/InvestViewModel.kt) stream 3 live sources: `ListingRepository.listenToListings(isAdmin)` (residents see `available == true` only; admins see all), `SocietyMapRepository` for-sale plots, and `ListingRepository.listenToInquiriesForResident(uid)` / `listenToAllInquiries()`.
2. **Pure-Kotlin Recommendation Engine:** [`InvestmentRecommender.recommend()`](app/src/main/java/com/kbgardens/ui/invest/InvestmentRecommender.kt) filters available listings by budget and property type, scores goal match (`+50`/`+10`), budget headroom (`+25`/`+18`), timeline vs possession/installment terms (`+20`/`+12`/`+10`), residential/commercial fit (`+10`), and admin-entered monthly rent (`+8`), and builds human-readable `matchReasons` from admin fields only.
3. **Backend Repository & Rules:**
   - [`ListingRepository.java`](app/src/main/java/com/kbgardens/data/repo/ListingRepository.java) performs CRUD on `listings/{listingId}` ([`Listing.java`](app/src/main/java/com/kbgardens/data/model/Listing.java)) and creates/updates `listingInquiries/{inquiryId}` ([`ListingInquiry.java`](app/src/main/java/com/kbgardens/data/model/ListingInquiry.java)).
   - [`firestore.rules`](firestore.rules) grants `read: if isSignedIn()` / `write: if isAdmin()` on `listings`, and restricts `listingInquiries` creation to `isActiveResident()` with `residentUid == request.auth.uid` and `status == 'NEW'`.
   - [`onListingInquiryCreated`](functions/index.js) notifies active admins via FCM when a resident submits an inquiry.

---

### 15. Bilingual Gemini AI Assistant & Resident Guide

**What it does:** Bilingual (English & Urdu) AI chat assistant & interactive resident guide powered by **Gemini 2.5 Flash** via Firebase AI Logic (protected by App Check). Grounded in real time on the signed-in resident's own bills, anomaly alerts, payment records, society payment accounts, complaints, announcements, society amenities, and FAQs (`society_faq.json` + optional Firestore `appConfig/societyFaq` override). Includes proactive priority guidance cards, contextual quick-starter prompts, tappable in-app navigation action buttons (`Pay Bill`, `View Bills`, `Track Complaints`, `Payment History`, `Open Map`, `Explore Invest`), an offline/timeout deterministic fallback engine, and strict privacy guardrails refusing other residents' data.

**Start-to-End Flow & Code Locations:**
1. **Live Context Grounding:** [`KbNavGraph.kt`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt) feeds `authenticatedResident`, `residentBillsState.allBills`, `residentPaymentsState.allPayments`, `residentPaymentsState.paymentSettings`, `residentComplaintsState.allComplaints`, `announcementsState.announcements`, and `preferences.language` into [`AiAssistantViewModel.updateGroundedContext()`](app/src/main/java/com/kbgardens/ui/ai/AiAssistantViewModel.kt).
2. **Proactive Guidance & Quick Prompts:** `KbAiAssistantService.buildProactiveGuidance()` and `buildContextualQuickPrompts()` surface top-4 prioritized cards (rejected payments needing resubmission, overdue/unpaid bills, >40% bill spikes, pending verifications, active complaint replies, urgent/pinned notices).
3. **FAQ Loading (Asset + Optional Firestore Override):** [`KbAiAssistantService.loadSocietyFaq()`](app/src/main/java/com/kbgardens/ui/ai/KbAiAssistantService.kt) reads [`app/src/main/assets/society_faq.json`](app/src/main/assets/society_faq.json) and checks `appConfig/societyFaq` in Firestore (2-second timeout; readable by signed-in users per `firestore.rules`).
4. **Privacy Guardrail:** Before calling Gemini, `KbAiAssistantService.isRequestingOtherResidentData()` inspects the query for cross-resident/other-plot keywords (English & Urdu) or private record queries targeting another plot/street number, returning `privacyRefusalMessage(urdu)` (`isPrivacyRefusal = true`) immediately without hitting the model.
5. **Gemini Execution & Grounded Fallback:**
   - `buildSystemInstruction()` injects strict privacy/grounding rules, app navigation guide, and the resident's live data.
   - Calls `Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel("gemini-2.5-flash")` with up to the last 8 conversation turns (`chat.sendMessage()`, 18-second timeout).
   - If Gemini is offline, times out, or throws, `buildGroundedFallbackReply()` constructs an accurate English/Urdu answer directly from the resident's live bills, payments, accounts, complaints, announcements, amenities, and FAQs (`usedFallback = true`).
   - `resolveGuidanceActions()` and `resolveFollowUpPrompts()` attach clickable navigation buttons handled in [`AiAssistantScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AiAssistantScreen.kt).

---

### 16. Push Notifications (FCM) & Daily Scheduled Bill Reminders

**What it does:** Requests Android 13+ `POST_NOTIFICATIONS` runtime permission on sign-in, syncs device FCM tokens to Firestore, displays foreground push alerts on the high-importance `kb_gardens_alerts` channel, cleans up invalid/unregistered FCM tokens on the server, and sends automated push notifications for announcements, new bills, complaint updates, manual payment submissions, payment approvals/rejections, listing inquiries, and daily 3-day due-date reminders.

**Start-to-End Flow & Code Locations:**
1. **Permission & Token Sync (Android):**
   - [`KbNavGraph.kt`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt) requests `Manifest.permission.POST_NOTIFICATIONS` on API 33+.
   - [`AuthViewModel`](app/src/main/java/com/kbgardens/ui/auth/AuthViewModel.kt) → [`AuthRepository.syncCurrentUserFcmToken()`](app/src/main/java/com/kbgardens/data/repo/AuthRepository.java) writes `users/{uid}.fcmToken`.
   - [`KbFirebaseMessagingService.kt`](app/src/main/java/com/kbgardens/notifications/KbFirebaseMessagingService.kt) handles `onNewToken()` (syncs refreshed token to Firestore) and `onMessageReceived()` (displays foreground notifications via [`KbNotificationHelper.showNotification()`](app/src/main/java/com/kbgardens/notifications/KbNotificationHelper.kt) opening `MainActivity`).
2. **Backend Triggers & Scheduled Job ([`functions/index.js`](functions/index.js)):**
   - `onAnnouncementCreated`: Queries active users → multicast FCM alert (`[URGENT]` / `[Important]` prefix).
   - `onBillCreated`: Resolves resident tokens via `getResidentTokensForPlot(residentUid, plotId)` → sends new bill alert.
   - `onComplaintUpdated`: Fires when `before.status !== after.status` → sends status & `adminRemarks` to resident.
   - `onPaymentCreated`: Fires on `PENDING` payments → alerts active admins.
   - `onPaymentUpdated`: Fires when `status` changes to `APPROVED`, `PAID`, `REJECTED`, or `FAILED` → notifies resident with receipt # or rejection reason.
   - `onListingInquiryCreated`: Alerts active admins on new inquiries.
   - `sendDueBillReminders`: `onSchedule({ schedule: "every day 09:00", timeZone: "Asia/Karachi" })` computes the UTC window 3 days ahead (`getTargetUtcWindowDaysAhead`), queries `UNPAID` bills in that window where `reminder3DaySent !== true`, sends reminder pushes, and marks `reminder3DaySent = true`.
   - `sendPushToTokens()` sends multicast batches of 500 with Android `channelId: "kb_gardens_alerts"` and sets `fcmToken: null` on stale/unregistered tokens.

---

## Complete File-by-File Code Map

### Root & Configuration
| File | Purpose |
| :--- | :--- |
| [`firebase.json`](firebase.json) | Maps Firestore rules (`firestore.rules`) and Cloud Functions source (`functions/`). |
| [`firestore.rules`](firestore.rules) | Strict role (`admin`/`resident`), `active != false`, and `plotId`-scoped Firestore rules for all collections. |
| [`storage.rules`](storage.rules) | Plot-scoped image upload rules (if Firebase Storage is enabled; app stores compressed base64 URIs in Firestore by default). |
| [`render.yaml`](render.yaml) | Render free-tier web service blueprint for running `functions/server.js`. |
| [`gradle/libs.versions.toml`](gradle/libs.versions.toml) | Centralized Gradle version catalog (AGP 9.4.1, Kotlin 2.3.21, Compose BOM, Firebase BoM, Coil, Lottie, ML Kit, Custom Tabs). |

### Android App (`app/src/main/java/com/kbgardens/`)
| Layer / File | Purpose |
| :--- | :--- |
| [`KbGardensApplication.kt`](app/src/main/java/com/kbgardens/KbGardensApplication.kt) | Initializes Firebase & variant-specific App Check (`src/debug` vs `src/release` `AppCheckInstaller.kt`). |
| [`MainActivity.kt`](app/src/main/java/com/kbgardens/MainActivity.kt) | Single-activity Compose host, notification channel setup, edge-to-edge bar styling, localization/theme provider. |
| [`ui/navigation/KbNavGraph.kt`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt) | Navigation routes (`KbRoutes`), 5-tab bottom bar, role routing, shared ViewModel wiring, notification permission prompt. |
| [`data/model/*`](app/src/main/java/com/kbgardens/data/model/) | Java Firestore POJOs: `User`, `Plot`, `Bill`, `Payment`, `PaymentAccountSettings`, `Complaint` (+ `StatusHistoryEntry`), `Announcement`, `Listing`, `ListingInquiry`. |
| [`data/repo/*`](app/src/main/java/com/kbgardens/data/repo/) | `AuthRepository`, `FirestoreRepository`, `FirestoreUserRestClient` (HTTP REST fallback), `ResidentRepository` (secondary `FirebaseApp` provisioning), `BillRepository` (batch chunking + live listeners), `PaymentRepository` (manual TXs + gateway HTTP/Callable client), `ComplaintRepository`, `AnnouncementRepository`, `SocietyMapRepository`, `ListingRepository`, `ImageCompressionHelper` (`<= 240 KB` JPEG data URIs). |
| [`notifications/*`](app/src/main/java/com/kbgardens/notifications/) | `KbFirebaseMessagingService` (`onNewToken`, `onMessageReceived`) & `KbNotificationHelper` (`kb_gardens_alerts` channel). |
| [`ui/auth/AuthViewModel.kt`](app/src/main/java/com/kbgardens/ui/auth/AuthViewModel.kt) | Session bootstrap, email/password validation, sign-in, password reset, plot seeding trigger, error mapping. |
| [`ui/admin/AdminResidentsViewModel.kt`](app/src/main/java/com/kbgardens/ui/admin/AdminResidentsViewModel.kt) | Resident search, form validation, create/edit/plot-reassign/toggle-active state. |
| [`ui/bills/*`](app/src/main/java/com/kbgardens/ui/bills/) | `ResidentBillsViewModel`, `AdminBillsViewModel`, `BillAnomalyDetector` (>40% 3-month rolling average), `BillFormatters`. |
| [`ui/payments/*`](app/src/main/java/com/kbgardens/ui/payments/) | `ResidentPaymentsViewModel`, `AdminPaymentsViewModel`, `AdminPaymentSettingsViewModel`, `ReceiptOcrHelper` (ML Kit), `PdfReceiptGenerator` (A4 `PdfDocument` + `MediaStore` + `FileProvider`), `PaymentFormatters`. |
| [`ui/complaints/*`](app/src/main/java/com/kbgardens/ui/complaints/) | `ResidentComplaintsViewModel`, `AdminComplaintsViewModel`, `ComplaintTriageHelper` (Gemini 2.5 Flash + offline rules), `ComplaintFormatters`. |
| [`ui/announcements/AnnouncementsViewModel.kt`](app/src/main/java/com/kbgardens/ui/announcements/AnnouncementsViewModel.kt) | Live announcements feed, pinned/urgent sorting, create/delete actions. |
| [`ui/map/*`](app/src/main/java/com/kbgardens/ui/map/) | `SocietyMapViewModel` & `SocietyMapModels` (map bitmap decoding, filter modes, resident/admin plot listeners, sale status updates). |
| [`ui/invest/*`](app/src/main/java/com/kbgardens/ui/invest/) | `InvestViewModel` & `InvestmentRecommender` (listings CRUD, questionnaire scoring, inquiry workflows). |
| [`ui/ai/*`](app/src/main/java/com/kbgardens/ui/ai/) | `AiAssistantViewModel` & `KbAiAssistantService` (Gemini 2.5 Flash chat, FAQ + live context grounding, privacy guardrails, proactive tips, fallback engine). |
| [`ui/settings/*`](app/src/main/java/com/kbgardens/ui/settings/) | `AppPreferencesViewModel` (SharedPreferences) & `KbLocalization` (runtime EN/UR RTL + Light/Dark theme). |
| [`ui/theme/*`](app/src/main/java/com/kbgardens/ui/theme/) | `Theme.kt`, `Color.kt`, `Type.kt`, `Shape.kt`. |
| [`ui/screens/*`](app/src/main/java/com/kbgardens/ui/screens/) | All 20 Compose screens (`SplashScreen`, `LoginScreen`, `MissingProfileErrorScreen`, `ResidentHomeScreen`, `ResidentBillsScreen`, `BillDetailScreen`, `PayBillScreen`, `ResidentPaymentHistoryScreen`, `ResidentComplaintsScreen`, `AiAssistantScreen`, `SocietyMapScreen`, `InvestScreen`, `AdminHomeScreen`, `AdminResidentsScreen`, `AdminResidentPaymentsScreen`, `AdminBillsScreen`, `AdminPaymentsScreen`, `AdminPaymentSettingsScreen`, `AdminComplaintsScreen`, `AdminAnnouncementsScreen`) + shared components (`BillUiComponents`, `ComplaintUiComponents`, `PaymentUiComponents`, `UiFeedbackComponents`). |

### Assets, Resources, Tests & Backend (`functions/` & `web/backend/`)
| File | Purpose |
| :--- | :--- |
| [`app/src/main/assets/*`](app/src/main/assets/) | `seed_plots.json` (44 plots `St#1`–`St#11`), `society_faq.json` (13 official FAQs), `society_map.png`, `society_map_markers.json` (7 amenities + 44 plot coordinates). |
| [`app/src/main/res/raw/payment_success.json`](app/src/main/res/raw/payment_success.json) | Lottie success animation played on manual submission & online payment confirmation. |
| [`app/src/test/java/com/kbgardens/*`](app/src/test/java/com/kbgardens/) | 11 JUnit unit test suites (`ModelTest`, `AuthValidationTest`, `AdminResidentsValidationTest`, `BillsLogicTest`, `PaymentsLogicTest`, `ComplaintsLogicTest`, `AnnouncementsLogicTest`, `SocietyMapLogicTest`, `SeedPlotsAssetTest`, `AiAndSmartFeaturesTest`, `UxPreferencesAndInvestTest`). |
| [`functions/index.js`](functions/index.js) | Firebase Cloud Functions v2: `getAdminSetupStatus`, `initializeFirstAdmin`, `createPayment`, `paymentGatewayWebhook`, `verifyPaymentStatus`, `paymentReturn`, 6 Firestore FCM triggers, and daily `sendDueBillReminders`. |
| [`functions/server.js`](functions/server.js) | Standalone Spark-compatible Node.js HTTP server exposing `/health`, `/createPayment`, `/verifyPaymentStatus`, `/paymentGatewayWebhook`, `/paymentReturn`. |
| [`functions/paymentService.js`](functions/paymentService.js) | Shared transactional payment creation, webhook settlement, Reporter API reconciliation, receipt number generation, and HTML return page renderer. |
| [`functions/gateway/*`](functions/gateway/) | `PaymentGateway.js` interface, `index.js` factory, `StripeGateway.js`, `SafepayGateway.js`, `HmacHostedGateway.js`. |
| [`functions/test/*`](functions/test/) | Node `node:test` suites (`stripeGateway.test.js`, `safepayGateway.test.js`) verifying Stripe & Safepay checkout creation, HMAC webhook verification, status checks, and `server.js` endpoints. |
| [`web/backend/*`](web/backend/) | Partial Python/FastAPI/MongoDB scaffold (`app/config.py`, `app/db.py` indexes + demo dataset seeder, `seed_db.py`, `app/security.py` PBKDF2 + HS256 JWT auth); no HTTP route handlers are wired yet. |

---

## Local Setup & Bootstrap

1. **Prerequisites:** Android Studio (Ladybug+ / AGP 9.4+), JDK 17, Node.js 20 + Firebase CLI (for Cloud Functions & rules deployment).
2. **Firebase Config:** Create a Firebase project, register Android package `com.kbgardens`, and place `google-services.json` at `app/google-services.json`.
3. **Society Map Asset:** Place your exported master plan image at `app/src/main/assets/society_map.png`. Adjust normalized `(x, y)` coordinates (`0.0`–`1.0`) in `app/src/main/assets/society_map_markers.json` as needed.
4. **First Admin Bootstrap (Production):**
   Debug-only self-signup screens have been removed for production security. Create the initial Admin account via **Firebase Console**:
   1. Enable **Email/Password** authentication and create your first admin user under **Authentication → Users** (copy the UID).
   2. Create `users/{uid}` in Cloud Firestore with:
      ```json
      {
        "uid": "<uid>",
        "name": "Society Admin",
        "email": "admin@kbgardens.pk",
        "role": "admin",
        "active": true,
        "createdAt": 1700000000000
      }
      ```
   3. Optional: create `appConfig/bootstrap` with `{ "adminInitialized": true, "adminUid": "<uid>" }`. On first Admin sign-in, `seed_plots.json` automatically seeds `plots`.
5. **Firebase AI Logic & App Check Setup (No Paid Tier Enabled by Default):**
   - App Check uses Play Integrity in release builds and Debug provider in debug builds. Register your release SHA-256 certificate and debug App Check token in **Firebase Console → Build → App Check**.
   - Enable **Firebase AI Logic** with the **Gemini Developer API** (free tier compatible, `GenerativeBackend.googleAI()`). Do not enable Vertex AI / Blaze upgrades unless intentionally choosing a paid plan.

---

## Build, ProGuard/R8 & Testing

### Gradle Commands
- **Debug APK + Unit Tests:**
  ```bash
  ./gradlew assembleDebug testDebugUnitTest
  ```
- **Minified & Resource-Shrunk Release APK (ProGuard/R8):**
  Release builds enable `isMinifyEnabled = true` and `isShrinkResources = true` using [`app/proguard-rules.pro`](app/proguard-rules.pro) (preserving Firestore POJOs in `com.kbgardens.data.model.**`, `KbFirebaseMessagingService`, Firebase AI Logic, ML Kit, Coil, and stripping `android.util.Log` calls):
  ```bash
  ./gradlew assembleRelease testDebugUnitTest
  ```
- **Cloud Functions / Payment Gateway Unit Tests:**
  ```bash
  cd functions && npm test
  ```
- For Play Store release distribution, configure `signingConfigs` in [`app/build.gradle.kts`](app/build.gradle.kts) (or Android Studio **Build → Generate Signed App Bundle / APK**) and register upload/Play App Signing SHA-256 fingerprints in Firebase Project Settings & App Check.

---

## Payment Gateway Deployment (Free Spark Plan or Blaze)

### Option A — Free Firebase Spark Plan (No Blaze Upgrade Required)
Use the standalone payment gateway server ([`functions/server.js`](functions/server.js)) with Firebase Auth + Firestore on the **free Spark plan** and host it on any free Node.js platform (Render via [`render.yaml`](render.yaml), Railway, Koyeb, Fly.io) or locally via `cloudflared`/`ngrok`:
1. Generate a **Firebase Service Account JSON** in **Firebase Console → Project Settings → Service Accounts → Generate new private key**.
2. Set environment variables on your Node host (see [`functions/.env.example`](functions/.env.example)):
   - `PAYMENT_GATEWAY_PROVIDER=STRIPE` (or `SAFEPAY` / `HOSTED_GATEWAY`)
   - `PAYMENT_GATEWAY_ENV=test` (auto-detected from `sk_test_` / `sk_live_`; switch to `live` in production)
   - `PAYMENT_GATEWAY_SECRET_KEY` (Stripe `sk_test_...` / `sk_live_...`, or `STRIPE_SECRET_KEY`)
   - `PAYMENT_GATEWAY_WEBHOOK_SECRET` (Stripe webhook signing secret `whsec_...`, or `STRIPE_WEBHOOK_SECRET`)
   - `FIREBASE_SERVICE_ACCOUNT_JSON` (raw or base64-encoded service account JSON)
   - `PUBLIC_BASE_URL` (your deployed HTTPS URL, e.g. `https://kb-gardens-pay.onrender.com`)
3. Start the server (`cd functions && npm install && npm start`), create a Stripe Webhook endpoint pointing to `<PUBLIC_BASE_URL>/paymentGatewayWebhook` (listening to `checkout.session.completed`, `checkout.session.async_payment_succeeded`, `checkout.session.async_payment_failed`, `checkout.session.expired`, and `payment_intent.payment_failed`), and paste `<PUBLIC_BASE_URL>` into **Admin → Payment Account Settings → Payment Gateway Server URL**.

### Option B — Firebase Cloud Functions (Blaze Plan)
1. **Install & Configure Stripe Gateway Secrets:**
   ```bash
   cd functions
   npm install
   npm test
   cd ..

   firebase login
   firebase use <your-project-id>

   firebase functions:secrets:set PAYMENT_GATEWAY_SECRET_KEY
   firebase functions:secrets:set PAYMENT_GATEWAY_WEBHOOK_SECRET
   # Optional for Safepay only:
   # firebase functions:secrets:set PAYMENT_GATEWAY_API_KEY
   ```
   To switch from Stripe **Test** to **Live**, set `PAYMENT_GATEWAY_ENV=live` (with your `sk_live_...` and live `whsec_...` secrets) in `functions/.env` and register `https://<region>-<project-id>.cloudfunctions.net/paymentGatewayWebhook` in your Stripe Dashboard under **Developers → Webhooks**.
2. **Deploy Security Rules, Functions, and Scheduled Jobs:**
   ```bash
   firebase deploy --only firestore:rules,functions
   ```

---

## Verification Checklists

### Security Rules ([`firestore.rules`](firestore.rules))
- Unauthenticated users cannot read/write `users`, `plots`, `bills`, `payments`, `complaints`, `announcements`, `listings`, or `listingInquiries`.
- Residents can read/create only their own `plotId`-scoped bills (`UNPAID -> PENDING` on `status` field only), payments (`PENDING`), complaints (`OPEN`), and `NEW` listing inquiries; `active == false` blocks resident access.
- Receipt and complaint images are downscaled and JPEG-compressed (`<= 240 KB` raw JPEG) into `data:image/jpeg;base64,...` strings stored directly in Cloud Firestore (no Firebase Storage bucket required).

### Role Acceptance Checklist (Test on Connected Device / Emulator)
- **Admin:** Sign in -> verify `plots` seeded -> create/edit/deactivate resident -> create single & bulk bills (confirm >40% anomaly warning on single form) -> configure payment settings -> approve & reject pending receipts -> update complaint status (`OPEN` -> `IN_PROGRESS` -> `RESOLVED`) and verify AI triage suggestion badge -> publish announcement -> mark map plot `AVAILABLE_FOR_SALE` -> create listing & respond to inquiry.
- **Resident:** Sign in -> toggle EN/UR (RTL) and Dark mode -> inspect dashboard billing totals, anomaly banner, and announcements -> pay bill via Manual Receipt with ML Kit OCR pre-fill + Lottie confirmation -> test Online Gateway Custom Tab + webhook update -> download/share PDF receipt -> submit complaint and confirm AI triage suggestion -> pan/zoom map, open amenity bottom sheets, view for-sale plots -> run Investment questionnaire & send inquiry -> ask AI Assistant in English and Urdu, and verify refusal for other residents' bills/plots.
