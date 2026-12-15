package ru.fotofinish.splittime.protocol

import java.time.LocalDate

/** Пол спортсмена — те же буквы, что разбирает iOS `Gender.parse`. */
enum class Gender(val mark: String, val title: String) {
    MALE("М", "Мужской"),
    FEMALE("Ж", "Женский");

    companion object {
        fun parse(raw: String): Gender? {
            val c = raw.trim().lowercase().firstOrNull() ?: return null
            return when (c) {
                'м', 'm' -> MALE
                'ж', 'f', 'w' -> FEMALE
                else -> null
            }
        }
    }
}

data class Athlete(
    val bib: Int,
    val lastName: String,
    val firstName: String,
    val birthYear: Int,
    val gender: Gender,
    val rank: String = "",
    val club: String = "",
) {
    val name: String get() = listOf(lastName, firstName).filter { it.isNotEmpty() }.joinToString(" ")

    /** Группа протокола, как `Athlete.group` на iPhone: «М, 2014 г.р.». */
    val group: String get() = "${gender.mark}, $birthYear г.р."

    val details: String
        get() = listOf(gender.mark, birthYear.toString(), rank, club).filter { it.isNotEmpty() }.joinToString(" · ")

    fun trimmed(): Athlete = copy(
        bib = bib.coerceIn(0, 999),
        lastName = lastName.trim(),
        firstName = firstName.trim(),
        rank = rank.trim(),
        club = club.trim(),
    )

    val complete: Boolean
        get() = lastName.isNotBlank() && firstName.isNotBlank() && birthYear in validYears()

    companion object {
        fun validYears(year: Int = LocalDate.now().year): IntRange = 1930..maxOf(1930, year)
    }
}

enum class RosterSource { TODAY, SAVED }

/** Предварительный список группы. В очередь старта попадает выбранный, а не весь эталон. */
data class SavedList(
    val id: String = "",
    val title: String = "",
    val athletes: List<Athlete> = emptyList(),
)

/** Предварительные списки для экрана и выбранный из них. */
data class SavedLists(val all: List<SavedList> = emptyList(), val selected: String? = null)

/** Пустой файл списка: те же столбцы, что шаблон iPhone. */
object RosterTemplate {
    const val CSV = "\uFEFF№;Фамилия;Имя;Год;Пол;Разряд;Клуб;Группа\r\n"
}

/**
 * Список на сегодня и очередь старта. Как на iPhone: открытый список — «На сегодня» или
 * предварительный — идёт по сохранённому порядку, новые — в конце по номерам.
 */
class TodayRoster {
    val master = ArrayList<Athlete>()
    val today = ArrayList<Athlete>()
    val saved = ArrayList<SavedList>()
    var order: List<Int> = emptyList()
    var source: RosterSource = RosterSource.TODAY
    var selectedSaved: String? = null

    /**
     * Старт-лист записан как очередь старта: в ней только этот порядок.
     * Снятый номер не возвращается в конец, номер без карточки остаётся.
     */
    var exclusiveOrder: Boolean = false

    /** Эталон и те, кто отмечен на сегодня, но в эталон ещё не вписан. */
    fun checklist(): List<Athlete> {
        val known = master.map { it.bib }.toSet()
        return (master.toList() + today.filter { it.bib !in known }).sortedBy { it.bib }
    }

    /** Карточка открытого списка. Тот же номер в другом списке её не подменяет. */
    fun card(bib: Int): Athlete? =
        activePeople().firstOrNull { it.bib == bib }
            ?: today.firstOrNull { it.bib == bib }
            ?: master.firstOrNull { it.bib == bib }
            ?: saved.firstNotNullOfOrNull { list -> list.athletes.firstOrNull { it.bib == bib } }

    /** Вставка в тот список, который сейчас открыт: эталон, сегодня или сохранённый. */
    fun writeInto(target: String, list: List<Athlete>): Int = when (target) {
        "master" -> writeMaster(list)
        "today" -> writeToday(list)
        else -> writeSaved(target, list, replace = false)
    }

    /** «Отметить всех» ставит эталон. «Снять все» очищает сегодня, включая тех, кого в эталоне нет. */
    fun markAllToday(on: Boolean) {
        today.clear()
        if (on) today += master.map { it }
        today.sortBy { it.bib }
    }

    /** Открытый список: «На сегодня» или выбранный предварительный. */
    fun activePeople(): List<Athlete> {
        if (source == RosterSource.SAVED) {
            return saved.firstOrNull { it.id == selectedSaved }?.athletes.orEmpty()
        }
        return today.toList()
    }

