package ru.fotofinish.splittime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.fotofinish.splittime.link.FinishRecorder
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.FinishEdit
import ru.fotofinish.splittime.protocol.LiveBoard
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ProtocolMenu
import ru.fotofinish.splittime.protocol.ResultIds
import ru.fotofinish.splittime.protocol.SessionCodes
import ru.fotofinish.splittime.protocol.SharedSession
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.TwoCoursesMerge
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Общая сессия для тренеров, просмотр чужой сессии и две трассы — CoachSession.swift и TwoCourses.swift. */

private val courseBlue = Color(0xFF0091FF)
private val purple = Color(0xFFDB34F2)

/** Экран поверх всего, как `.fullScreenCover`. */
@Composable
internal fun FullCover(onClose: () -> Unit, content: @Composable () -> Unit) = Dialog(
    onDismissRequest = onClose,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
) { Box(Modifier.fillMaxSize().background(RaceColors.background)) { content() } }

/** Заголовок, «Отмена» и само действие: `.confirmationDialog`. */
@Composable
private fun Confirm(title: String, message: String?, action: String, danger: Boolean = true, onClose: () -> Unit, onAction: () -> Unit) = RaceAlert(
    onDismissRequest = onClose,
    title = { Text(title, color = RaceColors.text) },
    text = message?.let { { Text(it, color = RaceColors.secondary) } },
    confirmButton = { TextButton(onClick = { onAction(); onClose() }) { Text(action, color = if (danger) RaceColors.worst else RaceColors.accent) } },
    dismissButton = { TextButton(onClick = onClose) { Text("Отмена", color = RaceColors.text) } },
)

@Composable
internal fun CoachPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(vm.pref("coach.name")) }
    var code by remember { mutableStateOf("") }
    var recent by remember { mutableStateOf(vm.coachRecent()) }
    var watching by remember { mutableStateOf<List<String>?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var urls by remember { mutableStateOf(vm.coachUrls()) }
    var link by remember { mutableStateOf(vm.coachLink()) }
    LaunchedEffect(vm.coachSharing, ui.coachCode) {
        while (true) {
            urls = vm.coachUrls()
            link = vm.coachLink()
            delay(2_000)
        }
    }
    fun open(input: String) {
        val found = SessionCodes.urls(input)
        if (found.isEmpty()) return
        recent = input.trim()
        vm.saveCoachRecent(recent)
        watching = found
    }
    FormScreen(bar = { InlineBar("Общая сессия", onBack = onBack) }) {
        FormSection(
            "Я веду хронометраж",
            "Другие тренеры видят результаты, «На трассе» и условия у себя в приложении. Править протокол с другого телефона можно только с вашего разрешения — приложение спросит вас один раз.",
            hint = "Ведущий телефон",
        ) {
            toggle("Делиться этой сессией", vm.coachSharing) { vm.shareSession(it) }
            field("Как подписать (например «Тренер Петров»)", name) { name = it; vm.saveCoachName(it) }
        }
        if (vm.coachSharing) {
            FormSection(
                "Покажите QR второму тренеру",
                "Камера телефона откроет QR сразу в «СплитТайм SBL». Или в разделе ниже на его телефоне — «Подключиться» и код.",
            ) {
                if (urls.isNotEmpty() || ui.coachCode.isNotEmpty()) {
                    qr(link, 200.dp)
                } else {
                    note("QR появится, когда телефон будет в Wi-Fi или настроено Яндекс Облако.")
                }
                if (ui.coachCode.isNotEmpty()) {
                    value("Код", ui.coachCode, mono = true)
                    button("Скопировать код", "doc.on.doc") { copyText(context, ui.coachCode) }
                }
                button("Отправить ссылку тренерам", "square.and.arrow.up", enabled = urls.isNotEmpty() || ui.coachCode.isNotEmpty()) {
                    sendLink(context, link, "Отправить ссылку тренерам")
                }
            }
            FormSection(
                "Как подключаются",
                "Рядом (в сети моста или по точке доступа) — без интернета, задержка около секунды. Издалека — через облако, раз в 3 секунды.",
            ) {
                if (urls.isEmpty()) note("Телефон не в Wi-Fi-сети — рядом не подключиться. Подключитесь к сети моста или включите точку доступа.")
                urls.forEach { (title, url) -> row {
                    Column(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, color = RaceColors.text, fontSize = 13.sp)
                        Text(url.removePrefix("http://"), color = RaceColors.secondary, fontSize = 12.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                    }
                } }
                if (ui.coachCode.isNotEmpty()) {
                    val status = vm.cloud.sessionStatus
                    note(status?.second ?: "Публикую в облако…", if (status?.first == true) RaceColors.best else null, if (status?.first == true) "checkmark.icloud" else "icloud")
                } else {
                    note("Через интернет: настройте Яндекс Облако на «Странице для родителей» — тот же бакет.")
                }
                button("Новый код (старые ссылки перестанут работать)", color = RaceColors.worst) { confirmReset = true }
            }
        }
        val names = vm.editorNames()
        FormSection(
            "Кто правит протокол с финиша",
            "Телефон на финише меняет номер, ставит DNF и DSQ только после вашего «Разрешить» — приложение спросит один раз и запомнит. Просмотр разрешения не требует. После сброса телефоны спросят заново; отказ без сброса действует 10 минут.",
        ) {
            ui.editAsk?.let { who ->
                row {
                    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("«$who» просит право править протокол", color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ProminentButton("Разрешить", height = 34) { vm.answerEdit(true) }
                            SmallAction("Не разрешать", RaceColors.worst) { vm.answerEdit(false) }
                        }
                    }
                }
            }
            if (names.isEmpty()) note("Пока никому не разрешено.")
            names.forEach { who -> row(34.dp) {
                Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                    FormIcon("pencil.circle")
                    Text(who, color = RaceColors.text, fontSize = 17.sp)
                }
            } }
            button("Сбросить разрешения и отказы", color = RaceColors.worst) { vm.revokeEditors() }
        }
        FormSection(
            "Смотреть сессию другого тренера",
            "Код вида «бакет/abcd2345» или адрес «192.168.4.2». Проще всего — отсканировать QR камерой телефона.",
        ) {
            field("Код, адрес или ссылка", code) { code = it }
            button("Подключиться", "antenna.radiowaves.left.and.right", enabled = SessionCodes.urls(code).isNotEmpty()) { open(code) }
            if (recent.isNotEmpty() && recent != code) {
                button("Последняя: " + if (recent.length > 34) recent.take(34) + "…" else recent, "clock.arrow.circlepath") { open(recent) }
            }
        }
        TwoCoursesSection(vm)
    }
    if (confirmReset) Confirm("Сменить код сессии?", null, "Сменить", onClose = { confirmReset = false }) { vm.newCoachToken() }
    watching?.let { found -> SessionSheet(ui, vm, found) { watching = null } }
}

