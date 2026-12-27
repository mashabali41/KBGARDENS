const USERS_COLLECTION = "users";
const BILLS_COLLECTION = "bills";
const PAYMENTS_COLLECTION = "payments";

class PaymentServiceError extends Error {
  constructor(code, httpStatus, message) {
    super(message);
    this.name = "PaymentServiceError";
    this.code = code;
    this.httpStatus = httpStatus;
  }
}

async function createPaymentForResident({
  db,
  gateway,
  uid,
  billId,
  returnUrl = "",
  cancelUrl = "",
  webhookUrl = "",
  cache = null,
}) {
  const normalizedBillId = typeof billId === "string" ? billId.trim() : "";
  if (!normalizedBillId) {
    throw new PaymentServiceError("invalid-argument", 400, "billId is required.");
  }

  if (cache) {
    const attemptCount = await cache.incrementWithTtl(`kb:pay:rl:${uid}`, 60);
    if (attemptCount > 12) {
      throw new PaymentServiceError(
        "resource-exhausted",
        429,
        "Too many checkout requests. Please wait a moment before trying again."
      );
    }

    const checkoutCacheKey = `kb:pay:checkout:${uid}:${normalizedBillId}`;
    const cachedCheckout = await cache.getJson(checkoutCacheKey);
    if (cachedCheckout && cachedCheckout.paymentId && cachedCheckout.checkoutUrl) {
      const existingPaymentSnap = await db
        .collection(PAYMENTS_COLLECTION)
        .doc(cachedCheckout.paymentId)
        .get();
      const existingBillSnap = await db.collection(BILLS_COLLECTION).doc(normalizedBillId).get();
      if (
        existingPaymentSnap.exists &&
        existingPaymentSnap.data()?.status === "PENDING" &&
        existingBillSnap.exists &&
        existingBillSnap.data()?.status === "UNPAID"
      ) {
        return {
          ...cachedCheckout,
          cachedSession: true,
        };
      }
      await cache.del(checkoutCacheKey);
    }
  }

  const userSnap = await db.collection(USERS_COLLECTION).doc(uid).get();
  const user = userSnap.exists ? userSnap.data() : null;
  if (!user || user.active !== true || user.role !== "resident" || !user.plotId) {
    throw new PaymentServiceError(
      "permission-denied",
      403,
      "Only active residents with an assigned plot can initiate bill payments."
    );
  }

  const billRef = db.collection(BILLS_COLLECTION).doc(normalizedBillId);
  const billSnap = await billRef.get();
  if (!billSnap.exists) {
    throw new PaymentServiceError("not-found", 404, "Bill does not exist.");
  }

  const bill = billSnap.data();
  if (!bill || bill.plotId !== user.plotId) {
    throw new PaymentServiceError(
      "permission-denied",
      403,
      "You can only pay bills for your assigned plot."
    );
  }
  if (bill.status !== "UNPAID") {
    throw new PaymentServiceError(
      "failed-precondition",
      409,
      `This bill is currently ${bill.status} and cannot be paid online.`
    );
  }

  const amountPkr = Number(bill.amountPkr);
  if (!Number.isFinite(amountPkr) || amountPkr <= 0) {
    throw new PaymentServiceError("failed-precondition", 400, "Bill amount is invalid.");
  }

  const paymentRef = db.collection(PAYMENTS_COLLECTION).doc();
  const paymentId = paymentRef.id;

  let session;
  try {
    session = await gateway.createCheckoutSession({
      paymentId,
      billId: normalizedBillId,
      plotId: bill.plotId,
      residentUid: uid,
      residentName: user.name || user.email || "Resident",
      residentEmail: user.email || "",
      amountPkr,
      utilityType: bill.utilityType || "",
      billingMonth: bill.billingMonth || "",
      returnUrl,
      cancelUrl: cancelUrl || buildCancelReturnUrl(returnUrl),
      webhookUrl,
    });
  } catch (err) {
    throw new PaymentServiceError(
      "failed-precondition",
      502,
      err && err.message ? err.message : "Unable to create gateway checkout session."
    );
  }

  const now = Date.now();
  const residentName = (user.name || user.email || "Resident").trim();

  await db.runTransaction(async (transaction) => {
    const freshBillSnap = await transaction.get(billRef);
    if (!freshBillSnap.exists) {
      throw new PaymentServiceError("not-found", 404, "Bill no longer exists.");
    }
    if (freshBillSnap.data()?.status !== "UNPAID") {
      throw new PaymentServiceError("failed-precondition", 409, "Bill is no longer UNPAID.");
    }

    transaction.set(paymentRef, {
      id: paymentId,
      billId: normalizedBillId,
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

  const sessionResult = {
    paymentId,
    checkoutUrl: session.checkoutUrl,
    gatewayProvider: gateway.providerName,
    referenceNumber: session.gatewayOrderRef,
    cachedSession: false,
  };

  if (cache) {
    await cache.setJson(`kb:pay:checkout:${uid}:${normalizedBillId}`, sessionResult, 180);
  }

  return sessionResult;
}

async function processGatewayWebhook({ db, gateway, headers, rawBody, body, cache = null }) {
  const verification = gateway.verifyAndParseWebhook({ headers, rawBody, body });
  if (!verification.valid) {
    return {
      statusCode: 401,
      body: { error: verification.error || "Invalid signature." },
    };
  }
  if (verification.ignored) {
    return {
      statusCode: 200,
      body: {
        received: true,
        ignored: true,
        reason: verification.reason || "Informational gateway event acknowledged.",
      },
    };
  }

  const paymentRef = await resolvePaymentDocRef(
    db,
    verification.paymentId,
    verification.gatewaySessionId
  );
  if (!paymentRef) {
    return { statusCode: 404, body: { error: "Payment record not found." } };
  }

  return applyGatewaySettlement(
    db,
    paymentRef,
    gateway.providerName,
    verification,
    "GATEWAY_WEBHOOK",
    cache
  );
}

async function verifyPaymentStatusForCaller({ db, gateway, uid, paymentId, cache = null }) {
  const normalizedId = typeof paymentId === "string" ? paymentId.trim() : "";
  if (!normalizedId) {
    throw new PaymentServiceError("invalid-argument", 400, "paymentId is required.");
  }

  const statusCacheKey = `kb:pay:status:${normalizedId}`;
  if (cache) {
    const cachedStatus = await cache.getJson(statusCacheKey);
    if (cachedStatus && cachedStatus.residentUid === uid && cachedStatus.status) {
      return {
        paymentId: normalizedId,
        status: cachedStatus.status,
        receiptNumber: cachedStatus.receiptNumber || null,
        gatewayTransactionId: cachedStatus.gatewayTransactionId || null,
        cached: true,
      };
    }
  }

  const paymentRef = db.collection(PAYMENTS_COLLECTION).doc(normalizedId);
  const paymentSnap = await paymentRef.get();
  if (!paymentSnap.exists) {
    throw new PaymentServiceError("not-found", 404, "Payment record not found.");
  }

  const payment = paymentSnap.data();
  if (payment.residentUid !== uid) {
    const callerSnap = await db.collection(USERS_COLLECTION).doc(uid).get();
    const caller = callerSnap.exists ? callerSnap.data() : null;
    if (!caller || caller.role !== "admin" || caller.active === false) {
      throw new PaymentServiceError(
        "permission-denied",
        403,
        "You do not have access to this payment."
      );
    }
  }

  if (payment.status === "PAID" || payment.status === "APPROVED" || payment.status === "FAILED") {
    const settledPayload = {
      paymentId: normalizedId,
      status: payment.status,
      receiptNumber: payment.receiptNumber || null,
      gatewayTransactionId: payment.gatewayTransactionId || null,
      cached: false,
    };
    if (cache) {
      await cache.setJson(statusCacheKey, { ...settledPayload, residentUid: payment.residentUid }, 300);
    }
    return settledPayload;
  }

  let statusCheck;
  try {
    statusCheck = await gateway.fetchPaymentStatus({
      paymentId: normalizedId,
      gatewaySessionId: payment.gatewaySessionId || "",
    });
  } catch (err) {
    throw new PaymentServiceError(
      "unavailable",
      503,
      err && err.message ? err.message : "Unable to check gateway payment status."
    );
  }

  if (!statusCheck.supported || !statusCheck.outcome || statusCheck.outcome === "PENDING") {
    const pendingPayload = {
      paymentId: normalizedId,
      status: payment.status || "PENDING",
      receiptNumber: null,
      gatewayTransactionId: statusCheck.gatewayTransactionId || null,
      cached: false,
    };
    if (cache) {
      await cache.setJson(statusCacheKey, { ...pendingPayload, residentUid: payment.residentUid }, 8);
    }
    return pendingPayload;
  }

  const settlement = await applyGatewaySettlement(
    db,
    paymentRef,
    gateway.providerName,
    statusCheck,
    "GATEWAY_STATUS_SYNC",
    cache
  );
  if (settlement.statusCode >= 400) {
    throw new PaymentServiceError(
      "failed-precondition",
      settlement.statusCode,
      settlement.body?.error || "Status mismatch."
    );
  }

  return {
    paymentId: normalizedId,
    status: settlement.body.status,
    receiptNumber: settlement.body.receiptNumber || null,
    gatewayTransactionId: statusCheck.gatewayTransactionId || null,
    cached: false,
  };
}

async function resolvePaymentDocRef(db, paymentId, gatewaySessionId) {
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

async function applyGatewaySettlement(db, paymentRef, providerName, verification, reviewerTag, cache = null) {
  const now = Date.now();
  const settledResult = await db.runTransaction(async (transaction) => {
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

  if (cache && settledResult?.statusCode === 200 && settledResult?.body?.status) {
    const paymentSnap = await paymentRef.get();
    const settledPayment = paymentSnap.exists ? paymentSnap.data() : null;
    if (settledPayment) {
      await cache.setJson(
        `kb:pay:status:${paymentRef.id}`,
        {
          paymentId: paymentRef.id,
          residentUid: settledPayment.residentUid,
          status: settledResult.body.status,
          receiptNumber: settledResult.body.receiptNumber || settledPayment.receiptNumber || null,
          gatewayTransactionId: settledPayment.gatewayTransactionId || null,
        },
        300
      );
      if (settledPayment.residentUid && settledPayment.billId) {
        await cache.del(`kb:pay:checkout:${settledPayment.residentUid}:${settledPayment.billId}`);
      }
    }
  }

  return settledResult;
}

async function handlePaymentReturn({ db, gateway, query = {}, cache = null }) {
  const paymentId = String(query.order_id || query.paymentId || "").trim();
  const sessionId = String(query.session_id || query.beacon || query.tracker || "").trim();
  const statusParam = String(query.status || "").trim().toLowerCase();
  let reconciledStatus = "";
  let receiptNumber = "";

  if (db && gateway && (paymentId || sessionId) && statusParam !== "cancelled") {
    try {
      const paymentRef = await resolvePaymentDocRef(db, paymentId, sessionId);
      if (paymentRef) {
        const paymentSnap = await paymentRef.get();
        if (paymentSnap.exists) {
          const payment = paymentSnap.data() || {};
          if (payment.status === "PAID" || payment.status === "APPROVED") {
            reconciledStatus = payment.status;
            receiptNumber = String(payment.receiptNumber || "");
          } else if (payment.status === "PENDING" && payment.gatewaySessionId) {
            const statusCheck = await gateway.fetchPaymentStatus({
              gatewaySessionId: payment.gatewaySessionId,
            });
            if (statusCheck && statusCheck.supported && statusCheck.outcome !== "PENDING") {
              const settlement = await applyGatewaySettlement(
                db,
                paymentRef,
                gateway.providerName,
                statusCheck,
                "GATEWAY_RETURN_SYNC",
                cache
              );
              if (settlement.statusCode === 200 && settlement.body) {
                reconciledStatus = String(settlement.body.status || "");
                receiptNumber = String(settlement.body.receiptNumber || "");
              }
            }
          }
        }
      }
    } catch {
      // Fall back to standard return page while mobile app/webhook completes verification.
    }
  }

  return renderPaymentReturnHtml(query, { reconciledStatus, receiptNumber });
}

function renderPaymentReturnHtml(query = {}, options = {}) {
  const statusParam = String(query.status || "").trim().toLowerCase();
  const reconciledStatus = String(options.reconciledStatus || "").trim().toUpperCase();
  const receiptNumber = escapeHtml(String(options.receiptNumber || ""));
  const isConfirmed = reconciledStatus === "PAID" || reconciledStatus === "APPROVED";
  const isCancelled =
    !isConfirmed &&
    (statusParam === "cancelled" ||
      statusParam === "cancel" ||
      statusParam === "failed" ||
      reconciledStatus === "CANCELLED" ||
      reconciledStatus === "FAILED");
  const rawPaymentId = String(query.order_id || query.paymentId || "").trim();
  const orderId = escapeHtml(rawPaymentId);
  const tracker = escapeHtml(String(query.session_id || query.beacon || query.tracker || ""));

  const heading = isConfirmed
    ? "Payment Submitted (Confirmed)"
    : isCancelled
      ? "Payment Cancelled"
      : "Payment Submitted";
  const message = isConfirmed
    ? "Your payment has been verified and your bill is now PAID. Returning you to the KB Gardens app..."
    : isCancelled
      ? "Your online checkout was cancelled. Return to the KB Gardens app to retry or upload a manual receipt."
      : "Returning you to the KB Gardens app to verify your payment automatically...";
  const accentColor = isCancelled ? "#B3261E" : "#1B5E20";
  const appReturnParams = new URLSearchParams();
  if (rawPaymentId) appReturnParams.set("paymentId", rawPaymentId);
  appReturnParams.set("status", isConfirmed ? "paid" : isCancelled ? "cancelled" : "success");
  const appDeepLink = `kbgardens://payment-return?${appReturnParams.toString()}`;
  const escapedAppDeepLink = escapeHtml(appDeepLink);

  return `<!DOCTYPE html>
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
    .btn { display: inline-block; margin-top: 4px; margin-bottom: 14px; padding: 12px 20px; border-radius: 10px; background: ${accentColor}; color: #ffffff; text-decoration: none; font-weight: 600; font-size: 15px; }
    .meta { font-size: 12px; color: #747775; word-break: break-all; margin-top: 4px; }
  </style>
</head>
<body>
  <div class="card">
    <div class="badge">KB Gardens</div>
    <h1>${heading}</h1>
    <p>${message}</p>
    <a class="btn" href="${escapedAppDeepLink}">Return to KB Gardens App</a>
    ${receiptNumber ? `<div class="meta">Receipt: ${receiptNumber}</div>` : ""}
    ${orderId ? `<div class="meta">Payment ID: ${orderId}</div>` : ""}
    ${tracker ? `<div class="meta">Tracker: ${tracker}</div>` : ""}
  </div>
  ${rawPaymentId ? `<script>setTimeout(function () { try { window.location.replace(${JSON.stringify(appDeepLink)}); } catch (e) {} }, 450);</script>` : ""}
</body>
</html>`;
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

function buildReceiptNumber(paymentId, timestampMillis) {
  const isoDate = new Intl.DateTimeFormat("en-CA", { timeZone: "UTC" })
    .format(new Date(timestampMillis))
    .replace(/-/g, "");
  const cleaned = String(paymentId).replace(/[^A-Za-z0-9]/g, "").toUpperCase();
  const suffix = cleaned.slice(0, 6).padEnd(6, "0");
  return `KBG-${isoDate}-${suffix}`;
}

function escapeHtml(raw) {
  return String(raw || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

module.exports = {
  PaymentServiceError,
  createPaymentForResident,
  processGatewayWebhook,
  verifyPaymentStatusForCaller,
  applyGatewaySettlement,
  handlePaymentReturn,
  renderPaymentReturnHtml,
  buildCancelReturnUrl,
  buildReceiptNumber,
};
