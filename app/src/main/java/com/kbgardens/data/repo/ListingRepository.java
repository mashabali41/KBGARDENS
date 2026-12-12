package com.kbgardens.data.repo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.kbgardens.data.model.Listing;
import com.kbgardens.data.model.ListingInquiry;
import com.kbgardens.data.model.User;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Java repository managing KB Gardens investment listings and resident inquiries in Firestore.
 */
public class ListingRepository {

    public interface ListingsListener {
        void onListingsUpdated(@NonNull List<Listing> listings);

        void onError(@NonNull Exception exception);
    }

    public interface InquiriesListener {
        void onInquiriesUpdated(@NonNull List<ListingInquiry> inquiries);

        void onError(@NonNull Exception exception);
    }

    @Nullable
    private FirebaseFirestore firestore;

    public ListingRepository() {
        this.firestore = null;
    }

    public ListingRepository(@NonNull FirebaseFirestore firestore) {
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
     * Streams available property listings for residents (and all listings for admins).
     */
    @NonNull
    public ListenerRegistration listenToListings(
            boolean includeUnavailable,
            @NonNull ListingsListener listener
    ) {
        Query query = includeUnavailable
                ? getDb().collection(FirestoreRepository.COLLECTION_LISTINGS)
                : getDb().collection(FirestoreRepository.COLLECTION_LISTINGS).whereEqualTo("available", true);

        return query.addSnapshotListener((snapshots, error) -> {
            if (error != null) {
                listener.onError(error);
                return;
            }
            List<Listing> items = new ArrayList<>();
            if (snapshots != null) {
                for (DocumentSnapshot doc : snapshots.getDocuments()) {
                    Listing listing = doc.toObject(Listing.class);
                    if (listing != null) {
                        listing.setId(doc.getId());
                        if (listing.getPropertyType() == null || listing.getPropertyType().isEmpty()) {
                            listing.setPropertyType(Listing.TYPE_RESIDENTIAL);
                        }
                        if (listing.getStatus() == null || listing.getStatus().isEmpty()) {
                            listing.setStatus(listing.isAvailable() ? Listing.STATUS_AVAILABLE : Listing.STATUS_SOLD);
                        }
                        items.add(listing);
                    }
                }
            }
            Collections.sort(items, (a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));
            listener.onListingsUpdated(items);
        });
    }

    @NonNull
    public Task<Listing> createListing(
            @NonNull String street,
            @NonNull String plotNumber,
            @NonNull String dimensions,
            double areaMarla,
            double pricePkr,
            @NonNull String propertyType,
            @NonNull String purpose,
            @Nullable String installmentTerms,
            @NonNull String status,
            double estimatedMonthlyRentPkr,
            @NonNull String possessionStatus,
            @Nullable String description
    ) {
        DocumentReference docRef = getDb()
                .collection(FirestoreRepository.COLLECTION_LISTINGS)
                .document();

        String normalizedStreet = street.trim();
        String normalizedPlot = plotNumber.trim();
        String plotId = normalizedStreet.toLowerCase().replace("#", "") + "_p" + normalizedPlot;
        boolean available = Listing.STATUS_AVAILABLE.equals(status);

        Listing listing = new Listing(
                docRef.getId(),
                plotId,
                normalizedPlot,
                normalizedStreet,
                dimensions.trim(),
                areaMarla,
                pricePkr,
                propertyType,
                purpose,
                installmentTerms != null ? installmentTerms.trim() : "",
                status,
                estimatedMonthlyRentPkr,
                possessionStatus.trim(),
                description != null ? description.trim() : "",
                available,
                System.currentTimeMillis()
        );

        return docRef.set(listing).continueWith(task -> {
            if (!task.isSuccessful()) {
                Exception ex = task.getException();
                throw ex != null ? ex : new IllegalStateException("Failed to create listing.");
            }
            return listing;
        });
    }

    @NonNull
    public Task<Void> updateListing(
            @NonNull String listingId,
            @NonNull String street,
            @NonNull String plotNumber,
            @NonNull String dimensions,
            double areaMarla,
            double pricePkr,
            @NonNull String propertyType,
            @NonNull String purpose,
            @Nullable String installmentTerms,
            @NonNull String status,
            double estimatedMonthlyRentPkr,
            @NonNull String possessionStatus,
            @Nullable String description
    ) {
        String normalizedStreet = street.trim();
        String normalizedPlot = plotNumber.trim();
        String plotId = normalizedStreet.toLowerCase().replace("#", "") + "_p" + normalizedPlot;
        boolean available = Listing.STATUS_AVAILABLE.equals(status);

        Map<String, Object> updates = new HashMap<>();
        updates.put("plotId", plotId);
        updates.put("street", normalizedStreet);
        updates.put("plotNumber", normalizedPlot);
        updates.put("dimensions", dimensions.trim());
        updates.put("areaMarla", areaMarla);
        updates.put("pricePkr", pricePkr);
        updates.put("propertyType", propertyType);
        updates.put("purpose", purpose);
        updates.put("installmentTerms", installmentTerms != null ? installmentTerms.trim() : "");
        updates.put("status", status);
        updates.put("available", available);
        updates.put("estimatedMonthlyRentPkr", estimatedMonthlyRentPkr);
        updates.put("possessionStatus", possessionStatus.trim());
        updates.put("description", description != null ? description.trim() : "");

        return getDb().collection(FirestoreRepository.COLLECTION_LISTINGS)
                .document(listingId)
                .update(updates);
    }

    @NonNull
    public Task<Void> updateListingStatus(@NonNull String listingId, @NonNull String status) {
        Map<String, Object> updates = new HashMap<>();
        updates.put("status", status);
        updates.put("available", Listing.STATUS_AVAILABLE.equals(status));
        return getDb().collection(FirestoreRepository.COLLECTION_LISTINGS)
                .document(listingId)
                .update(updates);
    }

    @NonNull
    public Task<Void> deleteListing(@NonNull String listingId) {
        return getDb().collection(FirestoreRepository.COLLECTION_LISTINGS)
                .document(listingId)
                .delete();
    }

    /**
     * Streams resident's own inquiries on listings, newest first.
     */
    @NonNull
    public ListenerRegistration listenToInquiriesForResident(
            @NonNull String residentUid,
            @NonNull InquiriesListener listener
    ) {
        return getDb().collection(FirestoreRepository.COLLECTION_LISTING_INQUIRIES)
                .whereEqualTo("residentUid", residentUid)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }
                    List<ListingInquiry> items = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            ListingInquiry inquiry = doc.toObject(ListingInquiry.class);
                            if (inquiry != null) {
                                inquiry.setId(doc.getId());
                                items.add(inquiry);
                            }
                        }
                    }
                    Collections.sort(items, (a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));
                    listener.onInquiriesUpdated(items);
                });
    }

    /**
     * Streams all listing inquiries for Admins, newest first.
     */
    @NonNull
    public ListenerRegistration listenToAllInquiries(@NonNull InquiriesListener listener) {
        return getDb().collection(FirestoreRepository.COLLECTION_LISTING_INQUIRIES)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }
                    List<ListingInquiry> items = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            ListingInquiry inquiry = doc.toObject(ListingInquiry.class);
                            if (inquiry != null) {
                                inquiry.setId(doc.getId());
                                items.add(inquiry);
                            }
                        }
                    }
                    Collections.sort(items, (a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));
                    listener.onInquiriesUpdated(items);
                });
    }

    /**
     * Submits a resident inquiry on a listing to Administration.
     */
    @NonNull
    public Task<ListingInquiry> submitInquiry(
            @NonNull Listing listing,
            @NonNull User resident,
            @NonNull String message
    ) {
        DocumentReference docRef = getDb()
                .collection(FirestoreRepository.COLLECTION_LISTING_INQUIRIES)
                .document();
        long now = System.currentTimeMillis();
        String residentName = resident.getName() != null && !resident.getName().trim().isEmpty()
                ? resident.getName().trim()
                : (resident.getEmail() != null ? resident.getEmail() : "Resident");

        ListingInquiry inquiry = new ListingInquiry(
                docRef.getId(),
                listing.getId(),
                listing.getPlotId(),
                listing.getPlotNumber(),
                listing.getStreet(),
                listing.getPricePkr(),
                listing.getPurpose(),
                listing.getPropertyType(),
                resident.getUid(),
                residentName,
                resident.getPhone(),
                resident.getEmail(),
                message.trim(),
                ListingInquiry.STATUS_NEW,
                "",
                now,
                now
        );

        return docRef.set(inquiry).continueWith(task -> {
            if (!task.isSuccessful()) {
                Exception ex = task.getException();
                throw ex != null ? ex : new IllegalStateException("Failed to send inquiry.");
            }
            return inquiry;
        });
    }

    @NonNull
    public Task<Void> updateInquiryStatus(
            @NonNull String inquiryId,
            @NonNull String status,
            @Nullable String adminNote
    ) {
        Map<String, Object> updates = new HashMap<>();
        updates.put("status", status);
        updates.put("adminNote", adminNote != null ? adminNote.trim() : "");
        updates.put("updatedAt", System.currentTimeMillis());

        return getDb().collection(FirestoreRepository.COLLECTION_LISTING_INQUIRIES)
                .document(inquiryId)
                .update(updates);
    }
}
