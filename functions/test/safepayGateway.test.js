const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");

const { SafepayGateway } = require("../gateway/SafepayGateway");
const { HmacHostedGateway } = require("../gateway/HmacHostedGateway");
const { createPaymentGateway } = require("../gateway");

test("SafepayGateway creates v3 checkout session with paisa amount and return/cancel URLs", async () => {
  const requests = [];
  const mockFetch = async (url, options) => {
    requests.push({ url, options });
    return {
      ok: true,
      status: 200,
      json: async () => ({
        data: {
          tracker: {
            token: "track_test_123456",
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

  assert.equal(requests.length, 1);
  assert.equal(requests[0].url, "https://sandbox.api.getsafepay.com/order/payments/v3/");
  assert.equal(requests[0].options.headers["X-SFPY-MERCHANT-SECRET"], "merchant_secret_xyz");
  const sentBody = JSON.parse(requests[0].options.body);
  assert.equal(sentBody.merchant_api_key, "sec_sandbox_api_key");
  assert.equal(sentBody.amount, 325050);
  assert.equal(sentBody.currency, "PKR");

  const parsedUrl = new URL(session.checkoutUrl);
  assert.equal(parsedUrl.origin + parsedUrl.pathname, "https://sandbox.api.getsafepay.com/checkout/pay");
  assert.equal(parsedUrl.searchParams.get("env"), "sandbox");
  assert.equal(parsedUrl.searchParams.get("beacon"), "track_test_123456");
  assert.equal(parsedUrl.searchParams.get("order_id"), "pay_abc12345");
  assert.equal(parsedUrl.searchParams.get("source"), "custom");
  assert.equal(parsedUrl.searchParams.get("webhooks"), "true");
  assert.equal(
    parsedUrl.searchParams.get("redirect_url"),
    "https://us-central1-kbg.cloudfunctions.net/paymentReturn"
  );
  assert.equal(
    parsedUrl.searchParams.get("cancel_url"),
    "https://us-central1-kbg.cloudfunctions.net/paymentReturn?status=cancelled"
  );
});

test("SafepayGateway falls back to /order/v1/init when secretKey is omitted", async () => {
  const requests = [];
  const mockFetch = async (url, options) => {
    requests.push({ url, options });
    return {
      ok: true,
      status: 200,
      json: async () => ({
        data: { token: "track_v1_999" },
      }),
    };
  };

  const gateway = new SafepayGateway({
    environment: "production",
    apiKey: "sec_live_api_key",
    fetchImpl: mockFetch,
  });

  const session = await gateway.createCheckoutSession({
    paymentId: "pay_live_1",
    billId: "bill_02",
    amountPkr: 1500,
    returnUrl: "",
  });

  assert.equal(gateway.providerName, "SAFEPAY");
  assert.equal(session.gatewaySessionId, "track_v1_999");
  assert.equal(requests[0].url, "https://api.getsafepay.com/order/v1/init");
  const sentBody = JSON.parse(requests[0].options.body);
  assert.equal(sentBody.client, "sec_live_api_key");
  assert.equal(sentBody.amount, 1500);
  assert.equal(sentBody.environment, "production");
  assert.ok(session.checkoutUrl.startsWith("https://www.getsafepay.com/checkout/pay?"));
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
