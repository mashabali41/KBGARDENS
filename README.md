# KB Gardens — Smart Housing Society App (Complete Feature & Backend Guide)

Native Android application and backend for **KB Gardens (Khuda Bakhsh Housing Project)** near DHA Phase 6, Islamabad. Built with **Jetpack Compose (Material 3)**, **Kotlin ViewModels & Coroutines**, **Java Firebase Repositories**, **Cloud Firestore & Security Rules**, **Node.js 20 Cloud Functions / Standalone Payment Server (Stripe & Safepay + Redis)**, **FastAPI + YOLO11n Complaint Vision API**, **ML Kit On-Device OCR**, **Firebase AI Logic (Gemini 2.5 Flash Text & Vision)**, and **Firebase Cloud Messaging (FCM) + Android JobScheduler**.

---

## Table of Contents

1. [Architecture Overview](#architecture-overview)
2. [Every App Feature — End-to-End Flow & File-by-File Code Guide](#every-app-feature--end-to-end-flow--file-by-file-code-guide)
   - [1. App Startup, Firebase Init & App Check](#1-app-startup-firebase-init--app-check)
   - [2. Authentication, Session Persistence, REST Fallback & Role Routing](#2-authentication-session-persistence-rest-fallback--role-routing)
   - [3. Runtime English/Urdu RTL Localization, Light/Dark Theme & Spatial Glass/Motion UI](#3-runtime-englishurdu-rtl-localization-lightdark-theme--spatial-glassmotion-ui)
   - [4. Automatic & Manual Plot Seeding (St#1–St#11)](#4-automatic--manual-plot-seeding-st1st11)
   - [5. Admin Resident Provisioning, Plot Assignment & Deactivation](#5-admin-resident-provisioning-plot-assignment--deactivation)
   - [6. Resident & Spatial Admin Dashboards](#6-resident--spatial-admin-dashboards)
   - [7. Utility Billing (Single, Bulk, Filters, Swipe Actions & >40% Anomaly Detection)](#7-utility-billing-single-bulk-filters-swipe-actions--40-anomaly-detection)
   - [8. Online Bill Payment (Stripe Checkout, Deep-Link Auto-Verify, Redis Cache & Swappable Safepay/HMAC Adapters)](#8-online-bill-payment-stripe-checkout-deep-link-auto-verify-redis-cache--swappable-safepayhmac-adapters)
   - [9. Manual Bill Payment (Account Settings, ML Kit Receipt OCR, JPEG Compression & Lottie)](#9-manual-bill-payment-account-settings-ml-kit-receipt-ocr-jpeg-compression--lottie)
   - [10. Admin Payment Verification Queue, Resident Ledger & A4 PDF Receipt Export](#10-admin-payment-verification-queue-resident-ledger--a4-pdf-receipt-export)
   - [11. Complaints & Maintenance Tracking with 3-Tier Photo Vision (YOLO11n + Gemini Vision + ML Kit OCR) & Live Camera](#11-complaints--maintenance-tracking-with-3-tier-photo-vision-yolo11n--gemini-vision--ml-kit-ocr--live-camera)
   - [12. Society Announcements & Real-Time Feed](#12-society-announcements--real-time-feed)
   - [13. Interactive Society Master Plan Map & For-Sale Plot Management](#13-interactive-society-map--for-sale-plot-management)
   - [14. Investment Plan, Questionnaire Recommender & Listing Inquiries](#14-investment-plan-questionnaire-recommender--listing-inquiries)
   - [15. Bilingual Gemini AI Assistant & Live Photo Vision Guide](#15-bilingual-gemini-ai-assistant--live-photo-vision-guide)
   - [16. Notification Center, Deep-Linking, FCM Push & Spark-Compatible Bill Reminders](#16-notification-center-deep-linking-fcm-push--spark-compatible-bill-reminders)
3. [Complete File-by-File Code Map](#complete-file-by-file-code-map)
4. [Local Setup & Bootstrap](#local-setup--bootstrap)
5. [Build, ProGuard/R8 & Testing](#build-proguardr8--testing)
6. [Payment Gateway & YOLO11 Vision Deployment (Spark Free Plan or Blaze)](#payment-gateway-deployment-spark-free-plan-or-blaze)
7. [Verification Checklists](#verification-checklists)

---

## Architecture Overview

- **Package:** `com.kbgardens` | **Min SDK:** `26` | **Compile / Target SDK:** `37` | **Java:** `17`
- **Single-Activity Compose UI:** [`MainActivity`](app/src/main/java/com/kbgardens/MainActivity.kt) handles edge-to-edge rendering, `kbgardens://payment-return` / notification deep links, and hosts [`KbNavGraph`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt) with the gliding 5-tab bottom navigation bar (`KbGlidingNavBar`: `Home`, `Bills`, `Complaints`, `Map`, `Invest`).
- **Presentation & Pure-Kotlin Logic (`app/src/main/java/com/kbgardens/ui/`):**
  - `StateFlow` + `Channel` ViewModels consuming Play Services `Task<T>` via `kotlinx-coroutines-play-services` (`await()`) and Firestore snapshot listeners wrapped in `callbackFlow`.
  - Unit-tested pure-Kotlin engines: [`BillAnomalyDetector`](app/src/main/java/com/kbgardens/ui/bills/BillAnomalyDetector.kt), [`ReceiptOcrHelper`](app/src/main/java/com/kbgardens/ui/payments/ReceiptOcrHelper.kt), [`ComplaintTriageHelper`](app/src/main/java/com/kbgardens/ui/complaints/ComplaintTriageHelper.kt), [`KbAiAssistantService`](app/src/main/java/com/kbgardens/ui/ai/KbAiAssistantService.kt), [`InvestmentRecommender`](app/src/main/java/com/kbgardens/ui/invest/InvestmentRecommender.kt), and [`KbNotificationEvaluator`](app/src/main/java/com/kbgardens/notifications/KbNotificationEvaluator.kt).
- **Data Layer (`app/src/main/java/com/kbgardens/data/`):**
  - **Models (`data/model/`):** Firestore Java POJOs (`User`, `Plot`, `Bill`, `Payment`, `PaymentAccountSettings`, `Complaint`, `Announcement`, `Listing`, `ListingInquiry`).
  - **Repositories (`data/repo/`):** Java Firebase repositories (`AuthRepository`, `FirestoreRepository`, `ResidentRepository`, `BillRepository`, `PaymentRepository`, `ComplaintRepository`, `AnnouncementRepository`, `SocietyMapRepository`, `ListingRepository`, `ImageCompressionHelper`) plus Kotlin REST fallback (`FirestoreUserRestClient`).
- **Backend Infrastructure:**
  - **Cloud Firestore + Rules ([`firestore.rules`](firestore.rules)):** Primary database and strict role/plot-scoped authorization layer. Receipt and complaint photos are compressed client-side into bounded `data:image/jpeg;base64,...` data URIs so no Firebase Storage bucket is required on the free Spark plan (`storage.rules` is also included if Storage is enabled later).
  - **Firebase Cloud Functions ([`functions/index.js`](functions/index.js)) & Standalone Spark Payment Server ([`functions/server.js`](functions/server.js)):** Shared payment service ([`functions/paymentService.js`](functions/paymentService.js)), optional Redis cache/rate-limiter ([`functions/redisCache.js`](functions/redisCache.js)), swappable gateway adapters ([`StripeGateway.js`](functions/gateway/StripeGateway.js) default, [`SafepayGateway.js`](functions/gateway/SafepayGateway.js), [`HmacHostedGateway.js`](functions/gateway/HmacHostedGateway.js)), plus FCM push triggers and scheduled 3-day due-date reminders.
  - **FastAPI + YOLO11n Complaint Vision Backend (`web/backend/` & `ml/yolo_complaints/`):** FastAPI server ([`main.py`](web/backend/app/main.py), [`routes_vision.py`](web/backend/app/routes_vision.py), [`yolo_service.py`](web/backend/app/yolo_service.py), [`redis_cache.py`](web/backend/app/redis_cache.py)) serving trained YOLO11n weights ([`best.pt`](web/backend/models/best.pt)) for 8 infrastructure defect classes with optional Firebase ID token verification and Upstash/Redis caching, plus MongoDB/JWT scaffolding (`db.py`, `security.py`, `seed_db.py`).

---

## Every App Feature — End-to-End Flow & File-by-File Code Guide

### 1. App Startup, Firebase Init & App Check

**What it does:** Initializes Firebase safely when the app process starts, installs variant-appropriate Firebase App Check attestation (Debug token in debug builds, Play Integrity in release builds), ensures all 6 Android notification channels exist, and launches edge-to-edge Compose UI.

**Start-to-End Flow & Code Locations:**
1. **Manifest & Application Entry:** [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) registers `android:name="com.kbgardens.KbGardensApplication"`, permissions (`INTERNET`, `CAMERA`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`), default FCM channel metadata (`kb_gardens_alerts`), `KbBillReminderJobService`, `MainActivity` (`launchMode="singleTop"` + `kbgardens://payment-return` deep-link intent filter), and `FileProvider`.
2. **Firebase & App Check Initialization:** [`KbGardensApplication.onCreate()`](app/src/main/java/com/kbgardens/KbGardensApplication.kt) checks `FirebaseApp.getApps(this)`, calls `Firebase.initialize(this)`, and invokes `AppCheckInstaller.install()`.
3. **Build-Variant App Check Providers:**
   - Debug: [`app/src/debug/java/com/kbgardens/AppCheckInstaller.kt`](app/src/debug/java/com/kbgardens/AppCheckInstaller.kt) installs `DebugAppCheckProviderFactory.getInstance()` (using `debugImplementation(libs.firebase.appcheck.debug)` in [`app/build.gradle.kts`](app/build.gradle.kts)).
   - Release: [`app/src/release/java/com/kbgardens/AppCheckInstaller.kt`](app/src/release/java/com/kbgardens/AppCheckInstaller.kt) installs `PlayIntegrityAppCheckProviderFactory.getInstance()`.
4. **Notification Channels & Activity Setup:** [`MainActivity.onCreate()`](app/src/main/java/com/kbgardens/MainActivity.kt) calls `KbNotificationHelper.ensureNotificationChannel(this)` ([`KbNotificationHelper.kt`](app/src/main/java/com/kbgardens/notifications/KbNotificationHelper.kt)), captures any deep-link `intent` (and handles warm launches in `onNewIntent`), calls `enableEdgeToEdge()`, and renders `KbNavGraph` wrapped in `ProvideKbLocalizationAndTheme`.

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
   - Cloud Function helpers [`getAdminSetupStatus`](functions/index.js) and [`initializeFirstAdmin`](functions/index.js) (transactional admin creation + `setCustomUserClaims({ role: "admin" })`) also exist in `functions/index.js` alongside [`AuthRepository.checkAdminExists()`](app/src/main/java/com/kbgardens/data/repo/AuthRepository.java).

---

### 3. Runtime English/Urdu RTL Localization, Light/Dark Theme & Spatial Glass/Motion UI

**What it does:** Allows residents and admins to switch between **English (LTR)** and **Urdu (RTL)** and between **System / Light / Dark** themes instantaneously without restarting the Activity, persisting choices across launches, and delivers a cohesive Material 3 + Spatial Glass + animated navigation experience across all screens.

**Start-to-End Flow & Code Locations:**
1. **Persistence:** [`AppPreferencesViewModel.kt`](app/src/main/java/com/kbgardens/ui/settings/AppPreferencesViewModel.kt) reads and writes `language_code` (`en` / `ur`) and `theme_mode` (`system` / `light` / `dark`) in `SharedPreferences` (`kb_gardens_prefs`).
2. **UI Triggers:** [`ResidentHomeScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/ResidentHomeScreen.kt) and [`AdminHomeScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminHomeScreen.kt) render `LanguageAndThemeTopActions` and `AppearanceAndLanguageDialog` (defined in [`UiFeedbackComponents.kt`](app/src/main/java/com/kbgardens/ui/screens/UiFeedbackComponents.kt)).
3. **Runtime Resource & Layout Direction Override:**
   - [`MainActivity.kt`](app/src/main/java/com/kbgardens/MainActivity.kt) updates system bar light/dark contrast via `enableEdgeToEdge(...)` and wraps the app in [`ProvideKbLocalizationAndTheme`](app/src/main/java/com/kbgardens/ui/settings/KbLocalization.kt).
   - `KbLocalization.kt` builds a localized `Resources` context via `createLocalizedResources()` (`Configuration.setLocale` + `setLayoutDirection`) and provides `LocalKbResources`, `LocalAppLanguage`, `LocalIsDarkTheme`, and `LocalLayoutDirection` (`LayoutDirection.Rtl` for Urdu, `LayoutDirection.Ltr` for English) via `CompositionLocalProvider`.
   - Screens fetch localized text via `kbString(R.string.*)` backed by [`strings.xml`](app/src/main/res/values/strings.xml) and [`values-ur/strings.xml`](app/src/main/res/values-ur/strings.xml).
4. **Theme, Motion & Spatial Glass Components:**
   - [`Theme.kt`](app/src/main/java/com/kbgardens/ui/theme/Theme.kt), [`Color.kt`](app/src/main/java/com/kbgardens/ui/theme/Color.kt), [`Type.kt`](app/src/main/java/com/kbgardens/ui/theme/Type.kt), and [`Shape.kt`](app/src/main/java/com/kbgardens/ui/theme/Shape.kt) define the KB Gardens emerald green (`KbDeepGreen`, `KbLeafGreen`), gold (`KbGold`), cream (`KbCream`), and obsidian dark glass surfaces (`KbGlassSurfaceDark`, `KbGlassElevatedDark`).
   - [`KbMotionComponents.kt`](app/src/main/java/com/kbgardens/ui/screens/KbMotionComponents.kt) provides `KbGlidingNavBar` (gliding indicator + live badge counts in [`KbNavGraph.kt`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt)), `KbToastSnackbarHost`, animated cards, and spring transitions.
   - [`SpatialGlassComponents.kt`](app/src/main/java/com/kbgardens/ui/screens/SpatialGlassComponents.kt) provides `kbTopBarColors()`, `kbTopBarContentColor()`, `kbTopBarPillColor()`, frosted glass containers, and interactive analytics visuals.

---

### 4. Automatic & Manual Plot Seeding (St#1–St#11)

**What it does:** Automatically populates Cloud Firestore's `plots` collection with 44 society plots (`St#1` through `St#11`, 4 plots per street, `25x50 ft`, `5.0 Marla`) if empty when an admin signs in, and provides a manual "Verify / Seed Plots" action on the Admin dashboard.

**Start-to-End Flow & Code Locations:**
1. **Asset Source:** [`app/src/main/assets/seed_plots.json`](app/src/main/assets/seed_plots.json) defines plot IDs (`st1_p1`..`st11_p4`), numbers, streets, dimensions, `areaMarla`, and initial status (`VACANT` or `FOR_SALE`).
2. **Triggers:** [`AuthViewModel.seedPlotsIfNeeded()`](app/src/main/java/com/kbgardens/ui/auth/AuthViewModel.kt) runs automatically on admin bootstrap/sign-in and when triggered from [`AdminHomeScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminHomeScreen.kt); [`AdminResidentsViewModel`](app/src/main/java/com/kbgardens/ui/admin/AdminResidentsViewModel.kt), [`AdminBillsViewModel`](app/src/main/java/com/kbgardens/ui/bills/AdminBillsViewModel.kt), and [`SocietyMapViewModel`](app/src/main/java/com/kbgardens/ui/map/SocietyMapViewModel.kt) also invoke it on load.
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
   - It creates or retrieves a secondary `FirebaseApp` named `"kb-gardens-resident-provisioning"` (`getOrCreateSecondaryApp()`) and calls `FirebaseAuth.getInstance(secondaryApp).createUserWithEmailAndPassword(email, temporaryPassword)` — keeping the admin's default Auth session active.
   - It executes a Firestore `WriteBatch` writing `users/{uid}` (`role: "resident"`, `active: true`, `plotId`) and merging `plots/{plotId}` (`status: "OCCUPIED"`, `residentUid`, `residentName`). If the batch fails, it rolls back by deleting the newly created Auth user (`createdUser.delete()`), then signs out `secondaryAuth`.
4. **Plot Reassignment & Deactivation:**
   - `ResidentRepository.updateResident()` verifies the target plot isn't occupied by another resident, then atomically updates `users/{uid}`, clears `previousPlotId` back to `VACANT` (if changed), and sets `newPlotId` to `OCCUPIED` in one `WriteBatch`.
   - `ResidentRepository.setResidentActive(uid, active)` updates `users/{uid}.active`.
5. **Security Rules:** [`firestore.rules`](firestore.rules) restricts `users/{userId}` listing/creation to `isAdmin()` with `role == 'resident'`, and blocks inactive residents (`active == false`) across all resident rules (`isActiveResident()`) and in `AuthRepository.signIn()`.

---

### 6. Resident & Spatial Admin Dashboards

**What it does:**
- **Resident Dashboard ([`ResidentHomeScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/ResidentHomeScreen.kt)):** Displays assigned plot status, Total Due (PKR), Overdue bill count, Next Due Date, Pending verification total, >40% Bill Anomaly banner, interactive mini-map preview, top upcoming/overdue bills with quick pay action, open complaint count badge, Quick Services grid (AI Assistant, Complaints, Society Map, Payment History), live Society Announcements feed, notification bell with live unread badge, pull-to-refresh, and language/theme toggles.
- **Spatial Admin Dashboard ([`AdminHomeScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminHomeScreen.kt)):** Full-bleed interactive Society Master Plan floor canvas with live plot & amenity pins and `Occupancy` / `Bills` / `Complaints` / `For Sale` map layers (`AdminMapLayer`), collapsible left glass navigation rail on tablets/landscape (`>= 600dp`), floating glass search + notification bell + language/theme top bar, analytics cards (Plot/Utility Mix arc gauge & Monthly Collections bar chart), right-hand KPI & inspector dock, and a draggable `BottomSheetScaffold` on portrait phones.

**Start-to-End Flow & Code Locations:**
1. **Shared ViewModel Wiring:** [`KbNavGraph.kt`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt) binds `authenticatedResident` (`uid` and `plotId`) to `ResidentBillsViewModel`, `ResidentPaymentsViewModel`, `ResidentComplaintsViewModel`, `AnnouncementsViewModel`, and `NotificationsViewModel`.
2. **Resident Aggregation:** `ResidentHomeScreen.kt` reads `ResidentBillsViewModel.uiState` (`computeSummary()`), `BillAnomalyDetector.findAnomalousBills()`, `ResidentComplaintsViewModel`, `AnnouncementsViewModel`, and `notificationsState.unreadCount`.
3. **Admin Spatial Aggregation:** `AdminHomeScreen.kt` aggregates live Firestore streams from `AdminResidentsViewModel`, `AdminBillsViewModel`, `AdminPaymentsViewModel`, `AdminComplaintsViewModel`, `AnnouncementsViewModel`, and `SocietyMapViewModel` (`society_map.png` + `society_map_markers.json`) to render real-time plot pin overlays, collection analytics, pending queues, and direct plot inspection/seeding.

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

### 8. Online Bill Payment (Stripe Checkout, Deep-Link Auto-Verify, Redis Cache & Swappable Safepay/HMAC Adapters)

**What it does:** Lets residents pay an `UNPAID` bill online via **Stripe Checkout** (default; supports Test `sk_test_...` and Live `sk_live_...` keys in `PKR`) or swap to **Safepay** / a generic HMAC hosted gateway via [`functions/gateway/index.js`](functions/gateway/index.js). Opens checkout in an in-app **Chrome Custom Tab**, caches active checkout sessions & payment status in Redis (`functions/redisCache.js`) for instant resume, automatically reconciles payment status when returning to the app via `ON_RESUME` or the `kbgardens://payment-return` deep link, verifies signed webhooks (`Stripe-Signature` / `X-SFPY-SIGNATURE`), and transitions both the payment and bill atomically to `PAID` with a generated receipt number. Works on both the **free Firebase Spark plan** (`functions/server.js`) and **Firebase Blaze Cloud Functions** (`functions/index.js`).

**Start-to-End Flow & Code Locations:**
1. **Initiating Checkout (Android Client):**
   - On [`PayBillScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/PayBillScreen.kt) ("Pay Online" tab), tapping **Proceed to Online Checkout** calls [`ResidentPaymentsViewModel.startOnlineGatewayPayment(billId)`](app/src/main/java/com/kbgardens/ui/payments/ResidentPaymentsViewModel.kt).
   - [`PaymentRepository.createGatewayPayment(billId, gatewayServerUrl)`](app/src/main/java/com/kbgardens/data/repo/PaymentRepository.java) routes to:
     - **Spark Mode:** If `appConfig/paymentSettings.gatewayServerUrl` is configured, sends an HTTP `POST <gatewayServerUrl>/createPayment` with `Authorization: Bearer <firebaseIdToken>` and `{ "billId": "..." }`.
     - **Blaze Mode:** Otherwise calls Firebase Callable Function `createPayment`.
2. **Backend Session Creation & Redis Cache ([`paymentService.js`](functions/paymentService.js), [`redisCache.js`](functions/redisCache.js), [`gateway/StripeGateway.js`](functions/gateway/StripeGateway.js)):**
   - [`server.js`](functions/server.js) (`authenticateBearer()` via `admin.auth().verifyIdToken()`) or [`index.js`](functions/index.js) (`onCall` `request.auth`) verifies the Firebase UID.
   - `createPaymentForResident()` applies per-user rate limiting (`kb:pay:rl:{uid}`, max 12/min) and checks `kb:pay:checkout:{uid}:{billId}` in [`RedisCache`](functions/redisCache.js) (Upstash REST, standard `REDIS_URL`, or in-memory TTL fallback) to resume an existing `PENDING` checkout session if still valid (`cachedSession: true`).
   - Otherwise, it reads `users/{uid}` and `bills/{billId}` from Firestore, verifies `user.active === true`, `user.role === "resident"`, `bill.plotId === user.plotId`, `bill.status === "UNPAID"`, and reads the **authoritative `amountPkr` from Firestore**.
   - [`createPaymentGateway()`](functions/gateway/index.js) resolves [`StripeGateway`](functions/gateway/StripeGateway.js) (default), [`SafepayGateway`](functions/gateway/SafepayGateway.js), or [`HmacHostedGateway`](functions/gateway/HmacHostedGateway.js). `StripeGateway.createCheckoutSession()` `POST`s form-urlencoded `mode=payment`, `currency=pkr`, `unit_amount` in paisa (`Math.round(amountPkr * 100)`), `metadata[paymentId|billId|plotId]`, and `success_url` (`{CHECKOUT_SESSION_ID}`) to `https://api.stripe.com/v1/checkout/sessions`.
   - Inside a Firestore transaction, `createPaymentForResident()` re-checks `bill.status === "UNPAID"` and writes `payments/{paymentId}` (`method: "GATEWAY"`, `status: "PENDING"`, `gatewaySessionId`, `checkoutUrl`), then caches the session for 180s.
3. **In-App Checkout, Return Reconciliation & Deep-Link Back to App:**
   - `ResidentPaymentsViewModel` attaches a real-time listener (`observeActiveGatewayPayment()` → `PaymentRepository.listenToPayment()`) and emits `GatewayCheckoutLaunchEvent`.
   - `PayBillScreen.launchCheckoutInCustomTab()` opens `checkoutUrl` in a green-themed `CustomTabsIntent`.
   - Upon redirect to `/paymentReturn`, [`handlePaymentReturn()`](functions/paymentService.js) actively queries `gateway.fetchPaymentStatus()` if the payment is still `PENDING`, settles it immediately if paid (`GATEWAY_RETURN_SYNC`), and renders HTML with an auto-redirect (`setTimeout` 450 ms) and button linking to `kbgardens://payment-return?paymentId=...&status=...` (handled by [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) `singleTop` intent filter).
   - When the user returns to `PayBillScreen`, a `LifecycleEventObserver` (`ON_RESUME`) calls [`ResidentPaymentsViewModel.onResumedFromGatewayCheckout()`](app/src/main/java/com/kbgardens/ui/payments/ResidentPaymentsViewModel.kt), which automatically polls `verifyGatewayPaymentStatus` up to 3 times (1.8s apart) until settled.
4. **Cryptographic Webhook Verification & Atomic Settlement:**
   - Gateway webhooks hit `POST /paymentGatewayWebhook` in [`index.js`](functions/index.js) or [`server.js`](functions/server.js) → `processGatewayWebhook()`.
   - [`StripeGateway.verifyAndParseWebhook()`](functions/gateway/StripeGateway.js) verifies `Stripe-Signature` (`t=...`, `v1=...`) within a 5-minute window via timing-safe HMAC-SHA256 using `PAYMENT_GATEWAY_WEBHOOK_SECRET` (`whsec_...`), mapping `checkout.session.completed` / `async_payment_succeeded` (`PAID`), `async_payment_failed` / `payment_intent.payment_failed` (`FAILED`), and `checkout.session.expired` (`CANCELLED`). (Safepay uses `X-SFPY-SIGNATURE` + `X-SFPY-TIMESTAMP`.)
   - `applyGatewaySettlement()` runs a Firestore transaction: verifies `amountPkr` matches within `0.01`, generates receipt number `KBG-YYYYMMDD-<6CHARS>`, sets `payments/{paymentId}.status = "PAID"` (or `"FAILED"`), updates `bills/{billId}.status = "PAID"` + `paidAt`, and updates/invalidates Redis keys.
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

### 11. Complaints & Maintenance Tracking with 3-Tier Photo Vision (YOLO11n + Gemini Vision + ML Kit OCR) & Live Camera

**What it does:**
- **Resident:** View own plot's complaints filtered by status (`OPEN`, `IN_PROGRESS`, `RESOLVED`), view full `statusHistory` timeline and admin remarks, create new complaints with category (`WATER`, `ELECTRICITY`, `GAS`, `SEWERAGE`, `SECURITY`, `ROAD`, `OTHER`), urgency (`LOW`, `MEDIUM`, `HIGH`, `URGENT`), attach a gallery photo or **capture a live camera photo**, get automatic **3-tier AI photo detection** (YOLO11n FastAPI server with bounding boxes → Gemini 2.5 Flash Vision → on-device ML Kit OCR) plus text-based Gemini/on-device AI triage suggestions & safety guidance tips.
- **Admin:** Live feed of all society complaints filterable by status/category/street, view AI-suggested category/urgency badges, update status (`OPEN` → `IN_PROGRESS` → `RESOLVED`) with mandatory resolution remarks, and append entries to `statusHistory`.

**Start-to-End Flow & Code Locations:**
1. **Live Camera Capture & Photo Attachment:**
   - [`LivePhotoCapture.kt`](app/src/main/java/com/kbgardens/ui/common/LivePhotoCapture.kt) (`rememberLivePhotoCaptureLauncher`) requests `Manifest.permission.CAMERA`, creates a cache URI via `FileProvider` (`cacheDir/live_photos`), launches `ActivityResultContracts.TakePicture()`, and calls `ResidentComplaintsViewModel.onPhotoSelected(uri)`.
2. **3-Tier AI Photo Vision Pipeline ([`ResidentComplaintsViewModel.analyzeWithFallback()`](app/src/main/java/com/kbgardens/ui/complaints/ResidentComplaintsViewModel.kt)):**
   - **Tier 1 — FastAPI + YOLO11n + Redis:**
     - [`ComplaintVisionClient.kt`](app/src/main/java/com/kbgardens/ui/complaints/ComplaintVisionClient.kt) compresses the image (`ImageCompressionHelper.compressToFirestoreDataUri`) and sends `POST <visionServerUrl>/api/v1/complaints/analyze-photo` (`BuildConfig.YOLO_SERVER_URL` from `local.properties` or user-configured URL saved in `kb_gardens_prefs`) with optional Firebase ID token.
     - On the Python backend ([`web/backend/app/main.py`](web/backend/app/main.py), [`routes_vision.py`](web/backend/app/routes_vision.py), [`yolo_service.py`](web/backend/app/yolo_service.py), [`redis_cache.py`](web/backend/app/redis_cache.py)): `VisionRedisCache` enforces per-caller rate limiting and SHA-256 photo caching (`kb:vision:photo:...`), and `ComplaintVisionService` runs **Ultralytics YOLO11n** ([`web/backend/models/best.pt`](web/backend/models/best.pt)) trained on 8 society defect classes (`pothole`, `road_damage`, `garbage_overflow`, `water_leak`, `sewerage_overflow`, `streetlight_damage`, `electrical_hazard`, `gas_meter_leak_damage`) mapped via [`class_complaint_mapping.json`](web/backend/models/class_complaint_mapping.json), returning normalized bounding boxes (`normalizedBbox`), category, highest-priority urgency, and safety tip.
   - **Tier 2 — Gemini 2.5 Flash Vision Fallback:** If the YOLO11 server is unreachable or weights aren't loaded, [`ComplaintTriageHelper.analyzePhotoWithGemini()`](app/src/main/java/com/kbgardens/ui/complaints/ComplaintTriageHelper.kt) decodes a software-backed Bitmap (`<= 1024 px` via `LivePhotoCapture.decodeBitmapForAi`) and calls Gemini 2.5 Flash (`Firebase.ai(backend = GenerativeBackend.googleAI())`) for structured JSON classification (`18s` timeout).
   - **Tier 3 — On-Device ML Kit OCR Fallback:** If both YOLO11 and Gemini Vision fail, [`ComplaintTriageHelper.analyzePhotoWithOnDeviceOcr()`](app/src/main/java/com/kbgardens/ui/complaints/ComplaintTriageHelper.kt) extracts any readable text via ML Kit and runs `fallbackTriage()`.
   - [`ComplaintVisionModels.kt`](app/src/main/java/com/kbgardens/ui/complaints/ComplaintVisionModels.kt) converts the analysis into `ComplaintTriageSuggestion`, auto-populating category/urgency unless manually overridden.
3. **Text-Based AI Triage (Gemini + On-Device Rules):**
   - As the resident types in [`ResidentComplaintsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/ResidentComplaintsScreen.kt), `ResidentComplaintsViewModel.onDescriptionChanged()` debounces 700 ms (or runs via `requestAiTriageNow()`) and calls [`ComplaintTriageHelper.suggestTriage(description)`](app/src/main/java/com/kbgardens/ui/complaints/ComplaintTriageHelper.kt) (Gemini 2.5 Flash with 8s timeout → English/Urdu keyword fallback `fallbackTriage()`).
4. **Submission, Photo Compression & Admin History Updates:**
   - [`ComplaintRepository.submitComplaint()`](app/src/main/java/com/kbgardens/data/repo/ComplaintRepository.java) compresses `photoUri` (`<= 240 KB` JPEG data URI) into `photoUrl` and writes [`Complaint.java`](app/src/main/java/com/kbgardens/data/model/Complaint.java) to `complaints/{complaintId}` (`status: "OPEN"`, initial `StatusHistoryEntry`, `urgency`, AI triage metadata).
   - [`AdminComplaintsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AdminComplaintsScreen.kt) + [`AdminComplaintsViewModel.kt`](app/src/main/java/com/kbgardens/ui/complaints/AdminComplaintsViewModel.kt) stream `listenToAllComplaints()` and call `ComplaintRepository.updateComplaintStatus()` using `FieldValue.arrayUnion(historyEntry)` to append to `statusHistory`.
   - Shared UI cards and timeline components live in [`ComplaintUiComponents.kt`](app/src/main/java/com/kbgardens/ui/screens/ComplaintUiComponents.kt) and [`ComplaintFormatters.kt`](app/src/main/java/com/kbgardens/ui/complaints/ComplaintFormatters.kt).
5. **Security Rules & Push Notifications:**
   - [`firestore.rules`](firestore.rules) restricts residents to creating `OPEN` complaints for their own `plotId` (`residentUid == request.auth.uid`) and only allows `isAdmin()` to update/delete complaints.
   - [`onComplaintUpdated`](functions/index.js) (and `onComplaintCreated` if configured) triggers FCM updates to residents/admins.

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
   - [`onAnnouncementCreated`](functions/index.js) broadcasts an FCM alert on channel `kb_gardens_announcements` to all active users when a new announcement is created.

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

### 15. Bilingual Gemini AI Assistant & Live Photo Vision Guide

**What it does:** Bilingual (English & Urdu) AI chat assistant & interactive resident guide powered by **Gemini 2.5 Flash** via Firebase AI Logic (protected by App Check). Supports **live camera photo capture & visual inspection** alongside text questions, grounded in real time on the signed-in resident's own bills, anomaly alerts, payment records, society payment accounts, complaints, announcements, society amenities, and FAQs (`society_faq.json` + optional Firestore `appConfig/societyFaq` override). Includes proactive priority guidance cards, contextual quick-starter prompts, tappable in-app navigation action buttons (`Pay Bill`, `View Bills`, `Track Complaints`, `Payment History`, `Open Map`, `Explore Invest`), an offline/timeout deterministic fallback engine, and strict privacy guardrails refusing other residents' data.

**Start-to-End Flow & Code Locations:**
1. **Live Context Grounding:** [`KbNavGraph.kt`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt) feeds `authenticatedResident`, `residentBillsState.allBills`, `residentPaymentsState.allPayments`, `residentPaymentsState.paymentSettings`, `residentComplaintsState.allComplaints`, `announcementsState.announcements`, and `preferences.language` into [`AiAssistantViewModel.updateGroundedContext()`](app/src/main/java/com/kbgardens/ui/ai/AiAssistantViewModel.kt).
2. **Live Camera Photo Attachment:** [`AiAssistantScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AiAssistantScreen.kt) uses `rememberLivePhotoCaptureLauncher()` ([`LivePhotoCapture.kt`](app/src/main/java/com/kbgardens/ui/common/LivePhotoCapture.kt)) so residents can attach a live photo to any chat message; `AiAssistantViewModel.sendMessage()` decodes a `<= 1024 px` software `Bitmap` via `LivePhotoCapture.decodeBitmapForAi()`.
3. **Proactive Guidance & Quick Prompts:** `KbAiAssistantService.buildProactiveGuidance()` and `buildContextualQuickPrompts()` surface top-4 prioritized cards (rejected payments needing resubmission, overdue/unpaid bills, >40% bill spikes, pending verifications, active complaint replies, urgent/pinned notices).
4. **FAQ Loading (Asset + Optional Firestore Override):** [`KbAiAssistantService.loadSocietyFaq()`](app/src/main/java/com/kbgardens/ui/ai/KbAiAssistantService.kt) reads [`app/src/main/assets/society_faq.json`](app/src/main/assets/society_faq.json) and checks `appConfig/societyFaq` in Firestore (2-second timeout; readable by signed-in users per `firestore.rules`).
5. **Privacy Guardrail:** Before calling Gemini, `KbAiAssistantService.isRequestingOtherResidentData()` inspects the query for cross-resident/other-plot keywords (English & Urdu) or private record queries targeting another plot/street number, returning `privacyRefusalMessage(urdu)` (`isPrivacyRefusal = true`) immediately without hitting the model.
6. **Multimodal Gemini Execution & Grounded Fallback:**
   - `buildSystemInstruction()` injects strict privacy/grounding rules, app navigation guide, and the resident's live data.
   - Calls `Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel("gemini-2.5-flash")` passing `content("user") { image(photoBitmap); text(effectiveQuery) }` (`25s` timeout with photo, `18s` text-only) and up to 8 turns of chat history.
   - If Gemini is offline, times out, or throws, `buildGroundedFallbackReply()` constructs an accurate English/Urdu answer directly from the resident's live data and FAQs (`usedFallback = true`).
   - `resolveGuidanceActions()` and `resolveFollowUpPrompts()` attach clickable navigation buttons handled in [`AiAssistantScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/AiAssistantScreen.kt).

---

### 16. Notification Center, Deep-Linking, FCM Push & Spark-Compatible Bill Reminders

**What it does:** Provides a full in-app **Notification Center** (`NotificationsScreen`) accessible from the Resident and Admin top bars (`NotificationBellTopAction` with live unread badge), category filters, per-category toggles, configurable bill due-date reminder lead days (`1–7` days), 6 Android notification channels, OS notification tap deep-linking into exact target screens, FCM push triggers on Blaze, AND client-side Firestore event monitoring + persisted Android `JobScheduler` reminders so notifications and bill due alerts also work seamlessly on the **free Firebase Spark plan**.

**Start-to-End Flow & Code Locations:**
1. **In-App Notification Center UI & Preferences:**
   - [`NotificationsScreen.kt`](app/src/main/java/com/kbgardens/ui/screens/NotificationsScreen.kt) displays the inbox filtered by `ALL`, `BILL`, `PAYMENT`, `COMPLAINT`, `ANNOUNCEMENT`, and `ADMIN_ALERT`, supports mark-read / mark-all-read / delete / clear, and provides a Settings sheet backed by [`KbNotificationPrefsStore.kt`](app/src/main/java/com/kbgardens/notifications/KbNotificationPrefsStore.kt) (per-category switches + 1–7 day due reminder lead window + OS permission shortcut).
2. **Dual-Engine Event Detection (Spark Live Monitors + Local Persistence):**
   - [`KbNavGraph.kt`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt) binds [`NotificationsViewModel.kt`](app/src/main/java/com/kbgardens/notifications/NotificationsViewModel.kt) to `authenticatedUser` and feeds live `bills`, `payments`, `complaints`, and `announcements` updates (`onResidentBillsUpdated`, `onResidentPaymentsUpdated`, `onResidentComplaintsUpdated`, `onAnnouncementsUpdated`); for admins, `NotificationsViewModel` attaches live listeners for pending payments, new `OPEN` complaints, and `NEW` listing inquiries.
   - [`KbNotificationEvaluator.kt`](app/src/main/java/com/kbgardens/notifications/KbNotificationEvaluator.kt) compares against initialized feed baselines (`seenIds` / `statusMap` in [`KbNotificationStore.kt`](app/src/main/java/com/kbgardens/notifications/KbNotificationStore.kt)) and deduplicates by deterministic `eventKey` (`notifiedKeys`), storing up to 100 inbox items per UID.
3. **Spark-Compatible Background Bill Reminder Job:**
   - For residents, `NotificationsViewModel` caches unpaid bill snapshots (`CachedBillReminderInfo` in `KbNotificationStore`) and schedules [`KbBillReminderScheduler`](app/src/main/java/com/kbgardens/notifications/KbBillReminderJobService.kt) (`JobScheduler` periodic job every 12 hours, persisted across reboots via `RECEIVE_BOOT_COMPLETED`).
   - [`KbBillReminderJobService.onStartJob()`](app/src/main/java/com/kbgardens/notifications/KbBillReminderJobService.kt) evaluates upcoming due dates (`diffDays in 0..leadDays`) and overdue bills (`diffDays < 0`), updates the inbox, and dispatches local OS notifications even when the app UI is closed.
4. **6 Android Channels, FCM Service & Deep-Linking:**
   - [`KbNotificationHelper.kt`](app/src/main/java/com/kbgardens/notifications/KbNotificationHelper.kt) registers 6 channels (`kb_gardens_alerts`, `kb_gardens_bills`, `kb_gardens_payments`, `kb_gardens_complaints`, `kb_gardens_announcements`, `kb_gardens_admin`), builds `PendingIntent`s with `EXTRA_TARGET_TYPE`/`EXTRA_TARGET_ID`, and parses both local extras and background FCM extras (`extractDeepLink()` via [`KbNotificationRouting`](app/src/main/java/com/kbgardens/notifications/KbNotificationModels.kt)).
   - [`MainActivity.kt`](app/src/main/java/com/kbgardens/MainActivity.kt) forwards `intent` / `onNewIntent` to `KbNavGraph`, which executes `navigateToNotificationTarget()` to open the exact bill, payment history, complaint, announcement, or inquiry screen.
   - [`KbFirebaseMessagingService.kt`](app/src/main/java/com/kbgardens/notifications/KbFirebaseMessagingService.kt) syncs refreshed FCM tokens (`onNewToken`) and routes foreground FCM messages into `KbNotificationStore` + `KbNotificationHelper`.
5. **Cloud Functions Push Triggers ([`functions/index.js`](functions/index.js)):**
   - `onAnnouncementCreated`, `onBillCreated`, `onComplaintUpdated`, `onPaymentCreated`, `onPaymentUpdated`, `onListingInquiryCreated`, and daily scheduled `sendDueBillReminders` (`every day 09:00 Asia/Karachi`) send multicast FCM batches (500/batch) to the corresponding Android channel and clean up invalid/unregistered `fcmToken`s.

---

## Complete File-by-File Code Map

### Root & Configuration
| File | Purpose |
| :--- | :--- |
| [`firebase.json`](firebase.json) | Maps Firestore rules (`firestore.rules`) and Cloud Functions source (`functions/`). |
| [`firestore.rules`](firestore.rules) | Strict role (`admin`/`resident`), `active != false`, and `plotId`-scoped Firestore rules for all collections. |
| [`storage.rules`](storage.rules) | Plot-scoped image upload rules (if Firebase Storage is enabled; app stores compressed base64 URIs in Firestore by default). |
| [`render.yaml`](render.yaml) | Render free-tier web service blueprint (`kb-gardens-payment-gateway`) for running `functions/server.js` (Stripe default + optional Redis). |
| [`gradle/libs.versions.toml`](gradle/libs.versions.toml) | Centralized Gradle version catalog (AGP 9.4.1, Kotlin 2.3.21, Compose BOM, Firebase BoM, Coil, Lottie, ML Kit, Custom Tabs). |

### Android App (`app/src/main/java/com/kbgardens/`)
| Layer / File | Purpose |
| :--- | :--- |
| [`KbGardensApplication.kt`](app/src/main/java/com/kbgardens/KbGardensApplication.kt) | Initializes Firebase & variant-specific App Check (`src/debug` vs `src/release` `AppCheckInstaller.kt`). |
| [`MainActivity.kt`](app/src/main/java/com/kbgardens/MainActivity.kt) | Single-activity Compose host, notification channel setup, notification & `kbgardens://payment-return` deep-link handling, edge-to-edge bar styling. |
| [`ui/navigation/KbNavGraph.kt`](app/src/main/java/com/kbgardens/ui/navigation/KbNavGraph.kt) | Navigation routes (`KbRoutes`), `KbGlidingNavBar` 5-tab bar with live badges, role routing, shared ViewModel wiring, notification permission & deep-link routing. |
| [`ui/common/LivePhotoCapture.kt`](app/src/main/java/com/kbgardens/ui/common/LivePhotoCapture.kt) | Live camera capture (`TakePicture` + `CAMERA` permission + `FileProvider` cache) and software-backed downscaled `Bitmap` decoder for AI Vision. |
| [`data/model/*`](app/src/main/java/com/kbgardens/data/model/) | Java Firestore POJOs: `User`, `Plot`, `Bill`, `Payment`, `PaymentAccountSettings`, `Complaint` (+ `StatusHistoryEntry`), `Announcement`, `Listing`, `ListingInquiry`. |
| [`data/repo/*`](app/src/main/java/com/kbgardens/data/repo/) | `AuthRepository`, `FirestoreRepository`, `FirestoreUserRestClient` (HTTP REST fallback), `ResidentRepository` (secondary `FirebaseApp` provisioning), `BillRepository`, `PaymentRepository` (manual TXs + gateway HTTP/Callable client), `ComplaintRepository`, `AnnouncementRepository`, `SocietyMapRepository`, `ListingRepository`, `ImageCompressionHelper` (`<= 240 KB` JPEG data URIs). |
| [`notifications/*`](app/src/main/java/com/kbgardens/notifications/) | `KbFirebaseMessagingService`, `KbNotificationHelper` (6 channels + deep links), `KbNotificationEvaluator`, `KbNotificationModels`, `KbNotificationPrefsStore`, `KbNotificationStore`, `KbBillReminderJobService` (`KbBillReminderScheduler`), `NotificationsViewModel`. |
| [`ui/auth/AuthViewModel.kt`](app/src/main/java/com/kbgardens/ui/auth/AuthViewModel.kt) | Session bootstrap, email/password validation, sign-in, password reset, plot seeding trigger, error mapping. |
| [`ui/admin/AdminResidentsViewModel.kt`](app/src/main/java/com/kbgardens/ui/admin/AdminResidentsViewModel.kt) | Resident search, form validation, create/edit/plot-reassign/toggle-active state. |
| [`ui/bills/*`](app/src/main/java/com/kbgardens/ui/bills/) | `ResidentBillsViewModel`, `AdminBillsViewModel`, `BillAnomalyDetector` (>40% 3-month rolling average), `BillFormatters`. |
| [`ui/payments/*`](app/src/main/java/com/kbgardens/ui/payments/) | `ResidentPaymentsViewModel` (including `onResumedFromGatewayCheckout()` auto-verify), `AdminPaymentsViewModel`, `AdminPaymentSettingsViewModel`, `ReceiptOcrHelper` (ML Kit), `PdfReceiptGenerator` (A4 `PdfDocument` + `MediaStore` + `FileProvider`), `PaymentFormatters`. |
| [`ui/complaints/*`](app/src/main/java/com/kbgardens/ui/complaints/) | `ResidentComplaintsViewModel`, `AdminComplaintsViewModel`, `ComplaintVisionClient` (YOLO11 FastAPI client), `ComplaintVisionModels`, `ComplaintTriageHelper` (Gemini text + Gemini Vision + ML Kit OCR + offline rules), `ComplaintFormatters`. |
| [`ui/announcements/AnnouncementsViewModel.kt`](app/src/main/java/com/kbgardens/ui/announcements/AnnouncementsViewModel.kt) | Live announcements feed, pinned/urgent sorting, create/delete actions. |
| [`ui/map/*`](app/src/main/java/com/kbgardens/ui/map/) | `SocietyMapViewModel` & `SocietyMapModels` (map bitmap decoding, filter modes, resident/admin plot listeners, sale status updates). |
| [`ui/invest/*`](app/src/main/java/com/kbgardens/ui/invest/) | `InvestViewModel` & `InvestmentRecommender` (listings CRUD, questionnaire scoring, inquiry workflows). |
| [`ui/ai/*`](app/src/main/java/com/kbgardens/ui/ai/) | `AiAssistantViewModel` & `KbAiAssistantService` (Gemini 2.5 Flash multimodal text + photo chat, FAQ + live context grounding, privacy guardrails, proactive tips, fallback engine). |
| [`ui/settings/*`](app/src/main/java/com/kbgardens/ui/settings/) | `AppPreferencesViewModel` (SharedPreferences) & `KbLocalization` (runtime EN/UR RTL + Light/Dark theme locals). |
| [`ui/theme/*`](app/src/main/java/com/kbgardens/ui/theme/) | `Theme.kt`, `Color.kt`, `Type.kt`, `Shape.kt`. |
| [`ui/screens/*`](app/src/main/java/com/kbgardens/ui/screens/) | All 21 Compose screens (`SplashScreen`, `LoginScreen`, `MissingProfileErrorScreen`, `ResidentHomeScreen`, `ResidentBillsScreen`, `BillDetailScreen`, `PayBillScreen`, `ResidentPaymentHistoryScreen`, `ResidentComplaintsScreen`, `AiAssistantScreen`, `SocietyMapScreen`, `InvestScreen`, `NotificationsScreen`, `AdminHomeScreen` spatial console, `AdminResidentsScreen`, `AdminResidentPaymentsScreen`, `AdminBillsScreen`, `AdminPaymentsScreen`, `AdminPaymentSettingsScreen`, `AdminComplaintsScreen`, `AdminAnnouncementsScreen`) + design/shared components (`KbMotionComponents`, `SpatialGlassComponents`, `BillUiComponents`, `ComplaintUiComponents`, `PaymentUiComponents`, `UiFeedbackComponents`). |

### Assets, Resources, Tests, Payment Server & ML Vision Backend
| File | Purpose |
| :--- | :--- |
| [`app/src/main/assets/*`](app/src/main/assets/) | `seed_plots.json` (44 plots `St#1`–`St#11`), `society_faq.json` (13 official FAQs), `society_map.png`, `society_map_markers.json` (7 amenities + 44 plot coordinates). |
| [`app/src/main/res/raw/payment_success.json`](app/src/main/res/raw/payment_success.json) | Lottie success animation played on manual submission & online payment confirmation. |
| [`app/src/test/java/com/kbgardens/*`](app/src/test/java/com/kbgardens/) | 12 JUnit unit test suites (`ModelTest`, `AuthValidationTest`, `AdminResidentsValidationTest`, `BillsLogicTest`, `PaymentsLogicTest`, `ComplaintsLogicTest`, `AnnouncementsLogicTest`, `NotificationsLogicTest`, `SocietyMapLogicTest`, `SeedPlotsAssetTest`, `AiAndSmartFeaturesTest`, `UxPreferencesAndInvestTest`). |
| [`functions/index.js`](functions/index.js) | Firebase Cloud Functions v2: `getAdminSetupStatus`, `initializeFirstAdmin`, `createPayment`, `paymentGatewayWebhook`, `verifyPaymentStatus`, `paymentReturn`, 6 Firestore FCM triggers, and daily `sendDueBillReminders`. |
| [`functions/server.js`](functions/server.js) | Standalone Spark-compatible Node.js HTTP server exposing `/health`, `/createPayment`, `/verifyPaymentStatus`, `/paymentGatewayWebhook`, `/paymentReturn`. |
| [`functions/paymentService.js`](functions/paymentService.js) | Shared transactional payment creation, Redis session/status caching, webhook settlement, `/paymentReturn` active reconciliation + `kbgardens://payment-return` deep-link HTML, receipt numbers. |
| [`functions/redisCache.js`](functions/redisCache.js) | `RedisCache` supporting Upstash REST, standard Redis RESP (`redis://`/`rediss://`), and in-memory TTL fallback. |
| [`functions/gateway/*`](functions/gateway/) | `PaymentGateway.js` interface, `index.js` factory, `StripeGateway.js` (default), `SafepayGateway.js`, `HmacHostedGateway.js`. |
| [`functions/test/*`](functions/test/) | Node `node:test` suites (`stripeGateway.test.js`, `safepayGateway.test.js`). |
| [`web/backend/*`](web/backend/) | FastAPI YOLO11n Complaint Vision server (`app/main.py`, `app/routes_vision.py`, `app/yolo_service.py`, `app/redis_cache.py`, `app/config.py`, `models/best.pt`, `models/class_complaint_mapping.json`, `models/model_metadata.json`, `tests/test_vision_api.py`, `requirements.txt`, `requirements-ml.txt`) + MongoDB/JWT scaffold (`app/db.py`, `app/security.py`, `seed_db.py`). |
| [`ml/yolo_complaints/*`](ml/yolo_complaints/README.md) | YOLO11n complaint defect training pipeline (`classes.txt`, `data.yaml`, `class_aliases.yaml`, `scripts/import_datasets.py`, `prepare_dataset.py`, `train_yolo.py`, `evaluate_yolo.py`, `package_for_colab.py`, `notebooks/KB_Gardens_YOLO11_Complaint_Training.ipynb`, `tests/test_dataset_pipeline.py`). |

---

## Local Setup & Bootstrap

1. **Prerequisites:** Android Studio (Ladybug+ / AGP 9.4+), JDK 17, Node.js 20 + Firebase CLI (for Cloud Functions & rules deployment), Python 3.10–3.12 (for optional local YOLO11 Vision API).
2. **Firebase Config:** Create a Firebase project, register Android package `com.kbgardens`, and place `google-services.json` at `app/google-services.json`.
3. **Society Map Asset:** Society master plan image lives at `app/src/main/assets/society_map.png`. Adjust normalized `(x, y)` coordinates (`0.0`–`1.0`) in `app/src/main/assets/society_map_markers.json` as needed.
4. **First Admin Bootstrap (Production):**
   Create the initial Admin account via **Firebase Console**:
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
6. **Optional Local YOLO11 Vision URL (Debug Builds):**
   In `local.properties`, set `YOLO_SERVER_URL=http://10.0.2.2:8000` (emulator default in `app/build.gradle.kts`) or your LAN/HTTPS FastAPI URL; or configure it live in the Submit Complaint photo dialog.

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
- **Payment Server / Gateway Unit Tests:**
  ```bash
  cd functions && npm test
  ```
- **YOLO11 Vision Backend & Dataset Pipeline Tests:**
  ```bash
  cd web/backend && pytest tests/test_vision_api.py
  cd ml/yolo_complaints && pytest tests/test_dataset_pipeline.py
  ```
- For Play Store release distribution, configure `signingConfigs` in [`app/build.gradle.kts`](app/build.gradle.kts) (or Android Studio **Build → Generate Signed App Bundle / APK**) and register upload/Play App Signing SHA-256 fingerprints in Firebase Project Settings & App Check.

---

## Payment Gateway & YOLO11 Vision Deployment (Spark Free Plan or Blaze)

### Option A — Free Firebase Spark Plan (No Blaze Upgrade Required)
Use the standalone Node.js payment server ([`functions/server.js`](functions/server.js)) with Firebase Auth + Firestore on the **free Spark plan** and host it on any free Node.js platform (Render via [`render.yaml`](render.yaml), Railway, Koyeb, Fly.io) or locally via `cloudflared`/`ngrok`:
1. Generate a **Firebase Service Account JSON** in **Firebase Console → Project Settings → Service Accounts → Generate new private key**.
2. Set environment variables on your Node host (see [`functions/.env.example`](functions/.env.example)):
   - `PAYMENT_GATEWAY_PROVIDER=STRIPE` (or `SAFEPAY`)
   - `PAYMENT_GATEWAY_ENV=test` (switch to `live` when ready; or `sandbox`/`production` for Safepay)
   - `PAYMENT_GATEWAY_SECRET_KEY=sk_test_...` (Stripe secret key; or Safepay secret key)
   - `PAYMENT_GATEWAY_WEBHOOK_SECRET=whsec_...` (Stripe webhook signing secret)
   - `PAYMENT_GATEWAY_API_KEY` (optional Stripe publishable key; required Safepay API key if using `SAFEPAY`)
   - `FIREBASE_SERVICE_ACCOUNT_JSON` (raw or base64-encoded service account JSON)
   - `PUBLIC_BASE_URL` (your deployed HTTPS URL, e.g. `https://kb-gardens-pay.onrender.com`)
   - Optional Redis cache: `UPSTASH_REDIS_REST_URL` + `UPSTASH_REDIS_REST_TOKEN` or `REDIS_URL`
3. Start the server (`cd functions && npm install && npm start`), register `<PUBLIC_BASE_URL>/paymentGatewayWebhook` in your Stripe (or Safepay) Dashboard, and paste `<PUBLIC_BASE_URL>` into **Admin → Payment Account Settings → Gateway Server URL**.

### Option B — Firebase Cloud Functions (Blaze Plan)
1. **Install & Configure Gateway Secrets:**
   ```bash
   cd functions
   npm install
   npm test
   cd ..

   firebase login
   firebase use <your-project-id>

   firebase functions:secrets:set PAYMENT_GATEWAY_API_KEY
   firebase functions:secrets:set PAYMENT_GATEWAY_SECRET_KEY
   firebase functions:secrets:set PAYMENT_GATEWAY_WEBHOOK_SECRET
   ```
   Register `https://<region>-<project-id>.cloudfunctions.net/paymentGatewayWebhook` in your Stripe/Safepay Dashboard.
2. **Deploy Security Rules, Functions, and Scheduled Jobs:**
   ```bash
   firebase deploy --only firestore:rules,functions
   ```

### Option C — YOLO11n Complaint Vision FastAPI Server (`web/backend/`)
```bash
cd web/backend
pip install -r requirements.txt -r requirements-ml.txt
uvicorn app.main:app --host 0.0.0.0 --port 8000
```
Verify `GET /health` reports `"modelLoaded": true` (using [`web/backend/models/best.pt`](web/backend/models/best.pt)). If omitted or offline, the Android app automatically falls back to Gemini 2.5 Flash Vision and on-device ML Kit OCR.

---

## Verification Checklists

### Security Rules ([`firestore.rules`](firestore.rules))
- Unauthenticated users cannot read/write `users`, `plots`, `bills`, `payments`, `complaints`, `announcements`, `listings`, or `listingInquiries`.
- Residents can read/create only their own `plotId`-scoped bills (`UNPAID -> PENDING` on `status` field only), payments (`PENDING`), complaints (`OPEN`), and `NEW` listing inquiries; `active == false` blocks resident access.
- Receipt and complaint images are downscaled and JPEG-compressed (`<= 240 KB` raw JPEG) into `data:image/jpeg;base64,...` strings stored directly in Cloud Firestore (no Firebase Storage bucket required).

### Role Acceptance Checklist (Test on Connected Device / Emulator)
- **Admin:** Sign in -> explore Spatial Admin Dashboard map layers & analytics -> verify `plots` seeded -> create/edit/deactivate resident -> create single & bulk bills (confirm >40% anomaly warning on single form) -> configure payment settings -> approve & reject pending receipts -> update complaint status (`OPEN` -> `IN_PROGRESS` -> `RESOLVED`) and verify AI triage suggestion badge -> publish announcement -> mark map plot `AVAILABLE_FOR_SALE` -> create listing & respond to inquiry -> verify Notification Center alerts & deep links.
- **Resident:** Sign in -> toggle EN/UR (RTL) and Dark mode -> inspect dashboard billing totals, anomaly banner, and announcements -> pay bill via Manual Receipt with ML Kit OCR pre-fill + Lottie confirmation -> test Online Stripe Checkout Custom Tab + `kbgardens://payment-return` / `ON_RESUME` auto-verify + webhook settlement -> download/share PDF receipt -> submit complaint with live camera / gallery photo & verify 3-tier Vision AI triage (YOLO11 -> Gemini Vision -> OCR) -> pan/zoom map, open amenity bottom sheets, view for-sale plots -> run Investment questionnaire & send inquiry -> ask AI Assistant (text + live camera photo) in English and Urdu, and verify refusal for other residents' bills/plots -> configure Notification Center channels & lead days.
