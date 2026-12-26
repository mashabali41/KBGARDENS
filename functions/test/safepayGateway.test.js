const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const { Readable } = require("node:stream");

const { SafepayGateway } = require("../gateway/SafepayGateway");
const { HmacHostedGateway } = require("../gateway/HmacHostedGateway");
const { createPaymentGateway } = require("../gateway");
const { createServer } = require("../server");

test("SafepayGateway creates Flex /order/payments/v3 session, passport tbt, and /embedded checkout URL", async () => {
  const requests = [];
  const mockFetch = async (url, options) => {
    requests.push({ url, options });
    if (url.endsWith("/client/passport/v1/token")) {
      return {
        ok: true,
        status: 200,
        json: async () => ({
          data: "tbt_passport_jwt_abc",
        }),
      };
    }
    return {
      ok: true,
      status: 200,
      json: async () => ({
        data: {
          tracker: {
            token: "track_test_123456",
            state: "TRACKER_STARTED",
          },
        },
      }),
    };
  };

  const gateway = new SafepayGateway({
    environment: "sandbox",
    apiKey: "sec_sandbox_api_key",
    secretKey: "merchant_secret_xyz",
    webhookSecret: "whsec_test",
    fetchImpl: mockFetch,
  });

  const session = await gateway.createCheckoutSession({
    paymentId: "pay_abc12345",
    billId: "bill_01",
    plotId: "St#1_P1",
    residentUid: "uid_1",
    residentName: "Ahmed Khan",
    residentEmail: "ahmed@kb.pk",
    amountPkr: 3250.5,
    utilityType: "WATER",
    billingMonth: "2026-12",
    returnUrl: "https://us-central1-kbg.cloudfunctions.net/paymentReturn",
  });

  assert.equal(gateway.providerName, "SAFEPAY_SANDBOX");
  assert.equal(session.gatewaySessionId, "track_test_123456");
  assert.equal(session.gatewayOrderRef, "KBG-SP-PAY_ABC1");

  assert.equal(requests.length, 2);
  const sessionReq = requests.find((r) => r.url.endsWith("/order/payments/v3/"));
  const passportReq = requests.find((r) => r.url.endsWith("/client/passport/v1/token"));
  assert.ok(sessionReq, "Expected /order/payments/v3/ call");
  assert.ok(passportReq, "Expected /client/passport/v1/token call");
  assert.equal(sessionReq.url, "https://sandbox.api.getsafepay.com/order/payments/v3/");
  assert.equal(sessionReq.options.headers["X-SFPY-MERCHANT-SECRET"], "merchant_secret_xyz");
  assert.equal(passportReq.options.headers["X-SFPY-MERCHANT-SECRET"], "merchant_secret_xyz");

  const sentBody = JSON.parse(sessionReq.options.body);
  assert.equal(sentBody.merchant_api_key, "sec_sandbox_api_key");
  assert.equal(sentBody.intent, "CYBERSOURCE");
  assert.equal(sentBody.mode, "payment");
  assert.equal(sentBody.amount, 325050);
  assert.equal(sentBody.currency, "PKR");
  assert.equal(sentBody.entry_mode, undefined);
  assert.equal(sentBody.metadata.order_id, "pay_abc12345");
  assert.equal(sentBody.metadata.source, "hosted");

  const parsedUrl = new URL(session.checkoutUrl);
  assert.equal(parsedUrl.origin + parsedUrl.pathname, "https://sandbox.api.getsafepay.com/embedded/");
  assert.equal(parsedUrl.searchParams.get("environment"), "sandbox");
  assert.equal(parsedUrl.searchParams.get("tracker"), "track_test_123456");
  assert.equal(parsedUrl.searchParams.get("tbt"), "tbt_passport_jwt_abc");
  assert.equal(parsedUrl.searchParams.get("order_id"), "pay_abc12345");
  assert.equal(parsedUrl.searchParams.get("source"), "hosted");
  assert.equal(
    parsedUrl.searchParams.get("redirect_url"),
    "https://us-central1-kbg.cloudfunctions.net/paymentReturn"
  );
  assert.equal(
    parsedUrl.searchParams.get("cancel_url"),
    "https://us-central1-kbg.cloudfunctions.net/paymentReturn?status=cancelled"
  );
});

