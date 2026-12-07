package com.kbgardens.data.model;

/**
 * Resident complaint or service request tracked by society administration.
 */
public class Complaint {

    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_IN_PROGRESS = "IN_PROGRESS";
    public static final String STATUS_RESOLVED = "RESOLVED";
    public static final String STATUS_CLOSED = "CLOSED";

    private String id;
    private String plotId;
    private String plotNumber;
    private String residentUid;
    private String residentName;
    private String category;
    private String title;
    private String description;
    private String photoUrl;
    private String status;
    private String adminRemarks;
    private long createdAt;
    private long updatedAt;

    /** Required empty constructor for Firestore deserialization. */
    public Complaint() {
    }

    public Complaint(
            String id,
            String plotId,
            String plotNumber,
            String residentUid,
            String residentName,
            String category,
            String title,
            String description,
            String photoUrl,
            String status,
            String adminRemarks,
            long createdAt,
            long updatedAt
    ) {
        this.id = id;
        this.plotId = plotId;
        this.plotNumber = plotNumber;
        this.residentUid = residentUid;
        this.residentName = residentName;
        this.category = category;
        this.title = title;
        this.description = description;
        this.photoUrl = photoUrl;
        this.status = status;
        this.adminRemarks = adminRemarks;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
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

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getPhotoUrl() {
        return photoUrl;
    }

    public void setPhotoUrl(String photoUrl) {
        this.photoUrl = photoUrl;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getAdminRemarks() {
        return adminRemarks;
    }

    public void setAdminRemarks(String adminRemarks) {
        this.adminRemarks = adminRemarks;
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
