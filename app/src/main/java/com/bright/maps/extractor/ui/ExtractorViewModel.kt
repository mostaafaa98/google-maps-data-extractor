package com.bright.maps.extractor.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bright.maps.extractor.data.OsmApi
import com.bright.maps.extractor.data.OsmException
import com.bright.maps.extractor.data.PlacesApi
import com.bright.maps.extractor.data.PlacesException
import com.bright.maps.extractor.data.SettingsStore
import com.bright.maps.extractor.domain.PlaceLogic
import com.bright.maps.extractor.model.PlaceFilters
import com.bright.maps.extractor.model.PlaceResult
import com.bright.maps.extractor.model.RunState
import com.bright.maps.extractor.model.SearchHistory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class UiState(
    val query: String = "",
    val location: String = "",
    val limitText: String = "100",
    val useGooglePlaces: Boolean = false,
    val apiKey: String = "",
    val languageCode: String = "ar",
    val runState: RunState = RunState.IDLE,
    val results: List<PlaceResult> = emptyList(),
    val status: String = "جاهز",
    val history: List<SearchHistory> = emptyList(),
    val minRatingText: String = "",
    val phoneOnly: Boolean = false,
    val websiteOnly: Boolean = false,
    val operationalOnly: Boolean = false,
) {
    val target: Int
        get() = PlaceLogic.parseLimit(limitText).let {
            if (useGooglePlaces) it.coerceAtMost(PlaceLogic.GOOGLE_MAX_RESULTS) else it
        }
    val filters: PlaceFilters
        get() = PlaceFilters(
            minRating = PlaceLogic.parseMinRating(minRatingText),
            phoneOnly = phoneOnly,
            websiteOnly = websiteOnly,
            operationalOnly = operationalOnly,
        )
    val filteredResults: List<PlaceResult> get() = PlaceLogic.applyFilters(results, filters)
    val isBusy: Boolean get() = runState == RunState.RUNNING || runState == RunState.PAUSED
}

class ExtractorViewModel(application: Application) : AndroidViewModel(application) {

    private val settings = SettingsStore(application)
    private val api = PlacesApi()
    private val osmApi = OsmApi()