    fun activeTitle(): String {
        if (source == RosterSource.SAVED) {
            val list = saved.firstOrNull { it.id == selectedSaved }
                ?: return "Предварительный список не выбран"
            return "${list.title} · ${list.athletes.size}"
        }
        return "На сегодня · ${today.size}"
    }

    fun queue(): List<Athlete> {
        if (exclusiveOrder) return order.map { bib -> athlete(bib) ?: bare(bib) }
        val people = activePeople()
        if (people.isEmpty()) return emptyList()
        val byBib = LinkedHashMap<Int, Athlete>()
        people.forEach { byBib.putIfAbsent(it.bib, it) }
        val out = ArrayList<Athlete>()
        for (bib in order) byBib.remove(bib)?.let { out += it }
        out += byBib.values.sortedBy { it.bib }
        return out
    }

    private fun bare(bib: Int) = Athlete(bib, "", "", 2000, Gender.MALE)

    /** Первый в очереди, кто сейчас не на трассе. Пустой список — номера из очереди нет. */
    fun nextBib(onCourse: Set<Int>): Int? =
        queue().firstOrNull { it.bib !in onCourse }?.bib

    fun athlete(bib: Int): Athlete? =
        today.firstOrNull { it.bib == bib }
            ?: master.firstOrNull { it.bib == bib }
            ?: saved.firstNotNullOfOrNull { list -> list.athletes.firstOrNull { it.bib == bib } }

    /** Вставка в эталон: карточки, которые уже на сегодня, обновляются. Новые номера на сегодня не ставятся. */
    fun writeMaster(list: List<Athlete>): Int {
        var wrote = 0
        list.forEach { raw ->
            val clean = raw.trimmed()
            if (!acceptable(clean)) return@forEach
            master.removeAll { it.bib == clean.bib }
            master += clean
            val onToday = today.indexOfFirst { it.bib == clean.bib }
            if (onToday >= 0) today[onToday] = clean
            wrote += 1
        }
        master.sortBy { it.bib }
        today.sortBy { it.bib }
        return wrote
    }

    /** Вставка в список на сегодня. В эталон попадает только карточка, которая там уже была. */
    fun writeToday(list: List<Athlete>): Int {
        var wrote = 0
        list.forEach { raw ->
            val clean = raw.trimmed()
            if (!acceptable(clean)) return@forEach
            today.removeAll { it.bib == clean.bib }
            today += clean
            val known = master.indexOfFirst { it.bib == clean.bib }
            if (known >= 0) master[known] = clean
            wrote += 1
        }
        today.sortBy { it.bib }
        master.sortBy { it.bib }
        return wrote
    }

    fun writeSaved(id: String, list: List<Athlete>, replace: Boolean): Int {
        val index = saved.indexOfFirst { it.id == id }
        if (index < 0) return 0
        val current = if (replace) ArrayList() else ArrayList(saved[index].athletes)
        var wrote = 0
        list.forEach { raw ->
            val clean = raw.trimmed()
            if (!acceptable(clean)) return@forEach
            current.removeAll { it.bib == clean.bib }
            current += clean
            wrote += 1
        }
        current.sortBy { it.bib }
        saved[index] = saved[index].copy(athletes = current)
        return wrote
    }

    fun addSaved(title: String): String {
        val id = java.util.UUID.randomUUID().toString()
        val name = title.trim().ifBlank { "Список ${saved.size + 1}" }
        saved += SavedList(id, name, emptyList())
        if (selectedSaved == null) {
            selectedSaved = id
            source = RosterSource.SAVED
        }
        return id
    }

    fun selectSaved(id: String) {
        if (saved.none { it.id == id }) return
        selectedSaved = id
        source = RosterSource.SAVED
    }

    fun useToday() {
        source = RosterSource.TODAY
    }

    /** «Группа целиком» не выбирает первый сохранённый список сама. */
    fun useSaved() {
        source = RosterSource.SAVED
    }

    fun removeSaved(id: String) {
        saved.removeAll { it.id == id }
        if (selectedSaved == id) selectedSaved = null
    }

    fun clearMaster() {
        val bibs = master.map { it.bib }.toSet()
        master.clear()
        today.removeAll { it.bib in bibs }
    }

    private fun acceptable(clean: Athlete): Boolean =
        clean.complete && clean.bib != Cmd.TRIAL_BIB && clean.bib in 0..998

    fun setToday(bib: Int, on: Boolean) {
        if (!on) {
            today.removeAll { it.bib == bib }
            return
        }
        val known = master.firstOrNull { it.bib == bib } ?: return
        today.removeAll { it.bib == bib }
        today += known
        today.sortBy { it.bib }
    }

