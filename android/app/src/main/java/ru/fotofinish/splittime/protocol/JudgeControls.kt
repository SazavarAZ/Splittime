package ru.fotofinish.splittime.protocol

/**
 * Поведение кнопок, которые на iPhone меняют экран или шлют команду датчику.
 * Тексты проверок — как в `AthleteForm` и `GoalEditor`, номер в блоке — как `SkiRaceView.bib`.
 */
object AthleteForm {
    /** Первая ошибка карточки спортсмена. Пусто — строку можно сохранить. № 999 остаётся пробным заездом. */
    fun problem(
        bib: String,
        last: String,
        first: String,
        year: String,
        taken: Set<Int> = emptySet(),
        nowYear: Int = java.time.LocalDate.now().year,
    ): String? {
        val number = bib.trim().toIntOrNull()
        if (number == Cmd.TRIAL_BIB) return "Номер 999 — пробный заезд, в список не ставится."
        if (number == null || number !in 0..998) return "Номер — от 0 до 999"
        if (number in taken) return "Номер %03d уже есть в списке".format(number)
        if (last.isBlank()) return "Заполните фамилию"
        if (first.isBlank()) return "Заполните имя"
        val born = year.trim().toIntOrNull()
        if (born == null || born !in Athlete.validYears(nowYear)) return "Год рождения — четыре цифры, например 2014"
        return null
    }
}

/** Номер в стартовом блоке. Пустой ввод: очередь, иначе сохранённый следующий номер (на iPhone он с единицы). */
object StartBib {
    fun shown(entry: String, queueNext: Int?, storedNext: Int): Int {
        if (entry.isNotEmpty()) return entry.toIntOrNull() ?: 0
        return queueNext ?: storedNext.coerceIn(1, 998)
    }
}

/**
 * Две кнопки над номеронабирателем в `SkiRaceView.startBlock`: значок камеры и сетка 3×3.
 * Сетка есть, только когда очередь не пуста. Пустая очередь держит набор на экране всегда.
 */
object StartTools {
    const val CAMERA = "camera.viewfinder"
    const val CAMERA_LABEL = "Номер по камере"
    const val KEYPAD = "circle.grid.3x3.fill"
    const val KEYPAD_LABEL = "Номеронабиратель"

    fun aboveKeypad(queueEmpty: Boolean): List<Pair<String, String>> =
        if (queueEmpty) listOf(CAMERA to CAMERA_LABEL)
        else listOf(CAMERA to CAMERA_LABEL, KEYPAD to KEYPAD_LABEL)

    fun keypadShown(toggledOn: Boolean, queueEmpty: Boolean): Boolean = toggledOn || queueEmpty
}

/** Ответ «Сохранить цель»: что написать под кнопкой. Пустое поле снимает цель, как «Сохранить» на iPhone. */
object GoalSave {
    fun message(bib: Int, text: String): String {
        if (bib == 0) return "Сначала наберите номер"
        val trimmed = text.trim()
        val seconds = AthleteGoals.parse(trimmed)
        if (trimmed.isNotEmpty() && seconds == null) return "Не разобрал время. Например 1:01.50"
        if (seconds == null || seconds <= 0.0) return "Цель № ${Cmd.pad(bib, 3)} снята"
        return "Цель № ${Cmd.pad(bib, 3)}: $trimmed"
    }

    fun keeps(text: String): Boolean {
        val seconds = AthleteGoals.parse(text.trim())
        return seconds != null && seconds > 0.0
    }
}

/**
 * Встроенный список `BuiltinRoster.csv` той же версии, что `RosterStore.builtinVersion`.
 * Ставится один раз. Прежние галочки снимаются: номера в новом списке другие.
 */
object BuiltinRoster {
    const val VERSION = "SBL 2025-2026"

    data class Install(
        val master: List<Athlete>,
        val today: List<Athlete>,
        val applied: Boolean,
        val replaced: Boolean,
    )

    fun parse(csv: String): List<Athlete> {
        val rows = csv.lineSequence()
            .map { it.trim().removePrefix("\uFEFF") }
            .filter { it.isNotEmpty() }
            .map { line -> line.split(';').map { it.trim() } }
            .toList()
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.lowercase() }
        val headerRow = header.indexOfFirst { it.contains("фамил") || it == "№" || it.contains("номер") } >= 0 &&
            rows.first().getOrNull(0)?.any { it.isDigit() } != true
        val data = if (headerRow) rows.drop(1) else rows
        fun index(names: List<String>, fallback: Int): Int {
            if (!headerRow) return fallback
            val found = header.indexOfFirst { cell -> names.any { cell.contains(it) } }
            return if (found >= 0) found else fallback
        }
        val bibAt = index(listOf("№", "номер", "bib"), 0)
        val lastAt = index(listOf("фамил"), 1)
        val firstAt = index(listOf("имя"), 2)
        val yearAt = index(listOf("год"), 3)
        val genderAt = index(listOf("пол"), 4)
        val rankAt = index(listOf("разряд"), 5)
        val clubAt = index(listOf("клуб"), 6)
        val out = ArrayList<Athlete>()
        for (row in data) {
            fun cell(i: Int) = row.getOrNull(i).orEmpty()
            val last = cell(lastAt)
            val first = cell(firstAt)
            if (last.isBlank() && first.isBlank()) continue
            val born = cell(yearAt).filter { it.isDigit() }.toIntOrNull() ?: continue
            if (born !in Athlete.validYears()) continue
            if (first.isBlank()) continue
            val bib = cell(bibAt).filter { it.isDigit() }.toIntOrNull() ?: continue
            val gender = Gender.parse(cell(genderAt)) ?: Gender.MALE
            out += Athlete(
                bib = bib,
                lastName = last,
                firstName = first,
                birthYear = born,
                gender = gender,
                rank = cell(rankAt),
                club = cell(clubAt),
            ).trimmed()
        }
        return out.sortedBy { it.bib }
    }

    fun install(
        master: List<Athlete>,
        today: List<Athlete>,
        storedVersion: String?,
        incoming: List<Athlete>,
        version: String = VERSION,
    ): Install {
        if (incoming.isEmpty() || storedVersion == version) {
            return Install(master, today, applied = false, replaced = false)
        }
        val sorted = incoming.sortedBy { it.bib }
        val same = master == sorted
        return Install(
            master = if (same) master else sorted,
            today = if (same || today.isEmpty()) today else emptyList(),
            applied = true,
            replaced = !same,
        )
    }
}
