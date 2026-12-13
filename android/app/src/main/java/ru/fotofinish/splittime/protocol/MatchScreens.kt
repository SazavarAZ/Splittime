package ru.fotofinish.splittime.protocol

import java.io.ByteArrayInputStream
import java.util.zip.Inflater
import java.util.zip.ZipInputStream

/** Шаги «Подключение по шагам», как `SetupWizardView`. Сеть отсюда не открывается. */
object ConnectWizard {
    data class Step(val title: String, val text: String, val done: Boolean, val warning: String?)

    fun steps(
        linked: Boolean,
        sensor: Boolean,
        clockSet: Boolean,
        radioGood: Boolean,
        passed: Set<Int>,
        authFailed: Boolean,
        bridgeTitle: String,
        radioNote: String?,
    ): List<Step> = listOf(
        Step(
            "Включите мост и датчики",
            "Мост — от повербанка, в 1–3 метрах от стартового датчика. Датчики — клавишей 1/0, антенны прикручены.",
            passed.contains(0),
            null,
        ),
        Step(
            "Подключите телефон к сети моста",
            "Настройки → Wi-Fi → «SplitTimeSBL», пароль skiliberty. Надпись «нет интернета» — это нормально. Затем вернитесь сюда и нажмите «Подключиться».",
            linked,
            if (authFailed) "Мост не принял пароль моста — задайте его: «Настройки» → «Мост и связь»" else null,
        ),
        Step(
            "Мост нашёл стартовый датчик",
            "Обычно это занимает до полминуты. Если датчиков рядом несколько — выберите стартовый по адресу.",
            sensor,
            if (linked && !sensor) bridgeTitle else null,
        ),
        Step(
            "Поставьте время телефона на датчик",
            "Нужно, чтобы время стартов в протоколе было верным. Датчик принимает время только в покое.",
            sensor && clockSet,
            null,
        ),
        Step(
            "Проверьте радио между датчиками",
            "Приложение включит тест и остановит его. На трассе в это время никого нет.",
            sensor && radioGood,
            radioNote,
        ),
    )

    fun current(steps: List<Step>, passed: Set<Int>): Int? =
        steps.indices.firstOrNull { !steps[it].done && it !in passed }
}

/** Табло результатов: порядок появления или рейтинг. DSQ в рейтинге не занимает место. */
object ResultsBoard {
    enum class Order { NEWEST, RANK }

    fun ordered(items: List<ProtocolEntry>, order: Order): List<ProtocolEntry> {
        val rows = items.filter { it.bib != Cmd.TRIAL_BIB && !it.demo }
        return when (order) {
            Order.NEWEST -> rows.sortedByDescending { it.at }
            Order.RANK -> rows.filter { it.countsOnBoard() }.sortedBy { it.seconds } +
                rows.filter { !it.countsOnBoard() }
        }
    }

    fun gap(row: ProtocolEntry, ranked: List<ProtocolEntry>): Double? {
        val best = ranked.firstOrNull { it.countsOnBoard() }?.seconds ?: return null
        val mine = row.seconds ?: return null
        if (!row.countsOnBoard()) return null
        return mine - best
    }
}

/** Точки графика попыток: времена по порядку, без демо и без № 999. */
object AttemptSeries {
    fun times(items: List<ProtocolEntry>, bib: Int? = null): List<Double> =
        items.filter { !it.demo && it.bib != Cmd.TRIAL_BIB && (bib == null || it.bib == bib) }
            .sortedBy { it.at }
            .mapNotNull { it.seconds }
}

/** Справка: команды датчика, ответы и команды моста. Те же строки, что `CommandReference`. */
object CommandHelp {
    data class Item(val cmd: String, val text: String)

    val sensor: List<Item> = listOf(
        Item("#T", "Синхронизация, только на старте. Затем включается луч — старт готов."),
        Item("#c", "Сброс. Отмена предыдущих результатов."),
        Item("#l", "Настройка лазера. Постоянный звуковой сигнал — отражатель настроен."),
        Item("#n___", "Трёхзначный номер спортсмена. Пример: #n005."),
        Item("#b_", "Табло: #b0 — без табло, #b1 — в конце, #b2 — в начале, #b3 — и там, и там."),
        Item("#e", "Напряжение аккумулятора: ≥3,6 В — заряжен, ≤3,3 В — зарядить."),
        Item("#r", "Тест радиоканала: RSSI и SNR."),
        Item("Ok / Err1 / Err2", "Ok — команда принята; Err1 — недопустимый символ; Err2 — неверное количество символов."),
        Item("Invalid action", "Датчик не может выполнить команду: режим, время и #T принимает только старт."),
    )

