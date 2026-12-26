const crypto = require("crypto");
const { PaymentGateway } = require("./PaymentGateway");

const STRIPE_API_BASE = "https://api.stripe.com";
const DEFAULT_TIMESTAMP_TOLERANCE_SEC = 300;

/**
 * Stripe Checkout payment gateway adapter implementing {@link PaymentGateway}.
 *
 * Uses standard Node 20 `fetch` + `crypto` (zero extra npm dependencies) and works in
 * both Firebase Cloud Functions (`functions/index.js`) and the standalone Spark HTTP
 * server (`functions/server.js`).
 *
 * Expected configuration (stored via Firebase Secret Manager or server `.env`):
 * - `secretKey` (`PAYMENT_GATEWAY_SECRET_KEY` or `STRIPE_SECRET_KEY`): `sk_test_...` / `sk_live_...`
 * - `webhookSecret` (`PAYMENT_GATEWAY_WEBHOOK_SECRET` or `STRIPE_WEBHOOK_SECRET`): `whsec_...`
 * - `apiKey` (optional publishable key fallback or secret key if passed as primary key)
 */
class StripeGateway extends PaymentGateway {
  /**
   * @param {object} [config]
   * @param {string} [config.environment] "test" | "sandbox" | "live" | "production"
   * @param {string} [config.apiKey]
   * @param {string} [config.secretKey]
   * @param {string} [config.webhookSecret]
   * @param {Function} [config.fetchImpl] Optional fetch override for testing
   * @param {Function} [config.nowFn] Optional clock override (ms) for testing
   */
  constructor(config = {}) {
    super();
    const rawSecret = String(config.secretKey || "").trim();
    const rawApi = String(config.apiKey || "").trim();
    // Support users who placed `sk_...` into either secretKey or apiKey.
    this.secretKey = rawSecret.startsWith("sk_") || rawSecret.startsWith("rk_")
      ? rawSecret
      : (rawApi.startsWith("sk_") || rawApi.startsWith("rk_") ? rawApi : rawSecret);

    const rawEnv = String(config.environment || "").trim().toLowerCase();
    const keyIndicatesTest = this.secretKey.startsWith("sk_test_") || this.secretKey.startsWith("rk_test_");
    const keyIndicatesLive = this.secretKey.startsWith("sk_live_") || this.secretKey.startsWith("rk_live_");
    if (rawEnv === "production" || rawEnv === "live" || (!rawEnv && keyIndicatesLive)) {
      this.environment = "live";
    } else if (rawEnv === "test" || rawEnv === "sandbox" || keyIndicatesTest || !rawEnv) {
      this.environment = "test";
    } else {
      this.environment = "test";
    }

    this.apiBaseUrl = STRIPE_API_BASE;
    this.webhookSecret = String(config.webhookSecret || "").trim();
    this.fetchImpl = typeof config.fetchImpl === "function" ? config.fetchImpl : fetch;
    this.nowFn = typeof config.nowFn === "function" ? config.nowFn : () => Date.now();
  }

  get providerName() {
    return this.environment === "live" ? "STRIPE" : "STRIPE_TEST";
  }

