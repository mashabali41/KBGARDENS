const crypto = require("crypto");
const { PaymentGateway } = require("./PaymentGateway");

const SANDBOX_API_BASE = "https://sandbox.api.getsafepay.com";
const PRODUCTION_API_BASE = "https://api.getsafepay.com";
const SANDBOX_CHECKOUT_URL = "https://sandbox.api.getsafepay.com/embedded/";
const PRODUCTION_CHECKOUT_URL = "https://getsafepay.com/embedded/";
const DEFAULT_TIMESTAMP_TOLERANCE_MS = 5 * 60 * 1000;

/**
 * Live Safepay payment gateway adapter (Pakistan PKR cards, wallets & bank checkout)
 * implementing {@link PaymentGateway}.
 *
 * Uses Firebase Secret Manager values injected at runtime:
 * - `apiKey`: Safepay merchant API key (`PAYMENT_GATEWAY_API_KEY`, e.g. `sec_...`)
 * - `secretKey`: Safepay merchant secret (`PAYMENT_GATEWAY_SECRET_KEY`, sent as `X-SFPY-MERCHANT-SECRET` for v3 orders & reporter API)
 * - `webhookSecret`: Safepay webhook signing secret (`PAYMENT_GATEWAY_WEBHOOK_SECRET`)
 */
class SafepayGateway extends PaymentGateway {
  /**
   * @param {object} config
   * @param {string} [config.environment] "sandbox" | "production"
   * @param {string} [config.checkoutBaseUrl]
   * @param {string} [config.apiKey]
   * @param {string} [config.secretKey]
   * @param {string} [config.webhookSecret]
   * @param {Function} [config.fetchImpl] Optional fetch override for testing
   * @param {Function} [config.nowFn] Optional clock override for testing
   */
  constructor(config = {}) {
    super();
    const rawEnv = String(config.environment || "sandbox").trim().toLowerCase();
    this.environment = rawEnv === "production" || rawEnv === "live" ? "production" : "sandbox";
    this.apiBaseUrl = this.environment === "production" ? PRODUCTION_API_BASE : SANDBOX_API_BASE;

    const customCheckout = String(config.checkoutBaseUrl || "").trim();
    const isPlaceholder = customCheckout.includes(".example");
    this.checkoutBaseUrl = customCheckout && !isPlaceholder
      ? customCheckout
      : (this.environment === "production" ? PRODUCTION_CHECKOUT_URL : SANDBOX_CHECKOUT_URL);

    this.apiKey = String(config.apiKey || "").trim();
    this.secretKey = String(config.secretKey || "").trim();
    this.webhookSecret = String(config.webhookSecret || "").trim();
    this.fetchImpl = typeof config.fetchImpl === "function" ? config.fetchImpl : fetch;
    this.nowFn = typeof config.nowFn === "function" ? config.nowFn : () => Date.now();
  }

  get providerName() {
    return this.environment === "production" ? "SAFEPAY" : "SAFEPAY_SANDBOX";
  }

  async createCheckoutSession(params) {
    if (!this.apiKey) {
      throw new Error(
        "Safepay API key is not configured in Firebase Secret Manager (PAYMENT_GATEWAY_API_KEY)."
      );
    }
    if (!this.secretKey) {
      throw new Error(
        "Safepay secret key is not configured (PAYMENT_GATEWAY_SECRET_KEY)."
      );
    }

    const amountPkr = Number(params.amountPkr);
    if (!Number.isFinite(amountPkr) || amountPkr <= 0) {
      throw new Error("Invalid bill amount for Safepay checkout.");
    }

    const [trackerToken, passportToken] = await Promise.all([
      this._initializeTracker(params, amountPkr),
      this._createPassportToken(),
    ]);
    const gatewayOrderRef = `KBG-SP-${params.paymentId.slice(0, 8).toUpperCase()}`;

    const checkoutUrl = new URL(this.checkoutBaseUrl);
    checkoutUrl.searchParams.set("environment", this.environment);
    checkoutUrl.searchParams.set("tracker", trackerToken);
    checkoutUrl.searchParams.set("tbt", passportToken);
    checkoutUrl.searchParams.set("source", "hosted");
    checkoutUrl.searchParams.set("order_id", params.paymentId);

    if (params.returnUrl) {
      checkoutUrl.searchParams.set("redirect_url", params.returnUrl);
      const cancelUrl = params.cancelUrl || buildCancelUrl(params.returnUrl);
      checkoutUrl.searchParams.set("cancel_url", cancelUrl);
    }

    return {
      checkoutUrl: checkoutUrl.toString(),
      gatewaySessionId: trackerToken,
      gatewayOrderRef,
    };
  }

