# KB Gardens — Smart Housing Society Android App

Native Android application for **KB Gardens (Khuda Bakhsh Housing Project)** near DHA Phase 6, Islamabad, built with Jetpack Compose (Material 3), Kotlin ViewModels, Java Firebase repositories, Cloud Functions (Node.js 20), ML Kit, and Gemini via Firebase AI Logic.

---

## Architecture Overview

- **Package:** `com.kbgardens` | **Min SDK:** 26 | **Compile / Target SDK:** 37 | **Java:** 17
- **Single-Activity Compose UI:** `MainActivity` (`enableEdgeToEdge`, runtime English/Urdu RTL + Light/Dark theme via `ProvideKbLocalizationAndTheme`) hosting `KbNavGraph` with a 5-tab bottom navigation bar (`Home`, `Bills`, `Complaints`, `Map`, `Invest`).
- **Presentation & Business Logic (Kotlin):**
  - `ui/auth`, `ui/admin`, `ui/bills`, `ui/payments`, `ui/complaints`, `ui/announcements`, `ui/map`, `ui/invest`, `ui/ai`, `ui/settings`: `AndroidViewModel` / `ViewModel` state flows + pure-Kotlin unit-tested engines (`BillAnomalyDetector`, `ReceiptOcrHelper`, `ComplaintTriageHelper`, `KbAiAssistantService`, `InvestmentRecommender`).
- **Data Layer (Java):**
  - `data/model/`: Firestore POJOs (`User`, `Plot`, `Bill`, `Payment`, `PaymentAccountSettings`, `Complaint`, `Announcement`, `Listing`, `ListingInquiry`).
  - `data/repo/`: Cloud Firestore, Auth, and Cloud Functions repositories (`AuthRepository`, `FirestoreRepository`, `ResidentRepository`, `BillRepository`, `PaymentRepository`, `ComplaintRepository`, `AnnouncementRepository`, `SocietyMapRepository`, `ListingRepository`, `ImageCompressionHelper` for Firestore-sized JPEG data URIs).
- **Notifications (`notifications/`):**
  - `KbFirebaseMessagingService` and `KbNotificationHelper` for channel setup (`kb_gardens_alerts`) and `users/{uid}.fcmToken` sync.
- **App Check Variant Split:**
  - `src/debug/java/com/kbgardens/AppCheckInstaller.kt` installs `DebugAppCheckProviderFactory` (with `debugImplementation` only).
  - `src/release/java/com/kbgardens/AppCheckInstaller.kt` installs `PlayIntegrityAppCheckProviderFactory`.
- **Cloud Functions (`functions/`):**
  - `functions/index.js` + swappable gateway abstraction in `functions/gateway/PaymentGateway.js` and `functions/gateway/HmacHostedGateway.js`.
- **Assets (`app/src/main/assets/`):**
  - `seed_plots.json` (`St#1`–`St#11` plots, `25x50 ft`)
  - `society_map_markers.json` (JSON marker coordinates for amenities & plot overlays over `society_map.png`)
  - `society_faq.json` (grounded FAQ document for the AI assistant)

---

## Features

### Resident Portal
- **Dashboard (`ResidentHomeScreen`):** Live billing totals (Total Due, Overdue count, Next Due Date, Pending verification), bill anomaly alerts, upcoming/overdue bill cards, active complaint count, official announcements feed, Urdu/English RTL toggle, Light/Dark theme toggle, pull-to-refresh, shimmer placeholders, and AI Assistant shortcut.
- **Bills & Receipts (`ResidentBillsScreen`, `BillDetailScreen`, `PayBillScreen`, `ResidentPaymentHistoryScreen`):**
  - `Unpaid` / `Pending` / `Paid` tabs with swipe gestures and >40% 3-month rolling average anomaly alerts (`BillAnomalyDetector`).
  - **Pay Online:** Calls `createPayment` Cloud Function, opens checkout URL in a Chrome Custom Tab, and listens to `payments/{paymentId}` in real time for webhook confirmation (`PAID`).
  - **Manual Receipt Payment:** Displays admin-configured Bank / Raast / Mobile Wallet details with copy buttons, compresses & uploads receipt photos, pre-fills Transaction ID & PKR Amount using on-device ML Kit OCR (`ReceiptOcrHelper`), plays Lottie success animation on submission, and supports A4 PDF receipt generation/download/share (`PdfReceiptGenerator`) once settled.
