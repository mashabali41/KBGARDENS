const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const { Readable } = require("node:stream");

const { StripeGateway } = require("../gateway/StripeGateway");
const { createPaymentGateway } = require("../gateway");
const { processGatewayWebhook, handlePaymentReturn, renderPaymentReturnHtml } = require("../paymentService");
const { createServer } = require("../server");

function buildStripeSignatureHeader(secret, timestampSec, payloadBufferOrString) {
  const payloadStr = Buffer.isBuffer(payloadBufferOrString)
    ? payloadBufferOrString.toString("utf8")
    : String(payloadBufferOrString);
  const sig = crypto
    .createHmac("sha256", secret)
    .update(`${timestampSec}.${payloadStr}`, "utf8")
    .digest("hex");
  return `t=${timestampSec},v1=${sig}`;
}

test("createPaymentGateway resolves STRIPE variants and auto-detects live vs test mode", () => {
  const testGw = createPaymentGateway({
    provider: "STRIPE",
    environment: "test",
    secretKey: "sk_test_123",
    webhookSecret: "whsec_test_123",
  });
  assert.ok(testGw instanceof StripeGateway);
  assert.equal(testGw.providerName, "STRIPE_TEST");

  const liveGw = createPaymentGateway({
    provider: "STRIPE_LIVE",
    secretKey: "sk_live_abc",
    webhookSecret: "whsec_live_abc",
  });
  assert.ok(liveGw instanceof StripeGateway);
  assert.equal(liveGw.providerName, "STRIPE");
});

test("StripeGateway.createCheckoutSession sends PKR minor-unit Checkout request with unencoded session template", async () => {
  let capturedUrl = "";
  let capturedOptions = null;

  const mockFetch = async (url, options) => {
    capturedUrl = url;
    capturedOptions = options;
    return {
      ok: true,
      status: 200,
      json: async () => ({
        id: "cs_test_a1b2c3d4",
        url: "https://checkout.stripe.com/c/pay/cs_test_a1b2c3d4#fidkdWxOYHw",
      }),
    };
  };

  const gateway = new StripeGateway({
    environment: "test",
    secretKey: "sk_test_51MockKey",
    webhookSecret: "whsec_mock",
    fetchImpl: mockFetch,
  });

  const result = await gateway.createCheckoutSession({
    paymentId: "pay_1234567890",
    billId: "bill_999",
    plotId: "st3_p2",
    residentEmail: "resident@kbgardens.pk",
    amountPkr: 4250,
    utilityType: "WATER",
    billingMonth: "2026-12",
    returnUrl: "https://kb-gardens.example/paymentReturn",
  });

  assert.equal(capturedUrl, "https://api.stripe.com/v1/checkout/sessions");
  assert.equal(capturedOptions.method, "POST");
  assert.equal(capturedOptions.headers.Authorization, "Bearer sk_test_51MockKey");
  assert.equal(capturedOptions.headers["Content-Type"], "application/x-www-form-urlencoded");

  const form = new URLSearchParams(capturedOptions.body);
  assert.equal(form.get("mode"), "payment");
  assert.equal(form.has("payment_method_types[0]"), false);
  assert.equal(form.get("client_reference_id"), "pay_1234567890");
  assert.equal(form.get("customer_email"), "resident@kbgardens.pk");
  assert.equal(form.get("line_items[0][price_data][currency]"), "pkr");
  assert.equal(form.get("line_items[0][price_data][unit_amount]"), "425000");
  assert.equal(form.get("metadata[paymentId]"), "pay_1234567890");
  assert.equal(form.get("metadata[billId]"), "bill_999");
  assert.equal(form.get("metadata[plotId]"), "st3_p2");
  assert.equal(form.get("payment_intent_data[metadata][paymentId]"), "pay_1234567890");
  assert.equal(
    form.get("success_url"),
    "https://kb-gardens.example/paymentReturn?status=success&paymentId=pay_1234567890&session_id={CHECKOUT_SESSION_ID}"
  );
  assert.equal(
    form.get("cancel_url"),
    "https://kb-gardens.example/paymentReturn?status=cancelled&paymentId=pay_1234567890"
  );

  assert.equal(result.gatewaySessionId, "cs_test_a1b2c3d4");
  assert.equal(result.checkoutUrl, "https://checkout.stripe.com/c/pay/cs_test_a1b2c3d4#fidkdWxOYHw");
  assert.equal(result.gatewayOrderRef, "KBG-ST-PAY_1234");
});

