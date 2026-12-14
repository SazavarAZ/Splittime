package ru.fotofinish.splittime.protocol

/**
 * Видимые фразы экранов, которые на iPhone звучат иначе.
 * Плейсхолдеры и «телефон» вместо «iPhone» здесь не нужны: это готовые строки.
 */
object ScreenCopy {
    const val CAN_START = "Можно стартовать — датчик на связи"
    const val CANNOT_OTHER_PHONE = "Пока нельзя: стартует другой телефон"
    const val CANNOT_NO_SENSOR = "Пока нельзя: мост не видит датчик"
    const val CANNOT_NO_BRIDGE = "Пока нельзя: нет связи с мостом"
    const val DEMO_TITLE = "ДЕМО-РЕЖИМ"
    const val DEMO_BODY = "Датчик не нужен: старт и финиш имитируются, время — как на настоящей трассе."

    const val OVERRIDE_CONFIRM = "Стартовать — его время пропадёт"
    const val OVERRIDE_BODY =
        "В этом режиме датчик ведёт одного спортсмена: новый старт сбросит его секундомер. Для нескольких на трассе выберите режим «Последовательный старт»."

    const val TRIAL_BIB_BODY = "Финиш с этим номером не попадает в протокол. Дайте спортсмену другой номер."

    const val PROTOCOL_EMPTY =
        "За выбранный период результатов нет. Статистика появится после первых попыток на вкладке «Тренировка»."
    const val STATS_EMPTY_TRAINING = "Результатов в текущей тренировке пока нет."
    const val STATS_EMPTY = "Пока нет тренировок с результатами."
    const val BOARD_WAITING =
        "Ждём первый финиш: лучший — зелёным, худший — красным, справа — отставание."
    const val WATCH_EMPTY_COURSE = "На трассе никого. Результаты появятся на табло сами."
    const val CLIPS_EMPTY = "Роликов пока нет."
    const val START_ORDER_EMPTY = "Пока пусто"
    const val TWO_COURSES_EMPTY = "Пока нет результатов"
    const val PULT_EVENTS_EMPTY = "Событий пока нет"
    const val SAVED_LISTS_EMPTY = "Предварительных списков ещё нет — создайте первый."
    const val ROSTER_EMPTY =
        "Общий список пуст. Добавьте спортсменов здесь или загрузите список из файла Excel или CSV кнопкой выше."
    const val ROSTER_SEARCH_EMPTY = "Никого не найдено"
    const val SEASON_PICK = "Выберите ориентир — ровесника или чуть старше."
    const val SEASON_NONE = "Общих тренировок с ориентиром пока нет."
    const val LINK_LOG_EMPTY = "Здесь будут команды и ответы датчика"
    const val CAMERA_DENIED = "Нет доступа к камере. Разрешите: Настройки → СплитТайм SBL → Камера."
    const val FIS_SUM =
        "Слалом / гигант: места по сумме попыток. Время в протоколе — до сотых без округления (FIS), равное время — одно место."
    const val DELETE_PAST =
        "Отменить нельзя. Чтобы сохранить их, сначала выгрузите их: «Весь протокол» → кнопка выгрузки → CSV."
    const val DSQ_FOOTER =
        "Время сохраняется — DSQ можно снять смахиванием влево. В протоколе спортсмен без места в этой попытке, причина — в CSV и на странице результатов."
    const val DELETE_ATTEMPT_BUTTON = "Удалить попытку"
    const val DELETE_ATTEMPT_BODY = "Восстановить её будет нельзя."
    const val DELETE_PROTOCOL_BODY =
        "Результаты пропадут из протокола, табло и статистики, восстановить их нельзя. Если протокол может понадобиться — сначала выгрузите его (значок вверху справа)."
    const val PULT_REPLACE_BODY = "Номера, которые сейчас в очереди пульта, будут убраны."

    fun attemptsUsed(count: Int) = "В этом соревновании у каждого $count попытки."

    fun dnfTitle(bib: Int, name: String?): String {
        val who = if (name.isNullOrBlank()) "№ ${Cmd.pad(bib, 3)}" else "№ ${Cmd.pad(bib, 3)} · $name"
        return "$who — сошёл или не стартовал?"
    }

    fun deletePast(count: Int) = "Будет удалено результатов: $count. $DELETE_PAST"

    fun deleteProtocolTitle(period: String, mode: String) = "Удалить протокол «$period · $mode»?"

    fun deleteProtocolButton(count: Int) = "Удалить $count ${resultsWord(count)} — насовсем"

    fun deleteAttemptTitle(name: String?, time: String?) =
        "Удалить попытку ${listOfNotNull(name?.takeIf { it.isNotBlank() }, time?.takeIf { it.isNotBlank() }).joinToString(" · ")}?".let {
            if (it.endsWith(" ?") || it.endsWith("·?")) "Удалить попытку?" else it
        }

    fun attemptAsk(body: String): Pair<String, String> {
        val number = Regex("Попытка (\\d+)").find(body)?.groupValues?.getOrNull(1)
        return if (number == null) "Начать попытку?" to "Начать" else "Начать попытку $number?" to "Начать попытку $number"
    }

    /** Демо прячется, пока идёт тренировка, есть свежий результат или тренировка только что закончилась. */
    fun canShowSample(trainingOpen: Boolean, recentReal: Boolean, endedWithinWindow: Boolean) =
        !trainingOpen && !recentReal && !endedWithinWindow

    fun resultsWord(count: Int): String {
        val n = kotlin.math.abs(count) % 100
        val tail = n % 10
        return when {
            n in 11..14 -> "результатов"
            tail == 1 -> "результат"
            tail in 2..4 -> "результата"
            else -> "результатов"
        }
    }
}
