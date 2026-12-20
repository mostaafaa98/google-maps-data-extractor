package com.bright.maps.extractor.data

import com.bright.maps.extractor.model.PlaceResult
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** A user-readable failure from the OpenStreetMap services. */
class OsmException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Geographic bounding box: south, north, west, east (degrees). */
data class BoundingBox(val south: Double, val north: Double, val west: Double, val east: Double) {
    fun toOverpass(): String = "$south,$west,$north,$east"
}

/**
 * Free, key-less business search on OpenStreetMap data:
 *
 *  1. The area text ("تركيا", "القاهرة"…) is geocoded with Nominatim
 *     to a bounding box.
 *  2. POIs inside that box are fetched from the Overpass API, matching
 *     the keyword against OSM tags (shop/amenity/craft/…) and names.
 *     Common Arabic/English business words are mapped to OSM tag values
 *     (e.g. "خيوط" → shop=fabric/sewing/…), so Arabic keywords work even
 *     though OSM tags are English.
 *  3. If that yields nothing, a direct Nominatim search for
 *     "keyword area" is used as a fallback.
 *
 * Usage policies respected: identifying User-Agent, Nominatim calls
 * rate-limited to 1/second, results attributed to
 * "© OpenStreetMap contributors" in the UI and exports.
 * https://operations.osmfoundation.org/policies/nominatim/
 */
class OsmApi(
    private val client: OkHttpClient = defaultClient(),
) {
    /**
     * Search businesses matching [keyword] inside [area].
     * Blocking — call from a background dispatcher.
     * @throws OsmException with an Arabic, user-readable message.
     */
    fun search(keyword: String, area: String, limit: Int, languageCode: String = "ar"): List<PlaceResult> {
        val box = geocodeArea(area, languageCode)
        if (box != null) {
            val query = OsmQuery.buildOverpassQuery(keyword, box, limit)
            val places = runOverpass(query, languageCode)
            if (places.isNotEmpty()) return places.take(limit)
        }
        // Fallback: direct Nominatim free-text search.
        return nominatimSearch("$keyword $area", limit, languageCode)
    }

    // ---- Nominatim --------------------------------------------------------

    private fun geocodeArea(area: String, languageCode: String): BoundingBox? {
        val url = "$NOMINATIM/search?q=${enc(area)}&format=jsonv2&limit=1" +
            "&accept-language=${acceptLanguage(languageCode)}"
        val raw = get(url)
        return OsmParser.parseBoundingBox(raw)
    }

    private fun nominatimSearch(text: String, limit: Int, languageCode: String): List<PlaceResult> {
        val capped = limit.coerceIn(1, 50) // Nominatim hard limit per request
        val url = "$NOMINATIM/search?q=${enc(text)}&format=jsonv2&limit=$capped" +
            "&addressdetails=1&extratags=1&namedetails=1" +
            "&accept-language=${acceptLanguage(languageCode)}"
        return OsmParser.parseNominatim(get(url), languageCode)
    }

    private fun get(url: String): String {
        throttleNominatim()
        val request = Request.Builder().url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        return execute(request, "Nominatim")
    }

    // ---- Overpass ---------------------------------------------------------

    private fun runOverpass(query: String, languageCode: String): List<PlaceResult> {
        var lastError: OsmException? = null
        for (endpoint in OVERPASS_ENDPOINTS) {
            try {
                val request = Request.Builder().url(endpoint)
                    .header("User-Agent", USER_AGENT)
                    .post(FormBody.Builder().add("data", query).build())
                    .build()
                return OsmParser.parseOverpass(execute(request, "Overpass"), languageCode)
            } catch (e: OsmException) {
                lastError = e // try the mirror endpoint
            }
        }
        throw lastError ?: OsmException("تعذر الاتصال بخدمة OpenStreetMap — حاول مرة أخرى")
    }

    private fun execute(request: Request, service: String): String {
        val code: Int
        val raw: String
        try {
            client.newCall(request).execute().use { response ->
                code = response.code
                raw = response.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw OsmException("تعذر الاتصال بالإنترنت — تحقق من الاتصال وحاول مرة أخرى", e)
        }
        if (code !in 200..299) {
            val hint = when (code) {
                429 -> "خدمة $service مشغولة الآن (حد الاستخدام) — انتظر دقيقة وحاول مرة أخرى"
                504, 503 -> "خدمة $service بطيئة الآن — جرّب منطقة أصغر (مدينة بدل دولة) أو حاول لاحقًا"
                else -> "فشل الطلب من $service (HTTP $code)"
            }
            throw OsmException(hint)
        }
        return raw
    }

    companion object {
        private const val NOMINATIM = "https://nominatim.openstreetmap.org"
        private val OVERPASS_ENDPOINTS = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
        )

        // Identifies the app to OSM services, as their policies require.
        const val USER_AGENT = "BrightMapsExtractor/1.1 (Android; info@Bright-Eg.com)"
        const val ATTRIBUTION = "© OpenStreetMap contributors"

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS) // Overpass can be slow on big areas
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()

        private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
        private fun acceptLanguage(code: String): String =
            if (code == "en") "en,ar" else "ar,en"

        // Nominatim policy: at most 1 request per second.
        private var lastNominatimAt = 0L

        @Synchronized
        private fun throttleNominatim() {
            val wait = lastNominatimAt + 1_100L - System.currentTimeMillis()
            if (wait > 0) Thread.sleep(wait)
            lastNominatimAt = System.currentTimeMillis()
        }
    }
}

