package ru.fotofinish.splittime.protocol

/**
 * Лента 58 или 80 мм, как `ReceiptPrint` на iPhone.
 * На iPhone печать открывает AirPrint. Здесь то же содержимое уходит в системное окно печати Android.
 * Команды принтеру в протоколе моста нет, ESC/POS нет.
 */
object ReceiptRibbon {
    enum class Width(val mm: Int) {
        MM58(58),
        MM80(80),
        ;

        val title: String get() = "$mm мм"
        fun points(): Double = mm * 72.0 / 25.4
        fun dashes(): Int = if (this == MM58) 32 else 44
        fun fontSize(): Int = if (this == MM58) 8 else 10
    }

    fun lines(items: List<ProtocolEntry>, athlete: (Int) -> Athlete?): List<String> =
        FederationProtocol.lines(items, athlete).map { line ->
            val place = line.place?.let { "$it." } ?: "—"
            val bib = line.bib?.let { "№${Cmd.pad(it, 3)}" }.orEmpty()
            ("$place $bib ${line.name}").trim() + "\t" + line.result
        }
}