- **Complaints (`ResidentComplaintsScreen`):** Submit complaints (`OPEN`) with optional compressed photos, category, urgency (`LOW`/`MEDIUM`/`HIGH`/`URGENT`), live Gemini/on-device AI triage suggestions (`ComplaintTriageHelper`), and `statusHistory` timeline view.
- **Interactive Society Map (`SocietyMapScreen`):** Pinch-zoom & pan society master plan with filter chips, tappable amenity markers (`Masjid`, `School`, `Dispensary`, `Gym`, `Library`, `Commercial Parking`, `Main Gate`) opening detail bottom sheets, and highlighted `AVAILABLE_FOR_SALE` plots.
- **Investment Plan (`InvestScreen`):** Budget/goal (`LIVE` / `RENT` / `RESALE`) / timeline questionnaire, plain-Kotlin ranking & plain-language explanations (`InvestmentRecommender`), admin-only pricing/installment terms (no projected/invented returns), visible **Not Financial Advice** notice, and direct inquiry submission.
- **Gemini AI Assistant (`AiAssistantScreen`):** Bilingual Urdu/English chat grounded on the signed-in resident's own plot bills, complaints, and `society_faq.json`, protected by Firebase App Check and strict privacy guardrails refusing other residents' data.

### Administration Portal
- **Residents & Plot Assignments (`AdminResidentsScreen`, `AdminResidentPaymentsScreen`):** Search residents, provision new resident Auth accounts + Firestore profiles via a secondary `FirebaseApp` instance (keeps admin signed in), assign plots across `St#1`–`St#11`, edit profiles, deactivate accounts, and view per-resident payment history.
- **Utility Billing (`AdminBillsScreen`):** Create single bills (with real-time >40% anomaly warnings), bulk create bills across all streets or a chosen street, filter by status/type/street, and swipe to edit/delete.
- **Payment Verification & Settings (`AdminPaymentsScreen`, `AdminPaymentSettingsScreen`):** Configure society Bank / Raast / Wallet accounts, inspect uploaded receipt images in the pending queue, and atomically approve (`PAID` + PDF receipt number) or reject (`UNPAID` + reason).
- **Complaints & Notices (`AdminComplaintsScreen`, `AdminAnnouncementsScreen`):** View AI triage category/urgency suggestions on cards and detail dialogs, transition complaints (`OPEN` → `IN_PROGRESS` → `RESOLVED`) with remarks, and publish `NORMAL`/`IMPORTANT`/`URGENT` society announcements.
- **Map & Investment Management:** Toggle plots as `AVAILABLE_FOR_SALE` on the map, manage Residential/Commercial listings, and review resident listing inquiries.

---

## Local Setup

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
  Release builds enable `isMinifyEnabled = true` and `isShrinkResources = true` using `app/proguard-rules.pro` (preserving Firestore POJOs in `com.kbgardens.data.model.**`, Firebase AI Logic, ML Kit, Coil, Lottie, and stripping `android.util.Log` calls):
  ```bash
  ./gradlew assembleRelease testDebugUnitTest
  ```
- For Play Store release distribution, configure your `signingConfigs` keystore in `app/build.gradle.kts` (or Android Studio **Build → Generate Signed App Bundle / APK**) and register the upload/Play App Signing SHA-256 fingerprints in Firebase Project Settings & App Check.

---

## Payment Gateway Deployment (Free Spark Plan or Blaze)

### Option A — Free Firebase Spark Plan (No Blaze Upgrade Required)
Use the standalone Safepay server ([`functions/server.js`](functions/server.js)) with Firebase Auth + Firestore on the **free Spark plan** and host it on any free Node.js platform (Render, Railway, Koyeb, Fly.io) or locally via `cloudflared`/`ngrok`:
1. Generate a **Firebase Service Account JSON** in **Firebase Console → Project Settings → Service Accounts → Generate new private key**.
2. Set environment variables on your Node host (see [`functions/.env.example`](functions/.env.example)):
   - `PAYMENT_GATEWAY_PROVIDER=SAFEPAY`
   - `PAYMENT_GATEWAY_ENV=sandbox` (switch to `production` when live)
   - `PAYMENT_GATEWAY_API_KEY`, `PAYMENT_GATEWAY_SECRET_KEY`, `PAYMENT_GATEWAY_WEBHOOK_SECRET` (from Safepay Dashboard)
   - `FIREBASE_SERVICE_ACCOUNT_JSON` (raw or base64-encoded service account JSON)
   - `PUBLIC_BASE_URL` (your deployed HTTPS URL, e.g. `https://kb-gardens-pay.onrender.com`)
