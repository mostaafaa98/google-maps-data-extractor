package com.bright.maps.extractor.domain

import com.bright.maps.extractor.model.PlaceFilters
import com.bright.maps.extractor.model.PlaceResult

/** Pure result-processing logic — kept Android-free so it is unit-testable. */
object PlaceLogic {

    /**
     * Merge [incoming] into [existing], deduplicating by Place ID.
     * First occurrence wins (keeps the original ordering stable);
     * places without an ID are dropped because they cannot be deduplicated.
     */
    fun mergeUnique(existing: List<PlaceResult>, incoming: List<PlaceResult>): List<PlaceResult> {
        val byId = LinkedHashMap<String, PlaceResult>()
        val seenPlaces = HashSet<String>()
        for (place in existing + incoming) {
            if (place.id.isBlank() || place.id in byId) continue
            // OSM often maps one business twice (node + building way):
            // same normalized name at (nearly) the same spot is a duplicate.
            val spotKey = spotKey(place)
            if (spotKey != null && !seenPlaces.add(spotKey)) continue
            byId[place.id] = place
        }
        return byId.values.toList()
    }

    private fun spotKey(place: PlaceResult): String? {
        val lat = place.lat ?: return null
        val lng = place.lng ?: return null
        val name = place.name.lowercase().replace(Regex("\\s+"), " ").trim()
        if (name.isBlank()) return null
        return "$name@${"%.4f".format(java.util.Locale.US, lat)},${"%.4f".format(java.util.Locale.US, lng)}"
    }

    fun applyFilters(places: List<PlaceResult>, filters: PlaceFilters): List<PlaceResult> =
        places.filter { place ->
            (!filters.phoneOnly || place.phone.isNotBlank() || place.internationalPhone.isNotBlank()) &&
                (!filters.websiteOnly || place.website.isNotBlank()) &&
                (!filters.operationalOnly ||
                    place.businessStatus.isBlank() || place.businessStatus == "OPERATIONAL") &&
                (filters.minRating == null || (place.rating ?: 0.0) >= filters.minRating)
        }

    /** Clamp a user-typed limit (OSM allows up to 500; Google Places caps at 60). */
    fun parseLimit(raw: String): Int = raw.trim().toIntOrNull()?.coerceIn(1, MAX_RESULTS) ?: MAX_RESULTS

    /** Parse a user-typed minimum rating; null when blank/invalid. */
    fun parseMinRating(raw: String): Double? =
        raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..5.0 }

    const val MAX_RESULTS = 500
    const val GOOGLE_MAX_RESULTS = 60
    const val PAGE_SIZE = 20
}
