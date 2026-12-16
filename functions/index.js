const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { onDocumentCreated, onDocumentUpdated } = require("firebase-functions/v2/firestore");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const { defineSecret, defineString } = require("firebase-functions/params");
const admin = require("firebase-admin");
const { createPaymentGateway } = require("./gateway");

admin.initializeApp();

const db = admin.firestore();
const BOOTSTRAP_DOC_PATH = "appConfig/bootstrap";
const USERS_COLLECTION = "users";
const BILLS_COLLECTION = "bills";
const PAYMENTS_COLLECTION = "payments";
const DAY_MS = 24 * 60 * 60 * 1000;

// Gateway secrets stored in Firebase Secret Manager (never hardcoded or sent to clients).
const PAYMENT_GATEWAY_API_KEY = defineSecret("PAYMENT_GATEWAY_API_KEY");
const PAYMENT_GATEWAY_SECRET_KEY = defineSecret("PAYMENT_GATEWAY_SECRET_KEY");
const PAYMENT_GATEWAY_WEBHOOK_SECRET = defineSecret("PAYMENT_GATEWAY_WEBHOOK_SECRET");

// Non-secret gateway configuration via Firebase parameterized config (.env / deploy params).
const PAYMENT_GATEWAY_PROVIDER = defineString("PAYMENT_GATEWAY_PROVIDER", {
  default: "SAFEPAY",
});
const PAYMENT_GATEWAY_ENV = defineString("PAYMENT_GATEWAY_ENV", {
  default: "sandbox",
});
const PAYMENT_GATEWAY_CHECKOUT_BASE_URL = defineString("PAYMENT_GATEWAY_CHECKOUT_BASE_URL", {
  default: "",
});
const PAYMENT_RETURN_URL = defineString("PAYMENT_RETURN_URL", {
  default: "",
});

/**
 * Checks whether the initial Admin account has already been created.
 */
exports.getAdminSetupStatus = onCall(async () => {
  const bootstrapRef = db.doc(BOOTSTRAP_DOC_PATH);
  const bootstrapSnap = await bootstrapRef.get();

  if (bootstrapSnap.exists && bootstrapSnap.data()?.adminInitialized === true) {
    return { adminExists: true };
  }

  const adminQuery = await db
    .collection(USERS_COLLECTION)
    .where("role", "==", "admin")
    .limit(1)
    .get();

  if (!adminQuery.empty) {
    const existingAdmin = adminQuery.docs[0];
    await bootstrapRef.set(
      {
        adminInitialized: true,
        adminUid: existingAdmin.id,
        initializedAt: Date.now(),
      },
      { merge: true }
    );
    return { adminExists: true };
  }

  return { adminExists: false };
});

/**
 * Securely creates the single initial Admin profile and assigns the `admin`
 * Firebase Auth custom claim inside a Firestore transaction.
 */
exports.initializeFirstAdmin = onCall(async (request) => {
  if (!request.auth) {
    throw new HttpsError(
      "unauthenticated",
      "Authentication is required to initialize the first admin."
    );
  }

  const uid = request.auth.uid;
  const email = (request.auth.token.email || "").trim();
  const rawName = request.data && typeof request.data.name === "string"
    ? request.data.name.trim()
    : "";

  if (!rawName || rawName.length < 2 || rawName.length > 100) {
    throw new HttpsError(
      "invalid-argument",
      "Full name must be between 2 and 100 characters."
    );
  }

  if (!email) {
    throw new HttpsError(
      "failed-precondition",
      "Authenticated account must have a verified email address."
    );
  }

  const bootstrapRef = db.doc(BOOTSTRAP_DOC_PATH);
  const userRef = db.collection(USERS_COLLECTION).doc(uid);
  const now = Date.now();

  await db.runTransaction(async (transaction) => {
    const bootstrapSnap = await transaction.get(bootstrapRef);
    if (bootstrapSnap.exists && bootstrapSnap.data()?.adminInitialized === true) {
      throw new HttpsError(
        "already-exists",
        "Initial admin setup has already been completed."
      );
    }

    const existingAdmins = await transaction.get(
      db.collection(USERS_COLLECTION).where("role", "==", "admin").limit(1)
    );
    if (!existingAdmins.empty) {
      transaction.set(bootstrapRef, {
        adminInitialized: true,
        adminUid: existingAdmins.docs[0].id,
        initializedAt: now,
      });
      throw new HttpsError(
        "already-exists",
        "An administrator account already exists."
      );
    }

    transaction.set(userRef, {
      uid,
      name: rawName,
      email,
      role: "admin",
      active: true,
      createdAt: now,
    });

    transaction.set(bootstrapRef, {
      adminInitialized: true,
      adminUid: uid,
      initializedAt: now,
    });
  });

  try {
    await admin.auth().setCustomUserClaims(uid, { role: "admin" });
    await admin.auth().updateUser(uid, { displayName: rawName });
  } catch (error) {
    await Promise.allSettled([userRef.delete(), bootstrapRef.delete()]);
    throw new HttpsError(
      "internal",
      "Failed to assign admin privileges via Firebase Admin SDK."
    );
  }

  return {
    success: true,
    uid,
    name: rawName,
    email,
    role: "admin",
    createdAt: now,
  };
});

