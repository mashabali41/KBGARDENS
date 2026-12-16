/**
 * Swappable payment gateway interface for KB Gardens Cloud Functions.
 *
 * Implement this class for your chosen provider (e.g. Safepay, PayFast,
 * JazzCash, EasyPaisa, or Stripe) and register it in `functions/gateway/index.js`.
 */
class PaymentGateway {
  /**
   * Short identifier for this provider stored on `payments/{id}.gatewayProvider`.
   * @returns {string}
   */
  get providerName() {
    throw new Error("PaymentGateway.providerName must be implemented.");
  }

  /**
   * Creates a hosted checkout session on the payment gateway and returns the
   * checkout URL for the Android client to open in a Chrome Custom Tab.
   *
   * @param {object} params
   * @param {string} params.paymentId
   * @param {string} params.billId
   * @param {string} params.plotId
   * @param {string} params.residentUid
   * @param {string} params.residentName
   * @param {string} params.residentEmail
   * @param {number} params.amountPkr
   * @param {string} params.utilityType
   * @param {string} params.billingMonth
   * @param {string} params.returnUrl
   * @param {string} [params.cancelUrl]
   * @param {string} params.webhookUrl
   * @returns {Promise<{
   *   checkoutUrl: string,
   *   gatewaySessionId: string,
   *   gatewayOrderRef: string
   * }>}
   */
  // eslint-disable-next-line no-unused-vars
  async createCheckoutSession(params) {
    throw new Error("PaymentGateway.createCheckoutSession() must be implemented.");
  }

  /**
   * Verifies the incoming HTTP webhook signature against server-side secrets
   * and normalizes the gateway event. Never trust unverified client/request fields.
   *
   * @param {object} requestContext
   * @param {object} requestContext.headers
   * @param {Buffer|undefined} requestContext.rawBody
   * @param {object} requestContext.body
   * @returns {{
   *   valid: boolean,
   *   error?: string,
   *   paymentId?: string,
   *   gatewaySessionId?: string,
   *   gatewayTransactionId?: string,
   *   eventId?: string,
   *   amountPkr?: number,
   *   outcome?: "PAID" | "FAILED" | "CANCELLED",
   *   failureReason?: string
   * }}
   */
  // eslint-disable-next-line no-unused-vars
  verifyAndParseWebhook(requestContext) {
    throw new Error("PaymentGateway.verifyAndParseWebhook() must be implemented.");
  }

  /**
   * Optional server-to-server status reconciliation for an active gateway session.
   *
   * @param {object} params
   * @param {string} params.paymentId
   * @param {string} params.gatewaySessionId
   * @returns {Promise<{
   *   supported: boolean,
   *   outcome?: "PENDING" | "PAID" | "FAILED" | "CANCELLED",
   *   gatewayTransactionId?: string,
   *   amountPkr?: number,
   *   failureReason?: string
   * }>}
   */
  // eslint-disable-next-line no-unused-vars
  async fetchPaymentStatus(params) {
    return { supported: false };
  }
}

module.exports = { PaymentGateway };
