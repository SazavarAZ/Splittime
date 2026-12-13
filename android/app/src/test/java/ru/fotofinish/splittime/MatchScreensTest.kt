package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.AttemptSeries
import ru.fotofinish.splittime.protocol.CommandHelp
import ru.fotofinish.splittime.protocol.ConnectWizard
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.GuideBook
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ResultsBoard
import ru.fotofinish.splittime.protocol.StartListBook
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MatchScreensTest {
    @Test
    fun wizardStopsOnTheFirstOpenStep() {
        val steps = ConnectWizard.steps(false, false, false, false, setOf(0), false, "Мост ищет датчик", null)
        assertEquals(1, ConnectWizard.current(steps, setOf(0)))
        assertTrue(steps[0].done)
        assertEquals("Подключите телефон к сети моста", steps[1].title)
        val done = ConnectWizard.steps(true, true, true, true, setOf(0), false, "", null)
        assertNull(ConnectWizard.current(done, setOf(0)))
    }

    @Test
    fun helpListsTheErrorCodesAndBridgeCommands() {
        assertTrue(CommandHelp.sensor.any { it.cmd.contains("Err1") && it.text.contains("символ") })
        assertTrue(CommandHelp.bridge.any { it.cmd == "@scan" })
        val hint = GuideBook.hint("Штатное табло системы")
        assertEquals("Штатное табло системы", hint?.second?.title)
        assertTrue(hint?.second?.text?.contains("#b") == true || hint?.second?.text?.contains("табло") == true)
    }

    @Test
    fun boardRanksTimesAndKeepsDsqOffThePlaces() {
        val rows = ResultsBoard.ordered(
            listOf(finish(1, 1, 40.0, 1), finish(2, 2, 30.0, 2, "DSQ"), finish(3, 3, 31.0, 3)),
            ResultsBoard.Order.RANK,
        )
        assertEquals(listOf(3L, 1L, 2L), rows.map { it.id })
        assertEquals(0.0, ResultsBoard.gap(rows[0], rows)!!, 0.001)
        assertEquals(listOf(40.0, 31.0), AttemptSeries.times(listOf(finish(3, 3, 31.0, 3), finish(1, 1, 40.0, 1))))
    }

    @Test
    fun excelPreviewKeepsFileOrderAndGuessesGender() {
        val xml = """
            <worksheet><sheetData>
            <row><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="C1" t="s"><v>2</v></c><c r="D1" t="s"><v>3</v></c><c r="E1" t="s"><v>4</v></c></row>
            <row><c r="A2"><v>20</v></c><c r="B2" t="s"><v>5</v></c><c r="C2" t="s"><v>6</v></c><c r="D2"><v>2012</v></c><c r="E2" t="s"><v>7</v></c></row>
            <row><c r="B3" t="s"><v>8</v></c><c r="C3" t="s"><v>9</v></c><c r="D3"><v>2014</v></c></row>
            </sheetData></worksheet>
        """.trimIndent()
        val strings = """
            <sst><si><t>№</t></si><si><t>Фамилия</t></si><si><t>Имя</t></si><si><t>Год</t></si><si><t>Пол</t></si>
            <si><t>Прозоров</t></si><si><t>Петр</t></si><si><t>М</t></si><si><t>Прозорова</t></si><si><t>Мирослава</t></si></sst>
        """.trimIndent()
        val bytes = zip(
            "xl/worksheets/sheet1.xml" to xml,
            "xl/sharedStrings.xml" to strings,
        )
        val preview = StartListBook.preview(StartListBook.rows(bytes), taken = setOf(1))
        assertEquals(listOf(20, 2), preview.athletes.map { it.bib })
        assertEquals(Gender.MALE, preview.athletes[0].gender)
        assertEquals(Gender.FEMALE, preview.athletes[1].gender)
        assertEquals(listOf(2), preview.assignedBibs)
        assertEquals(listOf(2), preview.guessedGender)
        assertTrue(preview.columns.contains("Фамилия"))
    }

    private fun finish(id: Long, bib: Int, seconds: Double, at: Long, display: String = "") = ProtocolEntry(
        id = id,
        at = at,
        bib = bib,
        seconds = seconds,
        display = display.ifEmpty { seconds.toString() },
        raw = "",
        manual = false,
        note = if (display == "DSQ") "DSQ" else "",
        mode = "ski",
        bridgeSeq = null,
        demo = false,
    )

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