    /** Новый или исправленный спортсмен попадает и в общий список, и на сегодня. */
    fun upsert(athlete: Athlete): Boolean {
        val clean = athlete.trimmed()
        if (!acceptable(clean)) return false
        master.removeAll { it.bib == clean.bib }
        master += clean
        master.sortBy { it.bib }
        today.removeAll { it.bib == clean.bib }
        today += clean
        today.sortBy { it.bib }
        return true
    }

    fun remove(bib: Int) {
        master.removeAll { it.bib == bib }
        today.removeAll { it.bib == bib }
        order = order.filter { it != bib }
    }

    fun rememberOrder(bibs: List<Int>, exclusive: Boolean = false) {
        order = bibs
        exclusiveOrder = exclusive
    }

    /** «В начало», «в конец», «левее», «правее» — порядок очереди на сегодня. */
    fun move(bib: Int, place: String) {
        val orderNow = queue().map { it.bib }.toMutableList()
        val index = orderNow.indexOf(bib)
        if (index < 0) return
        orderNow.removeAt(index)
        when (place) {
            "first" -> orderNow.add(0, bib)
            "last" -> orderNow.add(bib)
            "left" -> orderNow.add(maxOf(0, index - 1), bib)
            "right" -> orderNow.add(minOf(orderNow.size, index + 1), bib)
            else -> return
        }
        order = orderNow
    }

    /** Пример списка для демо-режима — с теми же номерами, что «Пример тренировки». */
    fun addSample() {
        val list = listOf(
            Athlete(3, "Иванов", "Пётр", 2014, Gender.MALE, "II", "СШОР"),
            Athlete(7, "Смирнов", "Артём", 2014, Gender.MALE, "III"),
            Athlete(12, "Кузнецов", "Лев", 2014, Gender.MALE),
            Athlete(15, "Петрова", "Анна", 2013, Gender.FEMALE, "I", "Ski&Board Liberty"),
            Athlete(21, "Соколова", "Мария", 2013, Gender.FEMALE),
            Athlete(24, "Волков", "Даниил", 2013, Gender.MALE, "II"),
        )
        val id = addSaved(SAMPLE_TITLE)
        writeSaved(id, list, replace = true)
        selectSaved(id)
    }

    companion object {
        const val SAMPLE_TITLE = "Пример (демо)"

        /**
         * Строка как в iOS `Roster.parse`: «номер; Фамилия; Имя; год; пол; разряд; клуб»
         * или через пробелы. Возвращает принятых и число отброшенных строк с номером.
         */
        fun parse(text: String, year: Int = LocalDate.now().year): Pair<List<Athlete>, Int> {
            val years = Athlete.validYears(year)
            val out = ArrayList<Athlete>()
            var skipped = 0
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty()) continue
                val parts = when {
                    line.contains('\t') -> line.split('\t')
                    line.contains(';') -> line.split(';')
                    else -> line.split(' ').filter { it.isNotEmpty() }
                }.map { it.trim() }
                val bib = parts.getOrNull(0)?.filter { it.isDigit() }?.toIntOrNull()
                val born = parts.getOrNull(3)?.filter { it.isDigit() }?.toIntOrNull()
                val gender = parts.getOrNull(4)?.let { Gender.parse(it) }
                if (parts.size < 5 || bib == null || bib !in 0..999 || born == null || born !in years || gender == null) {
                    if (bib != null) skipped += 1
                    continue
                }
                val athlete = Athlete(
                    bib = bib,
                    lastName = parts[1],
                    firstName = parts[2],
                    birthYear = born,
                    gender = gender,
                    rank = parts.getOrNull(5).orEmpty(),
                    club = parts.drop(6).filter { !it.contains("г.р.") }.joinToString(" ").trim(),
                ).trimmed()
                if (!athlete.complete) {
                    skipped += 1
                    continue
                }
                out.removeAll { it.bib == athlete.bib }
                out += athlete
            }
            return out.sortedBy { it.bib } to skipped
        }
    }
}

/**
 * Поиск на «Спортсмены». Номер на экране — три цифры («001»), а в памяти это 1.
 * «001» и «0» ищут по этой записи, «Прозорова» — по фамилии и имени.
 */
object AthleteSearch {
    fun matches(name: String, bib: Int, query: String): Boolean {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return true
        if (name.lowercase().contains(needle)) return true
        if (needle.any { !it.isDigit() }) return false
        return Cmd.pad(bib, 3).contains(needle) || bib.toString().contains(needle)
    }
}

data class StoredRoster(
    val master: List<Athlete> = emptyList(),
    val today: List<Athlete> = emptyList(),
    val order: List<Int> = emptyList(),
    val exclusive: Boolean = false,
    val saved: List<SavedList>? = emptyList(),
    val source: String? = "today",
    val selectedSaved: String? = null,
)