/**
 * Sends a push notification to all active users when a new announcement is created.
 */
exports.onAnnouncementCreated = onDocumentCreated(
  "announcements/{announcementId}",
  async (event) => {
    const data = event.data?.data();
    if (!data) return;

    const usersSnap = await db
      .collection(USERS_COLLECTION)
      .where("active", "==", true)
      .get();

    const tokens = [];
    usersSnap.forEach((doc) => {
      const token = doc.data()?.fcmToken;
      if (typeof token === "string" && token.trim().length > 0) {
        tokens.push(token.trim());
      }
    });

    if (tokens.length === 0) return;

    const priority = (data.priority || "NORMAL").toUpperCase();
    const rawTitle = data.title || "Society Announcement";
    const prefix = priority === "URGENT"
      ? "[URGENT] "
      : priority === "IMPORTANT"
        ? "[Important] "
        : "";
    const body = truncateText(data.body || "", 180);

    await sendPushToTokens(
      tokens,
      {
        title: `${prefix}${rawTitle}`,
        body,
      },
      {
        type: "ANNOUNCEMENT",
        announcementId: event.params.announcementId,
        priority,
      }
    );
  }
);

/**
 * Sends a push notification to the assigned resident when a bill is created.
 */
exports.onBillCreated = onDocumentCreated(
  "bills/{billId}",
  async (event) => {
    const bill = event.data?.data();
    if (!bill) return;

    const tokens = await getResidentTokensForPlot(bill.residentUid, bill.plotId);
    if (tokens.length === 0) return;

    const utilityLabel = formatUtilityName(bill.utilityType);
    const amountLabel = formatAmountPkr(bill.amountPkr);
    const dueLabel = formatUtcDate(bill.dueDate);
    const monthLabel = bill.billingMonth ? ` (${bill.billingMonth})` : "";

    await sendPushToTokens(
      tokens,
      {
        title: `New ${utilityLabel} Bill`,
        body: `${amountLabel}${monthLabel} is due on ${dueLabel}.`,
      },
      {
        type: "BILL",
        billId: event.params.billId,
        plotId: bill.plotId || "",
      }
    );
  }
);

/**
 * Sends a push notification to the resident whenever a complaint's status changes.
 */
exports.onComplaintUpdated = onDocumentUpdated(
  "complaints/{complaintId}",
  async (event) => {
    const before = event.data?.before?.data();
    const after = event.data?.after?.data();
    if (!before || !after) return;

    if (before.status === after.status) {
      return;
    }

    const tokens = await getResidentTokensForPlot(after.residentUid, after.plotId);
    if (tokens.length === 0) return;

    const category = formatUtilityName(after.category);
    const reply = (after.adminRemarks || "").trim();
    const body = reply.length > 0
      ? truncateText(reply, 180)
      : `Your ${category} complaint is now ${after.status}.`;

    await sendPushToTokens(
      tokens,
      {
        title: `Complaint ${after.status}`,
        body,
      },
      {
        type: "COMPLAINT",
        complaintId: event.params.complaintId,
        status: after.status || "",
      }
    );
  }
);

/**
 * Sends a push notification to active administrators when a resident submits a manual payment.
 */
