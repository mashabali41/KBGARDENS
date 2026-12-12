package com.kbgardens.data.repo;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;
import com.kbgardens.data.model.Announcement;
import com.kbgardens.data.model.Bill;
import com.kbgardens.data.model.Complaint;
import com.kbgardens.data.model.Listing;
import com.kbgardens.data.model.Plot;
import com.kbgardens.data.model.User;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Central Java data-access layer wrapping Cloud Firestore collections.
 * Returns Play Services {@link Task} instances so Kotlin ViewModels can
 * consume them directly with {@code kotlinx-coroutines-play-services}.
 */
public class FirestoreRepository {

    public static final String COLLECTION_APP_CONFIG = "appConfig";
    public static final String DOC_BOOTSTRAP = "bootstrap";
    public static final String DOC_PAYMENT_SETTINGS = "paymentSettings";
    public static final String COLLECTION_USERS = "users";
    public static final String COLLECTION_PLOTS = "plots";
    public static final String COLLECTION_BILLS = "bills";
    public static final String COLLECTION_PAYMENTS = "payments";
    public static final String COLLECTION_COMPLAINTS = "complaints";
    public static final String COLLECTION_ANNOUNCEMENTS = "announcements";
    public static final String COLLECTION_LISTINGS = "listings";
    public static final String COLLECTION_LISTING_INQUIRIES = "listingInquiries";
    public static final String COLLECTION_STREETS = "streets";
    public static final String COLLECTION_AMENITIES = "amenities";

    private static final String ASSET_SEED_PLOTS = "seed_plots.json";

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
                    if (!task.isSuccessful()) {
                        Exception ex = task.getException();
                        throw ex != null ? ex : new IllegalStateException("Unable to load user profile.");
                    }
                    DocumentSnapshot snapshot = task.getResult();
                    if (snapshot != null && snapshot.exists()) {
                        User user = snapshot.toObject(User.class);
                        if (user != null) {
                            if (user.getUid() == null || user.getUid().trim().isEmpty()) {
                                user.setUid(snapshot.getId());
                            }
                            if (user.getRole() != null) {
                                user.setRole(user.getRole().trim().toLowerCase(Locale.US));
                            }
                        }
                        return user;
                    }
                    return null;
                });
    }

    /**
     * Saves a user profile document at {@code users/{uid}}.
     * Used by the debug-only temporary setup path when Cloud Functions are not deployed.
     */
    @NonNull
    public Task<Void> saveUserProfile(@NonNull User user) {
        if (user.getUid() == null || user.getUid().isEmpty()) {
            return Tasks.forException(new IllegalArgumentException("User UID is required."));
        }
        return getDb().collection(COLLECTION_USERS)
                .document(user.getUid())
                .set(user);
    }

    /**
     * Persists the device's Firebase Cloud Messaging registration token on {@code users/{uid}}.
     */
    @NonNull
    public Task<Void> updateUserFcmToken(@NonNull String uid, @Nullable String fcmToken) {
        return getDb().collection(COLLECTION_USERS)
                .document(uid)
                .update("fcmToken", fcmToken);
    }

    /**
     * Seeds the {@code plots} collection from {@code assets/seed_plots.json} if no plots
     * exist in Firestore yet. Returns the number of plots written (0 if already seeded).
     */
    @NonNull
    public Task<Integer> seedPlotsFromAssetsIfNeeded(@NonNull Context context) {
        final List<Plot> seedPlots;
        try {
            seedPlots = loadSeedPlotsFromAssets(context);
        } catch (IOException | JSONException e) {
            return Tasks.forException(e);
        }

        if (seedPlots.isEmpty()) {
            return Tasks.forResult(0);
        }

        return getDb().collection(COLLECTION_PLOTS)
                .limit(1)
                .get()
                .continueWithTask(existingTask -> {
                    if (!existingTask.isSuccessful()) {
                        Exception ex = existingTask.getException();
                        return Tasks.forException(ex != null ? ex : new IllegalStateException("Failed to check plots collection."));
                    }
                    if (existingTask.getResult() != null && !existingTask.getResult().isEmpty()) {
                        return Tasks.forResult(0);
                    }

                    WriteBatch batch = getDb().batch();
                    for (Plot plot : seedPlots) {
                        DocumentReference ref = getDb().collection(COLLECTION_PLOTS).document(plot.getId());
                        batch.set(ref, plot);
                    }
                    return batch.commit().continueWith(commitTask -> {
                        if (!commitTask.isSuccessful()) {
                            Exception ex = commitTask.getException();
                            throw ex != null ? ex : new IllegalStateException("Failed to seed plots.");
                        }
                        return seedPlots.size();
                    });
                });
    }

    @NonNull
    private List<Plot> loadSeedPlotsFromAssets(@NonNull Context context) throws IOException, JSONException {
        StringBuilder builder = new StringBuilder();
        try (InputStream stream = context.getAssets().open(ASSET_SEED_PLOTS);
             BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
        }

        JSONArray array = new JSONArray(builder.toString());
        List<Plot> plots = new ArrayList<>(array.length());
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.getJSONObject(i);
            Plot plot = new Plot(
                    obj.getString("id"),
                    obj.getString("plotNumber"),
                    obj.getString("street"),
                    obj.getString("dimensions"),
                    obj.getDouble("areaMarla"),
                    obj.getString("status"),
                    null,
                    null
            );
            plots.add(plot);
        }
        return plots;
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
     * Fetches all plots ordered by street and plot number.
     */
    @NonNull
    public Task<List<Plot>> getAllPlots() {
        return getDb().collection(COLLECTION_PLOTS)
                .get()
                .continueWith(task -> {
                    List<Plot> plots = new ArrayList<>();
                    if (task.getResult() != null) {
                        for (DocumentSnapshot doc : task.getResult().getDocuments()) {
                            Plot plot = doc.toObject(Plot.class);
                            if (plot != null) {
                                plot.setId(doc.getId());
                                plots.add(plot);
                            }
                        }
                    }
                    return plots;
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
