package com.kbgardens.data.model;

/**
 * Resident inquiry sent to Admin on a specific investment {@link Listing}.
 */
public class ListingInquiry {

    public static final String STATUS_NEW = "NEW";
    public static final String STATUS_CONTACTED = "CONTACTED";
    public static final String STATUS_CLOSED = "CLOSED";

    private String id;
    private String listingId;
    private String plotId;
    private String plotNumber;
    private String street;
    private double listingPricePkr;
    private String listingPurpose;
    private String propertyType;
    private String residentUid;
    private String residentName;
    private String residentPhone;
    private String residentEmail;
    private String message;
    private String status;
    private String adminNote;
    private long createdAt;
    private long updatedAt;

    /** Required empty constructor for Firestore deserialization. */
    public ListingInquiry() {
    }

    public ListingInquiry(
            String id,
            String listingId,
            String plotId,
            String plotNumber,
            String street,
            double listingPricePkr,
            String listingPurpose,
            String propertyType,
            String residentUid,
            String residentName,
            String residentPhone,
            String residentEmail,
            String message,
            String status,
            String adminNote,
            long createdAt,
            long updatedAt
    ) {
        this.id = id;
        this.listingId = listingId;
        this.plotId = plotId;
        this.plotNumber = plotNumber;
        this.street = street;
        this.listingPricePkr = listingPricePkr;
        this.listingPurpose = listingPurpose;
        this.propertyType = propertyType;
        this.residentUid = residentUid;
        this.residentName = residentName;
        this.residentPhone = residentPhone;
        this.residentEmail = residentEmail;
        this.message = message;
        this.status = status;
        this.adminNote = adminNote;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getListingId() {
        return listingId;
    }

    public void setListingId(String listingId) {
        this.listingId = listingId;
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

    public double getListingPricePkr() {
        return listingPricePkr;
    }

    public void setListingPricePkr(double listingPricePkr) {
        this.listingPricePkr = listingPricePkr;
    }

    public String getListingPurpose() {
        return listingPurpose;
    }

    public void setListingPurpose(String listingPurpose) {
        this.listingPurpose = listingPurpose;
    }

    public String getPropertyType() {
        return propertyType;
    }

    public void setPropertyType(String propertyType) {
        this.propertyType = propertyType;
    }

    public String getResidentUid() {
        return residentUid;
    }

    public void setResidentUid(String residentUid) {
        this.residentUid = residentUid;
    }

    public String getResidentName() {
        return residentName;
    }

    public void setResidentName(String residentName) {
        this.residentName = residentName;
    }

    public String getResidentPhone() {
        return residentPhone;
    }

    public void setResidentPhone(String residentPhone) {
        this.residentPhone = residentPhone;
    }

    public String getResidentEmail() {
        return residentEmail;
    }

    public void setResidentEmail(String residentEmail) {
        this.residentEmail = residentEmail;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getAdminNote() {
        return adminNote;
    }

    public void setAdminNote(String adminNote) {
        this.adminNote = adminNote;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }
}
