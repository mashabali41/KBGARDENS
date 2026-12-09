package com.kbgardens.data.model;

/**
 * Society-wide notice or announcement published by administration.
 */
public class Announcement {

    public static final String CATEGORY_NOTICE = "NOTICE";
    public static final String CATEGORY_MAINTENANCE = "MAINTENANCE";
    public static final String CATEGORY_SECURITY = "SECURITY";
    public static final String CATEGORY_EVENT = "EVENT";

    public static final String PRIORITY_NORMAL = "NORMAL";
    public static final String PRIORITY_IMPORTANT = "IMPORTANT";
    public static final String PRIORITY_URGENT = "URGENT";

    private String id;
    private String title;
    private String body;
    private String category;
    private String priority;
    private boolean pinned;
    private String authorUid;
    private String authorName;
    private long createdAt;

    /** Required empty constructor for Firestore deserialization. */
    public Announcement() {
    }

    public Announcement(
            String id,
            String title,
            String body,
            String category,
            String priority,
            boolean pinned,
            String authorUid,
            String authorName,
            long createdAt
    ) {
        this.id = id;
        this.title = title;
        this.body = body;
        this.category = category;
        this.priority = priority;
        this.pinned = pinned;
        this.authorUid = authorUid;
        this.authorName = authorName;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getPriority() {
        return priority;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }

    public boolean isPinned() {
        return pinned;
    }

    public void setPinned(boolean pinned) {
        this.pinned = pinned;
    }

    public String getAuthorUid() {
        return authorUid;
    }

    public void setAuthorUid(String authorUid) {
        this.authorUid = authorUid;
    }

    public String getAuthorName() {
        return authorName;
    }

    public void setAuthorName(String authorName) {
        this.authorName = authorName;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }
}
