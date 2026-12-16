const { HmacHostedGateway } = require("./HmacHostedGateway");
const { SafepayGateway } = require("./SafepayGateway");

/**
 * Resolves the configured {@link PaymentGateway} implementation.
 *
 * Supported providers:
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
