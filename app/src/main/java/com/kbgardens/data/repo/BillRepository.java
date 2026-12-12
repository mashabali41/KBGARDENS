package com.kbgardens.data.repo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;
import com.kbgardens.data.model.Bill;
import com.kbgardens.data.model.Plot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Java repository managing utility and maintenance bills with real-time
 * Firestore snapshot listeners, single and bulk creation, editing, and deletion.
 */
public class BillRepository {

    public interface BillsListener {
        void onBillsUpdated(@NonNull List<Bill> bills);

        void onError(@NonNull Exception exception);
    }

    private static final int MAX_BATCH_WRITES = 450;

    @Nullable
    private FirebaseFirestore firestore;

    public BillRepository() {
        this.firestore = null;
    }

    public BillRepository(@NonNull FirebaseFirestore firestore) {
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
     * Subscribes to live updates for all bills (Admin view), sorted by due date ascending.
     */
    @NonNull
    public ListenerRegistration listenToAllBills(@NonNull BillsListener listener) {
        return getDb().collection(FirestoreRepository.COLLECTION_BILLS)
                .orderBy("dueDate", Query.Direction.ASCENDING)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }
                    List<Bill> bills = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            Bill bill = doc.toObject(Bill.class);
                            if (bill != null) {
                                bill.setId(doc.getId());
                                bills.add(bill);
                            }
                        }
                    }
                    sortByDueDate(bills);
                    listener.onBillsUpdated(bills);
                });
    }

    /**
     * Subscribes to live updates for bills belonging to a single plot (Resident view),
     * sorted locally by due date ascending to avoid composite-index requirements.
     */
    @NonNull
    public ListenerRegistration listenToBillsForPlot(
            @NonNull String plotId,
            @NonNull BillsListener listener
    ) {
        return getDb().collection(FirestoreRepository.COLLECTION_BILLS)
                .whereEqualTo("plotId", plotId)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }
                    List<Bill> bills = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            Bill bill = doc.toObject(Bill.class);
                            if (bill != null) {
                                bill.setId(doc.getId());
                                bills.add(bill);
                            }
                        }
                    }
                    sortByDueDate(bills);
                    listener.onBillsUpdated(bills);
                });
    }

    /**
     * Creates a single bill document in {@code bills}.
     */
    @NonNull
    public Task<Bill> createBill(
            @NonNull Plot plot,
            @NonNull String utilityType,
            @NonNull String billingMonth,
            double amountPkr,
            long dueDateMillis,
            @Nullable String notes
    ) {
        DocumentReference docRef = getDb()
                .collection(FirestoreRepository.COLLECTION_BILLS)
                .document();

        Bill bill = new Bill(
                docRef.getId(),
                plot.getId(),
                plot.getPlotNumber(),
                plot.getStreet(),
                plot.getResidentUid(),
                utilityType,
                billingMonth.trim(),
                amountPkr,
                dueDateMillis,
                Bill.STATUS_UNPAID,
                System.currentTimeMillis(),
                0L,
                notes != null ? notes.trim() : ""
        );

        return docRef.set(bill).continueWith(task -> {
            if (!task.isSuccessful()) {
                Exception ex = task.getException();
                throw ex != null ? ex : new IllegalStateException("Failed to create bill.");
            }
            return bill;
        });
    }

    /**
     * Bulk-creates bills of one utility type and amount across a list of target plots.
     * Splits commits cleanly into batches under Firestore's 500-operation limit.
     */
    @NonNull
    public Task<Integer> bulkCreateBills(
            @NonNull List<Plot> targetPlots,
            @NonNull String utilityType,
            @NonNull String billingMonth,
            double amountPkr,
            long dueDateMillis,
            @Nullable String notes
    ) {
        if (targetPlots.isEmpty()) {
            return Tasks.forResult(0);
        }

        long now = System.currentTimeMillis();
        String trimmedMonth = billingMonth.trim();
        String trimmedNotes = notes != null ? notes.trim() : "";

        List<Task<Void>> batchCommits = new ArrayList<>();
        WriteBatch currentBatch = getDb().batch();
        int countInBatch = 0;

        for (Plot plot : targetPlots) {
            DocumentReference docRef = getDb()
                    .collection(FirestoreRepository.COLLECTION_BILLS)
                    .document();
            Bill bill = new Bill(
                    docRef.getId(),
                    plot.getId(),
                    plot.getPlotNumber(),
                    plot.getStreet(),
                    plot.getResidentUid(),
                    utilityType,
                    trimmedMonth,
                    amountPkr,
                    dueDateMillis,
                    Bill.STATUS_UNPAID,
                    now,
                    0L,
                    trimmedNotes
            );
            currentBatch.set(docRef, bill);
            countInBatch++;

            if (countInBatch >= MAX_BATCH_WRITES) {
                batchCommits.add(currentBatch.commit());
                currentBatch = getDb().batch();
                countInBatch = 0;
            }
        }

        if (countInBatch > 0) {
            batchCommits.add(currentBatch.commit());
        }

        return Tasks.whenAll(batchCommits).continueWith(task -> {
            if (!task.isSuccessful()) {
                Exception ex = task.getException();
                throw ex != null ? ex : new IllegalStateException("Bulk bill creation failed.");
            }
            return targetPlots.size();
        });
    }

    /**
     * Updates an existing bill's utility type, billing month, amount, due date,
     * status, and notes. Updates {@code paidAt} when transitioning to {@code PAID}.
     */
    @NonNull
    public Task<Void> updateBill(
            @NonNull String billId,
            @NonNull String utilityType,
            @NonNull String billingMonth,
            double amountPkr,
            long dueDateMillis,
            @NonNull String status,
            @Nullable String notes
    ) {
        Map<String, Object> updates = new HashMap<>();
        updates.put("utilityType", utilityType);
        updates.put("billingMonth", billingMonth.trim());
        updates.put("amountPkr", amountPkr);
        updates.put("dueDate", dueDateMillis);
        updates.put("status", status);
        updates.put("notes", notes != null ? notes.trim() : "");
        if (Bill.STATUS_PAID.equals(status)) {
            updates.put("paidAt", System.currentTimeMillis());
        } else {
            updates.put("paidAt", 0L);
        }

        return getDb().collection(FirestoreRepository.COLLECTION_BILLS)
                .document(billId)
                .update(updates);
    }

    /**
     * Deletes a bill document by ID.
     */
    @NonNull
    public Task<Void> deleteBill(@NonNull String billId) {
        return getDb().collection(FirestoreRepository.COLLECTION_BILLS)
                .document(billId)
                .delete();
    }

    private static void sortByDueDate(@NonNull List<Bill> bills) {
        Collections.sort(bills, (a, b) -> {
            int dueCompare = Long.compare(a.getDueDate(), b.getDueDate());
            if (dueCompare != 0) {
                return dueCompare;
            }
            return Long.compare(b.getCreatedAt(), a.getCreatedAt());
        });
    }
}
