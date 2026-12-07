package com.kbgardens.data.model;

/**
 * Admin-entered property listing inside KB Gardens for purchase or investment review.
 */
public class Listing {

    public static final String PURPOSE_LIVE = "LIVE";
    public static final String PURPOSE_RENT = "RENT";
    public static final String PURPOSE_RESALE = "RESALE";

    private String id;
    private String plotId;
    private String plotNumber;
    private String street;
    private String dimensions;
    private double pricePkr;
    private String purpose;
    private double estimatedMonthlyRentPkr;
    private String possessionStatus;
    private String description;
    private boolean available;
    private long createdAt;

    /** Required empty constructor for Firestore deserialization. */
    public Listing() {
    }

    public Listing(
            String id,
            String plotId,
            String plotNumber,
            String street,
            String dimensions,
            double pricePkr,
            String purpose,
            double estimatedMonthlyRentPkr,
            String possessionStatus,
            String description,
            boolean available,
            long createdAt
    ) {
        this.id = id;
        this.plotId = plotId;
        this.plotNumber = plotNumber;
        this.street = street;
        this.dimensions = dimensions;
        this.pricePkr = pricePkr;
        this.purpose = purpose;
        this.estimatedMonthlyRentPkr = estimatedMonthlyRentPkr;
        this.possessionStatus = possessionStatus;
        this.description = description;
        this.available = available;
        this.createdAt = createdAt;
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

    public String getDimensions() {
        return dimensions;
    }

    public void setDimensions(String dimensions) {
        this.dimensions = dimensions;
    }

    public double getPricePkr() {
        return pricePkr;
    }

    public void setPricePkr(double pricePkr) {
        this.pricePkr = pricePkr;
    }

    public String getPurpose() {
        return purpose;
    }

    public void setPurpose(String purpose) {
        this.purpose = purpose;
    }

    public double getEstimatedMonthlyRentPkr() {
        return estimatedMonthlyRentPkr;
    }

    public void setEstimatedMonthlyRentPkr(double estimatedMonthlyRentPkr) {
        this.estimatedMonthlyRentPkr = estimatedMonthlyRentPkr;
    }

    public String getPossessionStatus() {
        return possessionStatus;
    }

    public void setPossessionStatus(String possessionStatus) {
        this.possessionStatus = possessionStatus;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }
}
