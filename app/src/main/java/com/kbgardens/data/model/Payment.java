package com.kbgardens.data.model;

/**
 * Payment submission or verified transaction record linked to a {@link Bill}.
 */
public class Payment {

    public static final String METHOD_BANK_TRANSFER = "BANK_TRANSFER";
    public static final String METHOD_RAAST = "RAAST";
    public static final String METHOD_GATEWAY = "GATEWAY";

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";

    private String id;
    private String billId;
    private String plotId;
    private String residentUid;
    private double amountPkr;
    private String method;
    private String referenceNumber;
    private String receiptUrl;
    private String status;
    private long submittedAt;
    private long reviewedAt;
    private String reviewedBy;
    private String rejectionReason;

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
        this.id = id;
        this.billId = billId;
        this.plotId = plotId;
        this.residentUid = residentUid;
        this.amountPkr = amountPkr;
        this.method = method;
        this.referenceNumber = referenceNumber;
        this.receiptUrl = receiptUrl;
        this.status = status;
        this.submittedAt = submittedAt;
        this.reviewedAt = reviewedAt;
        this.reviewedBy = reviewedBy;
        this.rejectionReason = rejectionReason;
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
}