exports.onPaymentCreated = onDocumentCreated(
  "payments/{paymentId}",
  async (event) => {
    const payment = event.data?.data();
    if (!payment || payment.status !== "PENDING") return;

    const adminsSnap = await db
      .collection(USERS_COLLECTION)
      .where("role", "==", "admin")
      .where("active", "==", true)
      .get();

    const tokens = [];
    adminsSnap.forEach((doc) => {
      const token = doc.data()?.fcmToken;
      if (typeof token === "string" && token.trim().length > 0) {
        tokens.push(token.trim());
      }
    });

    if (tokens.length === 0) return;

    const amountLabel = formatAmountPkr(payment.amountPkr);
    const plotLabel = payment.street && payment.plotNumber
      ? `${payment.street} Plot ${payment.plotNumber}`
      : (payment.plotId || "Resident Plot");
    const utilityLabel = formatUtilityName(payment.utilityType);

    await sendPushToTokens(
      tokens,
      {
        title: "New Payment Receipt Submitted",
        body: `${plotLabel}: ${amountLabel} (${utilityLabel}) awaiting verification.`,
      },
      {
        type: "PAYMENT_SUBMITTED",
        paymentId: event.params.paymentId,
        billId: payment.billId || "",
      }
    );
  }
);

/**
 * Sends a push notification to the resident when their manual payment is approved or rejected.
 */
exports.onPaymentUpdated = onDocumentUpdated(
  "payments/{paymentId}",
  async (event) => {
    const before = event.data?.before?.data();
    const after = event.data?.after?.data();
    if (!before || !after) return;

    if (before.status === after.status) {
      return;
    }

    if (after.status !== "APPROVED" && after.status !== "REJECTED" && after.status !== "PAID" && after.status !== "FAILED") {
      return;
    }

    const tokens = await getResidentTokensForPlot(after.residentUid, after.plotId);
    if (tokens.length === 0) return;

    const amountLabel = formatAmountPkr(after.amountPkr);
    const utilityLabel = formatUtilityName(after.utilityType);
    const isSettled = after.status === "APPROVED" || after.status === "PAID";

    const title = isSettled
      ? (after.status === "PAID" ? "Online Payment Confirmed" : "Payment Approved")
      : (after.status === "FAILED" ? "Online Payment Failed" : "Payment Rejected");
    const body = isSettled
      ? `${amountLabel} for ${utilityLabel} is now PAID${after.receiptNumber ? ` (Receipt ${after.receiptNumber})` : ""}.`
      : truncateText(
          `Your ${amountLabel} ${utilityLabel} payment was ${after.status === "FAILED" ? "not completed" : "rejected"}: ${after.rejectionReason || "Please review and retry."}`,
          180
        );

    await sendPushToTokens(
      tokens,
      { title, body },
      {
        type: "PAYMENT_REVIEWED",
        paymentId: event.params.paymentId,
        billId: after.billId || "",
        status: after.status,
      }
    );
  }
);

/**
 * Callable Cloud Function creating a PENDING gateway payment document and returning
 * a hosted checkout URL from the swappable PaymentGateway interface.
 * Authoritative amount and plot ownership are always read from Firestore.
 */