  /**
   * Initializes a Safepay Flex checkout tracker in minor units (paisa) so
   * Safepay's `/embedded/` checkout displays guest card and local payment methods
   * without forcing a Safepay wallet login screen.
   */
  async _initializeTracker(params, amountPkr) {
    const amountPaisa = Math.round(amountPkr * 100);
    const payload = {
      merchant_api_key: this.apiKey,
      intent: "CYBERSOURCE",
      mode: "payment",
      currency: "PKR",
      amount: amountPaisa,
      include_fees: true,
      metadata: {
        source: "hosted",
        order_id: params.paymentId,
      },
    };

    const responseJson = await this._postSafepayJson("/order/payments/v3/", payload);
    const trackerToken =
      responseJson?.data?.tracker?.token ||
      responseJson?.data?.token ||
      "";
    if (typeof trackerToken !== "string" || !trackerToken.trim()) {
      throw new Error("Safepay response did not include a tracker token.");
    }
    return trackerToken.trim();
  }

  /**
   * Generates a short-lived Passport TBT token required to authenticate
   * Safepay's hosted `/embedded/` checkout page.
   */
  async _createPassportToken() {
    const responseJson = await this._postSafepayJson("/client/passport/v1/token", {});
    const token =
      typeof responseJson?.data === "string"
        ? responseJson.data.trim()
        : firstNonEmptyString([responseJson?.data?.token]);
    if (!token) {
      throw new Error("Safepay response did not include a passport token.");
    }
    return token;
  }

