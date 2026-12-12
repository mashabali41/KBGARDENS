const crypto = require("crypto");
const { PaymentGateway } = require("./PaymentGateway");

/**
 * Default HMAC-SHA256 hosted-checkout adapter implementing {@link PaymentGateway}.
 *
 * Uses Firebase Secret Manager values injected at runtime:
 * - `apiKey`: Gateway merchant/API key
 * - `secretKey`: Gateway secret used to sign checkout payloads (or authenticate API calls)
 * - `webhookSecret`: Shared HMAC-SHA256 secret used to verify incoming webhook signatures
 *
 * When you select your production gateway (e.g. JazzCash, EasyPaisa, PayFast, Safepay, Stripe),
 * add a dedicated adapter implementing {@link PaymentGateway} and switch it in `gateway/index.js`.
 */
class HmacHostedGateway extends PaymentGateway {
  /**
   * @param {object} config
   * @param {string} config.providerName
   * @param {string} config.checkoutBaseUrl
   * @param {string} config.apiKey
   * @param {string} config.secretKey
   * @param {string} config.webhookSecret
   */
  constructor(config) {
    super();
    this._providerName = (config.providerName || "HOSTED_GATEWAY").trim();
    this.checkoutBaseUrl = (config.checkoutBaseUrl || "").trim();
    this.apiKey = (config.apiKey || "").trim();
    this.secretKey = (config.secretKey || "").trim();
    this.webhookSecret = (config.webhookSecret || "").trim();
  }

  get providerName() {
    return this._providerName;
  }

  async createCheckoutSession(params) {
    if (!this.checkoutBaseUrl) {
      throw new Error("PAYMENT_GATEWAY_CHECKOUT_BASE_URL is not configured.");
    }
    if (!this.apiKey || !this.secretKey) {
      throw new Error(
        "Gateway API credentials are not configured in Firebase Secret Manager (PAYMENT_GATEWAY_API_KEY / PAYMENT_GATEWAY_SECRET_KEY)."
      );
    }

    const gatewayOrderRef = `KBG-GW-${params.paymentId.slice(0, 8).toUpperCase()}`;
    const gatewaySessionId = `sess_${crypto.randomBytes(12).toString("hex")}`;
    const issuedAt = String(Date.now());

    const canonicalPayload = [
      this.apiKey,
      params.paymentId,
      params.billId,
      params.amountPkr.toFixed(2),
      "PKR",
      gatewayOrderRef,
      issuedAt,
    ].join("|");

    const signature = crypto
      .createHmac("sha256", this.secretKey)
      .update(canonicalPayload)
      .digest("hex");

    const url = new URL(this.checkoutBaseUrl);
    url.searchParams.set("merchantKey", this.apiKey);
    url.searchParams.set("paymentId", params.paymentId);
    url.searchParams.set("billId", params.billId);
    url.searchParams.set("orderRef", gatewayOrderRef);
    url.searchParams.set("sessionId", gatewaySessionId);
    url.searchParams.set("amount", params.amountPkr.toFixed(2));
    url.searchParams.set("currency", "PKR");
    url.searchParams.set("ts", issuedAt);
    url.searchParams.set("sig", signature);
    if (params.returnUrl) {
      url.searchParams.set("returnUrl", params.returnUrl);
    }
    if (params.webhookUrl) {
      url.searchParams.set("webhookUrl", params.webhookUrl);
    }

    return {
      checkoutUrl: url.toString(),
      gatewaySessionId,
      gatewayOrderRef,
    };
  }

  verifyAndParseWebhook({ headers, rawBody, body }) {
    if (!this.webhookSecret) {
      return {
        valid: false,
        error: "Gateway webhook secret is not configured on the server.",
      };
    }

    const headerSig = extractSignatureHeader(headers);
    if (!headerSig) {
      return {
        valid: false,
        error: "Missing gateway signature header.",
      };
    }

    const payloadBuffer = Buffer.isBuffer(rawBody)
      ? rawBody
      : Buffer.from(typeof body === "string" ? body : JSON.stringify(body || {}), "utf8");

    const expectedHex = crypto
      .createHmac("sha256", this.webhookSecret)
      .update(payloadBuffer)
      .digest("hex");

    const providedHex = headerSig.replace(/^sha256=/i, "").trim().toLowerCase();
    if (!isHexEqualTimingSafe(expectedHex, providedHex)) {
      return {
        valid: false,
        error: "Invalid gateway webhook signature.",
      };
    }

    const parsedBody = parseJsonBody(body, payloadBuffer);
    if (!parsedBody || typeof parsedBody !== "object") {
      return {
        valid: false,
        error: "Malformed webhook JSON payload.",
      };
    }

    const paymentId = typeof parsedBody.paymentId === "string"
      ? parsedBody.paymentId.trim()
      : "";
    if (!paymentId) {
      return {
        valid: false,
        error: "Webhook payload missing paymentId.",
      };
    }

    const rawOutcome = String(parsedBody.status || parsedBody.event || "")
      .trim()
      .toUpperCase();
    const outcome = mapGatewayOutcome(rawOutcome);
    if (!outcome) {
      return {
        valid: false,
        error: `Unsupported gateway event status: ${rawOutcome || "EMPTY"}`,
      };
    }

    const parsedAmount = Number(parsedBody.amountPkr ?? parsedBody.amount);
    const amountPkr = Number.isFinite(parsedAmount) ? parsedAmount : undefined;

    return {
      valid: true,
      paymentId,
      gatewayTransactionId: typeof parsedBody.gatewayTransactionId === "string"
        ? parsedBody.gatewayTransactionId.trim()
        : (typeof parsedBody.transactionId === "string" ? parsedBody.transactionId.trim() : ""),
      amountPkr,
      outcome,
      failureReason: typeof parsedBody.failureReason === "string"
        ? parsedBody.failureReason.trim()
        : "",
    };
  }
}

function extractSignatureHeader(headers) {
  if (!headers || typeof headers !== "object") return "";
  const candidates = [
    "x-gateway-signature",
    "x-webhook-signature",
    "x-signature",
  ];
  for (const key of candidates) {
    const val = headers[key] || headers[key.toUpperCase()];
    if (typeof val === "string" && val.trim().length > 0) {
      return val.trim();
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

function mapGatewayOutcome(rawStatus) {
  switch (rawStatus) {
    case "PAID":
    case "SUCCEEDED":
    case "SUCCESS":
    case "COMPLETED":
    case "PAYMENT.SUCCEEDED":
      return "PAID";
    case "FAILED":
    case "DECLINED":
    case "ERROR":
    case "PAYMENT.FAILED":
      return "FAILED";
    case "CANCELLED":
    case "CANCELED":
    case "EXPIRED":
    case "PAYMENT.CANCELLED":
      return "CANCELLED";
    default:
      return null;
  }
}

module.exports = { HmacHostedGateway };