exports.createPayment = onCall(
  {
    secrets: [PAYMENT_GATEWAY_API_KEY, PAYMENT_GATEWAY_SECRET_KEY],
  },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in to pay a bill online.");
    }

    const uid = request.auth.uid;
    const billId = request.data && typeof request.data.billId === "string"
      ? request.data.billId.trim()
      : "";
    if (!billId) {
      throw new HttpsError("invalid-argument", "billId is required.");
    }

    const userSnap = await db.collection(USERS_COLLECTION).doc(uid).get();
    const user = userSnap.exists ? userSnap.data() : null;
    if (!user || user.active !== true || user.role !== "resident" || !user.plotId) {
      throw new HttpsError(
        "permission-denied",
        "Only active residents with an assigned plot can initiate bill payments."
      );
    }

    const billRef = db.collection(BILLS_COLLECTION).doc(billId);
    const billSnap = await billRef.get();
    if (!billSnap.exists) {
      throw new HttpsError("not-found", "Bill does not exist.");
    }

    const bill = billSnap.data();
    if (!bill || bill.plotId !== user.plotId) {
      throw new HttpsError("permission-denied", "You can only pay bills for your assigned plot.");
    }
    if (bill.status !== "UNPAID") {
      throw new HttpsError(
        "failed-precondition",
        `This bill is currently ${bill.status} and cannot be paid online.`
      );
    }

    const amountPkr = Number(bill.amountPkr);
    if (!Number.isFinite(amountPkr) || amountPkr <= 0) {
      throw new HttpsError("failed-precondition", "Bill amount is invalid.");
    }

    const paymentRef = db.collection(PAYMENTS_COLLECTION).doc();
    const paymentId = paymentRef.id;
    const gateway = resolveConfiguredGateway();
    const returnUrl = resolveReturnUrl();
    const cancelUrl = buildCancelReturnUrl(returnUrl);

    let session;
    try {
      session = await gateway.createCheckoutSession({
        paymentId,
        billId,
        plotId: bill.plotId,
        residentUid: uid,
        residentName: user.name || user.email || "Resident",
        residentEmail: user.email || "",
        amountPkr,
        utilityType: bill.utilityType || "",
        billingMonth: bill.billingMonth || "",
        returnUrl,
        cancelUrl,
        webhookUrl: resolveFunctionUrl("paymentGatewayWebhook"),
      });
    } catch (err) {
      throw new HttpsError(
        "failed-precondition",
        err && err.message ? err.message : "Unable to create gateway checkout session."
      );
    }

    const now = Date.now();
    const residentName = (user.name || user.email || "Resident").trim();

    await db.runTransaction(async (transaction) => {
      const freshBillSnap = await transaction.get(billRef);
      if (!freshBillSnap.exists) {
        throw new HttpsError("not-found", "Bill no longer exists.");
      }
      if (freshBillSnap.data()?.status !== "UNPAID") {
        throw new HttpsError("failed-precondition", "Bill is no longer UNPAID.");
      }

      transaction.set(paymentRef, {
        id: paymentId,
        billId,
        plotId: bill.plotId,
        plotNumber: bill.plotNumber || null,
        street: bill.street || null,
        residentUid: uid,
        residentName,
        utilityType: bill.utilityType || null,
        billingMonth: bill.billingMonth || null,
        amountPkr,
        method: "GATEWAY",
        gatewayProvider: gateway.providerName,
        gatewaySessionId: session.gatewaySessionId,
        checkoutUrl: session.checkoutUrl,
        referenceNumber: session.gatewayOrderRef,
        receiptUrl: null,
        status: "PENDING",
        submittedAt: now,
        reviewedAt: 0,
        reviewedBy: null,
        reviewedByName: null,
        rejectionReason: "",
        receiptNumber: null,
        receiptGeneratedAt: 0,
      });
    });

    return {
      paymentId,
      checkoutUrl: session.checkoutUrl,
      gatewayProvider: gateway.providerName,
      referenceNumber: session.gatewayOrderRef,
    };
  }
);

/**
 * HTTPS Webhook endpoint called by the payment gateway.
 * Verifies the cryptographic signature against Secret Manager before updating
 * payment and bill status to PAID. Client-supplied status is never trusted.
 */
exports.paymentGatewayWebhook = onRequest(
  {
    secrets: [PAYMENT_GATEWAY_API_KEY, PAYMENT_GATEWAY_SECRET_KEY, PAYMENT_GATEWAY_WEBHOOK_SECRET],
  },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ error: "Method Not Allowed" });
      return;
    }

    const gateway = resolveConfiguredGateway();
    const verification = gateway.verifyAndParseWebhook({
      headers: req.headers,
      rawBody: req.rawBody,
      body: req.body,
    });

    if (!verification.valid) {
      res.status(401).json({ error: verification.error || "Invalid signature." });
      return;
    }

    try {
      const paymentRef = await resolvePaymentDocRef(
        verification.paymentId,
        verification.gatewaySessionId
      );
      if (!paymentRef) {
        res.status(404).json({ error: "Payment record not found." });
        return;
      }

      const result = await applyGatewaySettlement(
        paymentRef,
        gateway.providerName,
        verification,
        "GATEWAY_WEBHOOK"
      );

      res.status(result.statusCode).json(result.body);
    } catch (err) {
      res.status(500).json({
        error: err && err.message ? err.message : "Failed to process payment webhook.",
      });
    }
  }
);

/**
 * Callable Cloud Function allowing the signed-in resident (or admin) to reconcile
 * an active gateway payment directly with the gateway API (e.g. Safepay Reporter API)
 * if they return to the app before the asynchronous webhook arrives.
 */
