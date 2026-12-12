package com.kbgardens.ui.map

/**
 * Normalized [0f..1f] coordinates for a marker on society_map.png.
 */
data class NormalizedPoint(
    val x: Float,
    val y: Float
)

/**
 * Tappable society amenity marker loaded from assets/society_map_markers.json.
 */
data class AmenityMarker(
    val id: String,
    val type: String,
    val title: String,
    val subtitle: String,
    val description: String,
    val timings: String,
    val locationHint: String,
    val x: Float,
    val y: Float
)

data class SocietyMapConfig(
    val imageAsset: String,
    val amenities: List<AmenityMarker>,
    val plotPositions: Map<String, NormalizedPoint>
)