@Composable
private fun ColumnScope.TwoCoursesSection(vm: ConsoleViewModel) {
    var first by remember { mutableStateOf(vm.courseCode(1)) }
    var second by remember { mutableStateOf(vm.courseCode(2)) }
    var show by remember { mutableStateOf(false) }
    FormSection(
        "Две трассы",
        "На каждой трассе свой телефон со своим мостом включает «Делиться этой сессией». Сюда — их коды. У каждого моста своя Wi-Fi-сеть, поэтому обе трассы сразу видны только через интернет (Яндекс Облако).",
    ) {
        field("Код трассы 1", first) { first = it; vm.saveCourseCode(1, it) }
        field("Код трассы 2", second) { second = it; vm.saveCourseCode(2, it) }
        button("Смотреть обе трассы", "rectangle.split.2x1", enabled = SessionCodes.urls(first).isNotEmpty() && SessionCodes.urls(second).isNotEmpty()) { show = true }
    }
    if (show) FullCover({ show = false }) { TwoCoursesView(vm, SessionCodes.urls(first), SessionCodes.urls(second)) { show = false } }
}

// MARK: чтение чужой сессии

internal class SessionFeed {
    var payload by mutableStateOf<SharedSession?>(null)
    var lastOk by mutableStateOf<Long?>(null)
    var error by mutableStateOf<String?>(null)
    var via by mutableStateOf("")
    var again by mutableIntStateOf(0)
    val live get() = error == null && lastOk != null
}

/** Опрашивает адреса, пока экран открыт: телефон на финише — раз в секунду, остальные — раз в три. */
@Composable
internal fun rememberFeed(vm: ConsoleViewModel, urls: List<String>, every: Long = 3_000): SessionFeed {
    val feed = remember(urls) { SessionFeed() }
    LaunchedEffect(feed, feed.again) {
        while (true) {
            val answer = vm.pollSession(urls)
            val data = answer?.second
            when {
                answer == null -> feed.error = if (feed.lastOk == null) "Нет связи с ведущим телефоном" else "Связь прервалась — показываю последнее"
                data == null -> feed.error = "Сессия на ведущем телефоне выключена"
                else -> {
                    feed.payload = data
                    feed.lastOk = System.currentTimeMillis()
                    feed.error = null
                    feed.via = if (answer.first.startsWith("http://")) "рядом, по сети" else "через интернет"
                }
            }
            delay(every)
        }
    }
    return feed
}