exports.verifyPaymentStatus = onCall(
  {
    secrets: [PAYMENT_GATEWAY_API_KEY, PAYMENT_GATEWAY_SECRET_KEY],
  },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Authentication is required.");
    }

    const paymentId = request.data && typeof request.data.paymentId === "string"
      ? request.data.paymentId.trim()
      : "";
    if (!paymentId) {
      throw new HttpsError("invalid-argument", "paymentId is required.");
    }

    const paymentRef = db.collection(PAYMENTS_COLLECTION).doc(paymentId);
    const paymentSnap = await paymentRef.get();
    if (!paymentSnap.exists) {
      throw new HttpsError("not-found", "Payment record not found.");
    }

    const payment = paymentSnap.data();
    const uid = request.auth.uid;
    if (payment.residentUid !== uid) {
      const callerSnap = await db.collection(USERS_COLLECTION).doc(uid).get();
      const caller = callerSnap.exists ? callerSnap.data() : null;
      if (!caller || caller.role !== "admin" || caller.active === false) {
        throw new HttpsError("permission-denied", "You do not have access to this payment.");
      }
    }

    if (payment.status === "PAID" || payment.status === "APPROVED" || payment.status === "FAILED") {
      return {
        paymentId,
        status: payment.status,
        receiptNumber: payment.receiptNumber || null,
        gatewayTransactionId: payment.gatewayTransactionId || null,
      };
    }

    const gateway = resolveConfiguredGateway();
    let statusCheck;
    try {
      statusCheck = await gateway.fetchPaymentStatus({
        paymentId,
        gatewaySessionId: payment.gatewaySessionId || "",
      });
    } catch (err) {
      throw new HttpsError(
        "unavailable",
        err && err.message ? err.message : "Unable to check gateway payment status."
      );
    }

    if (!statusCheck.supported || !statusCheck.outcome || statusCheck.outcome === "PENDING") {
      return {
        paymentId,
        status: payment.status || "PENDING",
        receiptNumber: null,
        gatewayTransactionId: statusCheck.gatewayTransactionId || null,
      };
    }

    const settlement = await applyGatewaySettlement(
      paymentRef,
      gateway.providerName,
      statusCheck,
      "GATEWAY_STATUS_SYNC"
    );
    if (settlement.statusCode >= 400) {
      throw new HttpsError("failed-precondition", settlement.body?.error || "Status mismatch.");
    }

    return {
      paymentId,
      status: settlement.body.status,
      receiptNumber: settlement.body.receiptNumber || null,
      gatewayTransactionId: statusCheck.gatewayTransactionId || null,
    };
  }
);

/**
 * Mobile-friendly return landing page for Chrome Custom Tab checkout redirects.
 */
exports.paymentReturn = onRequest((req, res) => {
  const statusParam = String(req.query.status || "").trim().toLowerCase();
  const isCancelled = statusParam === "cancelled" || statusParam === "cancel" || statusParam === "failed";
  const orderId = escapeHtml(String(req.query.order_id || req.query.paymentId || ""));
  const tracker = escapeHtml(String(req.query.beacon || req.query.tracker || ""));

  const heading = isCancelled ? "Payment Cancelled" : "Payment Submitted";
  const message = isCancelled
    ? "Your online checkout was cancelled. Return to the KB Gardens app to retry or upload a manual receipt."
    : "Please close this browser tab and return to the KB Gardens app. Your bill updates automatically once confirmed.";
  const accentColor = isCancelled ? "#B3261E" : "#1B5E20";

  res.status(200).set("Content-Type", "text/html; charset=utf-8").send(`<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>${heading} — KB Gardens</title>
  <style>
    body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; margin: 0; padding: 24px; background: #f6f8f5; color: #1b1c18; display: flex; min-height: 90vh; align-items: center; justify-content: center; }
    .card { max-width: 420px; width: 100%; background: #ffffff; border-radius: 16px; padding: 28px 24px; box-shadow: 0 4px 18px rgba(0,0,0,0.08); text-align: center; }
    .badge { display: inline-block; padding: 6px 14px; border-radius: 999px; background: ${accentColor}; color: #fff; font-weight: 600; font-size: 13px; margin-bottom: 14px; }
    h1 { font-size: 22px; margin: 0 0 10px; color: ${accentColor}; }
    p { font-size: 15px; line-height: 1.5; color: #444746; margin: 0 0 16px; }
    .meta { font-size: 12px; color: #747775; word-break: break-all; }
  </style>
</head>
<body>
  <div class="card">
    <div class="badge">KB Gardens</div>
    <h1>${heading}</h1>
    <p>${message}</p>
    ${orderId ? `<div class="meta">Payment ID: ${orderId}</div>` : ""}
    ${tracker ? `<div class="meta">Tracker: ${tracker}</div>` : ""}
  </div>
</body>
</html>`);
});