    private val _state = MutableStateFlow(
        UiState(
            apiKey = settings.apiKey,
            useGooglePlaces = settings.useGooglePlaces,
            languageCode = settings.languageCode,
            history = settings.loadHistory(),
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var job: Job? = null
    private var nextPageToken: String? = null

    // ---- field updates -----------------------------------------------------
    fun onQueryChange(value: String) = _state.update { it.copy(query = value) }
    fun onLocationChange(value: String) = _state.update { it.copy(location = value) }
    fun onLimitChange(value: String) =
        _state.update { it.copy(limitText = value.filter(Char::isDigit).take(3)) }
    fun onApiKeyChange(value: String) = _state.update { it.copy(apiKey = value) }
    fun onMinRatingChange(value: String) = _state.update { it.copy(minRatingText = value) }
    fun onPhoneOnlyChange(value: Boolean) = _state.update { it.copy(phoneOnly = value) }
    fun onWebsiteOnlyChange(value: Boolean) = _state.update { it.copy(websiteOnly = value) }
    fun onOperationalOnlyChange(value: Boolean) = _state.update { it.copy(operationalOnly = value) }

    fun onLanguageChange(code: String) {
        settings.languageCode = code
        _state.update { it.copy(languageCode = code) }
    }

    fun onUseGooglePlacesChange(value: Boolean) {
        settings.useGooglePlaces = value
        _state.update {
            it.copy(
                useGooglePlaces = value,
                status = if (value) "المصدر: Google Places (اختياري — يحتاج مفتاحك)"
                    else "المصدر: OpenStreetMap المجاني — بدون أي مفتاح",
            )
        }
    }

    fun saveApiKey() {
        settings.apiKey = _state.value.apiKey
        _state.update { it.copy(status = "تم حفظ الإعدادات") }
    }

    fun applyHistory(entry: SearchHistory) =
        _state.update { it.copy(query = entry.query, location = entry.location) }

    fun clearHistory() {
        settings.clearHistory()
        _state.update { it.copy(history = emptyList()) }
    }

    fun showStatus(message: String) = _state.update { it.copy(status = message) }

    // ---- extraction --------------------------------------------------------
    fun start() {
        val current = _state.value
        when {
            current.query.isBlank() || current.location.isBlank() ->
                return showStatus("اكتب كلمة البحث والمكان أولاً")
            current.useGooglePlaces && current.apiKey.isBlank() ->
                return showStatus("اخترت Google Places بدون مفتاح — بدّل للمصدر المجاني من الإعدادات (⚙) أو أدخل مفتاحك")
            current.isBusy -> return
        }
        nextPageToken = null
        _state.update {
            it.copy(results = emptyList(), runState = RunState.RUNNING, status = if (current.useGooglePlaces) "جاري الاتصال بـ Google Places…" else "جاري البحث في OpenStreetMap (مجاني)…")
        }
        launchExtraction()
    }

    fun pause() {
        if (_state.value.runState == RunState.RUNNING) {
            _state.update { it.copy(runState = RunState.PAUSED, status = "متوقف مؤقتًا — اضغط استكمال") }
        }
    }

    fun resume() {
        if (_state.value.runState == RunState.PAUSED) {
            _state.update { it.copy(runState = RunState.RUNNING, status = "جاري الاستكمال…") }
            // The extraction loop is still alive and waiting; if it somehow
            // ended (e.g. process restart), start a fresh loop from the token.
            if (job?.isActive != true) launchExtraction()
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.update { it.copy(runState = RunState.FINISHED, status = "تم إيقاف العملية — النتائج الحالية محفوظة للتصدير") }
    }

    fun clear() {
        job?.cancel()
        job = null
        nextPageToken = null
        _state.update { it.copy(results = emptyList(), runState = RunState.IDLE, status = "جاهز") }
    }

    private fun launchExtraction() {
        job?.cancel()
        job = viewModelScope.launch {
            val snapshot = _state.value
            val textQuery = "${snapshot.query.trim()} in ${snapshot.location.trim()}"
            val target = snapshot.target
            try {
                if (!snapshot.useGooglePlaces) {
                    extractFromOsm(snapshot, target)
                    if (isActive) finishRun(target)
                    return@launch
                }
                while (isActive) {
                    // Pause gate: wait at page boundaries until resumed/stopped.
                    while (isActive && _state.value.runState == RunState.PAUSED) delay(250)
                    if (!isActive || _state.value.runState != RunState.RUNNING) break
                    if (_state.value.results.size >= target) break

                    val page = withContext(Dispatchers.IO) {
                        api.searchPage(
                            apiKey = snapshot.apiKey,
                            textQuery = textQuery,
                            pageToken = nextPageToken,
                            languageCode = snapshot.languageCode,
                        )
                    }
                    nextPageToken = page.nextPageToken
                    _state.update { current ->
                        val merged = PlaceLogic.mergeUnique(current.results, page.places).take(target)
                        current.copy(results = merged, status = "تم العثور على ${merged.size} من $target")
                    }
                    if (nextPageToken.isNullOrBlank() || page.places.isEmpty()) break
                    // Google needs a short delay before a page token becomes valid.
                    delay(PAGE_DELAY_MS)
                }
                if (isActive) finishRun(target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OsmException) {
                _state.update { it.copy(runState = RunState.ERROR, status = "خطأ: ${e.message}") }
            } catch (e: PlacesException) {
                _state.update { it.copy(runState = RunState.ERROR, status = "خطأ: ${e.message}") }
            } catch (e: Exception) {
                _state.update {
                    it.copy(runState = RunState.ERROR, status = "خطأ غير متوقع: ${e.message ?: "حاول مرة أخرى"}")
                }
            }
        }
    }

    /** One OSM request, then results are revealed in chunks so pause/stop work. */
    private suspend fun extractFromOsm(snapshot: UiState, target: Int) {
        val found = withContext(Dispatchers.IO) {
            osmApi.search(
                keyword = snapshot.query.trim(),
                area = snapshot.location.trim(),
                limit = target,
                languageCode = snapshot.languageCode,
            )
        }
        val unique = PlaceLogic.mergeUnique(emptyList(), found).take(target)
        var shown = 0
        while (shown < unique.size) {
            while (_state.value.runState == RunState.PAUSED) delay(250)
            if (_state.value.runState != RunState.RUNNING) return
            shown = minOf(shown + PlaceLogic.PAGE_SIZE, unique.size)
            val slice = unique.take(shown)
            _state.update {
                it.copy(results = slice, status = "تم العثور على ${slice.size} من ${unique.size}")
            }
            if (shown < unique.size) delay(150)
        }
        if (unique.isEmpty()) {
            _state.update { it.copy(results = emptyList()) }
        }
    }

    private fun finishRun(target: Int) {
        val current = _state.value
        if (current.runState != RunState.RUNNING && current.runState != RunState.PAUSED) return
        val message = when {
            current.results.size >= target -> "اكتمل الاستخراج ✅ (${current.results.size} نتيجة)"
            current.results.isEmpty() -> "لا توجد نتائج لهذا البحث — جرّب كلمات مختلفة"
            else -> "انتهت النتائج المتاحة لهذا البحث (${current.results.size} نتيجة)"
        }
        val history = settings.addHistory(
            SearchHistory(current.query.trim(), current.location.trim(), current.results.size, now())
        )
        _state.update { it.copy(runState = RunState.FINISHED, status = message, history = history) }
    }

    private fun now(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

    private companion object {
        const val PAGE_DELAY_MS = 1_500L
    }
}
