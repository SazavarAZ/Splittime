package ru.fotofinish.splittime.protocol

/** Метки и подпись строки протокола, как `ResultRow` и `ResultsView` на iPhone. */
object ResultMarks {
    enum class Tone { BEST, WORST, ACCENT, BLUE, PURPLE, WAIT }

    data class Mark(val text: String, val tone: Tone)

    private const val MANUAL = "изменено вручную"
    private const val CHECK_BIB = "Проверить номер"
    private const val PULT_BIB = "пульт дал №"
    private const val WAS = "было: "

    private fun parts(row: ProtocolEntry) = row.note.split("; ").map { it.trim() }.filter { it.isNotEmpty() }

    /** Номер под вопросом. После ручной правки вопрос снят. */
    fun bibCheck(row: ProtocolEntry): String? =
        parts(row).firstOrNull { it.startsWith(CHECK_BIB) || it.startsWith(PULT_BIB) }
            ?.removePrefix(CHECK_BIB)?.removePrefix(":")?.trim()

    fun timeCheck(row: ProtocolEntry) = parts(row).any { it == JudgeConsole.CHECK_MARK }

    /** Что стояло до первой правки: «№ 012 · 31.47». */
    fun was(row: ProtocolEntry): String? = parts(row).firstOrNull { it.startsWith(WAS) }?.removePrefix(WAS)

    fun edited(note: String, row: ProtocolEntry): String {
        val old = listOfNotNull(row.bib?.let { "№ ${Cmd.pad(it, 3)}" }, row.display.ifBlank { null }).joinToString(" · ")
        val before = if (parts(row).any { it.startsWith(WAS) } || old.isEmpty()) "" else WAS + old
        return listOf(note, before, MANUAL).filter { it.isNotEmpty() }.distinct().joinToString("; ")
    }

    fun withoutBibCheck(note: String): String = keep(note) { !it.startsWith(CHECK_BIB) && !it.startsWith(PULT_BIB) }

    /** Время поставили вручную: с часами телефона оно уже не сверяется. */
    fun withoutTimeCheck(note: String): String = keep(note) { it != JudgeConsole.CHECK_MARK }

    private fun keep(note: String, test: (String) -> Boolean) =
        note.split("; ").filter { it.isNotBlank() && test(it.trim()) }.joinToString("; ")

    /** Правка с телефона на финише: что было, что сделано и кем; вопрос о номере снят. */
    fun remote(row: ProtocolEntry, what: String, by: String): String {
        val kept = withoutBibCheck(edited(row.note, row)).split("; ").filter { it != MANUAL }
        return (kept + (what + if (by.isBlank()) "" else " · $by")).filter { it.isNotEmpty() }.joinToString("; ")
    }

    fun of(row: ProtocolEntry, best: Boolean, worst: Boolean): List<Mark> = buildList {
        if (best) add(Mark("Лучший", Tone.BEST)) else if (worst) add(Mark("Худший", Tone.WORST))
        if (row.demo) add(Mark("Демо", Tone.ACCENT))
        if (row.fromPult) add(Mark("С пульта", Tone.BLUE))
        val fromFinish = row.note.contains("с финиша")
        if (row.manual || fromFinish) add(Mark(if (fromFinish) "Изменено на финише" else "Изменено вручную", Tone.PURPLE))
        if (timeCheck(row)) add(Mark("Проверить", Tone.WAIT))
        if (bibCheck(row) != null && !row.manual) add(Mark(CHECK_BIB, Tone.WAIT))
    }

    /** «00:43:46 · Лыжи / сноуборд · DSQ: причина · было: …». */
    fun caption(row: ProtocolEntry, clock: String): String = buildString {
        append(clock).append(" · ").append(row.mode)
        row.dsqReason?.let { append(" · DSQ: ").append(it) }
        was(row)?.let { append(" · было: ").append(it) }
        bibCheck(row)?.let { append(" · проверить номер: ").append(it) }
    }
}
