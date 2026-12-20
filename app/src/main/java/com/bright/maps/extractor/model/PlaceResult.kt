package com.bright.maps.extractor.model

/** One business/place from OpenStreetMap (default) or Google Places (optional). */
data class PlaceResult(
    val id: String,
    val name: String,
    val category: String = "",
    val phone: String = "",
    val internationalPhone: String = "",
    val address: String = "",
    val website: String = "",
    val rating: Double? = null,
    val reviews: Int? = null,
    val mapsUrl: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val businessStatus: String = "",
    val openingHours: String = "",
    val source: String = "",
)

/** One past search, kept locally (last 20). */
data class SearchHistory(
    val query: String,
    val location: String,
    val count: Int,
    val date: String,
)

/** User-selected result filters. */
data class PlaceFilters(
    val minRating: Double? = null,
    val phoneOnly: Boolean = false,
    val websiteOnly: Boolean = false,
    val operationalOnly: Boolean = false,
)

/** Lifecycle of an extraction run. */
enum class RunState { IDLE, RUNNING, PAUSED, FINISHED, ERROR }
