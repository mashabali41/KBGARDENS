package com.kbgardens.ui.map

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.kbgardens.data.model.Plot
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.FirestoreRepository
import com.kbgardens.data.repo.SocietyMapRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

enum class MapFilterMode {
    ALL,
    AMENITIES_ONLY,
    FOR_SALE_ONLY,
    ALL_PLOTS
}

data class MapSnackbarEvent(
    val message: String,
    val isError: Boolean = false
)

data class SocietyMapUiState(
    val isLoading: Boolean = true,
    val isSavingPlot: Boolean = false,
    val isAdmin: Boolean = false,
    val residentPlotId: String? = null,
    val mapBitmap: Bitmap? = null,
    val mapImageLoadError: String? = null,
    val amenities: List<AmenityMarker> = emptyList(),
    val plots: List<Plot> = emptyList(),
    val plotPositions: Map<String, NormalizedPoint> = emptyMap(),
    val filterMode: MapFilterMode = MapFilterMode.ALL,
    val selectedAmenity: AmenityMarker? = null,
    val selectedPlotId: String? = null,
    val showManagePlotsSheet: Boolean = false,
    val plotSearchQuery: String = "",
    val salePriceInput: String = "",
    val saleNotesInput: String = "",
    val salePriceError: String? = null,
    val plotsLoadError: String? = null
) {
    val selectedPlot: Plot?
        get() = selectedPlotId?.let { id -> plots.firstOrNull { it.id == id } }

    val forSalePlotsCount: Int
        get() = plots.count { SocietyMapViewModel.isPlotForSale(it) }
}

/**
 * ViewModel for the Interactive Society Map screen: loads society_map.png & JSON marker
 * positions, streams live plot statuses (for-sale highlights for residents, full plot
 * management for admins), and manages bottom-sheet selection and plot sale status updates.
 */
