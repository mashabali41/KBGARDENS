package com.kbgardens.data.model;

/**
 * Utility or society maintenance bill assigned to a specific plot.
 */
public class Bill {

    public static final String TYPE_WATER = "WATER";
    public static final String TYPE_ELECTRICITY = "ELECTRICITY";
    public static final String TYPE_GAS = "GAS";
    public static final String TYPE_MAINTENANCE = "MAINTENANCE";

    public static final String STATUS_UNPAID = "UNPAID";
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PAID = "PAID";

    private String id;
    private String plotId;
    private String plotNumber;
    private String street;
    private String residentUid;
    private String utilityType;
    private String billingMonth;
    private double amountPkr;
    private long dueDate;
    private String status;
    private long createdAt;
    private long paidAt;
    private String notes;

    /** Required empty constructor for Firestore deserialization. */
    public Bill() {
    }

    public Bill(
            String id,
            String plotId,
            String plotNumber,
            String street,
            String residentUid,
            String utilityType,
            String billingMonth,
            double amountPkr,
            long dueDate,
            String status,
            long createdAt,
            long paidAt,
            String notes
    ) {
        this.id = id;
        this.plotId = plotId;
        this.plotNumber = plotNumber;
        this.street = street;
        this.residentUid = residentUid;
        this.utilityType = utilityType;
        this.billingMonth = billingMonth;
        this.amountPkr = amountPkr;
        this.dueDate = dueDate;
        this.status = status;
        this.createdAt = createdAt;
        this.paidAt = paidAt;
        this.notes = notes;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getPlotId() {
        return plotId;
    }

    public void setPlotId(String plotId) {
        this.plotId = plotId;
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

    public String getResidentUid() {
        return residentUid;
    }

    public void setResidentUid(String residentUid) {
        this.residentUid = residentUid;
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

    public double getAmountPkr() {
        return amountPkr;
    }

    public void setAmountPkr(double amountPkr) {
        this.amountPkr = amountPkr;
    }

    public long getDueDate() {
        return dueDate;
    }

    public void setDueDate(long dueDate) {
        this.dueDate = dueDate;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(long paidAt) {
        this.paidAt = paidAt;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }
}
