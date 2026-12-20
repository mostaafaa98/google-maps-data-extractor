package com.bright.maps.extractor

import com.bright.maps.extractor.data.PlacesApi
import com.bright.maps.extractor.data.PlacesParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacesParserTest {

    @Test
    fun `parses a full text search page`() {
        val page = PlacesParser.parsePage(
            """
            {
              "places": [
                {
                  "id": "ChIJabc",
                  "displayName": {"text": "Bright Threads", "languageCode": "en"},
                  "primaryTypeDisplayName": {"text": "Fabric store"},
                  "types": ["store", "point_of_interest"],
                  "formattedAddress": "Cairo, Egypt",
                  "nationalPhoneNumber": "0100 123 4567",
                  "internationalPhoneNumber": "+20 100 123 4567",
                  "websiteUri": "https://example.com",
                  "rating": 4.6,
                  "userRatingCount": 512,
                  "googleMapsUri": "https://maps.google.com/?cid=9",
                  "location": {"latitude": 30.01, "longitude": 31.02},
                  "businessStatus": "OPERATIONAL"
                },
                {"displayName": {"text": "No ID — skipped"}}
              ],
              "nextPageToken": "TOKEN123"
            }
            """.trimIndent()
        )
        assertEquals(1, page.places.size)
        assertEquals("TOKEN123", page.nextPageToken)
        val place = page.places.single()
        assertEquals("ChIJabc", place.id)
        assertEquals("Bright Threads", place.name)
        assertEquals("Fabric store", place.category)
        assertEquals("+20 100 123 4567", place.internationalPhone)
        assertEquals(4.6, place.rating!!, 0.0)
        assertEquals(512, place.reviews)
        assertEquals(30.01, place.lat!!, 0.0)
    }

    @Test
    fun `empty response yields empty page without token`() {
        val page = PlacesParser.parsePage("{}")
        assertTrue(page.places.isEmpty())
        assertNull(page.nextPageToken)
    }

    @Test
    fun `missing optional fields stay empty or null`() {
        val page = PlacesParser.parsePage(
            """{"places":[{"id":"x","displayName":{"text":"Only Name"}}]}"""
        )
        val place = page.places.single()
        assertEquals("", place.phone)
        assertNull(place.rating)
        assertNull(place.lat)
    }

    @Test
    fun `error messages explain quota and key problems in arabic`() {
        val quota = PlacesApi.errorMessage(429, """{"error":{"message":"Quota exceeded"}}""")
        assertTrue(quota.contains("Quota"))
        val key = PlacesApi.errorMessage(403, """{"error":{"message":"API key not valid"}}""")
        assertTrue(key.contains("مفتاح API"))
        assertTrue(key.contains("API key not valid"))
    }
}
