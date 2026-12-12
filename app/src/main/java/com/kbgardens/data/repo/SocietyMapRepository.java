package com.kbgardens.data.repo;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.kbgardens.data.model.Plot;
import com.kbgardens.ui.map.AmenityMarker;
import com.kbgardens.ui.map.NormalizedPoint;
import com.kbgardens.ui.map.SocietyMapConfig;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Repository for the Interactive Society Map: loads marker coordinates from
 * {@code assets/society_map_markers.json}, streams live plot statuses from Firestore,
 * and allows Admins to mark plots as {@code AVAILABLE_FOR_SALE}.
 */
public class SocietyMapRepository {

    public interface PlotsListener {
        void onPlotsUpdated(@NonNull List<Plot> plots);

        void onError(@NonNull Exception exception);
    }

    public static final String ASSET_MARKERS_JSON = "society_map_markers.json";

    @Nullable
    private FirebaseFirestore firestore;

    public SocietyMapRepository() {
        this.firestore = null;
    }

    public SocietyMapRepository(@NonNull FirebaseFirestore firestore) {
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
     * Loads society map asset configuration and marker positions from {@code assets/society_map_markers.json}.
     */
    @NonNull
    public SocietyMapConfig loadMapConfigFromAssets(@NonNull Context context) throws IOException, JSONException {
        StringBuilder builder = new StringBuilder();
        try (InputStream stream = context.getAssets().open(ASSET_MARKERS_JSON);
             BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
        }
        return parseMarkersJson(builder.toString());
    }

    @NonNull
    public static SocietyMapConfig parseMarkersJson(@NonNull String jsonContent) throws JSONException {
        JSONObject root = new JSONObject(jsonContent);
        String imageAsset = root.optString("imageAsset", "society_map.png");

        List<AmenityMarker> amenities = new ArrayList<>();
        JSONArray amenitiesArr = root.optJSONArray("amenities");
        if (amenitiesArr != null) {
            for (int i = 0; i < amenitiesArr.length(); i++) {
                JSONObject obj = amenitiesArr.getJSONObject(i);
                amenities.add(new AmenityMarker(
                        obj.getString("id"),
                        obj.optString("type", obj.getString("id").toUpperCase()),
                        obj.getString("title"),
                        obj.optString("subtitle", ""),
                        obj.optString("description", ""),
                        obj.optString("timings", ""),
                        obj.optString("locationHint", ""),
                        clampFraction((float) obj.getDouble("x")),
                        clampFraction((float) obj.getDouble("y"))
                ));
            }
        }

        Map<String, NormalizedPoint> plotPositions = new HashMap<>();
        JSONArray plotsArr = root.optJSONArray("plots");
        if (plotsArr != null) {
            for (int i = 0; i < plotsArr.length(); i++) {
                JSONObject obj = plotsArr.getJSONObject(i);
                String plotId = obj.getString("plotId");
                plotPositions.put(
                        plotId,
                        new NormalizedPoint(
                                clampFraction((float) obj.getDouble("x")),
                                clampFraction((float) obj.getDouble("y"))
                        )
                );
            }
        }

        return new SocietyMapConfig(imageAsset, amenities, plotPositions);
    }

    /**
     * Streams all society plots for Administrators.
     */
    @NonNull
    public ListenerRegistration listenToAllPlots(@NonNull PlotsListener listener) {
        return getDb().collection(FirestoreRepository.COLLECTION_PLOTS)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }
                    List<Plot> plots = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            Plot plot = doc.toObject(Plot.class);
                            if (plot != null) {
                                if (plot.getId() == null) {
                                    plot.setId(doc.getId());
                                }
                                plots.add(plot);
                            }
                        }
                    }
                    sortPlotsNaturally(plots);
                    listener.onPlotsUpdated(plots);
                });
    }

    /**
     * Streams plots visible to an active resident under Firestore security rules:
     * all plots marked {@code AVAILABLE_FOR_SALE} / {@code FOR_SALE} plus the resident's own plot.
     */
    @NonNull
    public ListenerRegistration listenToResidentMapPlots(
            @Nullable String residentPlotId,
            @NonNull PlotsListener listener
    ) {
        final Map<String, Plot> forSaleMap = new LinkedHashMap<>();
        final Plot[] ownPlotHolder = new Plot[1];

        Runnable emitCombined = () -> {
            Map<String, Plot> combined = new LinkedHashMap<>(forSaleMap);
            if (ownPlotHolder[0] != null && ownPlotHolder[0].getId() != null) {
                combined.put(ownPlotHolder[0].getId(), ownPlotHolder[0]);
            }
            List<Plot> list = new ArrayList<>(combined.values());
            sortPlotsNaturally(list);
            listener.onPlotsUpdated(list);
        };

        ListenerRegistration forSaleReg = getDb().collection(FirestoreRepository.COLLECTION_PLOTS)
                .whereIn("status", Arrays.asList(Plot.STATUS_AVAILABLE_FOR_SALE, Plot.STATUS_FOR_SALE))
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }
                    forSaleMap.clear();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            Plot plot = doc.toObject(Plot.class);
                            if (plot != null) {
                                if (plot.getId() == null) {
                                    plot.setId(doc.getId());
                                }
                                forSaleMap.put(plot.getId(), plot);
                            }
                        }
                    }
                    emitCombined.run();
                });

        final ListenerRegistration ownReg;
        if (residentPlotId != null && !residentPlotId.trim().isEmpty()) {
            ownReg = getDb().collection(FirestoreRepository.COLLECTION_PLOTS)
                    .document(residentPlotId.trim())
                    .addSnapshotListener((snapshot, error) -> {
                        if (error != null) {
                            return;
                        }
                        if (snapshot != null && snapshot.exists()) {
                            Plot plot = snapshot.toObject(Plot.class);
                            if (plot != null) {
                                if (plot.getId() == null) {
                                    plot.setId(snapshot.getId());
                                }
                                ownPlotHolder[0] = plot;
                            }
                        } else {
                            ownPlotHolder[0] = null;
                        }
                        emitCombined.run();
                    });
        } else {
            ownReg = null;
        }

        return () -> {
            forSaleReg.remove();
            if (ownReg != null) {
                ownReg.remove();
            }
        };
    }

    /**
     * Marks a plot as {@code AVAILABLE_FOR_SALE} (with optional price & notes) or reverts it to {@code VACANT}.
     */
    @NonNull
    public Task<Void> updatePlotSaleStatus(
            @NonNull String plotId,
            boolean availableForSale,
            double salePricePkr,
            @Nullable String saleNotes
    ) {
        DocumentReference plotRef = getDb()
                .collection(FirestoreRepository.COLLECTION_PLOTS)
                .document(plotId);

        return getDb().runTransaction(transaction -> {
            DocumentSnapshot snap = transaction.get(plotRef);
            if (!snap.exists()) {
                throw new IllegalStateException("Selected plot does not exist in Firestore.");
            }
            String currentStatus = snap.getString("status");
            String residentUid = snap.getString("residentUid");
            if (availableForSale
                    && Plot.STATUS_OCCUPIED.equals(currentStatus)
                    && residentUid != null
                    && !residentUid.trim().isEmpty()) {
                throw new IllegalStateException(
                        "This plot is currently OCCUPIED by a resident. Reassign the resident before marking it Available for Sale."
                );
            }

            Map<String, Object> updates = new HashMap<>();
            if (availableForSale) {
                updates.put("status", Plot.STATUS_AVAILABLE_FOR_SALE);
                updates.put("salePricePkr", Math.max(0.0, salePricePkr));
                updates.put("saleNotes", saleNotes != null ? saleNotes.trim() : "");
            } else {
                updates.put("status", Plot.STATUS_VACANT);
                updates.put("salePricePkr", 0.0);
                updates.put("saleNotes", "");
            }
            transaction.update(plotRef, updates);
            return null;
        });
    }

    private static float clampFraction(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private static void sortPlotsNaturally(@NonNull List<Plot> plots) {
        Collections.sort(plots, (a, b) -> {
            int streetCompare = Integer.compare(parseTrailingInt(a.getStreet()), parseTrailingInt(b.getStreet()));
            if (streetCompare != 0) {
                return streetCompare;
            }
            return Integer.compare(parseTrailingInt(a.getPlotNumber()), parseTrailingInt(b.getPlotNumber()));
        });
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