test("StripeGateway.verifyAndParseWebhook verifies HMAC-SHA256 Stripe-Signature and parses completed checkout", () => {
  const secret = "whsec_test_secret_value";
  const fixedNowMs = 1797200000 * 1000;
  const timestampSec = 1797199950;

  const eventPayload = {
    id: "evt_stripe_001",
    type: "checkout.session.completed",
    data: {
      object: {
        id: "cs_test_session_1",
        payment_intent: "pi_3MockIntent001",
        payment_status: "paid",
        amount_total: 350000,
        client_reference_id: "pay_order_1",
        metadata: {
          paymentId: "pay_order_1",
          billId: "bill_1",
        },
      },
    },
  };
  const rawBody = Buffer.from(JSON.stringify(eventPayload), "utf8");
  const sigHeader = buildStripeSignatureHeader(secret, timestampSec, rawBody);

  const gateway = new StripeGateway({
    secretKey: "sk_test_123",
    webhookSecret: secret,
    nowFn: () => fixedNowMs,
  });

  const parsed = gateway.verifyAndParseWebhook({
    headers: { "Stripe-Signature": sigHeader },
    rawBody,
    body: eventPayload,
  });

  assert.equal(parsed.valid, true);
  assert.equal(parsed.paymentId, "pay_order_1");
  assert.equal(parsed.gatewaySessionId, "cs_test_session_1");
  assert.equal(parsed.gatewayTransactionId, "pi_3MockIntent001");
  assert.equal(parsed.eventId, "evt_stripe_001");
  assert.equal(parsed.amountPkr, 3500);
  assert.equal(parsed.outcome, "PAID");
});

test("StripeGateway.verifyAndParseWebhook rejects bad signature and expired timestamp", () => {
  const secret = "whsec_test_secret_value";
  const fixedNowMs = 1797200000 * 1000;
  const payload = { id: "evt_1", type: "checkout.session.completed", data: { object: {} } };
  const rawBody = Buffer.from(JSON.stringify(payload), "utf8");

  const gateway = new StripeGateway({
    secretKey: "sk_test_123",
    webhookSecret: secret,
    nowFn: () => fixedNowMs,
  });

  const badSig = gateway.verifyAndParseWebhook({
    headers: { "stripe-signature": `t=1797199990,v1=${"0".repeat(64)}` },
    rawBody,
    body: payload,
  });
  assert.equal(badSig.valid, false);
  assert.match(badSig.error, /Invalid Stripe webhook signature/);

  const staleHeader = buildStripeSignatureHeader(secret, 1797200000 - 600, rawBody);
  const stale = gateway.verifyAndParseWebhook({
    headers: { "stripe-signature": staleHeader },
    rawBody,
    body: payload,
  });
  assert.equal(stale.valid, false);
  assert.match(stale.error, /tolerance window/);
});

test("StripeGateway.verifyAndParseWebhook maps failed, expired, and informational events", () => {
  const secret = "whsec_test_secret_value";
  const nowSec = 1797200000;
  const gateway = new StripeGateway({
    secretKey: "sk_test_123",
    webhookSecret: secret,
    nowFn: () => nowSec * 1000,
  });

  const signAndParse = (payload) => {
    const rawBody = Buffer.from(JSON.stringify(payload), "utf8");
    return gateway.verifyAndParseWebhook({
      headers: { "stripe-signature": buildStripeSignatureHeader(secret, nowSec, rawBody) },
      rawBody,
      body: payload,
    });
  };

  const failed = signAndParse({
    id: "evt_fail_1",
    type: "payment_intent.payment_failed",
    data: {
      object: {
        id: "pi_fail_1",
        metadata: { paymentId: "pay_fail_1" },
        last_payment_error: { message: "Your card has insufficient funds." },
      },
    },
  });
  assert.equal(failed.valid, true);
  assert.equal(failed.outcome, "FAILED");
  assert.equal(failed.paymentId, "pay_fail_1");
  assert.equal(failed.failureReason, "Your card has insufficient funds.");

  const expired = signAndParse({
    id: "evt_exp_1",
    type: "checkout.session.expired",
    data: {
      object: {
        id: "cs_exp_1",
        client_reference_id: "pay_exp_1",
      },
    },
  });
  assert.equal(expired.valid, true);
  assert.equal(expired.outcome, "CANCELLED");
  assert.equal(expired.paymentId, "pay_exp_1");

  const informational = signAndParse({
    id: "evt_info_1",
    type: "charge.succeeded",
    data: { object: { id: "ch_123" } },
  });
  assert.equal(informational.valid, true);
  assert.equal(informational.ignored, true);
});

test("StripeGateway.fetchPaymentStatus maps paid, expired, and open sessions", async () => {
  const responses = [
    { id: "cs_paid", payment_status: "paid", status: "complete", payment_intent: "pi_paid_1", amount_total: 200000 },
    { id: "cs_exp", payment_status: "unpaid", status: "expired" },
    { id: "cs_open", payment_status: "unpaid", status: "open", payment_intent: "pi_open_1" },
  ];
  let idx = 0;

  const gateway = new StripeGateway({
    secretKey: "sk_test_123",
    fetchImpl: async () => {
      const payload = responses[idx++];
      return { ok: true, status: 200, json: async () => payload };
    },
  });

  const paid = await gateway.fetchPaymentStatus({ gatewaySessionId: "cs_paid" });
  assert.equal(paid.outcome, "PAID");
  assert.equal(paid.gatewayTransactionId, "pi_paid_1");
  assert.equal(paid.amountPkr, 2000);

  const cancelled = await gateway.fetchPaymentStatus({ gatewaySessionId: "cs_exp" });
  assert.equal(cancelled.outcome, "CANCELLED");

  const pending = await gateway.fetchPaymentStatus({ gatewaySessionId: "cs_open" });
  assert.equal(pending.outcome, "PENDING");
});