test("SafepayGateway targets production /order/payments/v3 and getsafepay.com/embedded/", async () => {
  const requests = [];
  const mockFetch = async (url, options) => {
    requests.push({ url, options });
    if (url.endsWith("/client/passport/v1/token")) {
      return {
        ok: true,
        status: 200,
        json: async () => ({ data: "tbt_live_999" }),
      };
    }
    return {
      ok: true,
      status: 200,
      json: async () => ({
        data: { tracker: { token: "track_v3_999" } },
      }),
    };
  };

  const gateway = new SafepayGateway({
    environment: "production",
    apiKey: "sec_live_api_key",
    secretKey: "merchant_live_secret",
    fetchImpl: mockFetch,
  });

  const session = await gateway.createCheckoutSession({
    paymentId: "pay_live_1",
    billId: "bill_02",
    amountPkr: 1500,
    returnUrl: "",
  });

  assert.equal(gateway.providerName, "SAFEPAY");
  assert.equal(session.gatewaySessionId, "track_v3_999");
  const sessionReq = requests.find((r) => r.url.endsWith("/order/payments/v3/"));
  assert.ok(sessionReq);
  assert.equal(sessionReq.url, "https://api.getsafepay.com/order/payments/v3/");
  const sentBody = JSON.parse(sessionReq.options.body);
  assert.equal(sentBody.merchant_api_key, "sec_live_api_key");
  assert.equal(sentBody.amount, 150000);
  assert.ok(session.checkoutUrl.startsWith("https://getsafepay.com/embedded/?"));
  assert.ok(session.checkoutUrl.includes("tbt=tbt_live_999"));
});

test("SafepayGateway verifies v2 webhook signature with timestamp and parses minor-unit amount", () => {
  const rawSecret = Buffer.from("super_secret_safepay_key_32bytes").toString("base64");
  const fixedNow = Date.parse("2026-12-16T12:00:00.000Z");
  const timestamp = "2026-12-16T11:59:30.000Z";

  const payload = {
    specversion: "1.0",
    id: "evt_safepay_101",
    type: "payment.completed",
    subject: {
      payment: {
        id: "pay_sp_tx_777",
        tracker: "track_test_123456",
        state: "TRACKER_ENDED",
        amount: 450000,
        currency: "PKR",
        metadata: {
          order_id: "pay_abc12345",
        },
      },
    },
  };
  const rawBody = Buffer.from(JSON.stringify(payload), "utf8");
  const sigHex = crypto
    .createHmac("sha256", Buffer.from(rawSecret, "base64"))
    .update(`${timestamp}.`)
    .update(rawBody)
    .digest("hex");

  const gateway = new SafepayGateway({
    environment: "sandbox",
    webhookSecret: rawSecret,
    nowFn: () => fixedNow,
  });

  const verification = gateway.verifyAndParseWebhook({
    headers: {
      "x-sfpy-timestamp": timestamp,
      "x-sfpy-signature": `sha256=${sigHex}`,
      "x-sfpy-event-id": "evt_safepay_101",
    },
    rawBody,
    body: payload,
  });

  assert.equal(verification.valid, true);
  assert.equal(verification.paymentId, "pay_abc12345");
  assert.equal(verification.gatewaySessionId, "track_test_123456");
  assert.equal(verification.gatewayTransactionId, "pay_sp_tx_777");
  assert.equal(verification.eventId, "evt_safepay_101");
  assert.equal(verification.amountPkr, 4500);
  assert.equal(verification.outcome, "PAID");
});

test("SafepayGateway rejects tampered or expired webhooks", () => {
  const secret = "my_utf8_webhook_secret";
  const fixedNow = Date.parse("2026-12-16T12:00:00.000Z");
  const staleTimestamp = "2026-12-16T11:40:00.000Z";
  const rawBody = Buffer.from(JSON.stringify({ type: "payment.completed", order_id: "p1" }), "utf8");
  const validSig = crypto
    .createHmac("sha256", Buffer.from(secret, "utf8"))
    .update(`${staleTimestamp}.`)
    .update(rawBody)
    .digest("hex");

  const gateway = new SafepayGateway({
    webhookSecret: secret,
    nowFn: () => fixedNow,
  });

  const staleResult = gateway.verifyAndParseWebhook({
    headers: {
      "x-sfpy-timestamp": staleTimestamp,
      "x-sfpy-signature": validSig,
    },
    rawBody,
  });
  assert.equal(staleResult.valid, false);

  const badSigResult = gateway.verifyAndParseWebhook({
    headers: {
      "x-sfpy-timestamp": "2026-12-16T11:59:50.000Z",
      "x-sfpy-signature": "00".repeat(32),
    },
    rawBody,
  });
  assert.equal(badSigResult.valid, false);
});