/** Builds Overpass QL queries; pure and unit-testable. */
object OsmQuery {

    /**
     * Arabic/English business words → OSM tag selectors.
     * Each entry: keyword fragments to look for in the user's text,
     * mapped to (tag key → regex of tag values).
     */
    private val CATEGORY_MAP: List<Pair<List<String>, Map<String, String>>> = listOf(
        // Yarn / sewing / textiles — Bright's own market first.
        listOf("خيوط", "غزل", "صوف", "كروشيه", "تريكو", "تطريز", "yarn", "wool", "knitting", "crochet", "embroidery") to
            mapOf("shop" to "fabric|sewing|haberdashery|wool|yarn|craft", "craft" to "tailor|sewing"),
        listOf("أقمشة", "اقمشة", "قماش", "نسيج", "fabric", "textile") to
            mapOf("shop" to "fabric|clothes|sewing", "craft" to "tailor"),
        listOf("خياطة", "خياط", "مستلزمات خياطة", "sewing", "tailor", "haberdashery") to
            mapOf("shop" to "sewing|haberdashery|fabric", "craft" to "tailor|sewing"),
        listOf("ملابس", "أزياء", "ازياء", "clothes", "fashion", "clothing") to
            mapOf("shop" to "clothes|fashion|boutique"),
        listOf("أحذية", "احذية", "shoes") to mapOf("shop" to "shoes"),
        listOf("مطعم", "مطاعم", "restaurant") to mapOf("amenity" to "restaurant|fast_food"),
        listOf("كافيه", "قهوة", "مقهى", "cafe", "coffee") to mapOf("amenity" to "cafe"),
        listOf("صيدلية", "صيدليات", "pharmacy") to mapOf("amenity" to "pharmacy"),
        listOf("فندق", "فنادق", "hotel") to mapOf("tourism" to "hotel|hostel|guest_house"),
        listOf("سوبر ماركت", "سوبرماركت", "بقالة", "supermarket", "grocery") to
            mapOf("shop" to "supermarket|convenience|grocery"),
        listOf("ذهب", "مجوهرات", "jewelry", "jewellery") to mapOf("shop" to "jewelry"),
        listOf("عطور", "عطر", "مستحضرات تجميل", "perfume", "cosmetics") to
            mapOf("shop" to "perfumery|cosmetics|beauty"),
        listOf("أثاث", "اثاث", "مفروشات", "furniture") to mapOf("shop" to "furniture|interior_decoration"),
        listOf("مكتبة", "كتب", "قرطاسية", "book", "stationery") to mapOf("shop" to "books|stationery"),
        listOf("لعب", "ألعاب", "العاب", "toys") to mapOf("shop" to "toys"),
        listOf("رياضة", "رياضي", "sports") to mapOf("shop" to "sports", "leisure" to "fitness_centre"),
        listOf("جيم", "نادي رياضي", "gym", "fitness") to mapOf("leisure" to "fitness_centre|sports_centre"),
        listOf("إلكترونيات", "الكترونيات", "electronics") to mapOf("shop" to "electronics|computer"),
        listOf("موبايل", "هواتف", "محمول", "mobile", "phone shop") to mapOf("shop" to "mobile_phone"),
        listOf("سيارات", "معرض سيارات", "cars", "car dealer") to mapOf("shop" to "car"),
        listOf("قطع غيار", "auto parts") to mapOf("shop" to "car_parts"),
        listOf("بنك", "بنوك", "bank") to mapOf("amenity" to "bank"),
        listOf("مستشفى", "hospital") to mapOf("amenity" to "hospital|clinic"),
        listOf("عيادة", "طبيب", "دكتور", "clinic", "doctor") to mapOf("amenity" to "clinic|doctors|dentist"),
        listOf("مدرسة", "مدارس", "school") to mapOf("amenity" to "school"),
        listOf("جامعة", "university") to mapOf("amenity" to "university|college"),
        listOf("مخبز", "مخابز", "فرن", "bakery") to mapOf("shop" to "bakery|pastry"),
        listOf("حلويات", "sweets", "confectionery") to mapOf("shop" to "confectionery|chocolate|pastry"),
        listOf("حلاق", "كوافير", "barber", "hairdresser") to mapOf("shop" to "hairdresser|beauty"),
        listOf("أدوات", "عدد", "hardware", "tools") to mapOf("shop" to "hardware|doityourself|trade"),
        listOf("دهانات", "بويات", "paint") to mapOf("shop" to "paint|doityourself"),
        listOf("سباكة", "أدوات صحية", "plumber") to mapOf("craft" to "plumber", "shop" to "bathroom_furnishing"),
        listOf("كهرباء", "أدوات كهربائية", "electrician", "electrical") to
            mapOf("craft" to "electrician", "shop" to "electrical|lighting"),
        listOf("زهور", "ورد", "flowers", "florist") to mapOf("shop" to "florist"),
        listOf("هدايا", "gifts") to mapOf("shop" to "gift"),
        listOf("نظارات", "بصريات", "optician", "glasses") to mapOf("shop" to "optician"),
        listOf("ساعات", "watches") to mapOf("shop" to "watches|jewelry"),
        listOf("شنط", "حقائب", "bags") to mapOf("shop" to "bag|leather"),
        listOf("جلد", "جلود", "leather") to mapOf("shop" to "leather|bag|shoes"),
        listOf("ستائر", "curtains") to mapOf("shop" to "curtain|fabric|interior_decoration"),
        listOf("سجاد", "carpet", "rugs") to mapOf("shop" to "carpet|flooring"),
        listOf("مجوهرات", "اكسسوارات", "إكسسوارات", "accessories") to mapOf("shop" to "jewelry|fashion_accessories"),
        listOf("شركة", "شركات", "مكتب", "مكاتب", "company", "office") to mapOf("office" to "."),
        listOf("مصنع", "مصانع", "factory", "industrial") to mapOf("man_made" to "works", "industrial" to "."),
        listOf("مسجد", "جامع", "mosque") to mapOf("amenity" to "place_of_worship"),
        listOf("سينما", "cinema") to mapOf("amenity" to "cinema"),
        listOf("محطة بنزين", "بنزينة", "وقود", "fuel", "gas station") to mapOf("amenity" to "fuel"),
    )

