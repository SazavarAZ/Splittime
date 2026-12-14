package ru.fotofinish.splittime.protocol

import java.util.Calendar

/**
 * Протокол FIS, как `FISXMLExport` на iPhone: `Fisresults`, пустые Fiscode и Codex.
 * Время — `TimeFormat.format`. Пробный номер 999 в файл не входит.
 */
object FisXml {
    fun make(
        results: List<ProtocolEntry>,
        athlete: (Int) -> Athlete?,
        at: Long,
        bySum: Boolean = false,
        event: String = "",
    ): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = at
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val season = if (month >= 7) year + 1 else year
        val rows = results.filter { it.bib != Cmd.TRIAL_BIB }
        val named = rows.filter { it.bib != null }.groupBy { it.bib!! }
        val loose = rows.filter { it.bib == null }
        val genders = named.keys.mapNotNull { athlete(it)?.gender }.toSet()
        val raceGender = when {
            genders.size == 1 && genders.first() == Gender.FEMALE -> "W"
            genders.size == 1 && genders.first() == Gender.MALE -> "M"
            else -> "A"
        }
        fun person(bib: Int, runs: List<ProtocolEntry>): Person {
            val ordered = runs.sortedBy { it.at }
            val times = ordered.mapNotNull { TrainingBoard.countingSeconds(it) }.map { FisTime.hundredths(it) }
            val status = when {
                ordered.any { it.display.equals("DSQ", ignoreCase = true) } -> "DSQ"
                ordered.any { it.display.equals("DNS", ignoreCase = true) } -> "DNS"
                else -> "DNF"
            }
            return Person(bib, times, status)
        }
        val people = named.map { (bib, runs) -> person(bib, runs) } + loose.map { person(0, listOf(it)) }
        fun total(times: List<Double>): Double? {
            if (times.isEmpty()) return null
            if (!bySum) return times.min()
            val best = times.sorted().take(2)
            return if (best.size >= 2) best[0] + best[1] else times[0]
        }
        val ranked = people.mapNotNull { person -> total(person.times)?.let { person to it } }
            .sortedBy { it.second }
        val leader = ranked.firstOrNull()?.second
        val rankedBibs = ranked.map { it.first.bib }.toSet()
        val xml = StringBuilder()
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<Fisresults>\n")
        xml.append("  <Raceheader Sector=\"AL\" Gender=\"$raceGender\">\n")
        xml.append("    <Season>$season</Season>\n    <Codex></Codex>\n    <Nation>RUS</Nation>\n")
        xml.append("    <Discipline>GS</Discipline>\n    <Category></Category>\n    <Type>Unofficial</Type>\n")
        xml.append("    <Racedate><Day>$day</Day><Month>$month</Month><Year>$year</Year></Racedate>\n")
        val eventName = event.trim()
        if (eventName.isNotEmpty() && eventName != "Все виды") {
            xml.append("    <Eventname>${esc(eventName)}</Eventname>\n")
        }
        xml.append("  </Raceheader>\n  <AL_race>\n    <AL_classified>\n")
        var rank = 0
        var prev: Double? = null
        ranked.forEachIndexed { index, (person, time) ->
            val same = prev != null && kotlin.math.abs(prev!! - time) <= 0.0005
            if (!same) rank = index + 1
            prev = time
            xml.append("      <AL_ranked Status=\"QLF\">\n        <Rank>$rank</Rank>\n        <Order>${index + 1}</Order>\n")
            xml.append("        <Bib>${person.bib}</Bib>\n")
            xml.append(competitor(athlete(person.bib)))
            xml.append("        <AL_result>\n")
            person.times.forEachIndexed { run, seconds ->
                xml.append("          <Timerun${run + 1}>${TimeFormat.format(seconds)}</Timerun${run + 1}>\n")
            }
            xml.append("          <Totaltime>${TimeFormat.format(time)}</Totaltime>\n")
            xml.append("          <Diff>${TimeFormat.format(time - (leader ?: time))}</Diff>\n")
            xml.append("        </AL_result>\n      </AL_ranked>\n")
        }
        xml.append("    </AL_classified>\n    <AL_notclassified>\n")
        people.filter { it.bib !in rankedBibs }.forEach { person ->
            val status = person.status
            xml.append("      <AL_notranked Status=\"$status\">\n        <Run>${person.times.size + 1}</Run>\n")
            xml.append("        <Bib>${person.bib}</Bib>\n")
            xml.append(competitor(athlete(person.bib)))
            if (person.times.isNotEmpty()) {
                xml.append("        <AL_result>\n")
                person.times.forEachIndexed { run, seconds ->
                    xml.append("          <Timerun${run + 1}>${TimeFormat.format(seconds)}</Timerun${run + 1}>\n")
                }
                xml.append("        </AL_result>\n")
            }
            xml.append("      </AL_notranked>\n")
        }
        xml.append("    </AL_notclassified>\n  </AL_race>\n</Fisresults>\n")
        return xml.toString()
    }

    private data class Person(val bib: Int, val times: List<Double>, val status: String)

    private fun competitor(athlete: Athlete?): String {
        val last = esc((athlete?.lastName ?: "").uppercase())
        val first = esc(athlete?.firstName ?: "")
        val gender = when (athlete?.gender) {
            Gender.FEMALE -> "          <Gender>F</Gender>\n"
            Gender.MALE -> "          <Gender>M</Gender>\n"
            null -> ""
        }
        val year = athlete?.birthYear?.takeIf { it > 0 }?.let { "          <Yearofbirth>$it</Yearofbirth>\n" }.orEmpty()
        val club = athlete?.club?.takeIf { it.isNotEmpty() }?.let { "          <Clubname>${esc(it)}</Clubname>\n" }.orEmpty()
        return "        <Competitor>\n          <Fiscode></Fiscode>\n" +
            "          <Lastname>$last</Lastname>\n          <Firstname>$first</Firstname>\n" +
            gender + "          <Nation>RUS</Nation>\n" + year + club +
            "        </Competitor>\n"
    }

    private fun esc(text: String) = text
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