async function resolvePaymentDocRef(paymentId, gatewaySessionId) {
  if (paymentId) {
    const directRef = db.collection(PAYMENTS_COLLECTION).doc(paymentId);
    const directSnap = await directRef.get();
    if (directSnap.exists) {
      return directRef;
    }
  }
  if (gatewaySessionId) {
    const bySession = await db
      .collection(PAYMENTS_COLLECTION)
      .where("gatewaySessionId", "==", gatewaySessionId)
      .limit(1)
      .get();
    if (!bySession.empty) {
      return bySession.docs[0].ref;
    }
  }
  return null;
}

async function applyGatewaySettlement(paymentRef, providerName, verification, reviewerTag) {
  const now = Date.now();
  return db.runTransaction(async (transaction) => {
    const paymentSnap = await transaction.get(paymentRef);
    if (!paymentSnap.exists) {
      return { statusCode: 404, body: { error: "Payment record not found." } };
    }

    const payment = paymentSnap.data();
    const paymentId = paymentRef.id;
    if (payment.status === "PAID" || payment.status === "APPROVED") {
      return {
        statusCode: 200,
        body: {
          received: true,
          alreadyProcessed: true,
          paymentId,
          status: payment.status,
          receiptNumber: payment.receiptNumber || null,
        },
      };
    }

    if (verification.outcome === "PAID") {
      if (
        typeof verification.amountPkr === "number" &&
        Math.abs(verification.amountPkr - Number(payment.amountPkr)) > 0.01
      ) {
        return {
          statusCode: 400,
          body: { error: "Gateway amount does not match authoritative bill amount." },
        };
      }

      const billRef = db.collection(BILLS_COLLECTION).doc(payment.billId);
      const billSnap = await transaction.get(billRef);
      const receiptNumber = buildReceiptNumber(paymentId, now);

      transaction.update(paymentRef, {
        status: "PAID",
        gatewayTransactionId: verification.gatewayTransactionId || null,
        referenceNumber: verification.gatewayTransactionId || payment.referenceNumber || null,
        webhookEventId: verification.eventId || null,
        reviewedAt: now,
        reviewedBy: reviewerTag,
        reviewedByName: providerName,
        rejectionReason: "",
        receiptNumber,
        receiptGeneratedAt: now,
      });

      if (billSnap.exists && billSnap.data()?.status !== "PAID") {
        transaction.update(billRef, {
          status: "PAID",
          paidAt: now,
        });
      }

      return {
        statusCode: 200,
        body: { received: true, paymentId, status: "PAID", receiptNumber },
      };
    }

    const reason = verification.failureReason ||
      (verification.outcome === "CANCELLED"
        ? "Payment was cancelled at checkout."
        : "Payment failed at gateway.");

    transaction.update(paymentRef, {
      status: "FAILED",
      gatewayTransactionId: verification.gatewayTransactionId || null,
      webhookEventId: verification.eventId || null,
      reviewedAt: now,
      reviewedBy: reviewerTag,
      reviewedByName: providerName,
      rejectionReason: reason,
    });

    return {
      statusCode: 200,
      body: { received: true, paymentId, status: "FAILED" },
    };
  });
}

function resolveConfiguredGateway() {
  return createPaymentGateway({
    provider: PAYMENT_GATEWAY_PROVIDER.value(),
    environment: PAYMENT_GATEWAY_ENV.value(),
    checkoutBaseUrl: PAYMENT_GATEWAY_CHECKOUT_BASE_URL.value(),
    apiKey: safeSecretValue(PAYMENT_GATEWAY_API_KEY),
    secretKey: safeSecretValue(PAYMENT_GATEWAY_SECRET_KEY),
    webhookSecret: safeSecretValue(PAYMENT_GATEWAY_WEBHOOK_SECRET),
  });
}