test("processGatewayWebhook returns HTTP 200 ignored acknowledgment for informational Stripe events", async () => {
  const secret = "whsec_info_test";
  const nowSec = 1797200000;
  const gateway = new StripeGateway({
    secretKey: "sk_test_123",
    webhookSecret: secret,
    nowFn: () => nowSec * 1000,
  });

  const payload = { id: "evt_created", type: "checkout.session.created", data: { object: { id: "cs_1" } } };
  const rawBody = Buffer.from(JSON.stringify(payload), "utf8");
  const result = await processGatewayWebhook({
    db: {},
    gateway,
    headers: { "stripe-signature": buildStripeSignatureHeader(secret, nowSec, rawBody) },
    rawBody,
    body: payload,
  });

  assert.equal(result.statusCode, 200);
  assert.equal(result.body.received, true);
  assert.equal(result.body.ignored, true);
});

test("Spark HTTP server /paymentReturn renders Stripe session_id reference and /health uses neutral service name", async () => {
  const fakeDb = { collection: () => ({ doc: () => ({}) }) };
  const fakeAuth = { verifyIdToken: async () => ({ uid: "u1" }) };
  const gateway = new StripeGateway({ secretKey: "sk_test_123", webhookSecret: "whsec_123" });

  const server = createServer({
    db: fakeDb,
    auth: fakeAuth,
    gateway,
    publicBaseUrl: "https://pay.kbgardens.test",
  });

  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  try {
    const { port } = server.address();
    const healthRes = await fetch(`http://127.0.0.1:${port}/health`);
    const healthJson = await healthRes.json();
    assert.equal(healthRes.status, 200);
    assert.equal(healthJson.service, "kb-gardens-payment-gateway");
    assert.equal(healthJson.provider, "STRIPE_TEST");

    const returnRes = await fetch(
      `http://127.0.0.1:${port}/paymentReturn?status=success&paymentId=pay_abc&session_id=cs_test_999`
    );
    const html = await returnRes.text();
    assert.equal(returnRes.status, 200);
    assert.ok(html.includes("Payment Processing") || html.includes("Payment"));
    assert.ok(html.includes("cs_test_999"));
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }

  const standaloneHtml = renderPaymentReturnHtml({
    status: "success",
    paymentId: "pay_xyz",
    session_id: "cs_test_direct",
  });
  assert.ok(standaloneHtml.includes("pay_xyz"));
  assert.ok(standaloneHtml.includes("cs_test_direct"));
  assert.ok(standaloneHtml.includes("kbgardens://payment-return"));
  assert.ok(Readable);
});

test("handlePaymentReturn automatically settles PENDING Stripe payment via server-side fetchPaymentStatus", async () => {
  const paymentStore = {
    pay_auto_1: {
      billId: "bill_auto_1",
      amountPkr: 3500,
      status: "PENDING",
      gatewaySessionId: "cs_test_auto_1",
    },
  };
  const billStore = {
    bill_auto_1: { status: "UNPAID", paidAt: 0 },
  };

  const makeRef = (col, id) => ({
    id,
    get: async () => {
      const store = col === "payments" ? paymentStore : billStore;
      return { exists: Boolean(store[id]), data: () => store[id] };
    },
    _col: col,
  });

  const fakeDb = {
    collection: (col) => ({
      doc: (id) => makeRef(col, id),
    }),
    runTransaction: async (fn) => {
      const tx = {
        get: async (ref) => ref.get(),
        update: (ref, patch) => {
          const store = ref._col === "payments" ? paymentStore : billStore;
          store[ref.id] = { ...store[ref.id], ...patch };
        },
      };
      return fn(tx);
    },
  };

  const gateway = new StripeGateway({
    secretKey: "sk_test_123",
    fetchImpl: async () => ({
      ok: true,
      status: 200,
      json: async () => ({
        id: "cs_test_auto_1",
        payment_status: "paid",
        status: "complete",
        payment_intent: "pi_auto_confirmed",
        amount_total: 350000,
      }),
    }),
  });

  const html = await handlePaymentReturn({
    db: fakeDb,
    gateway,
    query: { status: "success", paymentId: "pay_auto_1", session_id: "cs_test_auto_1" },
  });

  assert.equal(paymentStore.pay_auto_1.status, "PAID");
  assert.equal(billStore.bill_auto_1.status, "PAID");
  assert.ok(paymentStore.pay_auto_1.receiptNumber);
  assert.ok(html.includes("Payment Submitted (Confirmed)"));
  assert.ok(html.includes(paymentStore.pay_auto_1.receiptNumber));
  assert.ok(html.includes("kbgardens://payment-return"));
});