test("SafepayGateway fetchPaymentStatus maps reporter tracker state", async () => {
  const gateway = new SafepayGateway({
    environment: "sandbox",
    secretKey: "merchant_secret",
    fetchImpl: async () => ({
      ok: true,
      status: 200,
      json: async () => ({
        data: {
          token: "track_abc",
          state: "TRACKER_ENDED",
          intent: "CYBERSOURCE",
          amount: 275000,
          reference: "SP-REF-99",
        },
      }),
    }),
  });

  const result = await gateway.fetchPaymentStatus({
    paymentId: "pay_1",
    gatewaySessionId: "track_abc",
  });
  assert.equal(result.supported, true);
  assert.equal(result.outcome, "PAID");
  assert.equal(result.amountPkr, 2750);
  assert.equal(result.gatewayTransactionId, "SP-REF-99");
});

test("createPaymentGateway factory selects Safepay or HmacHostedGateway", () => {
  const spSandbox = createPaymentGateway({ provider: "SAFEPAY", environment: "sandbox" });
  assert.ok(spSandbox instanceof SafepayGateway);
  assert.equal(spSandbox.providerName, "SAFEPAY_SANDBOX");

  const spProd = createPaymentGateway({ provider: "SAFEPAY", environment: "production" });
  assert.ok(spProd instanceof SafepayGateway);
  assert.equal(spProd.providerName, "SAFEPAY");

  const hosted = createPaymentGateway({ provider: "HOSTED_GATEWAY" });
  assert.ok(hosted instanceof HmacHostedGateway);
});