    private val GENERIC_WORDS = setOf(
        "محلات", "محل", "متاجر", "متجر", "شركات", "مصانع", "معارض", "مراكز",
        "shops", "shop", "stores", "store", "companies", "in", "في",
    )

    /** Tag selectors matching [keyword], or empty when unmapped. */
    fun categorySelectors(keyword: String): Map<String, String> {
        val text = keyword.lowercase()
        val merged = LinkedHashMap<String, MutableSet<String>>()
        for ((fragments, selectors) in CATEGORY_MAP) {
            if (fragments.any { text.contains(it.lowercase()) }) {
                for ((key, values) in selectors) {
                    merged.getOrPut(key) { mutableSetOf() }.addAll(values.split("|"))
                }
            }
        }
        return merged.mapValues { (_, values) -> values.joinToString("|") }
    }

    /** Meaningful name tokens from [keyword] (generic words removed). */
    fun nameTokens(keyword: String): List<String> =
        keyword.split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.length >= 3 && it.lowercase() !in GENERIC_WORDS }

    fun buildOverpassQuery(keyword: String, box: BoundingBox, limit: Int): String {
        val bbox = box.toOverpass()
        val selectors = categorySelectors(keyword)
        val statements = StringBuilder()
        for ((key, values) in selectors) {
            statements.append("  nwr[\"$key\"~\"^($values)$\"]($bbox);\n")
        }
        for (token in nameTokens(keyword)) {
            val escaped = escapeRegex(token)
            statements.append("  nwr[\"name\"~\"$escaped\",i]($bbox);\n")
            statements.append("  nwr[\"brand\"~\"$escaped\",i]($bbox);\n")
        }
        if (statements.isEmpty()) {
            // Unknown keyword: search names for the whole phrase.
            statements.append("  nwr[\"name\"~\"${escapeRegex(keyword.trim())}\",i]($bbox);\n")
        }
        val capped = limit.coerceIn(1, 500)
        return "[out:json][timeout:60];\n(\n$statements);\nout center tags $capped;"
    }

    internal fun escapeRegex(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace(Regex("([.+*?()|\\[\\]{}^$])"), "\\\\$1")
}

