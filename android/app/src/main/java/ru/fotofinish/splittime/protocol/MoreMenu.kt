package ru.fotofinish.splittime.protocol

/**
 * Меню «Ещё», «Настройки» и «?» — те же названия, подписи и порядок, что `MoreTab`,
 * `SettingsTopic` и `HubView` на iPhone.
 */
data class MenuRow(
    val id: String,
    val title: String,
    val subtitle: String,
    val symbol: String,
    val wide: Boolean = false,
)

object MoreMenu {
    val parents = MenuRow("parents", "Страница для родителей", "QR-код, ссылка, Telegram-канал", "qrcode", wide = true)
    val roster = MenuRow("roster", "Список спортсменов", "добавить, изменить данные, импорт", "person.crop.circle.badge.plus", wide = true)
    val stats = MenuRow("stats", "Статистика", "по тренировкам", "chart.xyaxis.line")
    val today = MenuRow("today", "Тренировка и соревнование", "настройки, старт-лист", "flag.checkered")
    val trial = MenuRow("trial", "Пробный заезд", "калитка → финиш", "figure.skiing.downhill")
    val readiness = MenuRow("readiness", "Готовность", "мост, датчики, заряд", "checkmark.shield.fill")
    val pult = MenuRow("pult", "Пульт", "очередь, интервалы", "keyboard")
    val settings = MenuRow("settings", "Настройки", "до, во время, после", "gearshape.fill")

    fun tiles(pultSeen: Boolean): List<MenuRow> = listOf(parents, roster) + grid(pultSeen)

    fun grid(pultSeen: Boolean): List<MenuRow> = buildList {
        add(stats)
        add(today)
        add(trial)
        add(readiness)
        if (pultSeen) add(pult)
        add(settings)
    }
}

object SettingsMenu {
    val link = MenuRow("link", "Мост и связь", "Пароль моста, конец строки, автоподключение", "wifi")
    val sensor = MenuRow("sensor", "Датчик", "Режим работы, калитка, лидар, система, табло", "dot.radiowaves.left.and.right")
    val service = MenuRow("service", "Часы и диагностика", "Дата и время датчика, аккумулятор, версия прошивки", "clock.arrow.circlepath")
    val race = MenuRow("race", "Гонка и спортсмены", "Режим гонки, списки спортсменов", "flag.checkered")
    val phone = MenuRow("phone", "Этот телефон", "На старте или на финише, тема «Снег», перчатки, кнопки громкости", "iphone")
    val sound = MenuRow("sound", "Звук и голос", "Объявление результата, вызов на старт, сигнал на финише", "speaker.wave.2.fill")
    val data = MenuRow("data", "Результаты и данные", "Для родителей, Яндекс Диск, копия данных, логотип", "tray.full.fill")

    val trial = MenuRow("trial", "Пробный заезд", "Мост, датчики, радио, табло, калитка и финишный луч — по шагам", "figure.skiing.downhill")
    val readiness = MenuRow("readiness", "Готовность системы", "Мост, датчики, табло, радио, заряд — зелёное, жёлтое, красное", "checkmark.shield.fill")
    val pult = MenuRow("pult", "Выносной пульт", "Очередь, интервалы, связь", "keyboard")

    fun before(): List<MenuRow> = listOf(trial, link, sensor, service, race, phone)
    fun during(pultSeen: Boolean): List<MenuRow> = buildList {
        add(readiness)
        if (pultSeen) add(pult)
        add(sound)
    }
    fun after(): List<MenuRow> = listOf(data)
}

object HubMenu {
    val guides = MenuRow("guides", "Инструкции", "Как начать, мост, пульт, калитка, вопросы", "book.fill")
    val settings = MenuRow("settings", "Настройки", "По темам: гонка, телефон, звук, данные, датчик, мост", "slider.horizontal.3")
    val sensor = MenuRow("connect", "Датчик", "Подключить мост и датчик, демо-режим", "dot.radiowaves.left.and.right")
    val parents = MenuRow("parents", "Страница для родителей", "Страница для родителей по QR-коду", "qrcode")
    val tiles = listOf(guides, settings, sensor, parents)
}

/** Системная «Назад» на вложенных экранах «Ещё»: тот же шаг, что кнопка «Назад». Пустая страница — вкладка «Ещё». */
object MoreBack {
    data class Place(val page: String?, val topic: String?)

    fun pop(page: String?, topic: String?): Place {
        if (page == "settings" && topic != null) return Place("settings", null)
        return Place(null, null)
    }

    /** Один шаг назад по стопке экранов «Ещё»: пробный заезд возвращает в «Настройки», режим — в «Гонку». */
    fun popStack(stack: List<String>): List<String> =
        if (stack.isEmpty()) emptyList() else stack.dropLast(1)
}

object GuideMenu {
    val groups = listOf(
        "Начало работы",
        "Подключение",
        "Тренировка и гонка",
        "Соревнования",
        "Результаты и данные",
        "Если что-то не так",
    )
}

/** Команды «Отправить все настройки»: без номера системы и номера датчика, как `allCommands` на iPhone. */
object SensorSetup {
    fun allCommands(mode: List<String>, settings: SensorSettings, lidarCm: Int?): List<String> {
        val out = ArrayList(mode)
        out += Cmd.board(settings.board.coerceIn(0, 3))
        out += Cmd.sensor(settings.external)
        out += Cmd.contacts(settings.contactsOpen)
        if (lidarCm != null) out += Cmd.width(lidarCm.coerceIn(10, 999))
        return out
    }
}

/**
 * Кнопки громкости на «Тренировке», пока этот телефон на старте и тренировка идёт.
 * «+» — СТАРТ, «−» — окно «сошёл» для первого на трассе. Сама команда отсюда не уходит.
 */
object VolumeStart {
    enum class Action { IGNORE, START, DNF }

    fun action(enabled: Boolean, trainingOpen: Boolean, roleStart: Boolean, up: Boolean): Action {
        if (!enabled || !trainingOpen || !roleStart) return Action.IGNORE
        return if (up) Action.START else Action.DNF
    }
}

/** CSV протокола. Строка с № 999 не попадает в файл. */
object ProtocolTable {
    fun csv(rows: List<ProtocolEntry>): String {
        val lines = ArrayList<String>()
        lines += "Номер;Время;Режим;Примечание"
        for (row in rows) {
            if (row.bib == Cmd.TRIAL_BIB) continue
            val bib = row.bib?.toString().orEmpty()
            val note = row.note.replace(';', ',')
            lines += "$bib;${row.display};${row.mode};$note"
        }
        return lines.joinToString("\n")
    }
}
