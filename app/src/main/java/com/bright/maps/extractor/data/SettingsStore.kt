package com.bright.maps.extractor.data

import android.content.Context
import com.bright.maps.extractor.model.SearchHistory
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local-only persistence: the user's own Places API key and search history.
 * Nothing is sent anywhere except the key going to Google with each request.
 */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API_KEY, value.trim()).apply()

    /** false (default) = free OpenStreetMap, no key. true = optional Google Places. */
    var useGooglePlaces: Boolean
        get() = prefs.getBoolean(KEY_USE_GOOGLE, false)
        set(value) = prefs.edit().putBoolean(KEY_USE_GOOGLE, value).apply()

    var languageCode: String
        get() = prefs.getString(KEY_LANGUAGE, "ar") ?: "ar"
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value).apply()

    fun loadHistory(): List<SearchHistory> = runCatching {
        val array = JSONArray(prefs.getString(KEY_HISTORY, "[]") ?: "[]")
        List(array.length()) { i ->
            val o = array.getJSONObject(i)
            SearchHistory(
                query = o.optString("q"),
                location = o.optString("l"),
                count = o.optInt("c"),
                date = o.optString("d"),
            )
        }
    }.getOrDefault(emptyList())

    /** Prepend [entry], keep the newest [MAX_HISTORY], return the new list. */
    fun addHistory(entry: SearchHistory): List<SearchHistory> {
        val updated = (listOf(entry) + loadHistory()).take(MAX_HISTORY)
        val array = JSONArray()
        updated.forEach { h ->
            array.put(
                JSONObject()
                    .put("q", h.query).put("l", h.location)
                    .put("c", h.count).put("d", h.date)
            )
        }
        prefs.edit().putString(KEY_HISTORY, array.toString()).apply()
        return updated
    }

    fun clearHistory() = prefs.edit().remove(KEY_HISTORY).apply()

    private companion object {
        const val PREFS_NAME = "settings"
        const val KEY_API_KEY = "api_key"
        const val KEY_LANGUAGE = "language_code"
        const val KEY_USE_GOOGLE = "use_google_places"
        const val KEY_HISTORY = "history_items"
        const val MAX_HISTORY = 20
    }
}