3. Start the server (`cd functions && npm install && npm start`), register `<PUBLIC_BASE_URL>/paymentGatewayWebhook` in your Safepay Dashboard, and paste `<PUBLIC_BASE_URL>` into **Admin → Payment Account Settings → Safepay Gateway Server URL**.

### Option B — Firebase Cloud Functions (Blaze Plan)
1. **Install & Configure Safepay Gateway Secrets:**
   The online payment gateway (`functions/gateway/SafepayGateway.js`, defaulting to `PAYMENT_GATEWAY_PROVIDER=SAFEPAY` and `PAYMENT_GATEWAY_ENV=sandbox`) reads credentials from Firebase Secret Manager (`HmacHostedGateway` remains available if `PAYMENT_GATEWAY_PROVIDER=HOSTED_GATEWAY`):
   ```bash
   cd functions
   npm install
   npm test
   cd ..

   firebase login
   firebase use <your-project-id>

   # From your Safepay Merchant Dashboard (Sandbox or Production):
   firebase functions:secrets:set PAYMENT_GATEWAY_API_KEY       # Safepay public/merchant API key (sec_...)
   firebase functions:secrets:set PAYMENT_GATEWAY_SECRET_KEY    # Safepay merchant secret (X-SFPY-MERCHANT-SECRET)
   firebase functions:secrets:set PAYMENT_GATEWAY_WEBHOOK_SECRET # Safepay webhook signing secret (X-SFPY-SIGNATURE)
   ```
   To switch from Safepay **Sandbox** to **Production**, set `PAYMENT_GATEWAY_ENV=production` in `functions/.env` (or during `firebase deploy`), and register your deployed webhook URL in your Safepay Dashboard:
   `https://<region>-<project-id>.cloudfunctions.net/paymentGatewayWebhook`
2. **Deploy Security Rules, Functions, and Scheduled Jobs:**
   > **Note:** Deploying Cloud Functions (`createPayment`, `verifyPaymentStatus`, `paymentGatewayWebhook`, `paymentReturn`, FCM triggers, and `sendDueBillReminders` scheduled daily at `09:00 Asia/Karachi`) requires the Firebase **Blaze** billing plan.
   ```bash
   firebase deploy --only firestore:rules,functions
   ```

---

## Verification Checklists

### Security Rules (`firestore.rules`)
- Unauthenticated users cannot read/write `users`, `plots`, `bills`, `payments`, `complaints`, `announcements`, `listings`, or `listingInquiries`.
- Residents can read/create only their own `plotId`-scoped bills (`UNPAID -> PENDING` on `status` field only), payments (`PENDING`), complaints (`OPEN`), and `NEW` listing inquiries; `active == false` blocks resident access.
- Receipt and complaint images are downscaled and JPEG-compressed (`<= 240 KB` raw JPEG) into `data:image/jpeg;base64,...` strings stored directly in Cloud Firestore (no Firebase Storage bucket required).

### Role Acceptance Checklist (Test on Connected Device / Emulator)
- **Admin:** Sign in -> verify `plots` seeded -> create/edit/deactivate resident -> create single & bulk bills (confirm >40% anomaly warning on single form) -> configure payment settings -> approve & reject pending receipts -> update complaint status (`OPEN` -> `IN_PROGRESS` -> `RESOLVED`) and verify AI triage suggestion badge -> publish announcement -> mark map plot `AVAILABLE_FOR_SALE` -> create listing & respond to inquiry.
- **Resident:** Sign in -> toggle EN/UR (RTL) and Dark mode -> inspect dashboard billing totals, anomaly banner, and announcements -> pay bill via Manual Receipt with ML Kit OCR pre-fill + Lottie confirmation -> test Online Gateway Custom Tab + webhook update -> download/share PDF receipt -> submit complaint and confirm AI triage suggestion -> pan/zoom map, open amenity bottom sheets, view for-sale plots -> run Investment questionnaire & send inquiry -> ask AI Assistant in English and Urdu, and verify refusal for other residents' bills/plots.
