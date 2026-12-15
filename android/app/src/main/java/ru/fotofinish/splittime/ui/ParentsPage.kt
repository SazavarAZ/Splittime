package ru.fotofinish.splittime.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.fotofinish.splittime.link.CloudLive
import ru.fotofinish.splittime.protocol.LiveFolder
import ru.fotofinish.splittime.protocol.LiveTable

internal fun copyText(context: Context, text: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Ссылка", text))
}

internal fun sendLink(context: Context, url: String, title: String = "Отправить ссылку") {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
    }
    context.startActivity(Intent.createChooser(send, title))
}

@Composable
private fun Url(text: String, size: TextUnit, align: TextAlign? = null) {
    SelectionContainer {
        Text(text, color = RaceColors.text, fontSize = size, lineHeight = size * 1.3f, fontFamily = FontFamily.Monospace, textAlign = align, modifier = Modifier.fillMaxWidth())
    }
}

internal fun FormRows.qr(url: String, size: Dp) = row { Box(Modifier.padding(vertical = 14.dp)) { QrBlock(url, size) } }

private fun FormRows.status(text: String, ok: Boolean) =
    note(text, if (ok) RaceColors.best else RaceColors.worst, if (ok) "checkmark.circle.fill" else "exclamationmark.triangle.fill")

/** Toggle, который можно отключить: без ключей публиковать нечего. */
private fun FormRows.guardedToggle(title: String, on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) = row {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!on) }.formRow(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f).padding(end = 12.dp))
        IosSwitch(checked = on, onCheckedChange = onChange, enabled = enabled)
    }
}

/** DisclosureGroup: «›» поворачивается вниз, строки раскрываются под ней. */
internal fun FormRows.disclosure(title: String, open: Boolean, onToggle: () -> Unit) = row {
    Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).formRow(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
        Box(Modifier.rotate(if (open) 90f else 0f)) { SymbolMark("chevron.right", RaceColors.text, 15.dp) }
    }
}

private fun FormRows.savedKey(title: String, onDelete: () -> Unit) = row(34.dp) {
    Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
        FormIcon("key.fill", RaceColors.best)
        Text(title, color = RaceColors.best, fontSize = 17.sp, modifier = Modifier.weight(1f))
        LinkText("Удалить", RaceColors.worst, true, onDelete)
    }
}

@Composable
private fun HowTo(title: String, text: String, onClose: () -> Unit) {
    RaceAlert(
        onDismissRequest = onClose,
        title = { Text(title, color = RaceColors.text) },
        text = { Text(text, color = RaceColors.secondary) },
        confirmButton = { TextButton(onClick = onClose) { Text("Понятно", color = RaceColors.accent) } },
    )
}

/** «Страница для родителей»: локальная сеть, Яндекс Облако, Telegram, PDF на Диске. */
@Composable
fun ParentsPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit) {
    val cloud = vm.cloud
    // Снимок и адреса обновляются сами, пока экран открыт.
    var snap by remember { mutableStateOf(vm.liveSnap()) }
    var pages by remember { mutableStateOf(vm.lanPages()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2_000)
            snap = vm.liveSnap()
            pages = vm.lanPages()
        }
    }
    FormScreen(bar = { InlineBar("Страница для родителей", onBack = onBack) }) {
        LanSection(ui, vm, pages)
        YandexSection(cloud)
        TelegramSection(cloud)
        DiskSection(ui, vm, snap.tables)
        FormSection("Сейчас на странице") {
            plain(snap.title, RaceColors.text, weight = FontWeight.SemiBold)
            note(snap.subtitle)
            snap.tables.forEach { table -> plain("${table.title}: ${table.rows.size}", RaceColors.text, 13) }
        }
    }
}

