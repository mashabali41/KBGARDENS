package com.kbgardens.data.repo;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;
import com.kbgardens.data.model.Plot;
import com.kbgardens.data.model.User;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Java repository for Admin resident management: listing residents & plots,
 * creating resident Auth accounts via a secondary {@link FirebaseApp} so the
 * admin session remains active, editing resident details/plots, and deactivating accounts.
 */
public class ResidentRepository {

    private static final String SECONDARY_APP_NAME = "kb-gardens-resident-provisioning";

    private final FirestoreRepository firestoreRepository;

    @Nullable
    private FirebaseFirestore firestore;

    public ResidentRepository() {
        this(new FirestoreRepository());
    }

    public ResidentRepository(@NonNull FirestoreRepository firestoreRepository) {
        this.firestoreRepository = firestoreRepository;
    }

    public ResidentRepository(
            @NonNull FirestoreRepository firestoreRepository,
            @NonNull FirebaseFirestore firestore
    ) {
        this.firestoreRepository = firestoreRepository;
        this.firestore = firestore;
    }

    @NonNull
    private FirebaseFirestore getDb() {
        if (firestore == null) {
            firestore = FirebaseFirestore.getInstance();
        }
        return firestore;
    }

    @NonNull
    private FirebaseApp getOrCreateSecondaryApp(@NonNull Context context) {
        for (FirebaseApp app : FirebaseApp.getApps(context)) {
            if (SECONDARY_APP_NAME.equals(app.getName())) {
                return app;
            }
        }
        FirebaseApp defaultApp = FirebaseApp.getInstance();
        return FirebaseApp.initializeApp(
                context.getApplicationContext(),
                defaultApp.getOptions(),
                SECONDARY_APP_NAME
        );
    }

