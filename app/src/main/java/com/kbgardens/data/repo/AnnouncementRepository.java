package com.kbgardens.data.repo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.kbgardens.data.model.Announcement;
import com.kbgardens.data.model.User;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Java repository for society announcements with live Firestore snapshot updates.
 */
public class AnnouncementRepository {

    public interface AnnouncementsListener {
        void onAnnouncementsUpdated(@NonNull List<Announcement> announcements);

        void onError(@NonNull Exception exception);
    }

    @Nullable
    private FirebaseFirestore firestore;

    public AnnouncementRepository() {
        this.firestore = null;
    }

    public AnnouncementRepository(@NonNull FirebaseFirestore firestore) {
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
     * Subscribes to live society announcements, sorted newest first.
     */
    @NonNull
    public ListenerRegistration listenToAnnouncements(@NonNull AnnouncementsListener listener) {
        return getDb().collection(FirestoreRepository.COLLECTION_ANNOUNCEMENTS)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }
                    List<Announcement> list = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            Announcement item = doc.toObject(Announcement.class);
                            if (item != null) {
                                item.setId(doc.getId());
                                list.add(item);
                            }
                        }
                    }
                    Collections.sort(list, (a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));
                    listener.onAnnouncementsUpdated(list);
                });
    }

    /**
     * Publishes a new society announcement from an admin account.
     */
    @NonNull
    public Task<Announcement> createAnnouncement(
            @NonNull String title,
            @NonNull String body,
            @NonNull String priority,
            @NonNull User author
    ) {
        DocumentReference docRef = getDb()
                .collection(FirestoreRepository.COLLECTION_ANNOUNCEMENTS)
                .document();

        String authorName = author.getName() != null && !author.getName().trim().isEmpty()
                ? author.getName().trim()
                : author.getEmail();

        boolean isUrgent = Announcement.PRIORITY_URGENT.equalsIgnoreCase(priority);
        Announcement announcement = new Announcement(
                docRef.getId(),
                title.trim(),
                body.trim(),
                Announcement.CATEGORY_NOTICE,
                priority,
                isUrgent,
                author.getUid(),
                authorName,
                System.currentTimeMillis()
        );

        return docRef.set(announcement).continueWith(task -> {
            if (!task.isSuccessful()) {
                Exception ex = task.getException();
                throw ex != null ? ex : new IllegalStateException("Failed to publish announcement.");
            }
            return announcement;
        });
    }

    /**
     * Deletes an announcement document by ID.
     */
    @NonNull
    public Task<Void> deleteAnnouncement(@NonNull String announcementId) {
        return getDb().collection(FirestoreRepository.COLLECTION_ANNOUNCEMENTS)
                .document(announcementId)
                .delete();
    }
}
