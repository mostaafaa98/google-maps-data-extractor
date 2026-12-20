package com.bright.maps.extractor.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bright.maps.extractor.export.ExportFormat
import com.bright.maps.extractor.export.Exporter
import com.bright.maps.extractor.model.PlaceResult
import com.bright.maps.extractor.model.RunState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtractorScreen(viewModel: ExtractorViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showSettings by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var pendingFormat by remember { mutableStateOf<ExportFormat?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val format = pendingFormat
        pendingFormat = null
        if (uri != null && format != null) {
            val rows = state.filteredResults
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) { Exporter.export(context, uri, format, rows) }
                }.onSuccess {
                    viewModel.showStatus("تم تصدير ${rows.size} نتيجة بصيغة ${format.extension.uppercase()} ✅")
                }.onFailure { error ->
                    viewModel.showStatus("فشل التصدير: ${error.message ?: "خطأ غير معروف"}")
                }
            }
        }
    }

    fun launchExport(format: ExportFormat) {
        if (state.filteredResults.isEmpty()) {
            viewModel.showStatus("لا توجد نتائج للتصدير بعد")
            return
        }
        pendingFormat = format
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        exportLauncher.launch("maps_results_$stamp.${format.extension}")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("مستخرج بيانات الخرائط") },
                actions = {
                    IconButton(onClick = { showHistory = true }) {
                        Icon(Icons.Filled.History, contentDescription = "سجل البحث")
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = "الإعدادات")
                    }
                },
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(horizontal = 16.dp)
                .fillMaxSize()
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                label = { Text("كلمة البحث (مثال: محلات خيوط)") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.location,
                onValueChange = viewModel::onLocationChange,
                label = { Text("الدولة / المدينة / المنطقة") },
                leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.limitText,
                    onValueChange = viewModel::onLimitChange,
                    label = { Text("العدد (حتى 500)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    selected = state.languageCode == "ar",
                    onClick = { viewModel.onLanguageChange("ar") },
                    label = { Text("نتائج عربي") },
                )
                FilterChip(
                    selected = state.languageCode == "en",
                    onClick = { viewModel.onLanguageChange("en") },
                    label = { Text("English") },
                )
            }
            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = viewModel::start,
                    enabled = !state.isBusy,
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("بدء الاستخراج")
                }
                if (state.runState == RunState.RUNNING) {
                    OutlinedButton(onClick = viewModel::pause) {
                        Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("إيقاف مؤقت")
                    }
                }
                if (state.runState == RunState.PAUSED) {
                    OutlinedButton(onClick = viewModel::resume) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("استكمال")
                    }
                }
                if (state.isBusy) {
                    OutlinedButton(onClick = viewModel::stop) {
                        Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("إيقاف")
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                state.status,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.runState == RunState.ERROR) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = {
                    if (state.target == 0) 0f
                    else (state.results.size.toFloat() / state.target).coerceIn(0f, 1f)
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "النتائج: ${state.filteredResults.size}/${state.results.size}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { launchExport(ExportFormat.CSV) }) { Text("CSV") }
                OutlinedButton(onClick = { launchExport(ExportFormat.XLSX) }) { Text("Excel") }
                IconButton(onClick = viewModel::clear) {
                    Icon(Icons.Filled.Clear, contentDescription = "مسح النتائج")
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = state.phoneOnly,
                    onClick = { viewModel.onPhoneOnlyChange(!state.phoneOnly) },
                    label = { Text("به هاتف") },
                )
                FilterChip(
                    selected = state.websiteOnly,
                    onClick = { viewModel.onWebsiteOnlyChange(!state.websiteOnly) },
                    label = { Text("به موقع") },
                )
                FilterChip(
                    selected = state.operationalOnly,
                    onClick = { viewModel.onOperationalOnlyChange(!state.operationalOnly) },
                    label = { Text("مفتوح فقط") },
                )
            }

            if (!state.useGooglePlaces) {
                Text(
                    "البيانات © OpenStreetMap contributors",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (state.results.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "اكتب كلمة البحث والمكان ثم اضغط «بدء الاستخراج»\nيشتغل مباشرة بدون أي مفتاح — البيانات © OpenStreetMap contributors",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.filteredResults, key = { it.id }) { place ->
                        PlaceCard(place)
                    }
                }
            }
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("الإعدادات") },
            text = {
                Column {
                    Text("مصدر البيانات", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !state.useGooglePlaces,
                            onClick = { viewModel.onUseGooglePlacesChange(false) },
                            label = { Text("مجاني — OpenStreetMap") },
                        )
                        FilterChip(
                            selected = state.useGooglePlaces,
                            onClick = { viewModel.onUseGooglePlacesChange(true) },
                            label = { Text("Google Places (اختياري)") },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (!state.useGooglePlaces) {
                        Text(
                            "يشتغل مباشرة بدون أي مفتاح أو تسجيل. البيانات © OpenStreetMap contributors.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        OutlinedTextField(
                            value = state.apiKey,
                            onValueChange = viewModel::onApiKeyChange,
                            label = { Text("Google Places API Key (اختياري)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "اختياري تمامًا: لو عندك مفتاح Google Places وحابب تستخدمه. " +
                                "يُحفظ على الهاتف فقط. بدون مفتاح، استخدم المصدر المجاني.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.saveApiKey(); showSettings = false }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showSettings = false }) { Text("إلغاء") }
            },
        )
    }

    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            title = { Text("سجل البحث") },
            text = {
                if (state.history.isEmpty()) {
                    Text("لا يوجد سجل بعد")
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(state.history) { entry ->
                            Card(
                                onClick = {
                                    viewModel.applyHistory(entry)
                                    showHistory = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    Text("${entry.query} — ${entry.location}")
                                    Text(
                                        "${entry.count} نتيجة • ${entry.date}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (state.history.isNotEmpty()) {
                    TextButton(onClick = viewModel::clearHistory) { Text("مسح السجل") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showHistory = false }) { Text("إغلاق") }
            },
        )
    }
}

@Composable
private fun PlaceCard(place: PlaceResult) {
    val context = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(place.name.ifBlank { "(بدون اسم)" }, style = MaterialTheme.typography.titleMedium)
            if (place.category.isNotBlank()) {
                Text(place.category, style = MaterialTheme.typography.bodySmall)
            }
            if (place.address.isNotBlank()) {
                Text(place.address, style = MaterialTheme.typography.bodyMedium)
            }
            if (place.openingHours.isNotBlank()) {
                Text("🕘 ${place.openingHours}", style = MaterialTheme.typography.bodySmall)
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (place.businessStatus.isNotBlank() && place.businessStatus != "OPERATIONAL") {
                    Text(
                        place.businessStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val phone = place.internationalPhone.ifBlank { place.phone }
                if (phone.isNotBlank()) {
                    TextButton(onClick = { openUri(context, "tel:$phone") }) {
                        Icon(Icons.Filled.Phone, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(phone)
                    }
                }
                if (place.website.isNotBlank()) {
                    TextButton(onClick = { openUri(context, place.website) }) {
                        Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("الموقع")
                    }
                }
                val mapsTarget = place.mapsUrl.ifBlank {
                    if (place.lat != null && place.lng != null)
                        "geo:${place.lat},${place.lng}?q=${place.lat},${place.lng}(${Uri.encode(place.name)})"
                    else ""
                }
                if (mapsTarget.isNotBlank()) {
                    TextButton(onClick = { openUri(context, mapsTarget) }) {
                        Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("خرائط")
                    }
                }
            }
        }
    }
}

private fun openUri(context: Context, uri: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
    }
}
