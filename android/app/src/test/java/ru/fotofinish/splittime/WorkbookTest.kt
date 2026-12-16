package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.TrainingWorkbook
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** Книга Excel — те же листы, столбцы и числа, что `TrainingReport.workbook` на iPhone. */
class WorkbookTest {
    private val people = mapOf(
        1 to Athlete(1, "Иванова", "Анна", 2012, Gender.FEMALE, "2", "Клуб <А&Б>"),
        2 to Athlete(2, "Петров", "Пётр", 2011, Gender.MALE),
    )
    private val t0 = 1_797_448_000_000L

    private fun row(id: Long, bib: Int?, seconds: Double?, text: String = "x", demo: Boolean = false) = ProtocolEntry(
        id, t0 + id * 60_000, bib, seconds, text, "", false, "", "Лыжи / сноуборд", null, demo,
    )

    private val items = listOf(
        row(1, 1, 31.479), row(2, 2, 30.0), row(3, 1, 29.9196), row(4, 2, null, "DNF"),
        row(5, null, 40.0), row(6, 999, 1.0), row(7, 3, null, "DNS"), row(8, 2, 5.0, demo = true),
    )

    private fun parts(list: List<ProtocolEntry> = items): Map<String, String> {
        val bytes = TrainingWorkbook.xlsx(list, { people[it] }, "16 декабря", "Все виды", "Трасса: гигант", t0)
        val out = LinkedHashMap<String, String>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                out[entry.name] = String(zip.readBytes(), Charsets.UTF_8)
            }
        }
        out.values.forEach { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it.byteInputStream()) }
        return out
    }

    /** Значения строк листа: текст или число. */
    private fun rows(xml: String): List<List<Any>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream())
        val found = doc.getElementsByTagName("row")
        return (0 until found.length).map { r ->
            val cells = (found.item(r) as Element).getElementsByTagName("c")
            (0 until cells.length).map { c ->
                val cell = cells.item(c) as Element
                if (cell.getAttribute("t") == "inlineStr") cell.textContent else cell.textContent.toDoubleOrNull() ?: ""
            }
        }
    }

    @Test
    fun sheetsFollowTheIphoneOrderAndEveryPartIsValid() {
        val parts = parts()
        val names = Regex("sheet name=\"([^\"]*)\"").findAll(parts["xl/workbook.xml"]!!).map { it.groupValues[1] }.toList()
        assertEquals(listOf("Протокол", "Сводка", "Спортсмены", "Попытки", "Прогресс", "№ 001", "№ 002", "№ 003", "№ —"), names)
        assertTrue(parts.containsKey("xl/styles.xml"))
        // График — у четырёх общих листов и у каждого, кто финишировал.
        assertEquals(7, parts.keys.count { it.startsWith("xl/charts/") })
        assertTrue(parts["xl/charts/chart1.xml"]!!.contains("'Протокол'!\$D\$5:\$D\$8"))
        parts(emptyList())
    }

    @Test
    fun protocolSheetHasAttemptsInColumnsAndTimesAreNumbers() {
        val rows = rows(parts()["xl/worksheets/sheet1.xml"]!!)
        assertEquals(listOf("Спортсмен", "Попытка 1, с", "Попытка 2, с", "Лучшее, с", "Худшее, с", "Среднее, с", "Финишей", "DNF",
            "Сумма 2 лучших, с", "Год рождения", "Пол", "Разряд", "Клуб"), rows[3])
        // Сотые без округления: 29.9196 → 29.91, 31.479 → 31.47.
        assertEquals(listOf("001 · Иванова Анна", 31.47, 29.91, 29.91, 31.47, 30.7, 2.0, 0.0, 61.39, 2012.0, "Ж", "2", "Клуб <А&Б>"), rows[4])
        assertEquals(listOf<Any>("002 · Петров Пётр", 30.0, "DNF", 30.0), rows[5].take(4))
        assertEquals(listOf<Any>("Лучшее по всем", 29.91, "№ 001 · Иванова Анна"), rows[9])
    }

    @Test
    fun athletesSheetCountsPlacesProgressAndGap() {
        val rows = rows(parts()["xl/worksheets/sheet3.xml"]!!)
        val anna = rows[3]
        assertEquals(listOf<Any>(1.0, "001 · Иванова Анна", 2.0, 2.0, 0.0, 29.91, 30.7, 30.7, 31.47, 1.1, 29.91, -1.56, 0.0), anna)
        assertEquals(listOf<Any>(2.0, "002 · Петров Пётр", 2.0, 1.0, 1.0, 30.0), rows[4].take(6))
        assertEquals(0.08, rows[4].last())
        // Только DNS и без номера — без места.
        assertEquals(listOf("—", "—"), listOf(rows[5][0], rows[6][0]))
        assertEquals("—", rows[6][1])
    }

    @Test
    fun summaryHasStatisticsAndServiceRowsAreLeftOut() {
        val parts = parts()
        val rows = rows(parts["xl/worksheets/sheet2.xml"]!!).filter { it.size == 2 }.associate { it[0] to it[1] }
        assertEquals("Трасса: гигант", rows["Условия"])
        assertEquals(3.0, rows["Спортсменов"])
        assertEquals(5.0, rows["Попыток всего"])
        assertEquals(4.0, rows["Финишей"])
        assertEquals(1.0, rows["Сходов (DNF)"])
        assertEquals("№ 001 · Иванова Анна", rows["Лучшее время показал"])
        assertEquals(40.0, rows["Худшее время, с"])
        assertTrue(rows.containsKey("Медиана, с") && rows.containsKey("Разброс (стандартное отклонение), с"))
        assertFalse(parts.values.any { it.contains("999") && it.contains("<sheetData>") })
        assertFalse(rows.containsKey("Примечание"))
    }
}
