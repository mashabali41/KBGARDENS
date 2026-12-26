package com.kbgardens.data.repo;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.functions.FirebaseFunctions;
import com.google.firebase.functions.HttpsCallableResult;
import com.kbgardens.data.model.Bill;
import com.kbgardens.data.model.Payment;
import com.kbgardens.data.model.PaymentAccountSettings;
import com.kbgardens.data.model.User;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Java repository managing society payment account settings, manual resident
 * payment submissions with compressed receipt images stored in Cloud Firestore,
 * live payment queues/history, and atomic Admin approval/rejection transactions.
 */
public class PaymentRepository {

    public interface PaymentSettingsListener {
        void onSettingsUpdated(@NonNull PaymentAccountSettings settings);

        void onError(@NonNull Exception exception);
    }

    public interface PaymentsListener {
        void onPaymentsUpdated(@NonNull List<Payment> payments);

        void onError(@NonNull Exception exception);
    }

    public interface SinglePaymentListener {
        void onPaymentUpdated(@Nullable Payment payment);

        void onError(@NonNull Exception exception);
    }

    public static final class GatewayCheckoutSession {
        @NonNull
        public final String paymentId;
        @NonNull
        public final String checkoutUrl;
        @Nullable
        public final String gatewayProvider;
        @Nullable
        public final String referenceNumber;
        public final boolean cachedSession;

        public GatewayCheckoutSession(
                @NonNull String paymentId,
                @NonNull String checkoutUrl,
                @Nullable String gatewayProvider,
                @Nullable String referenceNumber
        ) {
            this(paymentId, checkoutUrl, gatewayProvider, referenceNumber, false);
        }

        public GatewayCheckoutSession(
                @NonNull String paymentId,
                @NonNull String checkoutUrl,
                @Nullable String gatewayProvider,
                @Nullable String referenceNumber,
                boolean cachedSession
        ) {
            this.paymentId = paymentId;
            this.checkoutUrl = checkoutUrl;
            this.gatewayProvider = gatewayProvider;
            this.referenceNumber = referenceNumber;
            this.cachedSession = cachedSession;
        }
    }

    public static final class GatewayPaymentStatusResult {
        @NonNull
        public final String paymentId;
        @NonNull
        public final String status;
        @Nullable
        public final String receiptNumber;
        @Nullable
        public final String gatewayTransactionId;
        public final boolean cached;

        public GatewayPaymentStatusResult(
                @NonNull String paymentId,
                @NonNull String status,
                @Nullable String receiptNumber,
                @Nullable String gatewayTransactionId
        ) {
            this(paymentId, status, receiptNumber, gatewayTransactionId, false);
        }

        public GatewayPaymentStatusResult(
                @NonNull String paymentId,
                @NonNull String status,
                @Nullable String receiptNumber,
                @Nullable String gatewayTransactionId,
                boolean cached
        ) {
            this.paymentId = paymentId;
            this.status = status;
            this.receiptNumber = receiptNumber;
            this.gatewayTransactionId = gatewayTransactionId;
            this.cached = cached;
        }
    }

    private static final String FN_CREATE_PAYMENT = "createPayment";
    private static final String FN_VERIFY_PAYMENT_STATUS = "verifyPaymentStatus";

    private final ExecutorService imageExecutor = Executors.newSingleThreadExecutor();

    @Nullable
    private FirebaseFirestore firestore;
    @Nullable
    private FirebaseFunctions functions;

    public PaymentRepository() {
        this.firestore = null;
        this.functions = null;
    }

    public PaymentRepository(@NonNull FirebaseFirestore firestore) {
        this.firestore = firestore;
        this.functions = null;
    }

    public PaymentRepository(
            @NonNull FirebaseFirestore firestore,
            @NonNull FirebaseFunctions functions
    ) {
        this.firestore = firestore;
        this.functions = functions;
    }

    @NonNull
    private FirebaseFirestore getDb() {
        if (firestore == null) {
            firestore = FirebaseFirestore.getInstance();
        }
        return firestore;
    }

    @NonNull
    private FirebaseFunctions getFunctions() {
        if (functions == null) {
            functions = FirebaseFunctions.getInstance();
        }
        return functions;
    }