test("Standalone Spark server handles /health, /paymentReturn, /createPayment, and /paymentGatewayWebhook", async () => {
  const store = {
    users: new Map([
      ["uid_res", { uid: "uid_res", name: "Ali", email: "ali@kb.pk", role: "resident", active: true, plotId: "St#1_P1" }],
    ]),
    bills: new Map([
      ["bill_100", { plotId: "St#1_P1", plotNumber: "1", street: "St#1", utilityType: "WATER", billingMonth: "2026-12", amountPkr: 2500, status: "UNPAID" }],
    ]),
    payments: new Map(),
  };

  let nextId = 1;
  function makeDocRef(colName, id) {
    return {
      id,
      async get() {
        const data = store[colName].get(id);
        return { exists: Boolean(data), data: () => data };
      },
    };
  }
  const mockDb = {
    collection(colName) {
      return {
        doc(id) {
          const resolvedId = id || `pay_gen_${nextId++}`;
          return makeDocRef(colName, resolvedId);
        },
        where(field, _op, value) {
          return {
            limit() {
              return {
                async get() {
                  const docs = [];
                  for (const [docId, docData] of store[colName].entries()) {
                    if (docData[field] === value) {
                      docs.push({ ref: makeDocRef(colName, docId) });
                      break;
                    }
                  }
                  return { empty: docs.length === 0, docs };
                },
              };
            },
          };
        },
      };
    },
    async runTransaction(fn) {
      const tx = {
        async get(ref) {
          return ref.get();
        },
        set(ref, data) {
          const col = ref.id.startsWith("pay_") ? "payments" : "bills";
          store[col].set(ref.id, data);
        },
        update(ref, patch) {
          const col = ref.id.startsWith("pay_") ? "payments" : "bills";
          const current = store[col].get(ref.id) || {};
          store[col].set(ref.id, { ...current, ...patch });
        },
      };
      return fn(tx);
    },
  };
  const mockAuth = {
    async verifyIdToken(token) {
      if (token !== "valid-firebase-token") throw new Error("bad token");
      return { uid: "uid_res" };
    },
  };

  const webhookSecret = "spark_webhook_secret_123456";
  const gateway = new SafepayGateway({
    environment: "sandbox",
    apiKey: "sec_test",
    secretKey: "secret_test",
    webhookSecret,
    fetchImpl: async (url) => ({
      ok: true,
      status: 200,
      json: async () =>
        url.endsWith("/client/passport/v1/token")
          ? { data: "tbt_spark_1" }
          : { data: { tracker: { token: "track_spark_1" } } },
    }),
  });

  const server = createServer({
    db: mockDb,
    auth: mockAuth,
    gateway,
    publicBaseUrl: "https://pay.kbgardens.test",
  });

  function invokeServer(method, urlPath, { headers = {}, body = null } = {}) {
    return new Promise((resolve, reject) => {
      const buf = body == null ? Buffer.alloc(0) : (Buffer.isBuffer(body) ? body : Buffer.from(body, "utf8"));
      const req = Readable.from(buf.length > 0 ? [buf] : []);
      req.method = method;
      req.url = urlPath;
      req.headers = { host: "pay.kbgardens.test", ...headers };

      const resHeaders = {};
      const chunks = [];
      let statusCode = 200;
      const res = {
        setHeader(k, v) {
          resHeaders[String(k).toLowerCase()] = v;
        },
        writeHead(code, hdrs = {}) {
          statusCode = code;
          for (const [k, v] of Object.entries(hdrs)) {
            resHeaders[String(k).toLowerCase()] = v;
          }
        },
        end(chunk) {
          if (chunk) chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(String(chunk), "utf8"));
          const text = Buffer.concat(chunks).toString("utf8");
          resolve({
            status: statusCode,
            headers: resHeaders,
            text: async () => text,
            json: async () => JSON.parse(text),
          });
        },
      };
      req.on("error", reject);
      server.emit("request", req, res);
    });
  }

  const healthRes = await invokeServer("GET", "/health");
  assert.equal(healthRes.status, 200);
  const healthJson = await healthRes.json();
  assert.equal(healthJson.ok, true);
  assert.equal(healthJson.provider, "SAFEPAY_SANDBOX");

  const unauthRes = await invokeServer("POST", "/createPayment", {
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ billId: "bill_100" }),
  });
  assert.equal(unauthRes.status, 401);

  const createRes = await invokeServer("POST", "/createPayment", {
    headers: {
      "content-type": "application/json",
      authorization: "Bearer valid-firebase-token",
    },
    body: JSON.stringify({ billId: "bill_100" }),
  });
  assert.equal(createRes.status, 200);
  const createJson = await createRes.json();
  assert.equal(createJson.paymentId, "pay_gen_1");
  assert.ok(createJson.checkoutUrl.includes("tracker=track_spark_1"));
  assert.ok(createJson.checkoutUrl.includes("tbt=tbt_spark_1"));

  const webhookPayload = {
    specversion: "1.0",
    id: "evt_spark_1",
    type: "payment.completed",
    subject: {
      payment: {
        id: "sp_tx_900",
        tracker: "track_spark_1",
        state: "TRACKER_ENDED",
        amount: 250000,
        metadata: { order_id: "pay_gen_1" },
      },
    },
  };
  const rawWebhook = Buffer.from(JSON.stringify(webhookPayload), "utf8");
  const sig = crypto.createHmac("sha256", Buffer.from(webhookSecret, "utf8")).update(rawWebhook).digest("hex");

  const whRes = await invokeServer("POST", "/paymentGatewayWebhook", {
    headers: {
      "content-type": "application/json",
      "x-sfpy-signature": sig,
    },
    body: rawWebhook,
  });
  assert.equal(whRes.status, 200);
  const whJson = await whRes.json();
  assert.equal(whJson.status, "PAID");
  assert.equal(store.bills.get("bill_100").status, "PAID");
  assert.equal(store.payments.get("pay_gen_1").status, "PAID");

  const returnRes = await invokeServer("GET", "/paymentReturn?order_id=pay_gen_1");
  assert.equal(returnRes.status, 200);
  const returnHtml = await returnRes.text();
  assert.ok(returnHtml.includes("Payment Submitted"));
});

