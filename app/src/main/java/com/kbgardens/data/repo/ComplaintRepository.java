package com.kbgardens.data.repo;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageMetadata;
import com.google.firebase.storage.StorageReference;
import com.kbgardens.data.model.Complaint;
import com.kbgardens.data.model.Plot;
import com.kbgardens.data.model.User;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Java repository managing resident complaints, compressed image uploads to
 * Firebase Storage, live Firestore listeners, and admin status history updates.
 */
public class ComplaintRepository {

    public interface ComplaintsListener {
        void onComplaintsUpdated(@NonNull List<Complaint> complaints);

        void onError(@NonNull Exception exception);
    }

    private final ExecutorService imageExecutor = Executors.newSingleThreadExecutor();

    @Nullable
    private FirebaseFirestore firestore;
    @Nullable
    private FirebaseStorage storage;

    public ComplaintRepository() {
        this.firestore = null;
        this.storage = null;
    }

    public ComplaintRepository(
            @NonNull FirebaseFirestore firestore,
            @NonNull FirebaseStorage storage
    ) {
        this.firestore = firestore;
        this.storage = storage;
    }

    @NonNull
    private FirebaseFirestore getDb() {
        if (firestore == null) {
            firestore = FirebaseFirestore.getInstance();
        }
        return firestore;
    }

    @NonNull
    private FirebaseStorage getStorage() {
        if (storage == null) {
            storage = FirebaseStorage.getInstance();
        }
        return storage;
    }