@Composable
private fun LanSection(ui: UiState, vm: ConsoleViewModel, pages: List<Pair<String, String>>) {
    val context = LocalContext.current
    FormSection(
        "У трассы, без интернета",
        "Родители и тренеры подключаются к той же сети Wi-Fi или к точке доступа этого телефона и наводят камеру на QR-код — страница обновляется сама каждые 2 секунды. Показывается текущее соревнование или тренировка, «На трассе» и сетка на вылет. Работает, пока «СплитТайм SBL» открыт на экране.",
    ) {
        toggle("Страница в локальной сети", ui.lanOn) { vm.setLanPage(it) }
        vm.lanProblem()?.let { note(it, RaceColors.worst) }
        if (pages.any { "//192.168.4." in it.second } || (ui.link.wifi && ui.linkReady && !ui.demo)) {
            note(
                "Телефон в сети моста «SplitTimeSBL». Родители могут подключиться к ней же и открыть ссылку — но мост на одной плате пускает в свою сеть только этот телефон. Сеть моста нужна судьям — родителям лучше дать ссылку через интернет: Яндекс Облако или Telegram (ниже).",
                RaceColors.accent, "exclamationmark.triangle.fill",
            )
        }
        if (ui.lanOn) {
            if (pages.isEmpty()) {
                note("Телефон не в Wi-Fi, и точка доступа выключена. Включите точку доступа — родители подключатся к ней и откроют ссылку.", RaceColors.accent)
            }
            pages.forEach { (title, url) ->
                row {
                    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title, color = RaceColors.secondary, fontSize = 12.sp)
                        QrBlock(url, 190.dp)
                        Url(url, 17.sp, TextAlign.Center)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BorderedButton("Копировать", symbol = "doc.on.doc") { copyText(context, url) }
                            BorderedButton("Отправить", symbol = "square.and.arrow.up") { sendLink(context, url) }
                        }
                    }
                }
            }
            note("Открытий страницы: ${ui.pageOpens}")
        }
    }
}

@Composable
private fun YandexSection(cloud: CloudLive) {
    val context = LocalContext.current
    val view = cloud.view
    val focus = LocalFocusManager.current
    var open by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    var keyId by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    if (help) {
        HowTo(
            "Яндекс Облако — один раз",
            "1. console.yandex.cloud → Object Storage → «Создать бакет». Имя — латиницей (например, skiliberty-live), доступ на чтение объектов — «Публичный».\n2. «Сервисные аккаунты» → создать, роль storage.editor.\n3. В аккаунте → «Создать новый ключ» → «Статический ключ доступа». Скопируйте идентификатор и секрет сюда.\n4. Включите «Публиковать страницу» и отправьте ссылку родителям.",
        ) { help = false }
    }
    FormSection(
        "Страница в интернете · Яндекс Облако",
        "Для любого числа родителей: ссылка или QR-код, страница обновляется сама каждые 5 секунд. Телефон отправляет результаты, пока «СплитТайм SBL» открыт, — нужен мобильный интернет. Ссылка постоянная: одна на все тренировки, можно один раз отправить в чат. Выкладывает только ведущий телефон: наблюдатель на мосту протокол родителям не отправляет. На странице помечено, что результаты предварительные.",
    ) {
        guardedToggle("Публиковать страницу", view.yandexOn, view.ready, cloud::setYandex)
        view.url?.takeIf { view.hasKeys }?.let { url ->
            qr(url, 180.dp)
            row { Box(Modifier.padding(vertical = 13.dp)) { Url(url, 13.sp) } }
            row {
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Три кнопки в ряд: со значками не помещаются.
                    BorderedButton("Копировать", size = 14) { copyText(context, url) }
                    BorderedButton("Отправить", size = 14) { sendLink(context, url) }
                    Spacer(Modifier.weight(1f))
                    BorderedButton("Сейчас", size = 14, onClick = cloud::publishNow)
                }
            }
        }
        view.yandexStatus?.let { status(it, view.yandexOk) }
        if (view.observer) note("Этот телефон — наблюдатель на мосту: протокол выкладывает ведущий телефон", symbol = "person.2.fill")
        if (LiveFolder.guessable(view.folder)) {
            row(34.dp) {
                Row(Modifier.fillMaxWidth().padding(vertical = 13.dp)) {
                    FormIcon("eye.trianglebadge.exclamationmark", RaceColors.wait)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Ссылку легко угадать: страница открыта всем, кто знает имя бакета", color = RaceColors.wait, fontSize = 12.sp, lineHeight = 16.sp)
                        Text("Сделать ссылку неугадываемой", color = RaceColors.accent, fontSize = 12.sp, modifier = Modifier.clickable(onClick = cloud::makeUnguessable).padding(vertical = 4.dp))
                        Text("Ссылка изменится — отправьте родителям новую.", color = RaceColors.secondary, fontSize = 11.sp)
                    }
                }
            }
        }
        disclosure("Настройка хранилища", open) { open = !open }
        if (open) {
            field("Бакет (имя хранилища)", view.bucket, onChange = cloud::setBucket)
            field("Папка (латиница, цифры, «-»)", view.folder, onChange = cloud::setFolder)
            if (view.hasKeys) {
                savedKey("Ключ доступа сохранён") { cloud.setKeys("", "") }
            } else {
                field("Идентификатор ключа", keyId) { keyId = it }
                field("Секретный ключ", secret, password = true) { secret = it }
                val ready = keyId.isNotBlank() && secret.isNotBlank()
                button("Сохранить ключ", enabled = ready) {
                    focus.clearFocus()
                    cloud.setKeys(keyId, secret)
                    keyId = ""
                    secret = ""
                }
            }
            button("Как настроить") { help = true }
        }
    }
}

