package ru.fotofinish.splittime.protocol

/**
 * JSON общей сессии, который iPhone читает с `GET /session.json?k=…`.
 * Даты — миллисекунды, как `CoachSessionPayload.encode`.
 */
object SessionPage {
    fun json(
        title: String,
        coach: String,
        updated: Long,
        results: List<ProtocolEntry>,
        course: List<Starter>,
        competition: String?,
        roster: List<Athlete>,
        today: List<Int>,
    ): String {
        val rows = results.joinToString(",") { row ->
            val id = ResultIds.of(row)
            val athlete = row.bib?.toString() ?: "null"
            val seconds = row.seconds?.let { "%.3f".format(java.util.Locale.ROOT, it) }
            """{"id":"$id","date":${row.at},"athlete":$athlete,"mode":${q(row.mode)},"text":${q(row.display)},"demo":${row.demo}}"""
                .let { if (seconds != null) it else it }
        }
        val riding = course.joinToString(",") { s ->
            val crossed = s.crossedAt?.toString() ?: "null"
            """{"bib":${s.bib},"startedAt":${s.armedAt},"crossedAt":$crossed}"""
        }
        val people = roster.joinToString(",") { a ->
            """{"bib":${a.bib},"lastName":${q(a.lastName)},"firstName":${q(a.firstName)},"birthYear":${a.birthYear},"gender":${q(a.gender.mark)}}"""
        }
        val comp = competition?.let { q(it) } ?: "null"
        return """{"version":1,"title":${q(title)},"coach":${q(coach)},"updated":$updated,"results":[$rows],"onCourse":[$riding],"conditions":{"track":"","weather":"","temperature":"","wax":"","note":""},"competition":$comp,"roster":[$people],"today":[${today.joinToString(",")}]}"""
    }

    fun html(title: String, results: List<ProtocolEntry>, course: List<Starter>): String {
        val rows = results.joinToString("") { row ->
            val bib = row.bib?.let { Cmd.pad(it, 3) } ?: "—"
            "<tr><td>$bib</td><td>${esc(row.display)}</td><td>${esc(row.note)}</td></tr>"
        }
        val riding = if (course.isEmpty()) "на трассе никого" else course.joinToString(", ") { "№ ${Cmd.pad(it.bib, 3)}" }
        return """<!DOCTYPE html><html lang="ru"><meta charset="utf-8"><title>${esc(title)}</title>
<body><h1>${esc(title)}</h1><p>$riding</p>
<table><tr><th>Номер</th><th>Результат</th><th></th></tr>$rows</table></body></html>"""
    }

    private fun q(text: String): String = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    private fun esc(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}

/** UUID строки результата: свой, если записан, иначе устойчивый UUID из числового id. */
object ResultIds {
    private val pattern = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    fun isUuid(text: String) = pattern.matches(text)

    fun of(row: ProtocolEntry): String = row.uuid?.takeIf(::isUuid) ?: stable(row.id)

    /** Старые записи без своего UUID остаются тем же идентификатором между запусками. */
    fun stable(id: Long) = "%08x-0000-4000-8000-%012x".format(0, id)
}

/** «@operator allow / deny / force» и « force» у общих команд, когда на мосту несколько телефонов. */
object OperatorGate {
    private val SHARED = listOf("@connect", "@disconnect", "@forget", "@scan", "@logclear", "@setpass", "@wifi sta", "@wifi ap", "@wifi appass")

    fun allow() = "@operator allow"
    fun deny() = "@operator deny"
    fun ask() = "@operator force"

    fun bridgeCommand(command: String, phones: Int, observer: Boolean): String? {
        val lower = command.lowercase()
        val shared = SHARED.any { lower.startsWith(it) }
        if (!shared || phones <= 1 || lower.endsWith(" force")) return command
        if (observer) return null
        return "$command force"
    }
}
