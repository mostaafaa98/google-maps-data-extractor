package com.bright.maps.extractor.export

import android.content.Context
import android.net.Uri
import com.bright.maps.extractor.model.PlaceResult
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ExportFormat(val extension: String, val mimeType: String) {
    CSV("csv", "text/csv"),
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
}

/**
 * CSV / XLSX export with no third-party spreadsheet library.
 * The string/zip builders are pure functions so they can be unit-tested.
 */
object Exporter {

    val HEADERS = listOf(
        "Place ID", "Name", "Category", "Phone", "International Phone",
        "Address", "Website", "Rating", "Reviews", "Maps URL",
        "Latitude", "Longitude", "Business Status", "Opening Hours", "Source",
    )

    private fun rowOf(place: PlaceResult): List<String> = listOf(
        place.id,
        place.name,
        place.category,
        place.phone,
        place.internationalPhone,
        place.address,
        place.website,
        place.rating?.toString().orEmpty(),
        place.reviews?.toString().orEmpty(),
        place.mapsUrl,
        place.lat?.toString().orEmpty(),
        place.lng?.toString().orEmpty(),
        place.businessStatus,
        place.openingHours,
        place.source,
    )

    /** Write [rows] to a user-picked document [uri]. Throws on I/O failure. */
    fun export(context: Context, uri: Uri, format: ExportFormat, rows: List<PlaceResult>) {
        val stream = context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("تعذر فتح الملف للكتابة")
        stream.use { out ->
            when (format) {
                ExportFormat.CSV -> writeCsv(out, rows)
                ExportFormat.XLSX -> writeXlsx(out, rows)
            }
        }
    }

    /** RFC-4180 CSV with a UTF-8 BOM so Excel renders Arabic correctly. */
    fun buildCsv(rows: List<PlaceResult>): String {
        val sb = StringBuilder()
        sb.append(HEADERS.joinToString(",") { escapeCsv(it) }).append("\r\n")
        rows.forEach { place ->
            sb.append(rowOf(place).joinToString(",") { escapeCsv(it) }).append("\r\n")
        }
        return sb.toString()
    }

    fun writeCsv(out: OutputStream, rows: List<PlaceResult>) {
        out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())) // UTF-8 BOM
        out.write(buildCsv(rows).toByteArray(Charsets.UTF_8))
    }

    internal fun escapeCsv(value: String): String {
        // Neutralize spreadsheet formula injection (=, +, -, @ at cell start).
        val safe = if (value.firstOrNull() in listOf('=', '+', '-', '@', '\t', '\r')) "'$value" else value
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else {
            safe
        }
    }

    /** Minimal valid XLSX (OOXML) with one "Results" sheet, inline strings. */
    fun writeXlsx(out: OutputStream, rows: List<PlaceResult>) {
        val data = listOf(HEADERS) + rows.map(::rowOf)
        ZipOutputStream(out).use { zip ->
            fun put(path: String, content: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>"""
            )
            put(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""
            )
            put(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Results" sheetId="1" r:id="rId1"/></sheets></workbook>"""
            )
            put(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>"""
            )
            put("xl/worksheets/sheet1.xml", buildSheetXml(data))
        }
    }

    internal fun buildSheetXml(data: List<List<String>>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        // Freeze the header row and enable auto-filter for usability.
        sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        sb.append("<sheetData>")
        data.forEachIndexed { rowIndex, row ->
            sb.append("""<row r="${rowIndex + 1}">""")
            row.forEachIndexed { colIndex, value ->
                val ref = columnName(colIndex) + (rowIndex + 1)
                sb.append("""<c r="$ref" t="inlineStr"><is><t xml:space="preserve">${escapeXml(value)}</t></is></c>""")
            }
            sb.append("</row>")
        }
        sb.append("</sheetData>")
        if (data.isNotEmpty()) {
            val lastCol = columnName(data.first().lastIndex)
            sb.append("""<autoFilter ref="A1:$lastCol${data.size}"/>""")
        }
        sb.append("</worksheet>")
        return sb.toString()
    }

    internal fun escapeXml(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (ch.code >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') append(ch)
            }
        }
    }

    /** 0 → A, 25 → Z, 26 → AA … */
    internal fun columnName(index: Int): String {
        var n = index + 1
        var name = ""
        while (n > 0) {
            val remainder = (n - 1) % 26
            name = ('A'.code + remainder).toChar() + name
            n = (n - 1) / 26
        }
        return name
    }
}