function resolveReturnUrl() {
  const configured = (PAYMENT_RETURN_URL.value() || "").trim();
  if (configured && !configured.includes(".example")) {
    return configured;
  }
  return resolveFunctionUrl("paymentReturn");
}

function buildCancelReturnUrl(returnUrl) {
  if (!returnUrl) return "";
  try {
    const url = new URL(returnUrl);
    url.searchParams.set("status", "cancelled");
    return url.toString();
  } catch {
    return returnUrl;
  }
}

function resolveFunctionUrl(functionName) {
  const projectId = resolveProjectId();
  if (!projectId) return "";
  const region = process.env.FUNCTION_REGION || "us-central1";
  return `https://${region}-${projectId}.cloudfunctions.net/${functionName}`;
}

function resolveProjectId() {
  if (process.env.GCLOUD_PROJECT) return process.env.GCLOUD_PROJECT.trim();
  if (process.env.GCP_PROJECT) return process.env.GCP_PROJECT.trim();
  if (process.env.FIREBASE_CONFIG) {
    try {
      const cfg = JSON.parse(process.env.FIREBASE_CONFIG);
      if (cfg && typeof cfg.projectId === "string") return cfg.projectId.trim();
    } catch {
      return "";
    }
  }
  return "";
}

function escapeHtml(raw) {
  return String(raw || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function safeSecretValue(secretParam) {
  try {
    return secretParam.value() || "";
  } catch {
    return "";
  }
}

function buildReceiptNumber(paymentId, timestampMillis) {
  const isoDate = new Intl.DateTimeFormat("en-CA", { timeZone: "UTC" })
    .format(new Date(timestampMillis))
    .replace(/-/g, "");
  const cleaned = String(paymentId).replace(/[^A-Za-z0-9]/g, "").toUpperCase();
  const suffix = cleaned.slice(0, 6).padEnd(6, "0");
  return `KBG-${isoDate}-${suffix}`;
}

/**
 * Sends a push notification to active administrators when a resident submits a listing inquiry.
 */
exports.onListingInquiryCreated = onDocumentCreated(
  "listingInquiries/{inquiryId}",
  async (event) => {
    const inquiry = event.data?.data();
    if (!inquiry) return;

    const adminsSnap = await db
      .collection(USERS_COLLECTION)
      .where("role", "==", "admin")
      .where("active", "==", true)
      .get();

    const tokens = [];
    adminsSnap.forEach((doc) => {
      const token = doc.data()?.fcmToken;
      if (typeof token === "string" && token.trim().length > 0) {
        tokens.push(token.trim());
      }
    });

    if (tokens.length === 0) return;

    const plotLabel = inquiry.street && inquiry.plotNumber
      ? `${inquiry.street} Plot ${inquiry.plotNumber}`
      : (inquiry.plotId || "Society Listing");
    const sender = inquiry.residentName || "Resident";

    await sendPushToTokens(
      tokens,
      {
        title: `New Listing Inquiry (${plotLabel})`,
        body: truncateText(`${sender}: ${inquiry.message || "Interested in listing."}`, 180),
      },
      {
        type: "LISTING_INQUIRY",
        inquiryId: event.params.inquiryId,
        listingId: inquiry.listingId || "",
      }
    );
  }
);

/**
 * Daily scheduled job (09:00 PKT) sending FCM reminders 3 days before a bill's due date.
 */
exports.sendDueBillReminders = onSchedule(
  {
    schedule: "every day 09:00",
    timeZone: "Asia/Karachi",
  },
  async () => {
    const { startUtc, endUtc } = getTargetUtcWindowDaysAhead("Asia/Karachi", 3);

    const billsSnap = await db
      .collection(BILLS_COLLECTION)
      .where("status", "==", "UNPAID")
      .where("dueDate", ">=", startUtc)
      .where("dueDate", "<", endUtc)
      .get();

    if (billsSnap.empty) return;

    const tasks = billsSnap.docs.map(async (billDoc) => {
      const bill = billDoc.data();
      if (!bill || bill.reminder3DaySent === true) {
        return;
      }

      const tokens = await getResidentTokensForPlot(bill.residentUid, bill.plotId);
      if (tokens.length > 0) {
        const utilityLabel = formatUtilityName(bill.utilityType);
        const amountLabel = formatAmountPkr(bill.amountPkr);
        const dueLabel = formatUtcDate(bill.dueDate);

        await sendPushToTokens(
          tokens,
          {
            title: "Bill Due in 3 Days",
            body: `Reminder: Your ${utilityLabel} bill (${amountLabel}) is due on ${dueLabel}.`,
          },
          {
            type: "BILL_REMINDER",
            billId: billDoc.id,
            plotId: bill.plotId || "",
          }
        );
      }

      await billDoc.ref.update({
        reminder3DaySent: true,
        reminder3DaySentAt: Date.now(),
      });
    });

    await Promise.allSettled(tasks);
  }
);

async function getResidentTokensForPlot(residentUid, plotId) {
  const tokenSet = new Set();

  if (typeof residentUid === "string" && residentUid.trim().length > 0) {
    const userDoc = await db.collection(USERS_COLLECTION).doc(residentUid.trim()).get();
    const userData = userDoc.exists ? userDoc.data() : null;
    if (userData?.active === true && typeof userData.fcmToken === "string" && userData.fcmToken.trim()) {
      tokenSet.add(userData.fcmToken.trim());
    }
  }

  if (tokenSet.size === 0 && typeof plotId === "string" && plotId.trim().length > 0) {
    const plotUsersSnap = await db
      .collection(USERS_COLLECTION)
      .where("plotId", "==", plotId.trim())
      .where("active", "==", true)
      .get();

    plotUsersSnap.forEach((doc) => {
      const token = doc.data()?.fcmToken;
      if (typeof token === "string" && token.trim().length > 0) {
        tokenSet.add(token.trim());
      }
    });
  }

  return Array.from(tokenSet);
}

async function sendPushToTokens(tokens, notification, data) {
  const uniqueTokens = Array.from(
    new Set(tokens.filter((t) => typeof t === "string" && t.trim().length > 0))
  );
  if (uniqueTokens.length === 0) return;

  const invalidTokens = [];
  const chunkSize = 500;

  for (let i = 0; i < uniqueTokens.length; i += chunkSize) {
    const batchTokens = uniqueTokens.slice(i, i + chunkSize);
    const response = await admin.messaging().sendEachForMulticast({
      tokens: batchTokens,
      notification,
      data,
      android: {
        notification: {
          channelId: "kb_gardens_alerts",
        },
      },
    });

    response.responses.forEach((resp, idx) => {
      if (!resp.success) {
        const code = resp.error?.code;
        if (
          code === "messaging/registration-token-not-registered" ||
          code === "messaging/invalid-registration-token"
        ) {
          invalidTokens.push(batchTokens[idx]);
        }
      }
    });
  }

  if (invalidTokens.length > 0) {
    await Promise.allSettled(
      invalidTokens.map(async (badToken) => {
        const staleSnap = await db
          .collection(USERS_COLLECTION)
          .where("fcmToken", "==", badToken)
          .get();
        return Promise.all(
          staleSnap.docs.map((doc) => doc.ref.update({ fcmToken: null }))
        );
      })
    );
  }
}

function getTargetUtcWindowDaysAhead(timeZone, daysAhead) {
  const isoDate = new Intl.DateTimeFormat("en-CA", { timeZone }).format(new Date());
  const [year, month, day] = isoDate.split("-").map(Number);
  const startUtc = Date.UTC(year, month - 1, day + daysAhead, 0, 0, 0, 0);
  return {
    startUtc,
    endUtc: startUtc + DAY_MS,
  };
}

function formatUtilityName(raw) {
  if (!raw || typeof raw !== "string") return "Utility";
  const lower = raw.toLowerCase();
  return lower.charAt(0).toUpperCase() + lower.slice(1);
}

function formatAmountPkr(amount) {
  const num = Number(amount);
  if (!Number.isFinite(num)) return "PKR 0";
  return `PKR ${num.toLocaleString("en-US")}`;
}

function formatUtcDate(millis) {
  const num = Number(millis);
  if (!Number.isFinite(num) || num <= 0) return "upcoming due date";
  return new Intl.DateTimeFormat("en-GB", {
    day: "2-digit",
    month: "short",
    year: "numeric",
    timeZone: "UTC",
  }).format(new Date(num));
}

function truncateText(text, maxLength) {
  if (text.length <= maxLength) return text;
  return `${text.slice(0, maxLength - 3)}...`;
}