  async createCheckoutSession(params) {
    if (!this.secretKey) {
      throw new Error(
        "Stripe Secret Key is not configured (set PAYMENT_GATEWAY_SECRET_KEY or STRIPE_SECRET_KEY to your sk_test_... / sk_live_... key)."
      );
    }

    const amountPkr = Number(params.amountPkr);
    if (!Number.isFinite(amountPkr) || amountPkr <= 0) {
      throw new Error("Invalid bill amount for Stripe Checkout.");
    }

    const amountPaisa = Math.round(amountPkr * 100);
    const gatewayOrderRef = `KBG-ST-${params.paymentId.slice(0, 8).toUpperCase()}`;

    const baseReturnUrl = String(params.returnUrl || "").trim();
    const successUrl = baseReturnUrl
      ? appendQueryParams(baseReturnUrl, {
          status: "success",
          paymentId: params.paymentId,
          session_id: "{CHECKOUT_SESSION_ID}",
        })
      : `https://checkout.stripe.com/pay?status=success&paymentId=${encodeURIComponent(params.paymentId)}`;
    const cancelBase = String(params.cancelUrl || "").trim() || baseReturnUrl;
    const cancelUrl = cancelBase
      ? appendQueryParams(cancelBase, {
          status: "cancelled",
          paymentId: params.paymentId,
        })
      : `https://checkout.stripe.com/pay?status=cancelled&paymentId=${encodeURIComponent(params.paymentId)}`;

    const utilityLabel = formatUtilityTitle(params.utilityType);
    const monthLabel = String(params.billingMonth || "").trim();
    const plotLabel = String(params.plotId || "").trim() || "Resident Plot";
    const descriptionParts = [plotLabel];
    if (monthLabel) descriptionParts.push(`Billing Month: ${monthLabel}`);
    descriptionParts.push(`Bill ID: ${params.billId}`);

    const form = new URLSearchParams();
    form.set("mode", "payment");
    form.set("client_reference_id", params.paymentId);
    if (params.residentEmail && String(params.residentEmail).trim()) {
      form.set("customer_email", String(params.residentEmail).trim());
    }
    form.set("payment_method_types[0]", "card");
    form.set("line_items[0][quantity]", "1");
    form.set("line_items[0][price_data][currency]", "pkr");
    form.set("line_items[0][price_data][unit_amount]", String(amountPaisa));
    form.set("line_items[0][price_data][product_data][name]", `KB Gardens ${utilityLabel} Bill`);
    form.set("line_items[0][price_data][product_data][description]", descriptionParts.join(" • "));
    form.set("success_url", successUrl);
    form.set("cancel_url", cancelUrl);
    form.set("metadata[paymentId]", params.paymentId);
    form.set("metadata[billId]", params.billId);
    form.set("metadata[plotId]", plotLabel);
    form.set("payment_intent_data[metadata][paymentId]", params.paymentId);
    form.set("payment_intent_data[metadata][billId]", params.billId);

    const response = await this.fetchImpl(`${this.apiBaseUrl}/v1/checkout/sessions`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${this.secretKey}`,
        "Content-Type": "application/x-www-form-urlencoded",
        Accept: "application/json",
      },
      body: form.toString(),
    });

    const json = await response.json().catch(() => null);
    if (!response.ok || !json || typeof json.url !== "string" || !json.id) {
      const apiErr = json?.error?.message || `Stripe Checkout API returned HTTP ${response.status}.`;
      throw new Error(apiErr);
    }

    return {
      checkoutUrl: json.url,
      gatewaySessionId: String(json.id),
      gatewayOrderRef,
    };
  }

  verifyAndParseWebhook({ headers, rawBody, body }) {
    if (!this.webhookSecret) {
      return {
        valid: false,
        error: "Stripe webhook secret is not configured on the server (PAYMENT_GATEWAY_WEBHOOK_SECRET).",
      };
    }

    const sigHeader = getHeader(headers, ["stripe-signature", "x-stripe-signature"]);
    if (!sigHeader) {
      return {
        valid: false,
        error: "Missing Stripe-Signature header.",
      };
    }

    const { timestampSec, v1Signatures } = parseStripeSignatureHeader(sigHeader);
    if (!Number.isFinite(timestampSec) || v1Signatures.length === 0) {
      return {
        valid: false,
        error: "Malformed Stripe-Signature header.",
      };
    }

    const nowSec = Math.floor(this.nowFn() / 1000);
    if (Math.abs(nowSec - timestampSec) > DEFAULT_TIMESTAMP_TOLERANCE_SEC) {
      return {
        valid: false,
        error: "Stripe webhook timestamp outside allowed 5-minute tolerance window.",
      };
    }

    const payloadString = Buffer.isBuffer(rawBody)
      ? rawBody.toString("utf8")
      : (typeof body === "string" ? body : JSON.stringify(body || {}));

    const signedPayload = `${timestampSec}.${payloadString}`;
    const expectedHex = crypto
      .createHmac("sha256", this.webhookSecret)
      .update(signedPayload, "utf8")
      .digest("hex");

    const sigMatches = v1Signatures.some((provided) => isHexEqualTimingSafe(expectedHex, provided));
    if (!sigMatches) {
      return {
        valid: false,
        error: "Invalid Stripe webhook signature.",
      };
    }

    const event = parseJsonObject(body, payloadString);
    if (!event || typeof event !== "object") {
      return {
        valid: false,
        error: "Malformed Stripe webhook JSON payload.",
      };
    }

    const eventType = String(event.type || "").trim();
    const obj = event.data?.object || {};
    const eventId = typeof event.id === "string" ? event.id.trim() : undefined;

    if (eventType === "checkout.session.completed" || eventType === "checkout.session.async_payment_succeeded") {
      const paymentStatus = String(obj.payment_status || "").trim().toLowerCase();
      if (paymentStatus !== "paid") {
        return {
          valid: true,
          ignored: true,
          reason: `Checkout session status is ${paymentStatus || "unpaid"}; awaiting settlement.`,
        };
      }

      const paymentId = firstNonEmptyString([
        obj.metadata?.paymentId,
        obj.client_reference_id,
      ]);
      const gatewaySessionId = firstNonEmptyString([obj.id]);
      if (!paymentId && !gatewaySessionId) {
        return {
          valid: true,
          ignored: true,
          reason: "Checkout session does not belong to a tracked KB Gardens payment.",
        };
      }

      const totalMinor = Number(obj.amount_total);
      const amountPkr = Number.isFinite(totalMinor) ? totalMinor / 100 : undefined;

      return {
        valid: true,
        paymentId,
        gatewaySessionId,
        gatewayTransactionId: firstNonEmptyString([obj.payment_intent, obj.id]),
        eventId,
        amountPkr,
        outcome: "PAID",
      };
    }

    if (eventType === "checkout.session.async_payment_failed") {
      const paymentId = firstNonEmptyString([obj.metadata?.paymentId, obj.client_reference_id]);
      const gatewaySessionId = firstNonEmptyString([obj.id]);
      if (!paymentId && !gatewaySessionId) {
        return { valid: true, ignored: true, reason: "Unrelated Stripe failure event." };
      }
      return {
        valid: true,
        paymentId,
        gatewaySessionId,
        gatewayTransactionId: firstNonEmptyString([obj.payment_intent, obj.id]),
        eventId,
        outcome: "FAILED",
        failureReason: "Async payment failed on Stripe.",
      };
    }

    if (eventType === "checkout.session.expired") {
      const paymentId = firstNonEmptyString([obj.metadata?.paymentId, obj.client_reference_id]);
      const gatewaySessionId = firstNonEmptyString([obj.id]);
      if (!paymentId && !gatewaySessionId) {
        return { valid: true, ignored: true, reason: "Unrelated expired Stripe session." };
      }
      return {
        valid: true,
        paymentId,
        gatewaySessionId,
        gatewayTransactionId: firstNonEmptyString([obj.id]),
        eventId,
        outcome: "CANCELLED",
        failureReason: "Stripe checkout session expired before completion.",
      };
    }

    if (eventType === "payment_intent.payment_failed") {
      const paymentId = firstNonEmptyString([obj.metadata?.paymentId]);
      if (!paymentId) {
        return { valid: true, ignored: true, reason: "PaymentIntent failed without KB Gardens paymentId metadata." };
      }
      return {
        valid: true,
        paymentId,
        gatewayTransactionId: firstNonEmptyString([obj.id]),
        eventId,
        outcome: "FAILED",
        failureReason: firstNonEmptyString([
          obj.last_payment_error?.message,
          "Card payment was declined by Stripe.",
        ]),
      };
    }

    return {
      valid: true,
      ignored: true,
      reason: `Informational Stripe event '${eventType}' acknowledged.`,
    };
  }

  async fetchPaymentStatus({ gatewaySessionId }) {
    const sessionId = String(gatewaySessionId || "").trim();
    if (!sessionId) {
      return { supported: true, outcome: "PENDING" };
    }
    if (!this.secretKey) {
      throw new Error("Stripe Secret Key is not configured.");
    }

    const response = await this.fetchImpl(
      `${this.apiBaseUrl}/v1/checkout/sessions/${encodeURIComponent(sessionId)}`,
      {
        method: "GET",
        headers: {
          Authorization: `Bearer ${this.secretKey}`,
          Accept: "application/json",
        },
      }
    );

    const json = await response.json().catch(() => null);
    if (!response.ok || !json) {
      const apiErr = json?.error?.message || `Stripe status check returned HTTP ${response.status}.`;
      throw new Error(apiErr);
    }

    const paymentStatus = String(json.payment_status || "").trim().toLowerCase();
    const sessionStatus = String(json.status || "").trim().toLowerCase();
    const totalMinor = Number(json.amount_total);
    const amountPkr = Number.isFinite(totalMinor) ? totalMinor / 100 : undefined;

    if (paymentStatus === "paid") {
      return {
        supported: true,
        outcome: "PAID",
        gatewayTransactionId: firstNonEmptyString([json.payment_intent, json.id]),
        amountPkr,
      };
    }

    if (sessionStatus === "expired") {
      return {
        supported: true,
        outcome: "CANCELLED",
        gatewayTransactionId: firstNonEmptyString([json.id]),
        failureReason: "Stripe checkout session expired.",
      };
    }

    return {
      supported: true,
      outcome: "PENDING",
      gatewayTransactionId: firstNonEmptyString([json.payment_intent, json.id]),
    };
  }
}

function parseStripeSignatureHeader(headerValue) {
  const parts = String(headerValue || "").split(",");
  let timestampSec = NaN;
  const v1Signatures = [];
  for (const part of parts) {
    const eqIdx = part.indexOf("=");
    if (eqIdx <= 0) continue;
    const key = part.slice(0, eqIdx).trim();
    const val = part.slice(eqIdx + 1).trim();
    if (key === "t") {
      const parsed = Number(val);
      if (Number.isFinite(parsed)) timestampSec = parsed;
    } else if (key === "v1" && val) {
      v1Signatures.push(val.toLowerCase());
    }
  }
  return { timestampSec, v1Signatures };
}

function appendQueryParams(baseUrl, params) {
  const u = new URL(baseUrl);
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined && v !== null) {
      // Preserve Stripe's literal `{CHECKOUT_SESSION_ID}` template token unencoded
      if (String(v) === "{CHECKOUT_SESSION_ID}") {
        const sep = u.search ? "&" : "?";
        return `${u.toString()}${sep}${encodeURIComponent(k)}={CHECKOUT_SESSION_ID}`;
      }
      u.searchParams.set(k, String(v));
    }
  }
  return u.toString();
}

function formatUtilityTitle(utilityType) {
  const clean = String(utilityType || "Utility").trim();
  if (!clean) return "Utility";
  return clean.charAt(0).toUpperCase() + clean.slice(1).toLowerCase();
}

function getHeader(headers, keys) {
  if (!headers || typeof headers !== "object") return "";
  const lowerMap = {};
  for (const [k, v] of Object.entries(headers)) {
    lowerMap[k.toLowerCase()] = v;
  }
  for (const candidate of keys) {
    const val = lowerMap[candidate.toLowerCase()];
    if (typeof val === "string" && val.trim().length > 0) {
      return val.trim();
    }
    if (Array.isArray(val) && val.length > 0 && typeof val[0] === "string") {
      return val[0].trim();
    }
  }
  return "";
}

function isHexEqualTimingSafe(expectedHex, providedHex) {
  if (!/^[a-f0-9]+$/i.test(providedHex) || expectedHex.length !== providedHex.length) {
    return false;
  }
  const a = Buffer.from(expectedHex, "hex");
  const b = Buffer.from(providedHex, "hex");
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}

function parseJsonObject(body, payloadString) {
  if (body && typeof body === "object" && !Buffer.isBuffer(body)) {
    return body;
  }
  try {
    return JSON.parse(payloadString);
  } catch {
    return null;
  }
}

function firstNonEmptyString(values) {
  for (const v of values) {
    if (typeof v === "string" && v.trim().length > 0) {
      return v.trim();
    }
  }
  return "";
}

module.exports = { StripeGateway };