    val bridge: List<Item> = listOf(
        Item("@scan", "Найти Bluetooth-устройства рядом."),
        Item("@status", "Текущее состояние моста."),
        Item("@connect", "Подключаться к датчику с этим адресом. Выбор запоминается."),
        Item("@disconnect", "Отключить мост от датчика."),
        Item("@auth", "Войти, если на мосту установлен пароль."),
        Item("@help", "Список команд моста."),
    )

    val leds: List<Item> = listOf(
        Item("Заряд, красный", "Требуется немедленная зарядка"),
        Item("Заряд, синий", "Половина заряда"),
        Item("Заряд, зелёный", "Аккумулятор заряжен"),
        Item("Сигнал не светится", "Нет сигнала"),
        Item("Сигнал красный", "Слабый сигнал"),
        Item("Сигнал зелёный", "Высокий сигнал"),
    )
}

/**
 * Предпросмотр старт-листа из строк или из .xlsx, как `StartListImportPreview`.
 * Заголовок узнаётся по фамилии и ещё одному полю. Порядок строк — порядок старта.
 */
object StartListBook {
    enum class Field { ROW, FIO, LAST, FIRST, YEAR, GENDER, RANK, CLUB, GROUP, BIB }

    data class Preview(
        val athletes: List<Athlete>,
        val columns: List<String>,
        val skipped: List<String>,
        val guessedGender: List<Int>,
        val assignedBibs: List<Int>,
    )

    fun field(header: String): Field? {
        val h = header.lowercase().replace('ё', 'е').trim()
        if (h.isEmpty()) return null
        if (h.contains("фио") || (h.contains("фамилия") && h.contains("имя"))) return Field.FIO
        if (h.contains("фамил") || h == "lastname") return Field.LAST
        if (h == "имя" || h == "firstname" || h == "name") return Field.FIRST
        if (h.contains("рожд") || h == "год" || h.contains("birth")) return Field.YEAR
        if (h.startsWith("пол") || h == "gender" || h == "sex") return Field.GENDER
        if (h.contains("разряд")) return Field.RANK
        if (h.contains("клуб") || h.contains("команд")) return Field.CLUB
        if (h.contains("групп")) return Field.GROUP
        if (h.contains("номер") || h.startsWith("№") || h == "bib" || h == "no") return Field.BIB
        if (h.contains("п/п")) return Field.ROW
        return null
    }

    fun genderByLastName(last: String): Gender {
        val l = last.lowercase().replace('ё', 'е')
        val female = listOf("ова", "ева", "ина", "ына", "ая", "яя")
        return if (female.any { l.endsWith(it) }) Gender.FEMALE else Gender.MALE
    }

