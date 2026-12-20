package com.bright.maps.extractor

import com.bright.maps.extractor.data.BoundingBox
import com.bright.maps.extractor.data.OsmParser
import com.bright.maps.extractor.data.OsmQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsmTest {

    @Test
    fun `arabic yarn keyword maps to sewing and fabric shop tags`() {
        val selectors = OsmQuery.categorySelectors("محلات خيوط")
        assertTrue(selectors["shop"]!!.contains("fabric"))
        assertTrue(selectors["shop"]!!.contains("sewing"))
    }

    @Test
    fun `overpass query contains bbox tag selectors and limit`() {
        val query = OsmQuery.buildOverpassQuery(
            "محلات خيوط",
            BoundingBox(south = 36.0, north = 42.0, west = 26.0, east = 45.0),
            limit = 100,
        )
        assertTrue(query.contains("[out:json]"))
        assertTrue(query.contains("(36.0,26.0,42.0,45.0)"))
        assertTrue(query.contains("\"shop\"~\"^("))
        assertTrue(query.contains("fabric"))
        assertTrue(query.contains("out center tags 100;"))
        // Generic word "محلات" must not become a name search.
        assertTrue(!query.contains("\"name\"~\"محلات\""))
    }

    @Test
    fun `unknown keyword falls back to name search`() {
        val query = OsmQuery.buildOverpassQuery(
            "Bright",
            BoundingBox(30.0, 31.0, 31.0, 32.0),
            limit = 50,
        )
        assertTrue(query.contains("\"name\"~\"Bright\",i"))
    }

    @Test
    fun `parseBoundingBox reads nominatim order`() {
        val json = """[{"boundingbox":["35.8","42.1","25.6","44.8"],"display_name":"Türkiye"}]"""
        val box = OsmParser.parseBoundingBox(json)!!
        assertEquals(35.8, box.south, 0.0)
        assertEquals(42.1, box.north, 0.0)
        assertEquals(25.6, box.west, 0.0)
        assertEquals(44.8, box.east, 0.0)
        assertNull(OsmParser.parseBoundingBox("[]"))
    }

    @Test
    fun `parseOverpass maps tags to place result without fake rating`() {
        val json = """
        {"elements":[
          {"type":"node","id":123,"lat":41.01,"lon":28.97,"tags":{
            "name":"Iplikci","name:ar":"محل الخيوط","shop":"fabric",
            "phone":"+90 212 000 0000","website":"https://example.com",
            "opening_hours":"Mo-Sa 09:00-19:00",
            "addr:street":"Main St","addr:housenumber":"5","addr:city":"Istanbul"}},
          {"type":"way","id":456,"center":{"lat":41.02,"lon":28.98},"tags":{
            "name":"No Phone Shop","shop":"sewing"}},
          {"type":"node","id":789,"lat":41.0,"lon":28.9,"tags":{"shop":"fabric"}}
        ]}
        """.trimIndent()
        val places = OsmParser.parseOverpass(json, "ar")
        assertEquals(2, places.size) // unnamed POI dropped
        val first = places[0]
        assertEquals("osm:node/123", first.id)
        assertEquals("محل الخيوط", first.name)
        assertEquals("Fabric", first.category)
        assertEquals("+90 212 000 0000", first.phone)
        assertEquals("https://example.com", first.website)
        assertEquals("Mo-Sa 09:00-19:00", first.openingHours)
        assertEquals("Main St 5, Istanbul", first.address)
        assertEquals("https://www.openstreetmap.org/node/123", first.mapsUrl)
        assertNull(first.rating)
        assertNull(first.reviews)
        assertEquals("© OpenStreetMap contributors", first.source)
        assertEquals(41.02, places[1].lat!!, 0.0) // way center
    }

    @Test
    fun `parseNominatim maps extratags and address`() {
        val json = """
        [{"place_id":1,"osm_type":"node","osm_id":99,"lat":"30.05","lon":"31.25",
          "display_name":"محل النور, شارع التحرير, القاهرة, مصر","type":"fabric",
          "namedetails":{"name":"محل النور"},
          "extratags":{"phone":"+20 100 000 0000","website":"https://example.eg",
                       "opening_hours":"09:00-22:00"}}]
        """.trimIndent()
        val places = OsmParser.parseNominatim(json, "ar")
        assertEquals(1, places.size)
        assertEquals("osm:node/99", places[0].id)
        assertEquals("محل النور", places[0].name)
        assertEquals("+20 100 000 0000", places[0].phone)
        assertEquals("© OpenStreetMap contributors", places[0].source)
        assertNull(places[0].rating)
    }
}
