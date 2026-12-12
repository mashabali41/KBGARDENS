package com.kbgardens.data.model;

/**
 * Firestore user profile document stored at {@code users/{uid}}.
 * Roles determine post-login routing and Firestore security permissions.
 */
public class User {

    public static final String ROLE_RESIDENT = "resident";
    public static final String ROLE_ADMIN = "admin";

    private String uid;
    private String name;
    private String email;
    private String phone;
    private String cnic;
    private String role;
    private String plotId;
    private String fcmToken;
    private boolean active = true;
    private long createdAt;

    /** Required empty constructor for Firestore deserialization. */
    public User() {
    }

    public User(
            String uid,
            String name,
            String email,
            String phone,
            String cnic,
            String role,
            String plotId,
            String fcmToken,
            boolean active,
            long createdAt
    ) {
        this.uid = uid;
        this.name = name;
        this.email = email;
        this.phone = phone;
        this.cnic = cnic;
        this.role = role;
        this.plotId = plotId;
        this.fcmToken = fcmToken;
        this.active = active;
        this.createdAt = createdAt;
    }

    public String getUid() {
        return uid;
    }

    public void setUid(String uid) {
        this.uid = uid;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getCnic() {
        return cnic;
    }

    public void setCnic(String cnic) {
        this.cnic = cnic;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getPlotId() {
        return plotId;
    }

    public void setPlotId(String plotId) {
        this.plotId = plotId;
    }

    public String getFcmToken() {
        return fcmToken;
    }

    public void setFcmToken(String fcmToken) {
        this.fcmToken = fcmToken;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }
}
