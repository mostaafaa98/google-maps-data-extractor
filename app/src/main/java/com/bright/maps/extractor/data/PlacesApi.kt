package com.bright.maps.extractor.data

import com.bright.maps.extractor.domain.PlaceLogic
import com.bright.maps.extractor.model.PlaceResult
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A user-readable failure from the Places API. */
class PlacesException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** One page of Text Search results. */
data class PlacesPage(val places: List<PlaceResult>, val nextPageToken: String?)

/**
 * Google Places API (New) — Text Search client.
 * Docs: https://developers.google.com/maps/documentation/places/web-service/text-search
 *
 * The API returns at most 20 places per page and 60 across all pages
 * for a single query; pagination uses `nextPageToken`.
 */
class PlacesApi(
    private val client: OkHttpClient = defaultClient(),
) {
    /**
     * Fetch one page. Blocking — call from a background dispatcher.
     * @throws PlacesException with an Arabic, user-readable message on any failure.
     */
    fun searchPage(
        apiKey: String,
        textQuery: String,
        pageToken: String? = null,
        languageCode: String = "ar",
    ): PlacesPage {
        val body = JSONObject()
            .put("textQuery", textQuery)
            .put("maxResultCount", PlaceLogic.PAGE_SIZE)
            .put("languageCode", languageCode)
        if (!pageToken.isNullOrBlank()) body.put("pageToken", pageToken)

        val request = Request.Builder()
            .url(ENDPOINT)
            .header("Content-Type", "application/json")
            .header("X-Goog-Api-Key", apiKey.trim())
            .header("X-Goog-FieldMask", FIELD_MASK)
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val raw: String
        val code: Int
        try {
            client.newCall(request).execute().use { response ->
                code = response.code
                raw = response.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw PlacesException("تعذر الاتصال بالإنترنت — تحقق من الاتصال وحاول مرة أخرى", e)
        }

        if (code !in 200..299) throw PlacesException(errorMessage(code, raw))
        return try {
            PlacesParser.parsePage(raw)
        } catch (e: Exception) {
            throw PlacesException("وصل رد غير متوقع من Google — حاول مرة أخرى", e)
        }
    }

    companion object {
        private const val ENDPOINT = "https://places.googleapis.com/v1/places:searchText"
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()

        // Only request fields the app displays/exports (controls billing tier).
        private const val FIELD_MASK =
            "places.id,places.displayName,places.types,places.primaryTypeDisplayName," +
                "places.formattedAddress,places.nationalPhoneNumber,places.internationalPhoneNumber," +
                "places.websiteUri,places.rating,places.userRatingCount,places.googleMapsUri," +
                "places.location,places.businessStatus,nextPageToken"

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()

        /** Map an HTTP error to a clear Arabic message, keeping Google's detail. */
        internal fun errorMessage(code: Int, rawBody: String): String {
            val detail = runCatching {
                JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
            }.getOrDefault("")
            val hint = when (code) {
                400 -> "طلب غير صالح — راجع كلمة البحث والمكان"
                401, 403 -> "مفتاح API غير صالح أو Places API (New) غير مفعّلة أو الفوترة غير مفعّلة في Google Cloud"
                429 -> "تم تجاوز حد الاستخدام (Quota) — انتظر قليلًا أو راجع حدود المشروع في Google Cloud"
                in 500..599 -> "خطأ مؤقت من خوادم Google — حاول مرة أخرى بعد قليل"
                else -> "فشل الطلب (HTTP $code)"
            }
            return if (detail.isBlank()) hint else "$hint\n($detail)"
        }
    }
}

/** Pure JSON → model parsing, separated for unit tests. */
object PlacesParser {

    fun parsePage(rawJson: String): PlacesPage {
        val json = JSONObject(rawJson)
        val array = json.optJSONArray("places") ?: JSONArray()
        val places = ArrayList<PlaceResult>(array.length())
        for (i in 0 until array.length()) {
            val p = array.optJSONObject(i) ?: continue
            val id = p.optString("id")
            if (id.isBlank()) continue
            val location = p.optJSONObject("location")
            places += PlaceResult(
                id = id,
                name = p.optJSONObject("displayName")?.optString("text").orEmpty(),
                category = p.optJSONObject("primaryTypeDisplayName")?.optString("text")
                    ?.takeIf { it.isNotBlank() }
                    ?: p.optJSONArray("types")?.optString(0).orEmpty(),
                phone = p.optString("nationalPhoneNumber"),
                internationalPhone = p.optString("internationalPhoneNumber"),
                address = p.optString("formattedAddress"),
                website = p.optString("websiteUri"),
                rating = if (p.has("rating")) p.optDouble("rating") else null,
                reviews = if (p.has("userRatingCount")) p.optInt("userRatingCount") else null,
                mapsUrl = p.optString("googleMapsUri"),
                lat = location?.let { if (it.has("latitude")) it.optDouble("latitude") else null },
                lng = location?.let { if (it.has("longitude")) it.optDouble("longitude") else null },
                businessStatus = p.optString("businessStatus"),
                source = "Google Places",
            )
        }
        return PlacesPage(
            places = places,
            nextPageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() },
        )
    }
}