@Composable
internal fun rememberNow(every: Long): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(every) {
        while (true) {
            now = System.currentTimeMillis()
            delay(every)
        }
    }
    return now
}

/** Табло чужой тренировки: вид последнего результата, демо отдельно. */
@Composable
internal fun RemoteBoard(ui: UiState, vm: ConsoleViewModel, session: SharedSession?, onClose: () -> Unit) {
    val rows = session?.results.orEmpty()
    val kind = rows.maxByOrNull { it.at }?.mode
    ScoreboardPage(
        ui.copy(athletes = session?.roster.orEmpty(), course = session?.onCourse.orEmpty()),
        LiveBoard.sameKind(rows.filter { it.mode == kind }), vm.board.metric, vm.board.meters.toDouble(), onClose,
    )
}

@Composable
internal fun RemoteBoardPage(ui: UiState, vm: ConsoleViewModel, urls: List<String>, onClose: () -> Unit) {
    val feed = rememberFeed(vm, urls, 2_000)
    FullCover(onClose) { RemoteBoard(ui, vm, feed.payload, onClose) }
}

@Composable
private fun BigRow(title: String, symbol: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
) {
    SymbolMark(symbol, RaceColors.accent, 20.dp)
    Text(title, color = RaceColors.accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
}

/** Результаты чужой сессии: обновляются сами. `finish` — телефон на финише, с видео и правками. */
@Composable
internal fun SessionSheet(ui: UiState, vm: ConsoleViewModel, urls: List<String>, finish: Boolean = false, onClose: () -> Unit) {
    val feed = rememberFeed(vm, urls, if (finish) 1_000 else 3_000)
    val local = urls.firstOrNull { it.startsWith("http://") }
    val scope = rememberCoroutineScope()
    var board by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val gate = rememberCameraGate { FinishRecorder.denied() }
    val camera = FinishRecorder.state == FinishRecorder.State.RUNNING
    var courseCamera by remember { mutableStateOf(false) }
    var courseVideos by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var right by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableIntStateOf(0) }
    var bibFor by remember { mutableStateOf<ProtocolEntry?>(null) }
    var bibText by remember { mutableStateOf("") }
    var dsqFor by remember { mutableStateOf<ProtocolEntry?>(null) }
    var dsqText by remember { mutableStateOf("") }
    var dnfBib by remember { mutableStateOf<Int?>(null) }
    var clip by remember { mutableStateOf<Triple<String, String, Double?>?>(null) }
    var saved by remember { mutableStateOf<Int?>(null) }
    var confirmSave by remember { mutableStateOf(false) }
    val session = feed.payload

    // Спросить право сразу при открытии: судья ответит до первого финиша, а не во время него.
    LaunchedEffect(ask, local) {
        if (!finish || local == null) return@LaunchedEffect
        repeat(40) {
            val reply = vm.sendWatchedEdit(local, FinishEdit(action = "hello"))
            right = reply.takeIf { it != "fail" }
            if (reply != "wait") return@LaunchedEffect
            delay(3_000)
        }
    }
    fun send(edit: FinishEdit) {
        if (local == null) {
            problem = "Правки уходят только по сети моста, рядом со стартом"
            return
        }
        scope.launch {
            when (vm.sendWatchedEdit(local, edit)) {
                "ok" -> { right = "ok"; problem = null }
                "wait" -> {
                    problem = "Правка не принята: на стартовом телефоне ещё не нажали «Разрешить». После разрешения повторите правку."
                    ask += 1
                }
                "denied" -> { right = "denied"; problem = "Правка не принята: стартовый телефон не разрешил правки с этого телефона." }
                else -> problem = "Правка не дошла до стартового телефона — повторите"
            }
            feed.again += 1
        }
    }

    SheetPage(onDismiss = onClose) {
        FormPage(true) {
            FormScreen(bar = {
                IosBar(
                    if (finish) "Финиш · по сети" else "Сессия тренера",
                    leading = { BarCircleButton("rectangle.on.rectangle", { board = true }, RaceColors.accent) },
                    trailing = { BarCapsuleButton("Готово", onClose) },
                )
            }) {
                FormSection {
                    if (session != null) {
                        row {
                            Column(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(session.competition ?: session.title, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                Text(listOf(session.coach, feed.via).filter { it.isNotBlank() }.joinToString(" · "), color = RaceColors.secondary, fontSize = 12.sp)
                                session.conditions.summary.takeIf { it.isNotEmpty() }?.let {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        SymbolMark("cloud.sun", RaceColors.secondary, 15.dp)
                                        Text(it, color = RaceColors.secondary, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    val error = feed.error
                    val ok = feed.lastOk
                    when {
                        error != null -> note(error, RaceColors.wait, "wifi.exclamationmark")
                        ok != null -> row(34.dp) {
                            val now = rememberNow(1_000)
                            Row(Modifier.padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                                FormIcon("dot.radiowaves.left.and.right", RaceColors.best)
                                Text("Обновлено ${((now - ok) / 1000).coerceAtLeast(0)} с назад", color = RaceColors.best, fontSize = 12.sp)
                            }
                        }
                        else -> row {
                            Row(Modifier.formRow(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator(Modifier.size(20.dp), color = RaceColors.secondary, strokeWidth = 2.dp)
                                Text("Подключаюсь…", color = RaceColors.text, fontSize = 17.sp)
                            }
                        }
                    }
                }
                if (session != null) {
                    FormSection {
                        row { BigRow("Табло на весь экран", "rectangle.on.rectangle") { board = true } }
                        row { BigRow("Статистика текущей тренировки", "chart.bar.xaxis") { stats = true } }
                    }
                }
                if (finish) {
                    FormSection(footer = "Правки отсюда сразу попадают в протокол стартового телефона, в истории — «${vm.editorName()}». Стартовый телефон один раз спросит судью, разрешить ли правки с этого телефона.") {
                        button(
                            if (camera) "Видео финиша идёт — выключить" else "Включить видео финиша",
                            if (camera) "record.circle.fill" else "video", color = if (camera) RaceColors.worst else null,
                        ) { if (camera) FinishRecorder.stop() else gate { FinishRecorder.start(context, owner) } }
                        if (FinishRecorder.state == FinishRecorder.State.NO_PERMISSION) note("Нет доступа к камере: разрешите её приложению в настройках телефона.", RaceColors.wait)
                        if (camera) {
                            row { FinishPreview(ui, Modifier.fillMaxWidth().padding(vertical = 8.dp).height(260.dp)) }
                            note("Наведите камеру на линию финиша. Вокруг каждого финиша сохраняется ролик, он появится у результата (кнопка ▶).")
                        }
                        button("Снять заезд", "video.badge.plus") { courseCamera = true }
                        button("Видео заездов и сравнение", "rectangle.split.1x2") { courseVideos = true }
                        when (right) {
                            "wait" -> note("Правки ждут разрешения: на стартовом телефоне нажмите «Разрешить»", RaceColors.wait, "hourglass")
                            "denied" -> note("Стартовый телефон не разрешил правки с этого телефона", RaceColors.worst, "hand.raised.fill")
                            "ok" -> note("Правки с этого телефона разрешены", RaceColors.best, "checkmark.seal.fill")
                        }
                        problem?.let { note(it, RaceColors.wait, "exclamationmark.triangle.fill") }
                    }
                }
                if (session != null && session.onCourse.isNotEmpty()) {
                    FormSection("На трассе") {
                        session.onCourse.forEach { rider -> row {
                            val now = rememberNow(500)
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(Cmd.pad(rider.bib, 3), color = RaceColors.accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                Text(session.nameOf(rider.bib).orEmpty(), color = RaceColors.text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(barStatus(rider.crossedAt, now), color = RaceColors.text, fontSize = 17.sp)
                                if (finish) SmallAction("DNF", RaceColors.worst, labelSize = 15.sp) { dnfBib = rider.bib }
                            }
                        } }
                    }
                }
                if (session != null) {
                    val places = remember(session) { session.places() }
                    FormSection("Результаты · ${session.results.size}") {
                        if (session.results.isEmpty()) note("Пока нет результатов")
                        session.results.forEach { item -> row(32.dp) {
                            SessionRow(
                                session, item, places[ResultIds.of(item)], finish, vm.ownClip(item),
                                onOk = { send(FinishEdit("ok", item.uuid)) },
                                onBib = { bibText = ""; bibFor = item },
                                onDnf = { send(FinishEdit("dnf", item.uuid)) },
                                onDsq = { dsqText = ""; dsqFor = item },
                                onClip = { path -> clip = Triple(path, ProtocolMenu.athleteLabel(item.bib, item.athleteName), item.seconds) },
                            )
                        } }
                    }
                    FormSection(footer = "Повторное сохранение не создаёт дублей. Результаты попадут в «Статистику» и выгрузку в Excel.") {
                        button("Сохранить эти результаты к себе", "square.and.arrow.down") {
                            // По времени не отличить ту же тренировку от другого склона: если своя идёт или совпала — спросить.
                            if (ui.trainingOpen || vm.ownTraining(session.results.map { it.at }) != null) confirmSave = true
                            else saved = vm.importSession(session)
                        }
                        saved?.let { count ->
                            note(if (count == 0) "Новых результатов нет — всё уже сохранено." else "Добавлено в вашу статистику: $count")
                            session.results.maxOfOrNull { it.at }?.let { day ->
                                button("Показать в «Протоколе»", "chart.xyaxis.line") { vm.statsDay = day; onClose() }
                            }
                        }
                    }
                }
            }
        }
    }

    if (board) FullCover({ board = false }) { RemoteBoard(ui, vm, session) { board = false } }
    if (stats && session != null) RemoteStats(ui, vm, session) { stats = false }
    if (courseCamera) FullCover({ courseCamera = false }) { CourseCamera(ui, vm, session) { courseCamera = false } }
    if (courseVideos) FormSheet("Видео трассы", onCancel = { courseVideos = false }) { CourseVideosBody(ui, vm) }
    clip?.let { (path, title, total) -> FinishVideoPlayer(path, title, total) { clip = null } }
    if (confirmSave && session != null) {
        val own = vm.ownTraining(session.results.map { it.at })
        val clock = SimpleDateFormat("H:mm", Locale("ru", "RU"))
        val which = own?.let { "вашей тренировки ${clock.format(Date(it.start))}–${clock.format(Date(it.end))}" } ?: "вашей идущей тренировки"
        Confirm(
            if (own == null) "У вас идёт своя тренировка" else "Время совпадает с вашей тренировкой",
            "Результаты, пришедшие за время $which, войдут в неё: в протокол, итог, места и на страницу родителей — вместе с вашими. Если это другой склон, лучше не сохранять: время разных склонов сравнивать нельзя.",
            "Сохранить к себе", danger = false, onClose = { confirmSave = false },
        ) { saved = vm.importSession(session) }
    }
    bibFor?.let { item ->
        RaceAlert(
            onDismissRequest = { bibFor = null },
            title = { Text("Другой номер", color = RaceColors.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Кто на самом деле финишировал со временем ${item.display}?", color = RaceColors.secondary)
                    Field("Номер", bibText, number = true) { bibText = it.filter(Char::isDigit).take(3) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    bibText.toIntOrNull()?.takeIf { it in 1..998 }?.let { send(FinishEdit("bib", item.uuid, it)) }
                    bibFor = null
                }) { Text("Поставить", color = RaceColors.accent) }
            },
            dismissButton = { TextButton(onClick = { bibFor = null }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    dsqFor?.let { item ->
        RaceAlert(
            onDismissRequest = { dsqFor = null },
            title = { Text("Дисквалификация", color = RaceColors.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${ProtocolMenu.athleteLabel(item.bib, item.athleteName)} · ${item.display}", color = RaceColors.secondary)
                    Field("Причина: пропуск ворот 3, фальстарт…", dsqText) { dsqText = it }
                }
            },
            confirmButton = {
                TextButton(onClick = { send(FinishEdit("dsq", item.uuid, reason = dsqText)); dsqFor = null }) { Text("DSQ", color = RaceColors.worst) }
            },
            dismissButton = { TextButton(onClick = { dsqFor = null }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    dnfBib?.let { bib ->
        Confirm("Не финишировал?", null, "№ ${Cmd.pad(bib, 3)} — DNF (упал, сошёл)", onClose = { dnfBib = null }) { send(FinishEdit("dnf", bib = bib)) }
    }
}

@Composable
private fun SessionRow(
    session: SharedSession, item: ProtocolEntry, place: Int?, finish: Boolean, clip: String?,
    onOk: () -> Unit, onBib: () -> Unit, onDnf: () -> Unit, onDsq: () -> Unit, onClip: (String) -> Unit,
) = Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(place?.toString().orEmpty(), color = if (place == 1) RaceColors.best else RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(22.dp))
        Column(Modifier.weight(1f)) {
            Text(ProtocolMenu.athleteLabel(item.bib, item.athleteName), color = RaceColors.text, fontSize = 17.sp)
            session.kindTag(item)?.let { Text(it, color = RaceColors.secondary, fontSize = 11.sp) }
            item.splits?.takeIf { it.isNotEmpty() }?.let { list ->
                Text(list.mapIndexed { i, t -> "t${i + 1} ${TimeFormat.format(t)}" }.joinToString(" · "), color = RaceColors.secondary, fontSize = 11.sp)
            }
        }
        Text(item.display, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
    session.editedBy[ResultIds.of(item)]?.let { Text("Изменено: $it", color = purple, fontSize = 11.sp, modifier = Modifier.padding(start = 32.dp)) }
    if (finish && item.seconds != null) {
        var menu by remember { mutableStateOf(false) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            BorderedButton("Номер верный", size = 13, onClick = onOk)
            BorderedButton("Другой номер", size = 13, onClick = onBib)
            Box {
                SmallAction("DNF / DSQ", RaceColors.worst, labelSize = 13.sp, minHeight = 30.dp) { menu = true }
                DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(26.dp), containerColor = RaceColors.cardHi) {
                    DropdownMenuItem({ Text("DNF — не финишировал", color = RaceColors.worst, fontSize = 17.sp) }, { menu = false; onDnf() })
                    DropdownMenuItem({ Text("DSQ — дисквалификация…", color = RaceColors.text, fontSize = 17.sp) }, { menu = false; onDsq() })
                }
            }
            if (clip != null) BarCircleButton("play.rectangle", { onClip(clip) }, RaceColors.accent)
        }
    }
}

/** «Статистика текущей тренировки»: общая и по спортсменам, как у ведущего. */
@Composable
private fun RemoteStats(ui: UiState, vm: ConsoleViewModel, session: SharedSession, onClose: () -> Unit) {
    var sum by remember { mutableStateOf(vm.statsBySum()) }
    var bib by remember { mutableStateOf<Int?>(null) }
    val there = ui.copy(athletes = session.roster, results = session.results)
    SheetPage(onDismiss = onClose) {
        FormPage(true) {
            val one = bib
            if (one != null) {
                AthleteStatsPage(there, session.results, one) { bib = null }
            } else {
                Column(Modifier.fillMaxSize()) {
                    IosBar("Статистика", trailing = { BarCapsuleButton("Готово", onClose) })
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).readable().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (session.results.isEmpty()) Text("Пока нет результатов", color = RaceColors.secondary)
                        else StatsBody(there, session.results, sum, { sum = it; vm.setStatsBySum(it) }) { bib = it }
                    }
                }
            }
        }
    }
}

// MARK: две трассы

@Composable
private fun TwoCoursesView(vm: ConsoleViewModel, first: List<String>, second: List<String>, onClose: () -> Unit) {
    val one = rememberFeed(vm, first)
    val two = rememberFeed(vm, second)
    val colors = listOf(RaceColors.accent, courseBlue)
    val clock = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        FormScreen(bar = { IosBar("Две трассы", trailing = { BarCapsuleButton("Готово", onClose) }) }) {
            FormSection {
                listOf(one, two).forEachIndexed { index, feed -> row {
                    Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Трасса ${index + 1}", color = colors[index], fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(feed.payload?.let { "${it.title} · ${it.coach}" }.orEmpty(), color = RaceColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        feed.payload?.let { Text("на трассе: ${it.onCourse.size}", color = RaceColors.text, fontSize = 12.sp) }
                        SymbolMark(if (feed.live) "checkmark.circle.fill" else "exclamationmark.triangle.fill", if (feed.live) RaceColors.best else RaceColors.wait, 20.dp)
                    }
                } }
            }
            FormSection("Финиши обеих трасс") {
                val rows = TwoCoursesMerge.rows(one.payload?.results.orEmpty(), two.payload?.results.orEmpty())
                if (rows.isEmpty()) plain("Пока нет результатов", RaceColors.secondary)
                rows.forEach { (course, item) -> row(36.dp) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(26.dp).background(colors[course - 1], RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                            Text("$course", color = Color.White, fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.Black)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(ProtocolMenu.athleteLabel(item.bib, item.athleteName), color = RaceColors.text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(clock.format(Date(item.at)), color = RaceColors.secondary, fontSize = 12.sp)
                        }
                        DigitText(item.display, 22.sp, RaceColors.text)
                    }
                } }
            }
        }
    }
}
