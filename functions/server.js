const http = require("http");
const fs = require("fs");
const path = require("path");
const { createPaymentGateway } = require("./gateway");
const { createRedisCacheFromEnv } = require("./redisCache");
const {
  PaymentServiceError,
  createPaymentForResident,
  processGatewayWebhook,
  verifyPaymentStatusForCaller,
  handlePaymentReturn,
  buildCancelReturnUrl,
} = require("./paymentService");

/**
 * Standalone Spark-compatible HTTP server for live Safepay payments.
 *
 * Works with Firebase Auth + Cloud Firestore on the FREE Firebase Spark plan
 * (no Firebase Blaze Cloud Functions deployment required). Host on Render,
 * Railway, Koyeb, Fly.io, or locally with cloudflared/ngrok.
 */
loadDotEnv(path.join(__dirname, ".env"));

function getFirebaseAdmin() {
  return require("firebase-admin");
}

function initFirebaseAdmin() {
  const admin = getFirebaseAdmin();
  if (admin.apps.length > 0) return admin.app();

  const rawJson = (process.env.FIREBASE_SERVICE_ACCOUNT_JSON || "").trim();
  if (rawJson) {
    const decoded = rawJson.startsWith("{")
      ? rawJson
      : Buffer.from(rawJson, "base64").toString("utf8");
    const serviceAccount = JSON.parse(decoded);
    return admin.initializeApp({
      credential: admin.credential.cert(serviceAccount),
    });
  }

  // Uses GOOGLE_APPLICATION_CREDENTIALS or ADC if present
  return admin.initializeApp();
}

function buildGatewayFromEnv() {
  return createPaymentGateway({
    provider: process.env.PAYMENT_GATEWAY_PROVIDER || "STRIPE",
    environment: process.env.PAYMENT_GATEWAY_ENV || "",
    checkoutBaseUrl: process.env.PAYMENT_GATEWAY_CHECKOUT_BASE_URL || "",
    apiKey:
      process.env.PAYMENT_GATEWAY_API_KEY ||
      process.env.STRIPE_PUBLISHABLE_KEY ||
      process.env.SAFEPAY_API_KEY ||
      "",
    secretKey:
      process.env.PAYMENT_GATEWAY_SECRET_KEY ||
      process.env.STRIPE_SECRET_KEY ||
      process.env.SAFEPAY_SECRET_KEY ||
      "",
    webhookSecret:
      process.env.PAYMENT_GATEWAY_WEBHOOK_SECRET ||
      process.env.STRIPE_WEBHOOK_SECRET ||
      process.env.SAFEPAY_WEBHOOK_SECRET ||
      "",
  });
}

function createServer({ db, auth, gateway, publicBaseUrl = "", cache = null } = {}) {
  const resolvedDb = db || getFirebaseAdmin().firestore();
  const resolvedAuth = auth || getFirebaseAdmin().auth();
  const activeCache = cache || createRedisCacheFromEnv();

  return http.createServer(async (req, res) => {
    setCorsHeaders(res);
    if (req.method === "OPTIONS") {
      res.writeHead(204);
      res.end();
      return;
    }

    const requestUrl = new URL(req.url || "/", "http://localhost");
    const pathname = requestUrl.pathname.replace(/\/+$/, "") || "/";
    const activeGateway = gateway || buildGatewayFromEnv();

    try {
      if (req.method === "GET" && (pathname === "/" || pathname === "/health")) {
        sendJson(res, 200, {
          ok: true,
          service: "kb-gardens-payment-gateway",
          provider: activeGateway.providerName,
          environment: process.env.PAYMENT_GATEWAY_ENV || "test",
          redis: activeCache.status(),
        });
        return;
      }

      if (req.method === "GET" && pathname === "/paymentReturn") {
        const query = Object.fromEntries(requestUrl.searchParams.entries());
        const html = await handlePaymentReturn({
          db: resolvedDb,
          gateway: activeGateway,
          query,
          cache: activeCache,
        });
        res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
        res.end(html);
        return;
      }

      if (req.method === "POST" && pathname === "/paymentGatewayWebhook") {
        const rawBody = await readRawBody(req);
        const body = tryParseJson(rawBody);
        const result = await processGatewayWebhook({
          db: resolvedDb,
          gateway: activeGateway,
          headers: req.headers,
          rawBody,
          body,
          cache: activeCache,
        });
        sendJson(res, result.statusCode, result.body);
        return;
      }

      if (req.method === "POST" && pathname === "/createPayment") {
        const decodedToken = await authenticateBearer(req, resolvedAuth);
        const rawBody = await readRawBody(req);
        const body = tryParseJson(rawBody) || {};
        const baseUrl = resolvePublicBaseUrl(req, publicBaseUrl || process.env.PUBLIC_BASE_URL || "");
        const returnUrl = (process.env.PAYMENT_RETURN_URL || "").trim() ||
          (baseUrl ? `${baseUrl}/paymentReturn` : "");
        const webhookUrl = baseUrl ? `${baseUrl}/paymentGatewayWebhook` : "";

        const result = await createPaymentForResident({
          db: resolvedDb,
          gateway: activeGateway,
          uid: decodedToken.uid,
          billId: body.billId,
          returnUrl,
          cancelUrl: buildCancelReturnUrl(returnUrl),
          webhookUrl,
          cache: activeCache,
        });
        sendJson(res, 200, result);
        return;
      }

      if (req.method === "POST" && pathname === "/verifyPaymentStatus") {
        const decodedToken = await authenticateBearer(req, resolvedAuth);
        const rawBody = await readRawBody(req);
        const body = tryParseJson(rawBody) || {};
        const result = await verifyPaymentStatusForCaller({
          db: resolvedDb,
          gateway: activeGateway,
          uid: decodedToken.uid,
          paymentId: body.paymentId,
          cache: activeCache,
        });
        sendJson(res, 200, result);
        return;
      }

      sendJson(res, 404, { error: "Endpoint not found." });
    } catch (err) {
      if (err instanceof PaymentServiceError) {
        sendJson(res, err.httpStatus, { error: err.message, code: err.code });
        return;
      }
      sendJson(res, 500, {
        error: err && err.message ? err.message : "Internal payment server error.",
      });
    }
  });
}

