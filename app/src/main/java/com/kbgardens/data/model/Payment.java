package com.kbgardens.data.model;

/**
 * Payment submission or verified transaction record linked to a {@link Bill}.
 */
public class Payment {

    public static final String METHOD_BANK_TRANSFER = "BANK_TRANSFER";
    public static final String METHOD_RAAST = "RAAST";
    public static final String METHOD_MOBILE_WALLET = "MOBILE_WALLET";
    public static final String METHOD_GATEWAY = "GATEWAY";

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_PAID = "PAID";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_FAILED = "FAILED";

    private String id;
    private String billId;
    private String plotId;
    private String plotNumber;
    private String street;
    private String residentUid;
    private String residentName;
    private String utilityType;
    private String billingMonth;
    private double amountPkr;
    private String method;
    private String gatewayProvider;
    private String gatewaySessionId;
    private String gatewayTransactionId;
    private String checkoutUrl;
    private String referenceNumber;
    private String receiptUrl;
    private String status;
    private long submittedAt;
    private long reviewedAt;
    private String reviewedBy;
    private String reviewedByName;
    private String rejectionReason;
    private String receiptNumber;
    private long receiptGeneratedAt;

    /** Required empty constructor for Firestore deserialization. */
    public Payment() {
    }

    public Payment(
            String id,
            String billId,
            String plotId,
            String residentUid,
            double amountPkr,
            String method,
            String referenceNumber,
            String receiptUrl,
            String status,
            long submittedAt,
            long reviewedAt,
            String reviewedBy,
            String rejectionReason
    ) {
        this(
                id,
                billId,
                plotId,
                null,
                null,
                residentUid,
                null,
                null,
                null,
                amountPkr,
                method,
                referenceNumber,
                receiptUrl,
                status,
                submittedAt,
                reviewedAt,
                reviewedBy,
                null,
                rejectionReason,
                null,
                0L
        );
    }

    public Payment(
            String id,
            String billId,
            String plotId,
            String plotNumber,
            String street,
            String residentUid,
            String residentName,
            String utilityType,
            String billingMonth,
            double amountPkr,
            String method,
            String referenceNumber,
            String receiptUrl,
            String status,
            long submittedAt,
            long reviewedAt,
            String reviewedBy,
            String reviewedByName,
            String rejectionReason,
            String receiptNumber,
            long receiptGeneratedAt
    ) {
        this.id = id;
        this.billId = billId;
        this.plotId = plotId;
        this.plotNumber = plotNumber;
        this.street = street;
        this.residentUid = residentUid;
        this.residentName = residentName;
        this.utilityType = utilityType;
        this.billingMonth = billingMonth;
        this.amountPkr = amountPkr;
        this.method = method;
        this.referenceNumber = referenceNumber;
        this.receiptUrl = receiptUrl;
        this.status = status;
        this.submittedAt = submittedAt;
        this.reviewedAt = reviewedAt;
        this.reviewedBy = reviewedBy;
        this.reviewedByName = reviewedByName;
        this.rejectionReason = rejectionReason;
        this.receiptNumber = receiptNumber;
        this.receiptGeneratedAt = receiptGeneratedAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getBillId() {
        return billId;
    }

    public void setBillId(String billId) {
        this.billId = billId;
    }

    public String getPlotId() {
        return plotId;
    }

    public void setPlotId(String plotId) {
        this.plotId = plotId;
    }

    public String getResidentUid() {
        return residentUid;
    }

    public void setResidentUid(String residentUid) {
        this.residentUid = residentUid;
    }

    public double getAmountPkr() {
        return amountPkr;
    }

    public void setAmountPkr(double amountPkr) {
        this.amountPkr = amountPkr;
    }

    public String getMethod() {
        return method;
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public String getReferenceNumber() {
        return referenceNumber;
    }

    public void setReferenceNumber(String referenceNumber) {
        this.referenceNumber = referenceNumber;
    }

    public String getReceiptUrl() {
        return receiptUrl;
    }

    public void setReceiptUrl(String receiptUrl) {
        this.receiptUrl = receiptUrl;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public long getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(long submittedAt) {
        this.submittedAt = submittedAt;
    }

    public long getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(long reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public String getReviewedBy() {
        return reviewedBy;
    }

    public void setReviewedBy(String reviewedBy) {
        this.reviewedBy = reviewedBy;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public void setRejectionReason(String rejectionReason) {
        this.rejectionReason = rejectionReason;
    }

    public String getPlotNumber() {
        return plotNumber;
    }

    public void setPlotNumber(String plotNumber) {
        this.plotNumber = plotNumber;
    }

    public String getStreet() {
        return street;
    }

    public void setStreet(String street) {
        this.street = street;
    }

    public String getResidentName() {
        return residentName;
    }

    public void setResidentName(String residentName) {
        this.residentName = residentName;
    }

    public String getUtilityType() {
        return utilityType;
    }

    public void setUtilityType(String utilityType) {
        this.utilityType = utilityType;
    }

    public String getBillingMonth() {
        return billingMonth;
    }

    public void setBillingMonth(String billingMonth) {
        this.billingMonth = billingMonth;
    }

    public String getReviewedByName() {
        return reviewedByName;
    }

    public void setReviewedByName(String reviewedByName) {
        this.reviewedByName = reviewedByName;
    }

    public String getReceiptNumber() {
        return receiptNumber;
    }

    public void setReceiptNumber(String receiptNumber) {
        this.receiptNumber = receiptNumber;
    }

    public long getReceiptGeneratedAt() {
        return receiptGeneratedAt;
    }

    public void setReceiptGeneratedAt(long receiptGeneratedAt) {
        this.receiptGeneratedAt = receiptGeneratedAt;
    }

    public String getGatewayProvider() {
        return gatewayProvider;
    }

    public void setGatewayProvider(String gatewayProvider) {
        this.gatewayProvider = gatewayProvider;
    }

    public String getGatewaySessionId() {
        return gatewaySessionId;
    }

    public void setGatewaySessionId(String gatewaySessionId) {
        this.gatewaySessionId = gatewaySessionId;
    }

    public String getGatewayTransactionId() {
        return gatewayTransactionId;
    }

    public void setGatewayTransactionId(String gatewayTransactionId) {
        this.gatewayTransactionId = gatewayTransactionId;
    }

    public String getCheckoutUrl() {
        return checkoutUrl;
    }

    public void setCheckoutUrl(String checkoutUrl) {
        this.checkoutUrl = checkoutUrl;
    }
}