test("RedisCache reuses idempotent checkout session, caches payment status, and invalidates on webhook", async () => {
  const { RedisCache } = require("../redisCache");
  const cache = new RedisCache();
  let sessionCallCount = 0;

  const store = {
    users: new Map([["res_1", { active: true, role: "resident", plotId: "St#1_P1", name: "Ahmed" }]]),
    bills: new Map([["bill_200", { plotId: "St#1_P1", plotNumber: "1", street: "St#1", utilityType: "WATER", billingMonth: "2026-12", amountPkr: 1500, status: "UNPAID" }]]),
    payments: new Map(),
  };

  function makeDocRef(collectionName, id) {
    const col = store[collectionName];
    return {
      id,
      async get() {
        const data = col.get(id);
        return { exists: Boolean(data), id, data: () => (data ? { ...data } : undefined) };
      },
    };
  }

  let seq = 1;
  const mockDb = {
    collection(name) {
      return {
        doc(id) {
          return makeDocRef(name, id || `pay_cached_${seq++}`);
        },
        where() {
          return { limit: () => ({ get: async () => ({ empty: true, docs: [] }) }) };
        },
      };
    },
    async runTransaction(fn) {
      const tx = {
        get: async (ref) => ref.get(),
        set: (ref, data) => {
          const col = ref.id.startsWith("bill_") ? store.bills : store.payments;
          col.set(ref.id, { ...data });
        },
        update: (ref, data) => {
          const col = ref.id.startsWith("bill_") ? store.bills : store.payments;
          col.set(ref.id, { ...(col.get(ref.id) || {}), ...data });
        },
      };
      return fn(tx);
    },
  };

  const mockAuth = { verifyIdToken: async () => ({ uid: "res_1" }) };
  const webhookSecret = "whsec_redis_test";
  let statusFetchCount = 0;
  const mockGateway = {
    providerName: "SAFEPAY_SANDBOX",
    async createCheckoutSession({ paymentId }) {
      sessionCallCount += 1;
      return {
        checkoutUrl: `https://sandbox.api.getsafepay.com/embedded/?tracker=trk_${sessionCallCount}&order_id=${paymentId}`,
        gatewaySessionId: `trk_${sessionCallCount}`,
        gatewayOrderRef: `KBG-SP-${sessionCallCount}`,
      };
    },
    async fetchPaymentStatus() {
      statusFetchCount += 1;
      return { supported: true, outcome: "PENDING", gatewayTransactionId: null };
    },
    verifyAndParseWebhook({ headers, rawBody }) {
      const sig = crypto.createHmac("sha256", Buffer.from(webhookSecret, "utf8")).update(rawBody).digest("hex");
      if (headers["x-sfpy-signature"] !== sig) return { valid: false };
      return { valid: true, paymentId: "pay_cached_1", gatewaySessionId: "trk_1", outcome: "PAID", amountPkr: 1500, gatewayTransactionId: "tx_ok_1", eventId: "evt_r1" };
    },
  };

  const server = createServer({ db: mockDb, auth: mockAuth, gateway: mockGateway, cache });

  async function callApi(method, urlPath, { headers = {}, body = "" } = {}) {
    return new Promise((resolve, reject) => {
      const req = Readable.from(body ? [Buffer.from(body)] : []);
      req.method = method;
      req.url = urlPath;
      req.headers = headers;
      const chunks = [];
      const res = {
        statusCode: 200,
        setHeader() {},
        writeHead(code) { this.statusCode = code; },
        end(chunk) {
          if (chunk) chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(String(chunk)));
          const text = Buffer.concat(chunks).toString("utf8");
          resolve({ status: this.statusCode, json: async () => JSON.parse(text) });
        },
      };
      req.on("error", reject);
      server.emit("request", req, res);
    });
  }

  const first = await callApi("POST", "/createPayment", {
    headers: { authorization: "Bearer tok" },
    body: JSON.stringify({ billId: "bill_200" }),
  });
  assert.equal(first.status, 200);
  const firstJson = await first.json();
  assert.equal(firstJson.cachedSession, false);
  assert.equal(sessionCallCount, 1);

  const second = await callApi("POST", "/createPayment", {
    headers: { authorization: "Bearer tok" },
    body: JSON.stringify({ billId: "bill_200" }),
  });
  assert.equal(second.status, 200);
  const secondJson = await second.json();
  assert.equal(secondJson.cachedSession, true);
  assert.equal(secondJson.paymentId, firstJson.paymentId);
  assert.equal(sessionCallCount, 1);

  const check1 = await callApi("POST", "/verifyPaymentStatus", {
    headers: { authorization: "Bearer tok" },
    body: JSON.stringify({ paymentId: firstJson.paymentId }),
  });
  const check1Json = await check1.json();
  assert.equal(check1Json.cached, false);
  assert.equal(statusFetchCount, 1);

  const check2 = await callApi("POST", "/verifyPaymentStatus", {
    headers: { authorization: "Bearer tok" },
    body: JSON.stringify({ paymentId: firstJson.paymentId }),
  });
  const check2Json = await check2.json();
  assert.equal(check2Json.cached, true);
  assert.equal(statusFetchCount, 1);

  const whRaw = Buffer.from(JSON.stringify({ ok: true }), "utf8");
  const sig = crypto.createHmac("sha256", Buffer.from(webhookSecret, "utf8")).update(whRaw).digest("hex");
  const wh = await callApi("POST", "/paymentGatewayWebhook", {
    headers: { "x-sfpy-signature": sig },
    body: whRaw,
  });
  assert.equal(wh.status, 200);

  const health = await callApi("GET", "/health");
  const healthJson = await health.json();
  assert.equal(healthJson.redis.backend, "memory-fallback");
  assert.ok(healthJson.redis.hits >= 2);
});