    @NonNull
    private DocumentReference paymentSettingsRef() {
        return getDb().collection(FirestoreRepository.COLLECTION_APP_CONFIG)
                .document(FirestoreRepository.DOC_PAYMENT_SETTINGS);
    }

    /**
     * Subscribes to live updates on {@code appConfig/paymentSettings}.
     */
    @NonNull
    public ListenerRegistration listenToPaymentSettings(@NonNull PaymentSettingsListener listener) {
        return paymentSettingsRef().addSnapshotListener((snapshot, error) -> {
            if (error != null) {
                listener.onError(error);
                return;
            }
            PaymentAccountSettings settings = snapshot != null && snapshot.exists()
                    ? snapshot.toObject(PaymentAccountSettings.class)
                    : new PaymentAccountSettings();
            listener.onSettingsUpdated(settings != null ? settings : new PaymentAccountSettings());
        });
    }

    /**
     * Persists Admin-configured bank, Raast, and mobile-wallet payment details.
     */
    @NonNull
    public Task<Void> savePaymentSettings(
            @NonNull PaymentAccountSettings settings,
            @NonNull User adminUser
    ) {
        PaymentAccountSettings sanitized = new PaymentAccountSettings(
                trimOrEmpty(settings.getBankName()),
                trimOrEmpty(settings.getBankAccountTitle()),
                trimOrEmpty(settings.getBankAccountNumber()),
                trimOrEmpty(settings.getBankIban()),
                trimOrEmpty(settings.getRaastId()),
                trimOrEmpty(settings.getRaastTitle()),
                trimOrEmpty(settings.getWalletProvider()),
                trimOrEmpty(settings.getWalletAccountTitle()),
                trimOrEmpty(settings.getWalletNumber()),
                trimOrEmpty(settings.getPaymentInstructions()),
                System.currentTimeMillis(),
                adminUser.getUid()
        );
        sanitized.setGatewayServerUrl(normalizeBaseUrl(settings.getGatewayServerUrl()));
        return paymentSettingsRef().set(sanitized);
    }

