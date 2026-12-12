package com.kbgardens.data.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Resident complaint or service request tracked by society administration.
 */
public class Complaint {

    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_IN_PROGRESS = "IN_PROGRESS";
    public static final String STATUS_RESOLVED = "RESOLVED";

    public static final String CATEGORY_WATER = "WATER";
    public static final String CATEGORY_ELECTRICITY = "ELECTRICITY";
    public static final String CATEGORY_GAS = "GAS";
    public static final String CATEGORY_SEWERAGE = "SEWERAGE";
    public static final String CATEGORY_SECURITY = "SECURITY";
    public static final String CATEGORY_ROAD = "ROAD";
    public static final String CATEGORY_OTHER = "OTHER";

    public static final String URGENCY_LOW = "LOW";
    public static final String URGENCY_MEDIUM = "MEDIUM";
    public static final String URGENCY_HIGH = "HIGH";
    public static final String URGENCY_URGENT = "URGENT";

    /**
     * Single entry in a complaint's {@code statusHistory} array stored in Firestore.
     */
    public static class StatusHistoryEntry {
        private String status;
        private String note;
        private String updatedByUid;
        private String updatedByName;
        private long timestamp;

        /** Required empty constructor for Firestore deserialization. */
        public StatusHistoryEntry() {
        }

        public StatusHistoryEntry(
                String status,
                String note,
                String updatedByUid,
                String updatedByName,
                long timestamp
        ) {
            this.status = status;
            this.note = note;
            this.updatedByUid = updatedByUid;
            this.updatedByName = updatedByName;
            this.timestamp = timestamp;
        }

        public String getStatus() {
            return status;
        }

        public void setStatus(String status) {
            this.status = status;
        }

        public String getNote() {
            return note;
        }

        public void setNote(String note) {
            this.note = note;
        }

        public String getUpdatedByUid() {
            return updatedByUid;
        }

        public void setUpdatedByUid(String updatedByUid) {
            this.updatedByUid = updatedByUid;
        }

        public String getUpdatedByName() {
            return updatedByName;
        }

        public void setUpdatedByName(String updatedByName) {
            this.updatedByName = updatedByName;
        }

        public long getTimestamp() {
            return timestamp;
        }

        public void setTimestamp(long timestamp) {
            this.timestamp = timestamp;
        }
    }

    private String id;
    private String plotId;
    private String street;
    private String plotNumber;
    private String residentUid;
    private String residentName;
    private String category;
    private String title;
    private String description;
    private String photoUrl;
    private String status;
    private String adminRemarks;
    private String urgency;
    private String aiSuggestedCategory;
    private String aiSuggestedUrgency;
    private String aiTriageReason;
    private List<StatusHistoryEntry> statusHistory = new ArrayList<>();
    private long createdAt;
    private long updatedAt;

    /** Required empty constructor for Firestore deserialization. */
    public Complaint() {
    }

    public Complaint(
            String id,
            String plotId,
            String street,
            String plotNumber,
            String residentUid,
            String residentName,
            String category,
            String title,
            String description,
            String photoUrl,
            String status,
            String adminRemarks,
            List<StatusHistoryEntry> statusHistory,
            long createdAt,
            long updatedAt
    ) {
        this.id = id;
        this.plotId = plotId;
        this.street = street;
        this.plotNumber = plotNumber;
        this.residentUid = residentUid;
        this.residentName = residentName;
        this.category = category;
        this.title = title;
        this.description = description;
        this.photoUrl = photoUrl;
        this.status = status;
        this.adminRemarks = adminRemarks;
        this.statusHistory = statusHistory != null ? statusHistory : new ArrayList<>();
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

    public String getStreet() {
        return street;
    }

    public void setStreet(String street) {
        this.street = street;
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

    public String getUrgency() {
        return urgency;
    }

    public void setUrgency(String urgency) {
        this.urgency = urgency;
    }

    public String getAiSuggestedCategory() {
        return aiSuggestedCategory;
    }

    public void setAiSuggestedCategory(String aiSuggestedCategory) {
        this.aiSuggestedCategory = aiSuggestedCategory;
    }

    public String getAiSuggestedUrgency() {
        return aiSuggestedUrgency;
    }

    public void setAiSuggestedUrgency(String aiSuggestedUrgency) {
        this.aiSuggestedUrgency = aiSuggestedUrgency;
    }

    public String getAiTriageReason() {
        return aiTriageReason;
    }

    public void setAiTriageReason(String aiTriageReason) {
        this.aiTriageReason = aiTriageReason;
    }

    public List<StatusHistoryEntry> getStatusHistory() {
        return statusHistory;
    }

    public void setStatusHistory(List<StatusHistoryEntry> statusHistory) {
        this.statusHistory = statusHistory != null ? statusHistory : new ArrayList<>();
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
