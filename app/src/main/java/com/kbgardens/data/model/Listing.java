package com.kbgardens.data.model;

/**
 * Admin-entered property listing inside KB Gardens for purchase or investment review.
 */
public class Listing {

    public static final String PURPOSE_LIVE = "LIVE";
    public static final String PURPOSE_RENT = "RENT";
    public static final String PURPOSE_RESALE = "RESALE";

    public static final String TYPE_RESIDENTIAL = "RESIDENTIAL";
    public static final String TYPE_COMMERCIAL = "COMMERCIAL";

    public static final String STATUS_AVAILABLE = "AVAILABLE";
    public static final String STATUS_RESERVED = "RESERVED";
    public static final String STATUS_SOLD = "SOLD";

    private String id;
    private String plotId;
    private String plotNumber;
    private String street;
    private String dimensions;
    private double areaMarla;
    private double pricePkr;
    private String propertyType;
    private String purpose;
    private String installmentTerms;
    private String status;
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
        this(
                id,
                plotId,
                plotNumber,
                street,
                dimensions,
                0.0,
                pricePkr,
                TYPE_RESIDENTIAL,
                purpose,
                "",
                available ? STATUS_AVAILABLE : STATUS_SOLD,
                estimatedMonthlyRentPkr,
                possessionStatus,
                description,
                available,
                createdAt
        );
    }

    public Listing(
            String id,
            String plotId,
            String plotNumber,
            String street,
            String dimensions,
            double areaMarla,
            double pricePkr,
            String propertyType,
            String purpose,
            String installmentTerms,
            String status,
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
        this.areaMarla = areaMarla;
        this.pricePkr = pricePkr;
        this.propertyType = propertyType;
        this.purpose = purpose;
        this.installmentTerms = installmentTerms;
        this.status = status;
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

    public double getAreaMarla() {
        return areaMarla;
    }

    public void setAreaMarla(double areaMarla) {
        this.areaMarla = areaMarla;
    }

    public String getPropertyType() {
        return propertyType;
    }

    public void setPropertyType(String propertyType) {
        this.propertyType = propertyType;
    }

    public String getInstallmentTerms() {
        return installmentTerms;
    }

    public void setInstallmentTerms(String installmentTerms) {
        this.installmentTerms = installmentTerms;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