    /**
     * Subscribes to live complaint updates for a specific plot, sorted newest first.
     */
    @NonNull
    public ListenerRegistration listenToComplaintsForPlot(
            @NonNull String plotId,
            @NonNull ComplaintsListener listener
    ) {
        return getDb().collection(FirestoreRepository.COLLECTION_COMPLAINTS)
                .whereEqualTo("plotId", plotId)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }
                    List<Complaint> list = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            Complaint complaint = doc.toObject(Complaint.class);
                            if (complaint != null) {
                                complaint.setId(doc.getId());
                                list.add(complaint);
                            }
                        }
                    }
                    sortNewestFirst(list);
                    listener.onComplaintsUpdated(list);
                });
    }

    /**
     * Subscribes to live updates for all society complaints (Admin view), sorted newest first.
     */
    @NonNull
    public ListenerRegistration listenToAllComplaints(@NonNull ComplaintsListener listener) {
        return getDb().collection(FirestoreRepository.COLLECTION_COMPLAINTS)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }
                    List<Complaint> list = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            Complaint complaint = doc.toObject(Complaint.class);
                            if (complaint != null) {
                                complaint.setId(doc.getId());
                                list.add(complaint);
                            }
                        }
                    }
                    sortNewestFirst(list);
                    listener.onComplaintsUpdated(list);
                });
    }

    /**
     * Compresses an optional photo, uploads it to Firebase Storage, and saves the new
     * complaint document with its initial {@code OPEN} entry in {@code statusHistory}.
     */
    @NonNull
    public Task<Complaint> submitComplaint(
            @NonNull Context context,
            @NonNull User resident,
            @Nullable Plot plot,
            @NonNull String category,
            @NonNull String description,
            @Nullable Uri photoUri
    ) {
        return submitComplaint(
                context,
                resident,
                plot,
                category,
                description,
                photoUri,
                Complaint.URGENCY_MEDIUM,
                null,
                null,
                null
        );
    }

    /**
     * Compresses an optional photo, uploads it to Firebase Storage, and saves the new
     * complaint document with its initial {@code OPEN} entry in {@code statusHistory}
     * plus resident urgency and optional AI triage metadata.
     */
    @NonNull
    public Task<Complaint> submitComplaint(
            @NonNull Context context,
            @NonNull User resident,
            @Nullable Plot plot,
            @NonNull String category,
            @NonNull String description,
            @Nullable Uri photoUri,
            @NonNull String urgency,
            @Nullable String aiSuggestedCategory,
            @Nullable String aiSuggestedUrgency,
            @Nullable String aiTriageReason
    ) {
        String plotId = resident.getPlotId();
        if (plotId == null || plotId.trim().isEmpty()) {
            return Tasks.forException(new IllegalStateException("No plot is assigned to your profile."));
        }

        DocumentReference docRef = getDb()
                .collection(FirestoreRepository.COLLECTION_COMPLAINTS)
                .document();
        String complaintId = docRef.getId();

        Task<String> photoUploadTask;
        if (photoUri != null) {
            photoUploadTask = compressAndUploadPhoto(context.getApplicationContext(), plotId, complaintId, photoUri);
        } else {
            photoUploadTask = Tasks.forResult(null);
        }

        return photoUploadTask.continueWithTask(uploadTask -> {
            if (!uploadTask.isSuccessful()) {
                Exception ex = uploadTask.getException();
                return Tasks.forException(ex != null ? ex : new IllegalStateException("Failed to upload complaint photo."));
            }

            String photoUrl = uploadTask.getResult();
            long now = System.currentTimeMillis();
            String resolvedStreet = plot != null && plot.getStreet() != null ? plot.getStreet() : inferStreetFromPlotId(plotId);
            String resolvedPlotNumber = plot != null && plot.getPlotNumber() != null ? plot.getPlotNumber() : inferPlotNumberFromPlotId(plotId);
            String residentName = resident.getName() != null ? resident.getName() : resident.getEmail();

            Complaint.StatusHistoryEntry initialEntry = new Complaint.StatusHistoryEntry(
                    Complaint.STATUS_OPEN,
                    "Complaint submitted",
                    resident.getUid(),
                    residentName,
                    now
            );

            List<Complaint.StatusHistoryEntry> history = new ArrayList<>();
            history.add(initialEntry);

            Complaint complaint = new Complaint(
                    complaintId,
                    plotId,
                    resolvedStreet,
                    resolvedPlotNumber,
                    resident.getUid(),
                    residentName,
                    category,
                    category,
                    description.trim(),
                    photoUrl,
                    Complaint.STATUS_OPEN,
                    "",
                    history,
                    now,
                    now
            );
            complaint.setUrgency(urgency);
            complaint.setAiSuggestedCategory(aiSuggestedCategory);
            complaint.setAiSuggestedUrgency(aiSuggestedUrgency);
            complaint.setAiTriageReason(aiTriageReason);

            return docRef.set(complaint).continueWith(saveTask -> {
                if (!saveTask.isSuccessful()) {
                    Exception ex = saveTask.getException();
                    throw ex != null ? ex : new IllegalStateException("Failed to save complaint.");
                }
                return complaint;
            });
        });
    }

    /**
     * Updates a complaint's status and admin reply note, appending a new entry
     * to its {@code statusHistory} array in Firestore.
     */
    @NonNull
    public Task<Void> updateComplaintStatus(
            @NonNull String complaintId,
            @NonNull String newStatus,
            @Nullable String replyNote,
            @NonNull User adminUser
    ) {
        long now = System.currentTimeMillis();
        String trimmedNote = replyNote != null ? replyNote.trim() : "";
        String historyNote = trimmedNote.isEmpty()
                ? "Status updated to " + newStatus
                : trimmedNote;

        String adminName = adminUser.getName() != null && !adminUser.getName().trim().isEmpty()
                ? adminUser.getName().trim()
                : adminUser.getEmail();

        Complaint.StatusHistoryEntry historyEntry = new Complaint.StatusHistoryEntry(
                newStatus,
                historyNote,
                adminUser.getUid(),
                adminName,
                now
        );

        Map<String, Object> updates = new HashMap<>();
        updates.put("status", newStatus);
        updates.put("adminRemarks", trimmedNote);
        updates.put("updatedAt", now);
        updates.put("statusHistory", FieldValue.arrayUnion(historyEntry));

        return getDb().collection(FirestoreRepository.COLLECTION_COMPLAINTS)
                .document(complaintId)
                .update(updates);
    }

    @NonNull
    private Task<String> compressAndUploadPhoto(
            @NonNull Context context,
            @NonNull String plotId,
            @NonNull String complaintId,
            @NonNull Uri photoUri
    ) {
        return Tasks.call(imageExecutor, () -> ImageCompressionHelper.compressToJpegBytes(context.getContentResolver(), photoUri))
                .continueWithTask(compressTask -> {
                    if (!compressTask.isSuccessful()) {
                        Exception ex = compressTask.getException();
                        return Tasks.forException(ex != null ? ex : new IOException("Unable to compress photo."));
                    }
                    byte[] jpegBytes = compressTask.getResult();
                    if (jpegBytes == null || jpegBytes.length == 0) {
                        return Tasks.forException(new IOException("Selected photo could not be read."));
                    }

                    StorageReference photoRef = getStorage()
                            .getReference()
                            .child("complaints")
                            .child(plotId)
                            .child(complaintId + ".jpg");

                    StorageMetadata metadata = new StorageMetadata.Builder()
                            .setContentType("image/jpeg")
                            .build();

                    return photoRef.putBytes(jpegBytes, metadata)
                            .continueWithTask(uploadTask -> {
                                if (!uploadTask.isSuccessful()) {
                                    Exception ex = uploadTask.getException();
                                    return Tasks.forException(ex != null ? ex : new IllegalStateException("Photo upload failed."));
                                }
                                return photoRef.getDownloadUrl();
                            })
                            .continueWith(urlTask -> {
                                if (!urlTask.isSuccessful() || urlTask.getResult() == null) {
                                    Exception ex = urlTask.getException();
                                    throw ex != null ? ex : new IllegalStateException("Unable to retrieve photo URL.");
                                }
                                return urlTask.getResult().toString();
                            });
                });
    }

    private static void sortNewestFirst(@NonNull List<Complaint> list) {
        Collections.sort(list, (a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));
    }

    @Nullable
    private static String inferStreetFromPlotId(@NonNull String plotId) {
        int underscore = plotId.indexOf('_');
        if (underscore > 2 && plotId.startsWith("st")) {
            return "St#" + plotId.substring(2, underscore);
        }
        return null;
    }

    @Nullable
    private static String inferPlotNumberFromPlotId(@NonNull String plotId) {
        int pIndex = plotId.indexOf("_p");
        if (pIndex >= 0 && pIndex + 2 < plotId.length()) {
            return plotId.substring(pIndex + 2);
        }
        return plotId;
    }
}
