const { HmacHostedGateway } = require("./HmacHostedGateway");

/**
 * Resolves the configured {@link PaymentGateway} implementation.
 *
 * To integrate a specific Pakistani or international gateway (e.g. JazzCash,
 * EasyPaisa, PayFast, Safepay, or Stripe), implement {@link PaymentGateway} in
 * a new adapter file and add a case below for `config.provider`.
 *
 * @param {object} config
 * @param {string} config.provider
 * @param {string} config.checkoutBaseUrl
 * @param {string} config.apiKey
 * @param {string} config.secretKey
 * @param {string} config.webhookSecret
 * @returns {import("./PaymentGateway").PaymentGateway}
 */
function createPaymentGateway(config) {
  const provider = (config.provider || "HOSTED_GATEWAY").trim().toUpperCase();

  switch (provider) {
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