async function authenticateBearer(req, auth) {
  const header = String(req.headers.authorization || req.headers.Authorization || "").trim();
  const match = /^Bearer\s+(.+)$/i.exec(header);
  if (!match || !match[1]) {
    throw new PaymentServiceError("unauthenticated", 401, "Sign in to access online payments.");
  }
  try {
    return await auth.verifyIdToken(match[1].trim());
  } catch {
    throw new PaymentServiceError("unauthenticated", 401, "Invalid or expired Firebase session.");
  }
}

function resolvePublicBaseUrl(req, configuredBaseUrl) {
  const trimmed = String(configuredBaseUrl || "").trim().replace(/\/+$/, "");
  if (trimmed && !trimmed.includes(".example")) {
    return trimmed;
  }
  const proto = String(req.headers["x-forwarded-proto"] || "https").split(",")[0].trim();
  const host = String(req.headers["x-forwarded-host"] || req.headers.host || "").split(",")[0].trim();
  return host ? `${proto}://${host}` : "";
}

function readRawBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let totalBytes = 0;
    req.on("data", (chunk) => {
      totalBytes += chunk.length;
      if (totalBytes > 1024 * 1024) {
        reject(new PaymentServiceError("invalid-argument", 413, "Request payload too large."));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => resolve(Buffer.concat(chunks)));
    req.on("error", reject);
  });
}

function tryParseJson(buffer) {
  if (!buffer || buffer.length === 0) return null;
  try {
    return JSON.parse(buffer.toString("utf8"));
  } catch {
    return null;
  }
}

function sendJson(res, statusCode, payload) {
  res.writeHead(statusCode, { "Content-Type": "application/json; charset=utf-8" });
  res.end(JSON.stringify(payload));
}

function setCorsHeaders(res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type, Authorization");
}

function loadDotEnv(filePath) {
  if (!fs.existsSync(filePath)) return;
  const lines = fs.readFileSync(filePath, "utf8").split(/\r?\n/);
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i].trim();
    if (!line || line.startsWith("#")) continue;
    const eqIndex = line.indexOf("=");
    if (eqIndex <= 0) continue;
    const key = line.slice(0, eqIndex).trim();
    let val = line.slice(eqIndex + 1).trim();

    // Support pretty-printed multi-line JSON blocks (e.g. FIREBASE_SERVICE_ACCOUNT_JSON)
    const quoteChar = val.startsWith("\"") || val.startsWith("'") ? val[0] : "";
    const unquotedStart = quoteChar ? val.slice(1) : val;
    if (unquotedStart.startsWith("{")) {
      const stripClosingEnvQuote = (text) =>
        quoteChar ? text.replace(new RegExp(`${quoteChar}\\s*$`), "") : text;
      let rawAcc = unquotedStart;
      let candidate = stripClosingEnvQuote(rawAcc);
      let parsed = tryParseJson(Buffer.from(candidate));
      while (!parsed && i + 1 < lines.length) {
        const nextRaw = lines[i + 1];
        if (/^\s*[A-Za-z_][A-Za-z0-9_]*\s*=/.test(nextRaw)) break;
        i++;
        rawAcc += "\n" + nextRaw;
        candidate = stripClosingEnvQuote(rawAcc);
        parsed = tryParseJson(Buffer.from(candidate));
      }
      val = parsed ? candidate : val.replace(/^["']|["']$/g, "");
    } else {
      val = val.replace(/^["']|["']$/g, "");
    }

    if (!(key in process.env)) {
      process.env[key] = val;
    }
  }
}

if (require.main === module) {
  initFirebaseAdmin();
  const port = Number(process.env.PORT || 8080);
  const server = createServer();
  server.listen(port, "0.0.0.0", () => {
    const gw = buildGatewayFromEnv();
    console.log(`KB Gardens payment gateway server listening on port ${port} (${gw.providerName})`);
  });
}

module.exports = { createServer, buildGatewayFromEnv };