    /**
     * Subscribes to live updates for all payment submissions (Admin queue & history).
     */
    @NonNull
    public ListenerRegistration listenToAllPayments(@NonNull PaymentsListener listener) {
        return getDb().collection(FirestoreRepository.COLLECTION_PAYMENTS)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }
                    List<Payment> list = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            Payment payment = doc.toObject(Payment.class);
                            if (payment != null) {
                                payment.setId(doc.getId());
                                list.add(payment);
                            }
                        }
                    }
                    sortNewestFirst(list);
                    listener.onPaymentsUpdated(list);
                });
    }

    /**
     * Invokes the {@code createPayment} Cloud Function to create a PENDING gateway
     * payment document and obtain the hosted gateway checkout URL.
     */
    @NonNull
    public Task<GatewayCheckoutSession> createGatewayPayment(@NonNull String billId) {
        return createGatewayPayment(billId, null);
    }

    /**
     * Initiates a Safepay checkout session either via the configured standalone Spark-compatible
     * gateway server URL (when set) or via the {@code createPayment} Firebase Cloud Function.
     */
    @NonNull
    public Task<GatewayCheckoutSession> createGatewayPayment(
            @NonNull String billId,
            @Nullable String gatewayServerUrl
    ) {
        String normalizedBase = normalizeBaseUrl(gatewayServerUrl);
        if (!normalizedBase.isEmpty()) {
            JSONObject body = new JSONObject();
            try {
                body.put("billId", billId);
            } catch (Exception e) {
                return Tasks.forException(e);
            }
            return postAuthenticatedGatewayJson(normalizedBase, "/createPayment", body)
                    .continueWith(task -> {
                        if (!task.isSuccessful()) {
                            Exception ex = task.getException();
                            throw ex != null ? ex : new IllegalStateException("Unable to start online payment.");
                        }
                        JSONObject json = task.getResult();
                        return parseCheckoutSession(
                                json.optString("paymentId", ""),
                                json.optString("checkoutUrl", ""),
                                optNullableString(json, "gatewayProvider"),
                                optNullableString(json, "referenceNumber"),
                                json.optBoolean("cachedSession", false)
                        );
                    });
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("billId", billId);

        return getFunctions()
                .getHttpsCallable(FN_CREATE_PAYMENT)
                .call(payload)
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception ex = task.getException();
                        throw ex != null ? ex : new IllegalStateException("Unable to start online payment.");
                    }
                    HttpsCallableResult result = task.getResult();
                    Object rawData = result != null ? result.getData() : null;
                    if (!(rawData instanceof Map<?, ?>)) {
                        throw new IllegalStateException("Unexpected response from payment gateway function.");
                    }
                    Map<?, ?> map = (Map<?, ?>) rawData;
                    String paymentId = map.get("paymentId") != null ? String.valueOf(map.get("paymentId")).trim() : "";
                    String checkoutUrl = map.get("checkoutUrl") != null ? String.valueOf(map.get("checkoutUrl")).trim() : "";
                    String provider = map.get("gatewayProvider") != null ? String.valueOf(map.get("gatewayProvider")) : null;
                    String reference = map.get("referenceNumber") != null ? String.valueOf(map.get("referenceNumber")) : null;

                    return parseCheckoutSession(paymentId, checkoutUrl, provider, reference);
                });
    }

    @NonNull
    public Task<GatewayPaymentStatusResult> verifyGatewayPaymentStatus(@NonNull String paymentId) {
        return verifyGatewayPaymentStatus(paymentId, null);
    }

    /**
     * Reconciles an active gateway payment directly with Safepay either via the standalone
     * gateway server URL (when set) or via the {@code verifyPaymentStatus} Cloud Function.
     */
    @NonNull
    public Task<GatewayPaymentStatusResult> verifyGatewayPaymentStatus(
            @NonNull String paymentId,
            @Nullable String gatewayServerUrl
    ) {
        String normalizedBase = normalizeBaseUrl(gatewayServerUrl);
        if (!normalizedBase.isEmpty()) {
            JSONObject body = new JSONObject();
            try {
                body.put("paymentId", paymentId);
            } catch (Exception e) {
                return Tasks.forException(e);
            }
            return postAuthenticatedGatewayJson(normalizedBase, "/verifyPaymentStatus", body)
                    .continueWith(task -> {
                        if (!task.isSuccessful()) {
                            Exception ex = task.getException();
                            throw ex != null ? ex : new IllegalStateException("Unable to verify payment status.");
                        }
                        JSONObject json = task.getResult();
                        return new GatewayPaymentStatusResult(
                                json.optString("paymentId", paymentId).trim(),
                                json.optString("status", Payment.STATUS_PENDING).trim(),
                                optNullableString(json, "receiptNumber"),
                                optNullableString(json, "gatewayTransactionId"),
                                json.optBoolean("cached", false)
                        );
                    });
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("paymentId", paymentId);

        return getFunctions()
                .getHttpsCallable(FN_VERIFY_PAYMENT_STATUS)
                .call(payload)
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception ex = task.getException();
                        throw ex != null ? ex : new IllegalStateException("Unable to verify payment status.");
                    }
                    HttpsCallableResult result = task.getResult();
                    Object rawData = result != null ? result.getData() : null;
                    if (!(rawData instanceof Map<?, ?>)) {
                        throw new IllegalStateException("Unexpected response from payment status check.");
                    }
                    Map<?, ?> map = (Map<?, ?>) rawData;
                    String resolvedId = map.get("paymentId") != null
                            ? String.valueOf(map.get("paymentId")).trim()
                            : paymentId;
                    String status = map.get("status") != null
                            ? String.valueOf(map.get("status")).trim()
                            : Payment.STATUS_PENDING;
                    String receiptNo = map.get("receiptNumber") != null
                            ? String.valueOf(map.get("receiptNumber")).trim()
                            : null;
                    String gwTxId = map.get("gatewayTransactionId") != null
                            ? String.valueOf(map.get("gatewayTransactionId")).trim()
                            : null;
                    return new GatewayPaymentStatusResult(resolvedId, status, receiptNo, gwTxId);
                });
    }

    @NonNull
    private static GatewayCheckoutSession parseCheckoutSession(
            @NonNull String paymentId,
            @NonNull String checkoutUrl,
            @Nullable String provider,
            @Nullable String reference,
            boolean cachedSession
    ) {
        String cleanPaymentId = paymentId.trim();
        String cleanCheckoutUrl = checkoutUrl.trim();
        if (cleanPaymentId.isEmpty() || cleanCheckoutUrl.isEmpty()) {
            throw new IllegalStateException("Payment gateway did not return a checkout URL.");
        }
        return new GatewayCheckoutSession(cleanPaymentId, cleanCheckoutUrl, provider, reference, cachedSession);
    }

    @NonNull
    private static GatewayCheckoutSession parseCheckoutSession(
            @NonNull String paymentId,
            @NonNull String checkoutUrl,
            @Nullable String provider,
            @Nullable String reference
    ) {
        return parseCheckoutSession(paymentId, checkoutUrl, provider, reference, false);
    }

    @NonNull
    private Task<JSONObject> postAuthenticatedGatewayJson(
            @NonNull String baseUrl,
            @NonNull String endpointPath,
            @NonNull JSONObject payload
    ) {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null) {
            return Tasks.forException(new IllegalStateException("Sign in to pay a bill online."));
        }

        return currentUser.getIdToken(false).continueWithTask(tokenTask -> {
            if (!tokenTask.isSuccessful() || tokenTask.getResult() == null) {
                Exception ex = tokenTask.getException();
                return Tasks.forException(ex != null ? ex : new IllegalStateException("Authentication token unavailable."));
            }
            String idToken = tokenTask.getResult().getToken();
            if (idToken == null || idToken.trim().isEmpty()) {
                return Tasks.forException(new IllegalStateException("Authentication token is empty."));
            }
            return Tasks.call(imageExecutor, () -> executeAuthenticatedPost(
                    baseUrl + endpointPath,
                    idToken,
                    payload.toString()
            ));
        });
    }

    @NonNull
    private static JSONObject executeAuthenticatedPost(
            @NonNull String targetUrl,
            @NonNull String idToken,
            @NonNull String bodyJson
    ) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(targetUrl).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(30_000);
            conn.setReadTimeout(60_000);
            conn.setInstanceFollowRedirects(true);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + idToken);

            byte[] outBytes = bodyJson.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(outBytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(outBytes);
            }

            int status = conn.getResponseCode();
            InputStream stream = status >= 200 && status < 300 ? conn.getInputStream() : conn.getErrorStream();
            String responseText = readStream(stream).trim();
            JSONObject json = tryParseJsonObject(responseText);
            if (status < 200 || status >= 300) {
                String jsonError = json != null ? json.optString("error", "").trim() : "";
                if (!jsonError.isEmpty()) {
                    throw new IllegalStateException(jsonError);
                }
                String snippet = responseText.replaceAll("\\s+", " ").trim();
                if (snippet.length() > 100) {
                    snippet = snippet.substring(0, 100) + "...";
                }
                if (status == 404) {
                    throw new IllegalStateException(
                            "Gateway endpoint not found (HTTP 404). Check your Safepay Gateway Server URL in Admin → Payment Account Settings (use base URL without /health)."
                    );
                }
                String detail = snippet.isEmpty() ? "" : ": " + snippet;
                throw new IllegalStateException("Gateway server returned HTTP " + status + detail);
            }
            if (json == null) {
                throw new IllegalStateException(
                        "Unexpected response from gateway server (HTTP " + status + "). Verify your Safepay Gateway Server URL."
                );
            }
            return json;
        } finally {
            conn.disconnect();
        }
    }

    @Nullable
    private static JSONObject tryParseJsonObject(@NonNull String text) {
        if (text.isEmpty() || !text.startsWith("{")) {
            return null;
        }
        try {
            return new JSONObject(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    @NonNull
    private static String readStream(@Nullable InputStream stream) throws IOException {
        if (stream == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    @NonNull
    public static String normalizeBaseUrl(@Nullable String rawUrl) {
        if (rawUrl == null) return "";
        String normalized = rawUrl.trim().replaceAll("/+$", "");
        String[] knownSuffixes = new String[]{
                "/health",
                "/createPayment",
                "/verifyPaymentStatus",
                "/paymentGatewayWebhook",
                "/paymentReturn"
        };
        for (String suffix : knownSuffixes) {
            if (normalized.endsWith(suffix)) {
                normalized = normalized.substring(0, normalized.length() - suffix.length()).replaceAll("/+$", "");
                break;
            }
        }
        return normalized;
    }

    @Nullable
    private static String optNullableString(@NonNull JSONObject json, @NonNull String key) {
        if (json.isNull(key)) return null;
        String val = json.optString(key, "").trim();
        return val.isEmpty() ? null : val;
    }

    /**
     * Subscribes to live status updates on a single {@code payments/{paymentId}} document
     * while the resident completes checkout in a Chrome Custom Tab.
     */
    @NonNull
    public ListenerRegistration listenToPayment(
            @NonNull String paymentId,
            @NonNull SinglePaymentListener listener
    ) {
        return getDb().collection(FirestoreRepository.COLLECTION_PAYMENTS)
                .document(paymentId)
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }
                    if (snapshot == null || !snapshot.exists()) {
                        listener.onPaymentUpdated(null);
                        return;
                    }
                    Payment payment = snapshot.toObject(Payment.class);
                    if (payment != null) {
                        payment.setId(snapshot.getId());
                    }
                    listener.onPaymentUpdated(payment);
                });
    }

    /**
     * Subscribes to live payment history for a single plot (Resident & Admin per-resident views).
     */
    @NonNull
    public ListenerRegistration listenToPaymentsForPlot(
            @NonNull String plotId,
            @NonNull PaymentsListener listener
    ) {
        return getDb().collection(FirestoreRepository.COLLECTION_PAYMENTS)
                .whereEqualTo("plotId", plotId)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }
                    List<Payment> list = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            Payment payment = doc.toObject(Payment.class);
                            if (payment != null) {
                                payment.setId(doc.getId());
                                list.add(payment);
                            }
                        }
                    }
                    sortNewestFirst(list);
                    listener.onPaymentsUpdated(list);
                });
    }

    /**
     * Compresses the receipt image to a Firestore-safe JPEG data URI,
     * creates a {@code PENDING} payment document in Cloud Firestore, and atomically
     * transitions the {@code UNPAID} bill to {@code PENDING}.
     */
    @NonNull
    public Task<Payment> submitManualPayment(
            @NonNull Context context,
            @NonNull User resident,
            @NonNull Bill bill,
            @NonNull String method,
            @NonNull String transactionId,
            @NonNull Uri receiptImageUri
    ) {
        String plotId = resident.getPlotId();
        String billId = bill.getId();
        String trimmedTid = transactionId.trim();

        if (plotId == null || plotId.trim().isEmpty()) {
            return Tasks.forException(new IllegalStateException("No plot is assigned to your profile."));
        }
        if (billId == null || billId.trim().isEmpty()) {
            return Tasks.forException(new IllegalArgumentException("Bill reference is missing."));
        }
        if (!plotId.equals(bill.getPlotId())) {
            return Tasks.forException(new IllegalStateException("You can only pay bills assigned to your plot."));
        }
        if (!Bill.STATUS_UNPAID.equals(bill.getStatus())) {
            return Tasks.forException(new IllegalStateException("Only unpaid bills can be submitted for payment."));
        }
        if (trimmedTid.isEmpty()) {
            return Tasks.forException(new IllegalArgumentException("Transaction ID is required."));
        }

        DocumentReference paymentRef = getDb()
                .collection(FirestoreRepository.COLLECTION_PAYMENTS)
                .document();
        String paymentId = paymentRef.getId();

        return compressReceiptToDataUri(context.getApplicationContext(), receiptImageUri)
                .continueWithTask(compressTask -> {
                    if (!compressTask.isSuccessful()) {
                        Exception ex = compressTask.getException();
                        return Tasks.forException(ex != null ? ex : new IllegalStateException("Failed to prepare receipt image."));
                    }
                    String receiptUrl = compressTask.getResult();
                    long now = System.currentTimeMillis();
                    String residentName = resident.getName() != null && !resident.getName().trim().isEmpty()
                            ? resident.getName().trim()
                            : resident.getEmail();

                    Payment payment = new Payment(
                            paymentId,
                            billId,
                            plotId,
                            bill.getPlotNumber(),
                            bill.getStreet(),
                            resident.getUid(),
                            residentName,
                            bill.getUtilityType(),
                            bill.getBillingMonth(),
                            bill.getAmountPkr(),
                            method,
                            trimmedTid,
                            receiptUrl,
                            Payment.STATUS_PENDING,
                            now,
                            0L,
                            null,
                            null,
                            "",
                            null,
                            0L
                    );

                    DocumentReference billRef = getDb()
                            .collection(FirestoreRepository.COLLECTION_BILLS)
                            .document(billId);

                    return getDb().runTransaction(transaction -> {
                        DocumentSnapshot billSnap = transaction.get(billRef);
                        if (!billSnap.exists()) {
                            throw new IllegalStateException("This bill no longer exists.");
                        }
                        String currentStatus = billSnap.getString("status");
                        if (!Bill.STATUS_UNPAID.equals(currentStatus)) {
                            throw new IllegalStateException("This bill is already " + currentStatus + ".");
                        }
                        transaction.update(billRef, "status", Bill.STATUS_PENDING);
                        transaction.set(paymentRef, payment);
                        return payment;
                    }).continueWithTask(txTask -> {
                        if (!txTask.isSuccessful()) {
                            Exception ex = txTask.getException();
                            return Tasks.forException(ex != null ? ex : new IllegalStateException("Failed to submit payment."));
                        }
                        return Tasks.forResult(txTask.getResult());
                    });
                });
    }

    /**
     * Atomically approves a pending payment, assigns a receipt number, and marks
     * the linked bill as {@code PAID}.
     */
    @NonNull
    public Task<Payment> approvePayment(
            @NonNull Payment payment,
            @NonNull User adminUser
    ) {
        String paymentId = payment.getId();
        String billId = payment.getBillId();
        if (paymentId == null || paymentId.isEmpty() || billId == null || billId.isEmpty()) {
            return Tasks.forException(new IllegalArgumentException("Payment or bill ID is missing."));
        }

        DocumentReference paymentRef = getDb()
                .collection(FirestoreRepository.COLLECTION_PAYMENTS)
                .document(paymentId);
        DocumentReference billRef = getDb()
                .collection(FirestoreRepository.COLLECTION_BILLS)
                .document(billId);

        long now = System.currentTimeMillis();
        String adminName = resolveDisplayName(adminUser);
        String receiptNumber = buildReceiptNumber(paymentId, now);

        return getDb().runTransaction(transaction -> {
            DocumentSnapshot paymentSnap = transaction.get(paymentRef);
            if (!paymentSnap.exists()) {
                throw new IllegalStateException("Payment record no longer exists.");
            }
            String currentPaymentStatus = paymentSnap.getString("status");
            if (!Payment.STATUS_PENDING.equals(currentPaymentStatus)) {
                throw new IllegalStateException("Payment was already " + currentPaymentStatus + ".");
            }

            DocumentSnapshot billSnap = transaction.get(billRef);

            Map<String, Object> paymentUpdates = new HashMap<>();
            paymentUpdates.put("status", Payment.STATUS_APPROVED);
            paymentUpdates.put("reviewedAt", now);
            paymentUpdates.put("reviewedBy", adminUser.getUid());
            paymentUpdates.put("reviewedByName", adminName);
            paymentUpdates.put("rejectionReason", "");
            paymentUpdates.put("receiptNumber", receiptNumber);
            paymentUpdates.put("receiptGeneratedAt", now);
            transaction.update(paymentRef, paymentUpdates);

            if (billSnap.exists()) {
                Map<String, Object> billUpdates = new HashMap<>();
                billUpdates.put("status", Bill.STATUS_PAID);
                billUpdates.put("paidAt", now);
                transaction.update(billRef, billUpdates);
            }

            payment.setStatus(Payment.STATUS_APPROVED);
            payment.setReviewedAt(now);
            payment.setReviewedBy(adminUser.getUid());
            payment.setReviewedByName(adminName);
            payment.setRejectionReason("");
            payment.setReceiptNumber(receiptNumber);
            payment.setReceiptGeneratedAt(now);
            return payment;
        });
    }

    /**
     * Atomically rejects a pending payment with an admin reason and reverts the
     * linked bill back to {@code UNPAID}.
     */
    @NonNull
    public Task<Payment> rejectPayment(
            @NonNull Payment payment,
            @NonNull String reason,
            @NonNull User adminUser
    ) {
        String paymentId = payment.getId();
        String billId = payment.getBillId();
        String trimmedReason = reason.trim();
        if (paymentId == null || paymentId.isEmpty() || billId == null || billId.isEmpty()) {
            return Tasks.forException(new IllegalArgumentException("Payment or bill ID is missing."));
        }
        if (trimmedReason.isEmpty()) {
            return Tasks.forException(new IllegalArgumentException("Please enter a rejection reason."));
        }

        DocumentReference paymentRef = getDb()
                .collection(FirestoreRepository.COLLECTION_PAYMENTS)
                .document(paymentId);
        DocumentReference billRef = getDb()
                .collection(FirestoreRepository.COLLECTION_BILLS)
                .document(billId);

        long now = System.currentTimeMillis();
        String adminName = resolveDisplayName(adminUser);

        return getDb().runTransaction(transaction -> {
            DocumentSnapshot paymentSnap = transaction.get(paymentRef);
            if (!paymentSnap.exists()) {
                throw new IllegalStateException("Payment record no longer exists.");
            }
            String currentPaymentStatus = paymentSnap.getString("status");
            if (!Payment.STATUS_PENDING.equals(currentPaymentStatus)) {
                throw new IllegalStateException("Payment was already " + currentPaymentStatus + ".");
            }

            DocumentSnapshot billSnap = transaction.get(billRef);

            Map<String, Object> paymentUpdates = new HashMap<>();
            paymentUpdates.put("status", Payment.STATUS_REJECTED);
            paymentUpdates.put("reviewedAt", now);
            paymentUpdates.put("reviewedBy", adminUser.getUid());
            paymentUpdates.put("reviewedByName", adminName);
            paymentUpdates.put("rejectionReason", trimmedReason);
            transaction.update(paymentRef, paymentUpdates);

            if (billSnap.exists()) {
                Map<String, Object> billUpdates = new HashMap<>();
                billUpdates.put("status", Bill.STATUS_UNPAID);
                billUpdates.put("paidAt", 0L);
                transaction.update(billRef, billUpdates);
            }

            payment.setStatus(Payment.STATUS_REJECTED);
            payment.setReviewedAt(now);
            payment.setReviewedBy(adminUser.getUid());
            payment.setReviewedByName(adminName);
            payment.setRejectionReason(trimmedReason);
            return payment;
        });
    }

    @NonNull
    public static String buildReceiptNumber(@NonNull String paymentId, long timestampMillis) {
        String datePart = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(timestampMillis));
        String cleanedId = paymentId.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.US);
        String suffix = cleanedId.length() >= 6
                ? cleanedId.substring(0, 6)
                : String.format(Locale.US, "%-6s", cleanedId).replace(' ', '0');
        return "KBG-" + datePart + "-" + suffix;
    }

    @NonNull
    private Task<String> compressReceiptToDataUri(
            @NonNull Context context,
            @NonNull Uri receiptImageUri
    ) {
        return Tasks.call(imageExecutor, () ->
                ImageCompressionHelper.compressToFirestoreDataUri(context.getContentResolver(), receiptImageUri)
        );
    }

    private static void sortNewestFirst(@NonNull List<Payment> list) {
        Collections.sort(list, (a, b) -> Long.compare(b.getSubmittedAt(), a.getSubmittedAt()));
    }

    @NonNull
    private static String resolveDisplayName(@NonNull User user) {
        if (user.getName() != null && !user.getName().trim().isEmpty()) {
            return user.getName().trim();
        }
        return user.getEmail() != null ? user.getEmail() : "Administration";
    }

    @NonNull
    private static String trimOrEmpty(@Nullable String value) {
        return value != null ? value.trim() : "";
    }
}
