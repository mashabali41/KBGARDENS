const { HmacHostedGateway } = require("./HmacHostedGateway");
const { SafepayGateway } = require("./SafepayGateway");
const { StripeGateway } = require("./StripeGateway");

/**
 * Resolves the configured {@link PaymentGateway} implementation.
 *
 * Supported providers:
 * - `STRIPE` (uses `config.environment`: `test`/`sandbox` or `live`/`production`, or detects `sk_test_`/`sk_live_`)
 * - `STRIPE_TEST` / `STRIPE_SANDBOX` (forces Stripe test mode)
 * - `STRIPE_LIVE` / `STRIPE_PRODUCTION` (forces Stripe live mode)
 * - `SAFEPAY` (uses `config.environment`: `sandbox` or `production`)
 * - `SAFEPAY_SANDBOX` (forces Safepay sandbox)
 * - `SAFEPAY_PRODUCTION` (forces Safepay production)
 * - `HOSTED_GATEWAY` (generic HMAC-SHA256 hosted checkout adapter)
 *
 * @param {object} config
 * @param {string} config.provider
 * @param {string} [config.environment]
 * @param {string} config.checkoutBaseUrl
 * @param {string} config.apiKey
 * @param {string} config.secretKey
 * @param {string} config.webhookSecret
 * @returns {import("./PaymentGateway").PaymentGateway}
 */
function createPaymentGateway(config) {
  const provider = (config.provider || "SAFEPAY").trim().toUpperCase();

  switch (provider) {
    case "STRIPE_LIVE":
    case "STRIPE_PRODUCTION":
      return new StripeGateway({
        environment: "live",
        apiKey: config.apiKey,
        secretKey: config.secretKey,
        webhookSecret: config.webhookSecret,
      });

    case "STRIPE_TEST":
    case "STRIPE_SANDBOX":
      return new StripeGateway({
        environment: "test",
        apiKey: config.apiKey,
        secretKey: config.secretKey,
        webhookSecret: config.webhookSecret,
      });

    case "STRIPE":
      return new StripeGateway({
        environment: config.environment || "",
        apiKey: config.apiKey,
        secretKey: config.secretKey,
        webhookSecret: config.webhookSecret,
      });

    case "SAFEPAY_PRODUCTION":
      return new SafepayGateway({
        environment: "production",
        checkoutBaseUrl: config.checkoutBaseUrl,
        apiKey: config.apiKey,
        secretKey: config.secretKey,
        webhookSecret: config.webhookSecret,
      });

    case "SAFEPAY_SANDBOX":
      return new SafepayGateway({
        environment: "sandbox",
        checkoutBaseUrl: config.checkoutBaseUrl,
        apiKey: config.apiKey,
        secretKey: config.secretKey,
        webhookSecret: config.webhookSecret,
      });

    case "SAFEPAY":
      return new SafepayGateway({
        environment: config.environment || "sandbox",
        checkoutBaseUrl: config.checkoutBaseUrl,
        apiKey: config.apiKey,
        secretKey: config.secretKey,
        webhookSecret: config.webhookSecret,
      });

    case "HOSTED_GATEWAY":
    default:
      return new HmacHostedGateway({
        providerName: provider,
        checkoutBaseUrl: config.checkoutBaseUrl,
        apiKey: config.apiKey,
        secretKey: config.secretKey,
        webhookSecret: config.webhookSecret,
      });
  }
}

module.exports = { createPaymentGateway };
