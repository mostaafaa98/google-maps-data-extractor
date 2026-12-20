package com.bright.maps.extractor

import com.bright.maps.extractor.export.Exporter
import com.bright.maps.extractor.model.PlaceResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class ExporterTest {

    private val sample = PlaceResult(
        id = "ChIJ123",
        name = "محل \"الخيوط\", فرع أول",
        category = "متجر",
        phone = "0100 123 4567",
        address = "شارع التحرير\nالقاهرة",
        website = "https://example.com",
        rating = 4.7,
        reviews = 231,
        mapsUrl = "https://maps.google.com/?cid=1",
        lat = 30.0444,
        lng = 31.2357,
        businessStatus = "OPERATIONAL",
    )

    @Test
    fun `csv has header, quoted commas quotes and newlines`() {
        val csv = Exporter.buildCsv(listOf(sample))
        val lines = csv.split("\r\n")
        assertEquals(Exporter.HEADERS.joinToString(","), lines[0])
        assertTrue(csv.contains("\"محل \"\"الخيوط\"\", فرع أول\""))
        assertTrue(csv.contains("\"شارع التحرير\nالقاهرة\""))
        assertTrue(csv.contains("4.7"))
    }

    @Test
    fun `csv neutralizes formula injection`() {
        val evil = sample.copy(name = "=HYPERLINK(\"http://bad.example\")")
        val csv = Exporter.buildCsv(listOf(evil))
        assertTrue(csv.contains("'=HYPERLINK"))
    }

    @Test
    fun `csv file starts with utf8 bom for excel arabic`() {
        val out = ByteArrayOutputStream()
        Exporter.writeCsv(out, listOf(sample))
        val bytes = out.toByteArray()
        assertEquals(0xEF.toByte(), bytes[0])
        assertEquals(0xBB.toByte(), bytes[1])
        assertEquals(0xBF.toByte(), bytes[2])
    }

    @Test
    fun `xlsx is a valid zip with workbook and sheet containing data`() {
        val out = ByteArrayOutputStream()
        Exporter.writeXlsx(out, listOf(sample))
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                entry = zip.nextEntry
            }
        }
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("xl/workbook.xml"))
        val sheet = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("ChIJ123"))
        assertTrue(sheet.contains("&quot;الخيوط&quot;")) // XML-escaped quotes
        assertTrue(sheet.contains("<autoFilter"))
    }

    @Test
    fun `column names follow spreadsheet letters`() {
        assertEquals("A", Exporter.columnName(0))
        assertEquals("Z", Exporter.columnName(25))
        assertEquals("AA", Exporter.columnName(26))
        assertEquals("AB", Exporter.columnName(27))
    }
}
