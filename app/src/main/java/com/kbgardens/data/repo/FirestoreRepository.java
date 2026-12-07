package com.kbgardens.data.repo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.kbgardens.data.model.Announcement;
import com.kbgardens.data.model.Bill;
import com.kbgardens.data.model.Complaint;
import com.kbgardens.data.model.Listing;
import com.kbgardens.data.model.Plot;
import com.kbgardens.data.model.User;

import java.util.ArrayList;
import java.util.List;

/**
 * Central Java data-access layer wrapping Cloud Firestore collections.
 * Returns Play Services {@link Task} instances so Kotlin ViewModels can
 * consume them directly with {@code kotlinx-coroutines-play-services}.
 */
public class FirestoreRepository {

    public static final String COLLECTION_APP_CONFIG = "appConfig";
    public static final String DOC_BOOTSTRAP = "bootstrap";
    public static final String COLLECTION_USERS = "users";
    public static final String COLLECTION_PLOTS = "plots";
    public static final String COLLECTION_BILLS = "bills";
    public static final String COLLECTION_PAYMENTS = "payments";
    public static final String COLLECTION_COMPLAINTS = "complaints";
    public static final String COLLECTION_ANNOUNCEMENTS = "announcements";
    public static final String COLLECTION_LISTINGS = "listings";
    public static final String COLLECTION_STREETS = "streets";
    public static final String COLLECTION_AMENITIES = "amenities";

    @Nullable
    private FirebaseFirestore firestore;

    /**
     * Default constructor defers {@link FirebaseFirestore#getInstance()} until the
     * first query so the repository can be instantiated safely before Firebase config
     * is present during UI previews or early initialization.
     */
    public FirestoreRepository() {
        this.firestore = null;
    }

    public FirestoreRepository(@NonNull FirebaseFirestore firestore) {
        this.firestore = firestore;
    }

    @NonNull
    private FirebaseFirestore getDb() {
        if (firestore == null) {
            firestore = FirebaseFirestore.getInstance();
        }
        return firestore;
    }

    /**
     * Checks the {@code appConfig/bootstrap} document to determine if the initial
     * administrator account has already been initialized.
     */
    @NonNull
    public Task<Boolean> isFirstAdminInitialized() {
        return getDb().collection(COLLECTION_APP_CONFIG)
                .document(DOC_BOOTSTRAP)
                .get()
                .continueWith(task -> {
                    DocumentSnapshot snapshot = task.getResult();
                    if (snapshot != null && snapshot.exists()) {
                        Boolean initialized = snapshot.getBoolean("adminInitialized");
                        return Boolean.TRUE.equals(initialized);
                    }
                    return false;
                });
    }

    /**
     * Loads a user document from {@code users/{uid}}.
     */
    @NonNull
    public Task<User> getUserProfile(@NonNull String uid) {
        return getDb().collection(COLLECTION_USERS)
                .document(uid)
                .get()
                .continueWith(task -> {
                    DocumentSnapshot snapshot = task.getResult();
                    if (snapshot != null && snapshot.exists()) {
                        User user = snapshot.toObject(User.class);
                        if (user != null && user.getUid() == null) {
                            user.setUid(snapshot.getId());
                        }
                        return user;
                    }
                    return null;
                });
    }

    /**
     * Loads a single plot document by its Firestore document ID.
     */
    @NonNull
    public Task<Plot> getPlotById(@NonNull String plotId) {
        return getDb().collection(COLLECTION_PLOTS)
                .document(plotId)
                .get()
                .continueWith(task -> {
                    DocumentSnapshot snapshot = task.getResult();
                    if (snapshot != null && snapshot.exists()) {
                        Plot plot = snapshot.toObject(Plot.class);
                        if (plot != null && plot.getId() == null) {
                            plot.setId(snapshot.getId());
                        }
                        return plot;
                    }
                    return null;
                });
    }

    /**
     * Fetches bills belonging to a single plot, ordered newest first.
     */
    @NonNull
    public Task<List<Bill>> getBillsForPlot(@NonNull String plotId) {
        return getDb().collection(COLLECTION_BILLS)
                .whereEqualTo("plotId", plotId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .get()
                .continueWith(task -> {
                    List<Bill> bills = new ArrayList<>();
                    if (task.getResult() != null) {
                        for (DocumentSnapshot doc : task.getResult().getDocuments()) {
                            Bill bill = doc.toObject(Bill.class);
                            if (bill != null) {
                                bill.setId(doc.getId());
                                bills.add(bill);
                            }
                        }
                    }
                    return bills;
                });
    }

    /**
     * Fetches complaints submitted for a single plot, ordered newest first.
     */
    @NonNull
    public Task<List<Complaint>> getComplaintsForPlot(@NonNull String plotId) {
        return getDb().collection(COLLECTION_COMPLAINTS)
                .whereEqualTo("plotId", plotId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .get()
                .continueWith(task -> {
                    List<Complaint> complaints = new ArrayList<>();
                    if (task.getResult() != null) {
                        for (DocumentSnapshot doc : task.getResult().getDocuments()) {
                            Complaint complaint = doc.toObject(Complaint.class);
                            if (complaint != null) {
                                complaint.setId(doc.getId());
                                complaints.add(complaint);
                            }
                        }
                    }
                    return complaints;
                });
    }

    /**
     * Fetches society announcements ordered newest first.
     */
    @NonNull
    public Task<List<Announcement>> getAnnouncements() {
        return getDb().collection(COLLECTION_ANNOUNCEMENTS)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .get()
                .continueWith(task -> {
                    List<Announcement> announcements = new ArrayList<>();
                    if (task.getResult() != null) {
                        for (DocumentSnapshot doc : task.getResult().getDocuments()) {
                            Announcement item = doc.toObject(Announcement.class);
                            if (item != null) {
                                item.setId(doc.getId());
                                announcements.add(item);
                            }
                        }
                    }
                    return announcements;
                });
    }

    /**
     * Fetches available property listings inside KB Gardens.
     */
    @NonNull
    public Task<List<Listing>> getAvailableListings() {
        return getDb().collection(COLLECTION_LISTINGS)
                .whereEqualTo("available", true)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .get()
                .continueWith(task -> {
                    List<Listing> listings = new ArrayList<>();
                    if (task.getResult() != null) {
                        for (DocumentSnapshot doc : task.getResult().getDocuments()) {
                            Listing listing = doc.toObject(Listing.class);
                            if (listing != null) {
                                listing.setId(doc.getId());
                                listings.add(listing);
                            }
                        }
                    }
                    return listings;
                });
    }
}