@Composable
private fun TelegramSection(cloud: CloudLive) {
    val view = cloud.view
    val focus = LocalFocusManager.current
    var open by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }
    if (help) {
        HowTo(
            "Telegram — один раз",
            "1. В Telegram откройте @BotFather → /newbot, придумайте имя. Скопируйте токен сюда.\n2. Создайте канал для родителей. «Администраторы» → добавьте бота, разрешите публиковать, редактировать и закреплять сообщения.\n3. Публичный канал — впишите @имя. Закрытый — опубликуйте в нём любой пост и нажмите «Найти каналы бота».\n4. Включите «Публиковать в канал».",
        ) { help = false }
    }
    FormSection(
        "Telegram-канал",
        "Бот публикует один пост с таблицей и правит его после каждого финиша (не чаще раза в 5 секунд) — родители подписываются на канал. «Новый пост» — для следующей тренировки или соревнования. В России Telegram сейчас замедляют: пост может обновляться с задержкой, страница в Яндекс Облаке надёжнее.",
    ) {
        val ready = view.hasToken && view.chat.isNotBlank()
        guardedToggle("Публиковать в канал", view.telegramOn, ready, cloud::setTelegram)
        view.telegramStatus?.let { status(it, view.telegramOk) }
        if (ready) {
            row {
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                    BorderedButton("Отправить сейчас", size = 15, onClick = cloud::postNow)
                    Spacer(Modifier.weight(1f))
                    BorderedButton("Новый пост", size = 15, onClick = cloud::newPost)
                }
            }
        }
        disclosure("Настройка бота", open) { open = !open }
        if (open) {
            if (view.hasToken) {
                savedKey("Токен бота сохранён") { cloud.setToken("") }
            } else {
                field("Токен бота от @BotFather", token, password = true) { token = it }
                button("Сохранить токен", enabled = token.isNotBlank()) {
                    focus.clearFocus()
                    cloud.setToken(token)
                    token = ""
                }
            }
            field("Канал: @имя или числовой id", view.chat, onChange = cloud::setChat)
            if (view.hasToken) {
                button("Найти каналы бота", onClick = cloud::findChats)
                view.chats.forEach { chat ->
                    row {
                        Row(Modifier.fillMaxWidth().clickable { cloud.setChat(chat.id) }.formRow(), verticalAlignment = Alignment.CenterVertically) {
                            Text(chat.title, color = RaceColors.accent, fontSize = 17.sp, modifier = Modifier.weight(1f))
                            if (view.chat == chat.id) SymbolMark("checkmark", RaceColors.accent, 18.dp)
                        }
                    }
                }
            }
            button("Как настроить") { help = true }
        }
    }
}

@Composable
private fun DiskSection(ui: UiState, vm: ConsoleViewModel, tables: List<LiveTable>) {
    val context = LocalContext.current
    var auto by remember { mutableStateOf(vm.liveAutoPublish()) }
    var published by remember { mutableStateOf<List<LiveTable>?>(null) }
    LaunchedEffect(auto) {
        while (auto) {
            val now = vm.liveSnap().tables
            if (ui.diskSignedIn && now != published) vm.publishLivePdf { if (it) published = now }
            delay(60_000)
        }
    }
    FormSection(
        "PDF на Яндекс Диске",
        "Протокол публикуется на Яндекс Диске в PDF. Ссылка не меняется при обновлении — её можно один раз отправить в чат родителей. Нужен интернет на телефоне судьи.",
    ) {
        if (!ui.diskSignedIn) {
            note("Войдите в Яндекс Диск («?» → «Настройки» → «Результаты и данные») — и протокол можно будет открыть по ссылке из любого места.")
            return@FormSection
        }
        button("Опубликовать сейчас", "icloud.and.arrow.up", enabled = !vm.diskBusy()) { vm.publishLivePdf { if (it) published = tables } }
        toggle("Обновлять ссылку каждую минуту", auto) {
            auto = it
            vm.setLiveAutoPublish(it)
        }
        val url = vm.diskPublicUrl()
        if (url.isNotEmpty()) {
            row { Box(Modifier.padding(vertical = 13.dp)) { Url(url, 13.sp) } }
            qr(url, 160.dp)
            button("Отправить ссылку", "square.and.arrow.up") { sendLink(context, url) }
        }
        if (ui.diskMessage.isNotEmpty()) note(ui.diskMessage)
    }
}