  async _postSafepayJson(path, payload) {
    const endpoint = `${this.apiBaseUrl}${path}`;
    const response = await this.fetchImpl(endpoint, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-SFPY-MERCHANT-SECRET": this.secretKey,
      },
      body: JSON.stringify(payload),
    });

    const responseJson = await response.json().catch(() => null);
    if (!response.ok) {
      const apiError = extractSafepayError(responseJson) || `Safepay API returned HTTP ${response.status}.`;
      throw new Error(apiError);
    }
    return responseJson;
  }

  verifyAndParseWebhook({ headers, rawBody, body }) {
    if (!this.webhookSecret) {
      return {
        valid: false,
        error: "Safepay webhook secret is not configured on the server.",
      };
    }

    const signatureHeader = getHeader(headers, [
      "x-sfpy-signature",
      "x-gateway-signature",
      "x-webhook-signature",
    ]);
    if (!signatureHeader) {
      return {
        valid: false,
        error: "Missing X-SFPY-SIGNATURE webhook header.",
      };
    }

    const payloadBuffer = Buffer.isBuffer(rawBody)
      ? rawBody
      : Buffer.from(typeof body === "string" ? body : JSON.stringify(body || {}), "utf8");

    const timestampHeader = getHeader(headers, ["x-sfpy-timestamp"]);
    if (timestampHeader) {
      const parsedTs = Date.parse(timestampHeader);
      if (!Number.isFinite(parsedTs)) {
        return {
          valid: false,
          error: "Invalid X-SFPY-TIMESTAMP header.",
        };
      }
      if (Math.abs(this.nowFn() - parsedTs) > DEFAULT_TIMESTAMP_TOLERANCE_MS) {
        return {
          valid: false,
          error: "Safepay webhook timestamp outside allowed tolerance window.",
        };
      }
    }

    const signedPayload = timestampHeader
      ? Buffer.concat([Buffer.from(`${timestampHeader}.`, "utf8"), payloadBuffer])
      : payloadBuffer;

    if (!verifyHmacAcrossSecretEncodings(this.webhookSecret, signedPayload, signatureHeader)) {
      return {
        valid: false,
        error: "Invalid Safepay webhook signature.",
      };
    }

    const parsedBody = parseJsonBody(body, payloadBuffer);
    if (!parsedBody || typeof parsedBody !== "object") {
      return {
        valid: false,
        error: "Malformed Safepay webhook JSON payload.",
      };
    }

    const eventType = String(
      parsedBody.type ||
      getHeader(headers, ["x-sfpy-event-type"]) ||
      ""
    ).trim().toUpperCase();

    const paymentNode = parsedBody?.subject?.payment || null;
    const notificationNode = parsedBody?.data?.notification || parsedBody?.data || null;
    const target = paymentNode || notificationNode || parsedBody;

    const metadata = target?.metadata || parsedBody?.metadata || {};
    const paymentId = firstNonEmptyString([
      metadata?.order_id,
      metadata?.paymentId,
      target?.order_id,
      target?.paymentId,
      parsedBody?.order_id,
      parsedBody?.paymentId,
    ]);

    const gatewaySessionId = firstNonEmptyString([
      typeof target?.tracker === "string" ? target.tracker : target?.tracker?.token,
      target?.token,
      parsedBody?.tracker,
    ]);

    if (!paymentId && !gatewaySessionId) {
      return {
        valid: false,
        error: "Safepay webhook missing order_id and tracker token.",
      };
    }

    const rawState = String(
      target?.state ||
      target?.status ||
      eventType ||
      ""
    ).trim().toUpperCase();

    const outcome = mapSafepayOutcome(eventType) || mapSafepayOutcome(rawState);
    if (!outcome) {
      return {
        valid: false,
        error: `Unsupported Safepay event/state: ${eventType || rawState || "EMPTY"}`,
      };
    }

    // Safepay v2 `subject.payment.amount` is in minor units (paisa).
    let amountPkr;
    if (paymentNode && Number.isFinite(Number(paymentNode.amount))) {
      amountPkr = Number(paymentNode.amount) / 100;
    } else if (Number.isFinite(Number(target?.amount))) {
      const numericAmount = Number(target.amount);
      // Support both explicit PKR decimals/numbers in v1 notifications and minor units
      amountPkr = target?.amount_in_paisa === true || parsedBody?.specversion
        ? numericAmount / 100
        : numericAmount;
    }

    const gatewayTransactionId = firstNonEmptyString([
      target?.id,
      target?.reference,
      target?.transaction_id,
      gatewaySessionId,
    ]);

    const eventId = firstNonEmptyString([
      getHeader(headers, ["x-sfpy-event-id"]),
      parsedBody?.id,
    ]);

    return {
      valid: true,
      paymentId,
      gatewaySessionId,
      gatewayTransactionId,
      eventId,
      amountPkr,
      outcome,
      failureReason: firstNonEmptyString([
        target?.failure_reason,
        target?.failureReason,
        target?.message,
      ]),
    };
  }

  async fetchPaymentStatus({ gatewaySessionId }) {
    const tracker = String(gatewaySessionId || "").trim();
    if (!tracker) {
      return { supported: true, outcome: "PENDING" };
    }

    const headers = {
      Accept: "application/json",
    };
    if (this.secretKey) {
      headers["X-SFPY-MERCHANT-SECRET"] = this.secretKey;
    }

    const response = await this.fetchImpl(
      `${this.apiBaseUrl}/reporter/api/v1/payments/${encodeURIComponent(tracker)}`,
      { method: "GET", headers }
    );
    const json = await response.json().catch(() => null);
    if (!response.ok || !json?.data) {
      const msg = extractSafepayError(json) || `Safepay status check returned HTTP ${response.status}.`;
      throw new Error(msg);
    }

    const data = json.data;
    const state = String(data.state || data.status || "").trim().toUpperCase();
    const outcome = mapSafepayOutcome(state) || "PENDING";
    const parsedAmount = Number(data.amount);
    const amountPkr = Number.isFinite(parsedAmount)
      ? (data.intent ? parsedAmount / 100 : parsedAmount)
      : undefined;

    return {
      supported: true,
      outcome,
      gatewayTransactionId: firstNonEmptyString([data.reference, data.id, data.token, tracker]),
      amountPkr,
      failureReason: outcome === "FAILED" || outcome === "CANCELLED"
        ? `Safepay tracker status: ${state}`
        : "",
    };
  }
}