class SocietyMapViewModel @JvmOverloads constructor(
    application: Application,
    private val mapRepository: SocietyMapRepository = SocietyMapRepository(),
    private val firestoreRepository: FirestoreRepository = FirestoreRepository()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(SocietyMapUiState())
    val uiState: StateFlow<SocietyMapUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = Channel<MapSnackbarEvent>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    private var plotsJob: Job? = null
    private var observedRoleKey: String? = null

    init {
        loadMapAssets()
    }

    private fun loadMapAssets() {
        viewModelScope.launch {
            try {
                val (config, bitmap) = withContext(Dispatchers.IO) {
                    val loadedConfig = mapRepository.loadMapConfigFromAssets(getApplication())
                    val decodedBitmap = decodeMapAssetBitmap(loadedConfig.imageAsset)
                    loadedConfig to decodedBitmap
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        mapBitmap = bitmap,
                        mapImageLoadError = null,
                        amenities = config.amenities,
                        plotPositions = config.plotPositions
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        mapImageLoadError = e.localizedMessage ?: "Unable to load society map asset."
                    )
                }
            }
        }
    }

    private fun decodeMapAssetBitmap(assetName: String): Bitmap {
        val assets = getApplication<Application>().assets
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        assets.open(assetName).use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        val maxDim = 2560
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return assets.open(assetName).use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: throw IllegalStateException("Failed to decode $assetName.")
    }

    fun observePlotsForUser(user: User?) {
        val isAdmin = user?.role == User.ROLE_ADMIN
        val residentPlotId = user?.plotId?.trim()?.takeIf { it.isNotEmpty() }
        val key = "${user?.uid.orEmpty()}_${isAdmin}_${residentPlotId.orEmpty()}"
        if (key == observedRoleKey && plotsJob?.isActive == true) {
            return
        }
        observedRoleKey = key
        plotsJob?.cancel()

        plotsJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAdmin = isAdmin,
                    residentPlotId = residentPlotId,
                    plotsLoadError = null
                )
            }

            if (isAdmin) {
                try {
                    firestoreRepository.seedPlotsFromAssetsIfNeeded(getApplication()).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Continue attaching listener even if seed check fails.
                }
            }

            callbackFlow {
                val listener = object : SocietyMapRepository.PlotsListener {
                    override fun onPlotsUpdated(plots: MutableList<Plot>) {
                        trySend(Result.success(plots.toList()))
                    }

                    override fun onError(exception: Exception) {
                        trySend(Result.failure(exception))
                    }
                }
                val registration = if (isAdmin) {
                    mapRepository.listenToAllPlots(listener)
                } else {
                    mapRepository.listenToResidentMapPlots(residentPlotId, listener)
                }
                awaitClose { registration.remove() }
            }.collect { result ->
                result.fold(
                    onSuccess = { plots ->
                        _uiState.update { it.copy(plots = plots, plotsLoadError = null) }
                    },
                    onFailure = { error ->
                        val msg = mapError(error as? Exception ?: Exception(error))
                        _uiState.update { it.copy(plotsLoadError = msg) }
                    }
                )
            }
        }
    }

    fun onFilterModeSelected(mode: MapFilterMode) {
        _uiState.update { it.copy(filterMode = mode) }
    }

    fun selectAmenity(amenity: AmenityMarker) {
        _uiState.update {
            it.copy(
                selectedAmenity = amenity,
                selectedPlotId = null,
                showManagePlotsSheet = false
            )
        }
    }

    fun selectPlot(plot: Plot) {
        _uiState.update {
            it.copy(
                selectedPlotId = plot.id,
                selectedAmenity = null,
                showManagePlotsSheet = false,
                salePriceInput = if (plot.salePricePkr > 0.0) {
                    if (plot.salePricePkr % 1.0 == 0.0) {
                        plot.salePricePkr.toLong().toString()
                    } else {
                        plot.salePricePkr.toString()
                    }
                } else {
                    ""
                },
                saleNotesInput = plot.saleNotes.orEmpty(),
                salePriceError = null
            )
        }
    }

    fun dismissDetailSheet() {
        _uiState.update {
            it.copy(
                selectedAmenity = null,
                selectedPlotId = null,
                salePriceError = null
            )
        }
    }

    fun openManagePlotsSheet() {
        _uiState.update {
            it.copy(
                showManagePlotsSheet = true,
                selectedAmenity = null,
                selectedPlotId = null
            )
        }
    }

    fun dismissManagePlotsSheet() {
        _uiState.update { it.copy(showManagePlotsSheet = false) }
    }

    fun onPlotSearchQueryChanged(query: String) {
        _uiState.update { it.copy(plotSearchQuery = query) }
    }

    fun onSalePriceChanged(value: String) {
        _uiState.update { it.copy(salePriceInput = value, salePriceError = null) }
    }

    fun onSaleNotesChanged(value: String) {
        _uiState.update { it.copy(saleNotesInput = value) }
    }

    fun markPlotAvailableForSale(plot: Plot) {
        val plotId = plot.id ?: return
        val rawPrice = _uiState.value.salePriceInput.trim()
        val parsedPrice = if (rawPrice.isEmpty()) {
            0.0
        } else {
            val value = rawPrice.toDoubleOrNull()
            if (value == null || value < 0.0) {
                _uiState.update { it.copy(salePriceError = "Enter a valid non-negative price in PKR.") }
                return
            }
            value
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSavingPlot = true) }
            try {
                mapRepository.updatePlotSaleStatus(
                    plotId,
                    true,
                    parsedPrice,
                    _uiState.value.saleNotesInput
                ).await()
                _uiState.update { it.copy(isSavingPlot = false) }
                _snackbarEvents.trySend(
                    MapSnackbarEvent(
                        "${plot.street ?: ""} Plot ${plot.plotNumber ?: ""} marked AVAILABLE FOR SALE."
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSavingPlot = false) }
                _snackbarEvents.trySend(MapSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    fun markPlotNotForSale(plot: Plot) {
        val plotId = plot.id ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingPlot = true) }
            try {
                mapRepository.updatePlotSaleStatus(plotId, false, 0.0, "").await()
                _uiState.update {
                    it.copy(
                        isSavingPlot = false,
                        salePriceInput = "",
                        saleNotesInput = "",
                        salePriceError = null
                    )
                }
                _snackbarEvents.trySend(
                    MapSnackbarEvent(
                        "${plot.street ?: ""} Plot ${plot.plotNumber ?: ""} marked VACANT (not for sale)."
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSavingPlot = false) }
                _snackbarEvents.trySend(MapSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    companion object {
        fun isPlotForSale(plot: Plot): Boolean {
            return plot.status == Plot.STATUS_AVAILABLE_FOR_SALE ||
                plot.status == Plot.STATUS_FOR_SALE
        }

        internal fun visiblePlotsOnMap(
            plots: List<Plot>,
            isAdmin: Boolean,
            residentPlotId: String?,
            filterMode: MapFilterMode
        ): List<Plot> {
            return when (filterMode) {
                MapFilterMode.AMENITIES_ONLY -> emptyList()
                MapFilterMode.FOR_SALE_ONLY -> plots.filter { isPlotForSale(it) }
                MapFilterMode.ALL_PLOTS -> if (isAdmin) plots else plots.filter {
                    isPlotForSale(it) || (!residentPlotId.isNullOrBlank() && it.id == residentPlotId)
                }
                MapFilterMode.ALL -> if (isAdmin) {
                    plots
                } else {
                    plots.filter {
                        isPlotForSale(it) || (!residentPlotId.isNullOrBlank() && it.id == residentPlotId)
                    }
                }
            }
        }

        internal fun filterManageablePlots(plots: List<Plot>, query: String): List<Plot> {
            val trimmed = query.trim().lowercase()
            if (trimmed.isEmpty()) return plots
            return plots.filter { plot ->
                listOfNotNull(
                    plot.street,
                    plot.plotNumber,
                    plot.id,
                    plot.status,
                    plot.residentName
                ).any { it.lowercase().contains(trimmed) }
            }
        }

        private fun mapError(exception: Exception): String {
            return when (exception) {
                is FirebaseNetworkException -> "Network error. Check your internet connection."
                else -> exception.localizedMessage ?: "Unable to update map plot."
            }
        }
    }
}
