package com.kbgardens.data.model;

/**
 * Society manual payment destination settings configured by Admin at
 * {@code appConfig/paymentSettings} and displayed to residents during bill payment.
 */
public class PaymentAccountSettings {

    private String bankName;
    private String bankAccountTitle;
    private String bankAccountNumber;
    private String bankIban;
    private String raastId;
    private String raastTitle;
    private String walletProvider;
    private String walletAccountTitle;
    private String walletNumber;
    private String paymentInstructions;
    private String gatewayServerUrl;
    private long updatedAt;
    private String updatedBy;

    /** Required empty constructor for Firestore deserialization. */
    public PaymentAccountSettings() {
    }

    public PaymentAccountSettings(
            String bankName,
            String bankAccountTitle,
            String bankAccountNumber,
            String bankIban,
            String raastId,
            String raastTitle,
            String walletProvider,
            String walletAccountTitle,
            String walletNumber,
            String paymentInstructions,
            long updatedAt,
            String updatedBy
    ) {
        this.bankName = bankName;
        this.bankAccountTitle = bankAccountTitle;
        this.bankAccountNumber = bankAccountNumber;
        this.bankIban = bankIban;
        this.raastId = raastId;
        this.raastTitle = raastTitle;
        this.walletProvider = walletProvider;
        this.walletAccountTitle = walletAccountTitle;
        this.walletNumber = walletNumber;
        this.paymentInstructions = paymentInstructions;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    public String getBankName() {
        return bankName;
    }

    public void setBankName(String bankName) {
        this.bankName = bankName;
    }

    public String getBankAccountTitle() {
        return bankAccountTitle;
    }

    public void setBankAccountTitle(String bankAccountTitle) {
        this.bankAccountTitle = bankAccountTitle;
    }

    public String getBankAccountNumber() {
        return bankAccountNumber;
    }

    public void setBankAccountNumber(String bankAccountNumber) {
        this.bankAccountNumber = bankAccountNumber;
    }

    public String getBankIban() {
        return bankIban;
    }

    public void setBankIban(String bankIban) {
        this.bankIban = bankIban;
    }

    public String getRaastId() {
        return raastId;
    }

    public void setRaastId(String raastId) {
        this.raastId = raastId;
    }

    public String getRaastTitle() {
        return raastTitle;
    }

    public void setRaastTitle(String raastTitle) {
        this.raastTitle = raastTitle;
    }

    public String getWalletProvider() {
        return walletProvider;
    }

    public void setWalletProvider(String walletProvider) {
        this.walletProvider = walletProvider;
    }

    public String getWalletAccountTitle() {
        return walletAccountTitle;
    }

    public void setWalletAccountTitle(String walletAccountTitle) {
        this.walletAccountTitle = walletAccountTitle;
    }

    public String getWalletNumber() {
        return walletNumber;
    }

    public void setWalletNumber(String walletNumber) {
        this.walletNumber = walletNumber;
    }

    public String getPaymentInstructions() {
        return paymentInstructions;
    }

    public void setPaymentInstructions(String paymentInstructions) {
        this.paymentInstructions = paymentInstructions;
    }

    public String getGatewayServerUrl() {
        return gatewayServerUrl;
    }

    public void setGatewayServerUrl(String gatewayServerUrl) {
        this.gatewayServerUrl = gatewayServerUrl;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }
}