    /**
     * Fetches all resident user documents ({@code role == "resident"}) sorted newest first.
     */
    @NonNull
    public Task<List<User>> getAllResidents() {
        return getDb().collection(FirestoreRepository.COLLECTION_USERS)
                .whereEqualTo("role", User.ROLE_RESIDENT)
                .get()
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception ex = task.getException();
                        throw ex != null ? ex : new IllegalStateException("Failed to load residents.");
                    }
                    List<User> residents = new ArrayList<>();
                    if (task.getResult() != null) {
                        for (DocumentSnapshot doc : task.getResult().getDocuments()) {
                            User user = doc.toObject(User.class);
                            if (user != null) {
                                if (user.getUid() == null) {
                                    user.setUid(doc.getId());
                                }
                                residents.add(user);
                            }
                        }
                    }
                    Collections.sort(residents, (a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));
                    return residents;
                });
    }

    /**
     * Fetches all plots sorted naturally by street number (St#1..St#11) and plot number.
     */
    @NonNull
    public Task<List<Plot>> getAllPlotsSorted() {
        return firestoreRepository.getAllPlots().continueWith(task -> {
            if (!task.isSuccessful()) {
                Exception ex = task.getException();
                throw ex != null ? ex : new IllegalStateException("Failed to load plots.");
            }
            List<Plot> plots = task.getResult() != null ? new ArrayList<>(task.getResult()) : new ArrayList<>();
            Collections.sort(plots, (a, b) -> {
                int streetCompare = Integer.compare(parseTrailingInt(a.getStreet()), parseTrailingInt(b.getStreet()));
                if (streetCompare != 0) {
                    return streetCompare;
                }
                return Integer.compare(parseTrailingInt(a.getPlotNumber()), parseTrailingInt(b.getPlotNumber()));
            });
            return plots;
        });
    }

    /**
     * Creates a new resident Auth account using a secondary {@link FirebaseApp} instance
     * so the currently signed-in Admin remains logged in, then writes {@code users/{uid}}
     * with {@code role: "resident"} and assigns {@code plots/{plotId}}.
     */
    @NonNull
    public Task<User> createResident(
            @NonNull Context context,
            @NonNull String name,
            @NonNull String email,
            @NonNull String phone,
            @NonNull String plotId,
            @NonNull String temporaryPassword
    ) {
        String trimmedName = name.trim();
        String trimmedEmail = email.trim();
        String trimmedPhone = phone.trim();

        return getDb().collection(FirestoreRepository.COLLECTION_PLOTS)
                .document(plotId)
                .get()
                .continueWithTask(plotTask -> {
                    if (!plotTask.isSuccessful()) {
                        Exception ex = plotTask.getException();
                        return Tasks.forException(ex != null ? ex : new IllegalStateException("Unable to verify selected plot."));
                    }
                    DocumentSnapshot plotSnapshot = plotTask.getResult();
                    if (plotSnapshot == null || !plotSnapshot.exists()) {
                        return Tasks.forException(new IllegalStateException("Selected plot does not exist in Firestore."));
                    }
                    Plot plot = plotSnapshot.toObject(Plot.class);
                    if (plot != null
                            && Plot.STATUS_OCCUPIED.equals(plot.getStatus())
                            && plot.getResidentUid() != null
                            && !plot.getResidentUid().isEmpty()) {
                        return Tasks.forException(new IllegalStateException(
                                "Plot " + plot.getPlotNumber() + " on " + plot.getStreet() + " is already occupied."
                        ));
                    }

                    FirebaseApp secondaryApp = getOrCreateSecondaryApp(context);
                    FirebaseAuth secondaryAuth = FirebaseAuth.getInstance(secondaryApp);

                    return secondaryAuth
                            .createUserWithEmailAndPassword(trimmedEmail, temporaryPassword)
                            .continueWithTask(authTask -> {
                                if (!authTask.isSuccessful()) {
                                    Exception ex = authTask.getException();
                                    return Tasks.forException(ex != null ? ex : new IllegalStateException("Failed to create resident login."));
                                }
                                AuthResult authResult = authTask.getResult();
                                FirebaseUser createdUser = authResult != null ? authResult.getUser() : null;
                                if (createdUser == null) {
                                    secondaryAuth.signOut();
                                    return Tasks.forException(new IllegalStateException("Created Auth user is unavailable."));
                                }

                                String uid = createdUser.getUid();
                                User resident = new User(
                                        uid,
                                        trimmedName,
                                        trimmedEmail,
                                        trimmedPhone,
                                        null,
                                        User.ROLE_RESIDENT,
                                        plotId,
                                        null,
                                        true,
                                        System.currentTimeMillis()
                                );

                                WriteBatch batch = getDb().batch();
                                DocumentReference userRef = getDb()
                                        .collection(FirestoreRepository.COLLECTION_USERS)
                                        .document(uid);
                                batch.set(userRef, resident);

                                DocumentReference plotRef = getDb()
                                        .collection(FirestoreRepository.COLLECTION_PLOTS)
                                        .document(plotId);
                                Map<String, Object> plotUpdates = new HashMap<>();
                                plotUpdates.put("status", Plot.STATUS_OCCUPIED);
                                plotUpdates.put("residentUid", uid);
                                plotUpdates.put("residentName", trimmedName);
                                batch.set(plotRef, plotUpdates, SetOptions.merge());

                                return batch.commit().continueWithTask(batchTask -> {
                                    if (!batchTask.isSuccessful()) {
                                        Exception batchEx = batchTask.getException();
                                        return createdUser.delete().continueWithTask(ignored -> {
                                            secondaryAuth.signOut();
                                            return Tasks.forException(batchEx != null
                                                    ? batchEx
                                                    : new IllegalStateException("Failed to save resident profile."));
                                        });
                                    }
                                    secondaryAuth.signOut();
                                    return Tasks.forResult(resident);
                                });
                            });
                });
    }

    /**
     * Updates a resident's profile fields and optionally reassigns their plot.
     */
    @NonNull
    public Task<Void> updateResident(
            @NonNull String uid,
            @NonNull String name,
            @NonNull String phone,
            @Nullable String previousPlotId,
            @NonNull String newPlotId
    ) {
        String trimmedName = name.trim();
        String trimmedPhone = phone.trim();

        Task<Void> plotAvailabilityCheck;
        if (previousPlotId != null && previousPlotId.equals(newPlotId)) {
            plotAvailabilityCheck = Tasks.forResult(null);
        } else {
            plotAvailabilityCheck = getDb().collection(FirestoreRepository.COLLECTION_PLOTS)
                    .document(newPlotId)
                    .get()
                    .continueWithTask(plotTask -> {
                        if (!plotTask.isSuccessful()) {
                            Exception ex = plotTask.getException();
                            return Tasks.forException(ex != null ? ex : new IllegalStateException("Failed to verify target plot."));
                        }
                        DocumentSnapshot snap = plotTask.getResult();
                        Plot plot = snap != null ? snap.toObject(Plot.class) : null;
                        if (plot != null
                                && Plot.STATUS_OCCUPIED.equals(plot.getStatus())
                                && plot.getResidentUid() != null
                                && !plot.getResidentUid().isEmpty()
                                && !uid.equals(plot.getResidentUid())) {
                            return Tasks.forException(new IllegalStateException(
                                    "Plot " + plot.getPlotNumber() + " on " + plot.getStreet() + " is already assigned to another resident."
                            ));
                        }
                        return Tasks.forResult(null);
                    });
        }

        return plotAvailabilityCheck.continueWithTask(checkTask -> {
            if (!checkTask.isSuccessful()) {
                Exception ex = checkTask.getException();
                return Tasks.forException(ex != null ? ex : new IllegalStateException("Plot validation failed."));
            }

            WriteBatch batch = getDb().batch();

            DocumentReference userRef = getDb()
                    .collection(FirestoreRepository.COLLECTION_USERS)
                    .document(uid);
            Map<String, Object> userUpdates = new HashMap<>();
            userUpdates.put("name", trimmedName);
            userUpdates.put("phone", trimmedPhone);
            userUpdates.put("plotId", newPlotId);
            batch.update(userRef, userUpdates);

            if (previousPlotId != null && !previousPlotId.isEmpty() && !previousPlotId.equals(newPlotId)) {
                DocumentReference oldPlotRef = getDb()
                        .collection(FirestoreRepository.COLLECTION_PLOTS)
                        .document(previousPlotId);
                Map<String, Object> oldPlotUpdates = new HashMap<>();
                oldPlotUpdates.put("status", Plot.STATUS_VACANT);
                oldPlotUpdates.put("residentUid", null);
                oldPlotUpdates.put("residentName", null);
                batch.set(oldPlotRef, oldPlotUpdates, SetOptions.merge());
            }

            DocumentReference newPlotRef = getDb()
                    .collection(FirestoreRepository.COLLECTION_PLOTS)
                    .document(newPlotId);
            Map<String, Object> newPlotUpdates = new HashMap<>();
            newPlotUpdates.put("status", Plot.STATUS_OCCUPIED);
            newPlotUpdates.put("residentUid", uid);
            newPlotUpdates.put("residentName", trimmedName);
            batch.set(newPlotRef, newPlotUpdates, SetOptions.merge());

            return batch.commit();
        });
    }

    /**
     * Activates or deactivates a resident account by updating {@code users/{uid}.active}.
     * Inactive users are blocked from signing in.
     */
    @NonNull
    public Task<Void> setResidentActive(@NonNull String uid, boolean active) {
        return getDb().collection(FirestoreRepository.COLLECTION_USERS)
                .document(uid)
                .update("active", active);
    }

    private static int parseTrailingInt(@Nullable String value) {
        if (value == null) {
            return Integer.MAX_VALUE;
        }
        String digits = value.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            return Integer.MAX_VALUE;
        }
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }
}
