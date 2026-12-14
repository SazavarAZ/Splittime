package ru.fotofinish.splittime.protocol

/** Событие «@pult …» — разбор как iOS `PultEvent.parse`. */
sealed class PultEvent {
    data object Online : PultEvent()
    data object Offline : PultEvent()
    data object None : PultEvent()
    data class Status(val online: Boolean, val millivolts: Int?, val charging: Boolean) : PultEvent()
    data class Queued(val bib: Int, val seconds: Int) : PultEvent()
    data class Removed(val bib: Int) : PultEvent()
    data class Countdown(val bib: Int) : PultEvent()
    data class Started(val bib: Int, val early: Boolean, val ageSeconds: Double?) : PultEvent()
    data class Finished(val bib: Int, val result: String) : PultEvent()
    data class Dnf(val bib: Int) : PultEvent()
    data object Resync : PultEvent()
    data object CourseReset : PultEvent()
    data class Command(val text: String) : PultEvent()
    data class Version(val text: String) : PultEvent()
    data class Course(val items: List<Pair<Int, Int>>) : PultEvent()
    data class Other(val text: String) : PultEvent()

    companion object {
        fun parse(payload: String): PultEvent {
            val p = payload.split(' ').filter { it.isNotEmpty() }
            val head = p.firstOrNull() ?: return Status(online = false, millivolts = null, charging = false)
            fun num(i: Int) = p.getOrNull(i)?.toIntOrNull()
            return when (head) {
                "online", "offline" -> {
                    if (p.size == 1) return if (head == "online") Online else Offline
                    val mv = p.getOrNull(1)?.replace("mV", "")?.toIntOrNull()
                    Status(head == "online", mv, p.contains("charging"))
                }
                "none" -> None
                "Q" -> num(1)?.let { Queued(it, num(2) ?: 0) } ?: Other(payload)
                "X" -> num(1)?.let { Removed(it) } ?: Other(payload)
                "G" -> num(1)?.let { Countdown(it) } ?: Other(payload)
                "S" -> {
                    val bib = num(1) ?: return Other(payload)
                    val age = p.drop(2).firstOrNull { it.startsWith("a") }
                        ?.drop(1)?.toDoubleOrNull()
                        ?.let { it / 10.0 }
                        ?.takeIf { it.isFinite() && it >= 0 }
                    Started(bib, p.contains("early"), age)
                }
                "F" -> num(1)?.let { Finished(it, if (p.size > 2) p.drop(2).joinToString(" ") else "") } ?: Other(payload)
                "N" -> num(1)?.let { Dnf(it) } ?: Other(payload)
                "R" -> Resync
                "C" -> CourseReset
                "cmd" -> Command(p.drop(1).joinToString(" "))
                "V" -> if (p.size > 1) Version(p.drop(1).joinToString(" ")) else Other(payload)
                "O" -> num(1)?.let { Other("трасса пульта полна — № ${Cmd.pad(it, 3)} убран из его списка") } ?: Other(payload)
                "K" -> Course(
                    p.drop(1).mapNotNull { item ->
                        val kv = item.split(':')
                        val bib = kv.getOrNull(0)?.toIntOrNull()
                        val sec = kv.getOrNull(1)?.toIntOrNull()
                        if (kv.size == 2 && bib != null && bib > 0 && sec != null && sec >= 0) bib to sec else null
                    },
                )
                else -> Other(payload)
            }
        }
    }
}

data class PultQueueItem(val bib: Int, var seconds: Int)

data class PultFinish(val bib: Int, val result: String)

class PultState {
    var known: Boolean = false
    var online: Boolean = false
    var millivolts: Int? = null
    var charging: Boolean = false
    val queue = ArrayList<PultQueueItem>()
    val onCourse = ArrayList<Int>()
    var waitingGate: Int? = null
    var waitingGateAt: Long? = null
    var resyncAt: Long? = null
    var firmware: String? = null
    val events = ArrayDeque<String>()
    val results = ArrayList<PultFinish>()

    /** Пульт ведёт старты: очередь, калитка, трасса или только что переподключился (5 с). */
    fun ownsStarts(now: Long, demo: Boolean): Boolean {
        if (demo || !online) return false
        if (queue.isNotEmpty() || waitingGate != null || onCourse.isNotEmpty()) return true
        val at = resyncAt ?: return false
        return now - at < 5_000
    }