function buildCancelUrl(returnUrl) {
  try {
    const url = new URL(returnUrl);
    url.searchParams.set("status", "cancelled");
    return url.toString();
  } catch {
    return returnUrl;
  }
}

function extractSafepayError(json) {
  if (!json || typeof json !== "object") return "";
  if (Array.isArray(json?.status?.errors) && json.status.errors.length > 0) {
    return json.status.errors.map((e) => (typeof e === "string" ? e : e?.message || JSON.stringify(e))).join("; ");
  }
  return firstNonEmptyString([json?.status?.message, json?.error, json?.message]);
}

function getHeader(headers, candidates) {
  if (!headers || typeof headers !== "object") return "";
  const lowerMap = {};
  for (const [k, v] of Object.entries(headers)) {
    lowerMap[String(k).toLowerCase()] = v;
  }
  for (const key of candidates) {
    const val = lowerMap[key.toLowerCase()];
    if (typeof val === "string" && val.trim().length > 0) {
      return val.trim();
    }
  }
  return "";
}

function verifyHmacAcrossSecretEncodings(secret, payloadBuffer, signatureHeader) {
  const providedHex = String(signatureHeader || "")
    .replace(/^sha256=/i, "")
    .trim()
    .toLowerCase();
  if (!/^[a-f0-9]+$/i.test(providedHex)) {
    return false;
  }

  const candidateKeys = [Buffer.from(secret, "utf8")];
  // Safepay v2 secrets may be base64-encoded strings
  if (/^[A-Za-z0-9+/=]+$/.test(secret) && secret.length >= 16) {
    const decoded = Buffer.from(secret, "base64");
    if (decoded.length > 0) {
      candidateKeys.push(decoded);
    }
  }

  const providedBuf = Buffer.from(providedHex, "hex");
  return candidateKeys.some((keyBuf) => {
    const expectedHex = crypto.createHmac("sha256", keyBuf).update(payloadBuffer).digest("hex");
    const expectedBuf = Buffer.from(expectedHex, "hex");
    return expectedBuf.length === providedBuf.length && crypto.timingSafeEqual(expectedBuf, providedBuf);
  });
}

function parseJsonBody(body, rawBuffer) {
  if (body && typeof body === "object" && !Buffer.isBuffer(body)) {
    return body;
  }
  try {
    return JSON.parse(rawBuffer.toString("utf8"));
  } catch {
    return null;
  }
}

function firstNonEmptyString(values) {
  for (const val of values) {
    if (typeof val === "string" && val.trim().length > 0) {
      return val.trim();
    }
  }
  return "";
}

function mapSafepayOutcome(rawStatus) {
  switch (String(rawStatus || "").trim().toUpperCase()) {
    case "PAYMENT.COMPLETED":
    case "PAYMENT.SUCCEEDED":
    case "TRACKER_ENDED":
    case "TRACKER_COMPLETE":
    case "TRACKER_COMPLETED":
    case "COMPLETED":
    case "PAID":
    case "SUCCEEDED":
    case "SUCCESS":
      return "PAID";
    case "PAYMENT.FAILED":
    case "TRACKER_FAILED":
    case "FAILED":
    case "DECLINED":
    case "ERROR":
      return "FAILED";
    case "PAYMENT.CANCELLED":
    case "PAYMENT.CANCELED":
    case "TRACKER_CANCELLED":
    case "TRACKER_CANCELED":
    case "TRACKER_EXPIRED":
    case "CANCELLED":
    case "CANCELED":
    case "EXPIRED":
      return "CANCELLED";
    default:
      return null;
  }
}

module.exports = { SafepayGateway };
