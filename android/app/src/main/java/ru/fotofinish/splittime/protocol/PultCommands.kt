package ru.fotofinish.splittime.protocol

/**
 * Команды выносному пульту через мост. Те же строки, что iOS `BLEManager`:
 * `@pult Z`, `I`, `Q`, `X`, `L`, `O`, `W`, `R`.
 */
object PultCommands {
    const val QUEUE_MAX = 60
    const val CHUNK = 40

    const val CLEAR_COURSE = "@pult C"
    fun applyAll(seconds: Int) = "@pult Z $seconds"
    fun setInterval(bib: Int, seconds: Int) = "@pult I $bib $seconds"
    fun enqueue(bib: Int) = "@pult Q $bib"
    fun remove(bib: Int) = "@pult X $bib"
    fun correctFinish(was: Int, now: Int) = "@pult W $was $now"
    fun refresh() = listOf("@pult", "@pult R")

    /**
     * Номера в очередь: порядок списка, без повторов, без № 999, без тех, кто на трассе.
     * При добавлении — ещё и без тех, кто уже в очереди. Не больше, чем поместится.
     */
    fun startList(bibs: List<Int>, replace: Boolean, queue: List<Int>, onCourse: Set<Int>): List<Int> {
        val seen = HashSet<Int>()
        if (!replace) seen += queue
        seen += onCourse
        val room = QUEUE_MAX - if (replace) 0 else queue.size
        val out = ArrayList<Int>()
        for (bib in bibs) {
            if (bib <= 0 || bib == Cmd.TRIAL_BIB || bib in seen) continue
            if (out.size >= room) break
            seen += bib
            out += bib
        }
        return out
    }

    /** «L r …» заменяет очередь, продолжение и «в конец» — «L a». По 40 номеров. */
    fun listCommands(bibs: List<Int>, replace: Boolean): List<String> {
        if (bibs.isEmpty()) return if (replace) listOf("@pult L r") else emptyList()
        return bibs.chunked(CHUNK).mapIndexed { index, part ->
            val mode = if (replace && index == 0) "r" else "a"
            "@pult L $mode " + part.joinToString(" ")
        }
    }

    /**
     * Что отправить пульту. Прошивка 2.2 и новее понимает «L», старая — по одному номеру.
     * Пустой список при замене на новом пульте всё равно шлёт «L r».
     */
    fun planStartList(
        bibs: List<Int>,
        replace: Boolean,
        queue: List<Int>,
        onCourse: Set<Int>,
        takesList: Boolean,
    ): List<String> {
        val list = startList(bibs, replace, queue, onCourse)
        if (list.isEmpty() && !replace) return emptyList()
        if (takesList) return listCommands(list, replace)
        val cmds = ArrayList<String>()
        if (replace) queue.forEach { cmds += remove(it) }
        list.forEach { cmds += enqueue(it) }
        return cmds
    }

    fun pushIntervals(defaultSeconds: Int, intervals: Map<Int, Int>): List<String> {
        val cmds = ArrayList<String>()
        cmds += applyAll(defaultSeconds)
        intervals.toSortedMap().forEach { (bib, seconds) -> cmds += setInterval(bib, seconds) }
        cmds += "@pult R"
        return cmds
    }

    /**
     * «@pult O 7:12 12:5». Не длиннее 200 символов после «@pult O»:
     * лишние — самые ранние старты, обрезание посреди записи пульту не уходит.
     */
    fun courseCommand(list: List<Pair<Int, Int>>): String {
        val items = list.takeLast(30).map { "${it.first}:${maxOf(0, it.second)}" }.toMutableList()
        while (items.joinToString(" ").length > 200 && items.isNotEmpty()) items.removeAt(0)
        return (listOf("@pult O") + items).joinToString(" ")
    }
}