    fun clearEvents() {
        events.clear()
    }

    fun apply(event: PultEvent, now: Long): String? {
        val text = react(event, now)
        if (!text.isNullOrBlank()) {
            events.addFirst(text)
            while (events.size > 80) events.removeLast()
        }
        if (event is PultEvent.Finished) {
            results.add(0, PultFinish(event.bib, event.result.ifBlank { "—" }))
            while (results.size > 20) results.removeAt(results.lastIndex)
        }
        return text
    }

    private fun react(event: PultEvent, now: Long): String? = when (event) {
        PultEvent.Online -> {
            known = true; online = true; "пульт на связи"
        }
        PultEvent.Offline -> {
            online = false; "пульт пропал со связи"
        }
        PultEvent.None -> {
            known = false; online = false; null
        }
        is PultEvent.Status -> {
            known = true; online = event.online; millivolts = event.millivolts; charging = event.charging; null
        }
        is PultEvent.Queued -> {
            known = true
            val i = queue.indexOfFirst { it.bib == event.bib }
            if (i >= 0) queue[i].seconds = event.seconds else queue += PultQueueItem(event.bib, event.seconds)
            "№${event.bib} в очереди, интервал ${event.seconds} с"
        }
        is PultEvent.Removed -> {
            queue.removeAll { it.bib == event.bib }
            if (waitingGate == event.bib) {
                waitingGate = null
                waitingGateAt = null
            }
            "№${event.bib} убран из очереди"
        }
        is PultEvent.Countdown -> {
            waitingGate = event.bib
            waitingGateAt = now
            "№${event.bib}: сигнал СТАРТ, ждём калитку"
        }
        is PultEvent.Started -> {
            queue.removeAll { it.bib == event.bib }
            if (waitingGate == event.bib) {
                waitingGate = null
                waitingGateAt = null
            }
            onCourse.removeAll { it == event.bib }
            onCourse += event.bib
            if (event.early) "№${event.bib} ушёл РАНО (до конца отсчёта)" else "№${event.bib} стартовал"
        }
        is PultEvent.Finished -> {
            onCourse.removeAll { it == event.bib }
            "№${event.bib} финиш ${event.result}"
        }
        is PultEvent.Dnf -> {
            onCourse.removeAll { it == event.bib }
            "№${event.bib} сошёл"
        }
        PultEvent.Resync -> {
            known = true
            online = true
            queue.clear()
            waitingGate = null
            waitingGateAt = null
            resyncAt = now
            "пульт подключился"
        }
        PultEvent.CourseReset -> {
            onCourse.clear()
            waitingGate = null
            waitingGateAt = null
            "сброс на пульте: трасса очищена"
        }
        is PultEvent.Command -> "пульт → датчик: ${event.text}"
        is PultEvent.Version -> {
            known = true
            firmware = event.text
            "прошивка пульта ${event.text}"
        }
        is PultEvent.Course -> {
            onCourse.clear()
            onCourse += event.items.map { it.first }
            if (event.items.isEmpty()) "пульт: на трассе никого"
            else "пульт: на трассе " + event.items.joinToString(", ") { Cmd.pad(it.first, 3) }
        }
        is PultEvent.Other -> event.text
    }

    fun courseLabel(): String? {
        if (!known) return null
        if (!online) return "Пульт пропал со связи"
        if (onCourse.isEmpty() && queue.isEmpty() && waitingGate == null) return "Пульт на связи, на трассе никого"
        val riding = onCourse.joinToString(", ") { "№ ${Cmd.pad(it, 3)}" }
        val gate = waitingGate?.let { " · ждёт калитку № ${Cmd.pad(it, 3)}" }.orEmpty()
        val queued = if (queue.isEmpty()) "" else " · в очереди " + queue.joinToString(", ") { Cmd.pad(it.bib, 3) }
        return "Пульт: $riding$gate$queued".trim()
    }
}

fun pultVersionAtLeast(text: String?, major: Int, minor: Int): Boolean {
    val head = text?.split(' ')?.firstOrNull() ?: return false
    val parts = head.split('.')
    val a = parts.getOrNull(0)?.toIntOrNull() ?: return false
    val b = parts.getOrNull(1)?.toIntOrNull() ?: 0
    return if (a != major) a > major else b >= minor
}