/** Pure JSON → model parsing for OSM responses, separated for unit tests. */
object OsmParser {

    fun parseBoundingBox(rawJson: String): BoundingBox? {
        val array = JSONArray(rawJson)
        if (array.length() == 0) return null
        val box = array.getJSONObject(0).optJSONArray("boundingbox") ?: return null
        if (box.length() < 4) return null
        // Nominatim order: [south, north, west, east] as strings.
        return BoundingBox(
            south = box.optString(0).toDoubleOrNull() ?: return null,
            north = box.optString(1).toDoubleOrNull() ?: return null,
            west = box.optString(2).toDoubleOrNull() ?: return null,
            east = box.optString(3).toDoubleOrNull() ?: return null,
        )
    }

    fun parseOverpass(rawJson: String, languageCode: String = "ar"): List<PlaceResult> {
        val elements = JSONObject(rawJson).optJSONArray("elements") ?: JSONArray()
        val places = ArrayList<PlaceResult>(elements.length())
        for (i in 0 until elements.length()) {
            val element = elements.optJSONObject(i) ?: continue
            val type = element.optString("type")
            val osmId = element.optLong("id", -1L)
            if (type.isBlank() || osmId < 0) continue
            val tags = element.optJSONObject("tags") ?: JSONObject()
            val center = element.optJSONObject("center")
            val lat = if (element.has("lat")) element.optDouble("lat")
                else center?.optDouble("lat")?.takeIf { !it.isNaN() }
            val lng = if (element.has("lon")) element.optDouble("lon")
                else center?.optDouble("lon")?.takeIf { !it.isNaN() }
            val name = localizedName(tags, languageCode)
            if (name.isBlank()) continue // unnamed POIs are useless as leads
            places += PlaceResult(
                id = "osm:$type/$osmId",
                name = name,
                category = categoryOf(tags),
                phone = firstTag(tags, "phone", "contact:phone", "contact:mobile", "mobile"),
                internationalPhone = firstTag(tags, "contact:phone", "phone"),
                address = addressOf(tags),
                website = firstTag(tags, "website", "contact:website", "url"),
                rating = null, // OSM has no ratings — never invent them
                reviews = null,
                mapsUrl = "https://www.openstreetmap.org/$type/$osmId",
                lat = lat?.takeIf { !it.isNaN() },
                lng = lng?.takeIf { !it.isNaN() },
                businessStatus = "",
                openingHours = firstTag(tags, "opening_hours"),
                source = OsmApi.ATTRIBUTION,
            )
        }
        return places
    }

