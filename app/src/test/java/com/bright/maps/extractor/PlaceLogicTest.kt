package com.bright.maps.extractor

import com.bright.maps.extractor.domain.PlaceLogic
import com.bright.maps.extractor.model.PlaceFilters
import com.bright.maps.extractor.model.PlaceResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceLogicTest {

    private fun place(
        id: String,
        phone: String = "",
        website: String = "",
        rating: Double? = null,
        status: String = "OPERATIONAL",
    ) = PlaceResult(
        id = id, name = "Place $id", phone = phone,
        website = website, rating = rating, businessStatus = status,
    )

    @Test
    fun `mergeUnique dedupes by place id and keeps first occurrence`() {
        val first = listOf(place("a"), place("b"))
        val second = listOf(place("b").copy(name = "Duplicate B"), place("c"))
        val merged = PlaceLogic.mergeUnique(first, second)
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
        assertEquals("Place b", merged[1].name)
    }

    @Test
    fun `mergeUnique drops places without an id`() {
        val merged = PlaceLogic.mergeUnique(emptyList(), listOf(place(""), place("x")))
        assertEquals(listOf("x"), merged.map { it.id })
    }

    @Test
    fun `filters combine phone website rating and status`() {
        val places = listOf(
            place("1", phone = "0100", website = "https://a.example", rating = 4.5),
            place("2", phone = "0100", rating = 4.9),
            place("3", phone = "0100", website = "https://c.example", rating = 3.0),
            place("4", phone = "0100", website = "https://d.example", rating = 4.8, status = "CLOSED_PERMANENTLY"),
        )
        val filtered = PlaceLogic.applyFilters(
            places,
            PlaceFilters(minRating = 4.0, phoneOnly = true, websiteOnly = true, operationalOnly = true),
        )
        assertEquals(listOf("1"), filtered.map { it.id })
    }

    @Test
    fun `parseLimit clamps to the 500 result maximum`() {
        assertEquals(500, PlaceLogic.parseLimit("999"))
        assertEquals(100, PlaceLogic.parseLimit("100"))
        assertEquals(1, PlaceLogic.parseLimit("0"))
        assertEquals(500, PlaceLogic.parseLimit("abc"))
        assertEquals(500, PlaceLogic.parseLimit(""))
    }

    @Test
    fun `mergeUnique dedupes same name at same spot from osm node and way`() {
        val node = place("osm:node/1").copy(name = "محل الخيوط", lat = 41.01001, lng = 28.97001)
        val way = place("osm:way/2").copy(name = "محل الخيوط", lat = 41.01002, lng = 28.97002)
        val other = place("osm:node/3").copy(name = "محل آخر", lat = 41.01001, lng = 28.97001)
        val merged = PlaceLogic.mergeUnique(emptyList(), listOf(node, way, other))
        assertEquals(listOf("osm:node/1", "osm:node/3"), merged.map { it.id })
    }

    @Test
    fun `parseMinRating accepts arabic decimal comma and rejects junk`() {
        assertEquals(4.5, PlaceLogic.parseMinRating("4,5")!!, 0.0)
        assertEquals(4.0, PlaceLogic.parseMinRating(" 4 ")!!, 0.0)
        assertNull(PlaceLogic.parseMinRating(""))
        assertNull(PlaceLogic.parseMinRating("9"))
        assertNull(PlaceLogic.parseMinRating("high"))
    }
}