    fun preview(table: List<List<String>>, taken: Set<Int> = emptySet(), year: Int = java.time.LocalDate.now().year): Preview {
        if (table.isEmpty()) return Preview(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        var headerAt = -1
        var map = emptyMap<Field, Int>()
        for (i in table.indices.take(10)) {
            val found = LinkedHashMap<Field, Int>()
            table[i].forEachIndexed { col, cell ->
                val field = field(cell) ?: return@forEachIndexed
                if (field !in found) found[field] = col
            }
            val hasName = found.containsKey(Field.FIO) || found.containsKey(Field.LAST)
            if (hasName && found.size >= 2) {
                headerAt = i
                map = found
                break
            }
        }
        val body = if (headerAt >= 0) table.drop(headerAt + 1) else table
        val columns = if (headerAt >= 0) table[headerAt] else emptyList()
        val years = Athlete.validYears(year)
        val used = taken.toMutableSet()
        val athletes = ArrayList<Athlete>()
        val skipped = ArrayList<String>()
        val guessed = ArrayList<Int>()
        val assigned = ArrayList<Int>()
        for (row in body) {
            if (row.all { it.isBlank() }) continue
            fun cell(field: Field) = map[field]?.let { row.getOrNull(it).orEmpty() }.orEmpty()
            val fio = cell(Field.FIO).ifBlank { listOf(cell(Field.LAST), cell(Field.FIRST)).filter { it.isNotBlank() }.joinToString(" ") }
            val parts = fio.split(" ").filter { it.isNotBlank() }
            val last = parts.getOrNull(0).orEmpty()
            val first = parts.getOrNull(1).orEmpty()
            if (last.isBlank() || first.isBlank()) {
                skipped += "Нет фамилии и имени: ${row.joinToString(" ")}"
                continue
            }
            val born = yearOf(cell(Field.YEAR).ifBlank { row.getOrNull(3).orEmpty() }, years)
            if (born == null) {
                skipped += "Нет года: $last $first"
                continue
            }
            var gender = Gender.parse(cell(Field.GENDER).ifBlank { row.getOrNull(4).orEmpty() })
            var guess = false
            if (gender == null) {
                gender = genderByLastName(last)
                guess = true
            }
            var bib = bibOf(cell(Field.BIB).ifBlank { if (map.isEmpty()) row.getOrNull(0).orEmpty() else "" })
            var gave = false
            if (bib == null || bib in used || bib !in 1..998) {
                bib = (1..998).firstOrNull { it !in used }
                gave = bib != null
            }
            if (bib == null) {
                skipped += "Нет свободного номера: $last $first"
                continue
            }
            used += bib
            if (gave) assigned += bib
            if (guess) guessed += bib
            athletes += Athlete(bib, last, first, born, gender, cell(Field.RANK), cell(Field.CLUB)).trimmed()
        }
        return Preview(athletes, columns, skipped, guessed, assigned)
    }

    fun rows(xlsx: ByteArray): List<List<String>> {
        val files = unzip(xlsx)
        val sheetName = files.keys.firstOrNull { it.endsWith("worksheets/sheet1.xml") }
            ?: files.keys.firstOrNull { it.contains("worksheets/sheet") && it.endsWith(".xml") }
            ?: return emptyList()
        val sheet = files[sheetName] ?: return emptyList()
        val shared = files.entries.firstOrNull { it.key.endsWith("sharedStrings.xml") }?.value
        val strings = shared?.let { sharedStrings(it) }.orEmpty()
        return sheetRows(sheet, strings)
    }

    private fun yearOf(raw: String, years: IntRange): Int? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val four = Regex("\\d{4}").find(text)?.value?.toIntOrNull()
        if (four != null && four in years) return four
        return text.filter { it.isDigit() }.toIntOrNull()?.takeIf { it in years }
    }

    private fun bibOf(raw: String): Int? {
        val n = raw.trim().substringBefore('.').filter { it.isDigit() }.toIntOrNull() ?: return null
        return n.takeIf { it in 1..998 }
    }

    private fun sharedStrings(xml: String): List<String> {
        val out = ArrayList<String>()
        Regex("<si>(.*?)</si>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { si ->
            val texts = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL).findAll(si.groupValues[1])
                .joinToString("") { decode(it.groupValues[1]) }
            out += texts
        }
        return out
    }

    private fun sheetRows(xml: String, strings: List<String>): List<List<String>> {
        val rows = ArrayList<List<String>>()
        Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { row ->
            val cells = sortedMapOf<Int, String>()
            Regex("<c\\s([^>]*)>(.*?)</c>|<c\\s([^>]*)/>", RegexOption.DOT_MATCHES_ALL).findAll(row.groupValues[1]).forEach { cell ->
                val attrs = cell.groupValues[1].ifBlank { cell.groupValues[3] }
                val ref = Regex("""r="([A-Z]+)""").find(attrs)?.groupValues?.get(1) ?: return@forEach
                val col = ref.fold(0) { acc, ch -> acc * 26 + (ch - 'A' + 1) } - 1
                val type = Regex("""t="([^"]+)"""").find(attrs)?.groupValues?.get(1)
                val value = Regex("<v>(.*?)</v>").find(cell.groupValues[2])?.groupValues?.get(1).orEmpty()
                cells[col] = if (type == "s") strings.getOrElse(value.toIntOrNull() ?: -1) { "" } else decode(value)
            }
            if (cells.isEmpty()) return@forEach
            val width = cells.keys.max() + 1
            rows += List(width) { cells[it].orEmpty() }
        }
        return rows
    }

    private fun decode(text: String) = text
        .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace("&quot;", "\"")

    private fun unzip(bytes: ByteArray): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) out[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return out
    }

    /** Сырой DEFLATE, если когда-нибудь понадобится читать кусок ZIP без ZipInputStream. */
    fun inflate(raw: ByteArray, size: Int): ByteArray {
        val inflater = Inflater(true)
        inflater.setInput(raw)
        val out = ByteArray(size)
        val n = inflater.inflate(out)
        inflater.end()
        return out.copyOf(n)
    }
}