    fun parseNominatim(rawJson: String, languageCode: String = "ar"): List<PlaceResult> {
        val array = JSONArray(rawJson)
        val places = ArrayList<PlaceResult>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val type = item.optString("osm_type")
            val osmId = item.optLong("osm_id", -1L)
            val namedetails = item.optJSONObject("namedetails") ?: JSONObject()
            val extratags = item.optJSONObject("extratags") ?: JSONObject()
            val displayName = item.optString("display_name")
            val name = localizedName(namedetails, languageCode)
                .ifBlank { displayName.substringBefore(",").trim() }
            if (name.isBlank()) continue
            places += PlaceResult(
                id = if (type.isNotBlank() && osmId >= 0) "osm:$type/$osmId"
                    else "osm:place/${item.optLong("place_id", i.toLong())}",
                name = name,
                category = humanize(item.optString("type")),
                phone = firstTag(extratags, "phone", "contact:phone", "contact:mobile"),
                internationalPhone = firstTag(extratags, "contact:phone", "phone"),
                address = displayName,
                website = firstTag(extratags, "website", "contact:website", "url"),
                rating = null,
                reviews = null,
                mapsUrl = if (type.isNotBlank() && osmId >= 0)
                    "https://www.openstreetmap.org/$type/$osmId" else "",
                lat = item.optString("lat").toDoubleOrNull(),
                lng = item.optString("lon").toDoubleOrNull(),
                businessStatus = "",
                openingHours = firstTag(extratags, "opening_hours"),
                source = OsmApi.ATTRIBUTION,
            )
        }
        return places
    }

    private fun localizedName(tags: JSONObject, languageCode: String): String {
        val preferred = if (languageCode == "en") listOf("name:en", "name", "name:ar")
            else listOf("name:ar", "name", "name:en")
        for (key in preferred) {
            val value = tags.optString(key)
            if (value.isNotBlank()) return value
        }
        return firstTag(tags, "brand", "operator")
    }

    private fun categoryOf(tags: JSONObject): String {
        for (key in listOf("shop", "amenity", "craft", "office", "leisure", "tourism", "man_made")) {
            val value = tags.optString(key)
            if (value.isNotBlank() && value != "yes") return humanize(value)
        }
        return ""
    }

    private fun addressOf(tags: JSONObject): String {
        val full = firstTag(tags, "addr:full", "contact:address", "address")
        if (full.isNotBlank()) return full
        val parts = listOf(
            listOf(tags.optString("addr:street"), tags.optString("addr:housenumber"))
                .filter { it.isNotBlank() }.joinToString(" "),
            tags.optString("addr:suburb"),
            tags.optString("addr:district"),
            tags.optString("addr:city"),
            tags.optString("addr:state"),
            tags.optString("addr:postcode"),
            tags.optString("addr:country"),
        ).filter { it.isNotBlank() }
        return parts.joinToString(", ")
    }

    private fun firstTag(tags: JSONObject, vararg keys: String): String {
        for (key in keys) {
            val value = tags.optString(key)
            if (value.isNotBlank()) return value
        }
        return ""
    }

    internal fun humanize(value: String): String =
        value.replace('_', ' ').replaceFirstChar { it.uppercase() }
}
