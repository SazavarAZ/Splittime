package ru.fotofinish.splittime.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.fotofinish.splittime.protocol.TrainingSummaryPage

private val cardShape = RoundedCornerShape(18.dp)

/** Лист «Итог тренировки»: те же карточки и порядок, что в `TrainingSummaryView` на iPhone. */
@Composable
internal fun SummarySheet(ui: UiState, vm: ConsoleViewModel, page: TrainingSummaryPage.Page, onSetup: () -> Unit) {
    val context = LocalContext.current
    RaceSheet(onDismiss = vm::dismissSummary, title = "Итог тренировки", dismissLabel = "Готово", ground = RaceColors.background) {
        Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            page.rows.firstOrNull { it.best != null }?.let { top ->
                Column(
                    Modifier.fillMaxWidth().background(RaceColors.card, cardShape).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Лучшее время", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    DigitText(TrainingSummaryPage.ruSeconds(top.best!!), 48.sp, RaceColors.best)
                    Text(top.label, color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, textAlign = TextAlign.Center)
                }
            }
            Column(Modifier.fillMaxWidth().background(RaceColors.card, cardShape).padding(horizontal = 14.dp, vertical = 4.dp)) {
                page.rows.forEachIndexed { index, row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${index + 1}", color = RaceColors.secondary, fontSize = 15.sp, textAlign = TextAlign.End, modifier = Modifier.width(24.dp).alignByBaseline())
                        Column(Modifier.weight(1f).alignByBaseline(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            FitText(row.label, color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, minScale = 0.75f)
                            Text(row.progressText, color = RaceColors.secondary, fontSize = 12.sp)
                        }
                        Text(row.best?.let { TrainingSummaryPage.ruSeconds(it) } ?: "—", color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.alignByBaseline())
                    }
                    if (index < page.rows.lastIndex) GroupDivider()
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(RaceColors.accent).clickable {
                    val text = if (ui.summaryLink.isEmpty()) page.text else page.text + "\n\nРезультаты и протокол: " + ui.summaryLink
                    sendText(context, text, "Отправить родителям")
                }.heightIn(min = 52.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SymbolMark("square.and.arrow.up", Color.White, 20.dp)
                Text("Отправить родителям", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            LinkCard(ui, vm, onSetup)
            ExportCard(vm)
        }
    }
}

@Composable
private fun SummaryCard(title: String, spacing: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(RaceColors.card, cardShape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(spacing.dp)) {
        Text(title, color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun Note(text: String, color: Color = RaceColors.secondary) = Text(text, color = color, fontSize = 13.sp)

/** Ссылка на страницу результатов в интернете. */
@Composable
private fun LinkCard(ui: UiState, vm: ConsoleViewModel, onSetup: () -> Unit) {
    val context = LocalContext.current
    SummaryCard("ССЫЛКА НА РЕЗУЛЬТАТЫ", 8) {
        if (!ui.summaryPublishes) {
            Note("Страницу результатов для родителей выкладывает ведущий телефон (этот — наблюдатель на мосту или «Я смотрю»).")
            return@SummaryCard
        }
        if (!ui.cloudReady) {
            Note("Страница результатов в интернете — её откроет любой, у кого есть ссылка, без приложения. Нужно один раз подключить Яндекс Облако.")
            BorderedButton("Настроить публикацию", onClick = onSetup)
            return@SummaryCard
        }
        if (!ui.cloudOn && ui.summaryLink.isEmpty() && !ui.summaryPublishing) {
            Note("Публикация выключена: итог в интернет не выкладывается. Если включить, результаты с именами откроет любой, у кого есть ссылка; заработает и страница тренировки для родителей.")
            BorderedButton("Включить публикацию") { vm.enableSummaryPublish() }
            return@SummaryCard
        }
        if (ui.summaryLink.isNotEmpty()) {
            QrBlock(ui.summaryLink, 200.dp)
            SelectionContainer { Text(ui.summaryLink, color = RaceColors.text, fontSize = 13.sp, fontFamily = FontFamily.Monospace) }
            ButtonFlow {
                BorderedButton("Копировать", symbol = "doc.on.doc", size = 15, tight = true) {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Ссылка", ui.summaryLink))
                }
                BorderedButton("Отправить ссылку", symbol = "link", size = 15, tight = true) { sendText(context, ui.summaryLink, "Отправить ссылку") }
            }
            Note("Ссылка уже добавлена в текст «Отправить родителям». По ней же открывается PDF-протокол.")
        } else if (ui.summaryPublishing) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), color = RaceColors.secondary, strokeWidth = 2.dp)
                Note("Публикую страницу…")
            }
        }
        if (ui.summaryError.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SymbolMark("exclamationmark.triangle.fill", RaceColors.wait, 16.dp)
                Note(ui.summaryError, RaceColors.wait)
            }
            Note("Нужен интернет. В сети моста интернета нет — телефон выйдет через сотовую сеть, если она разрешена приложению.")
            BorderedButton("Повторить", enabled = !ui.summaryPublishing) { vm.publishSummary() }
        }
    }
}

/** Протокол файлом: PDF с логотипом и выбранной разбивкой, CSV для таблиц. */
@Composable
private fun ExportCard(vm: ConsoleViewModel) {
    val options = ru.fotofinish.splittime.protocol.ReportTable.groupings
    var grouping by remember { mutableStateOf(vm.summaryGrouping) }
    SummaryCard("ПРОТОКОЛ ФАЙЛОМ", 10) {
        // Меню без подписи, как Picker(.menu) вне списка на iPhone: видно только выбранное.
        GroupingMenu(options, grouping) {
            grouping = it
            vm.summaryGrouping = it
        }
        ButtonFlow {
            BorderedButton("PDF с логотипом", symbol = "doc.richtext", size = 15) { vm.shareSummaryPdf() }
            BorderedButton("CSV", symbol = "tablecells", size = 15) { vm.shareSummaryCsv() }
        }
        Note("Разбивка PDF: по группам, по году рождения, по номерам или отдельной таблицей на каждую попытку. Excel и полная статистика — на вкладке «Протокол» и в «Ещё» → «Статистика».")
    }
}

@Composable
private fun GroupingMenu(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        Row(
            Modifier.clickable { open = true }.padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(selected, color = RaceColors.accent, fontSize = 17.sp)
            SymbolMark("chevron.up.chevron.down", RaceColors.accent, 14.dp)
        }
        androidx.compose.material3.DropdownMenu(open, onDismissRequest = { open = false }, shape = RoundedCornerShape(26.dp), containerColor = RaceColors.cardHi) {
            options.forEach { option ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(option, color = RaceColors.text, fontSize = 17.sp) },
                    leadingIcon = {
                        androidx.compose.foundation.layout.Box(Modifier.size(20.dp)) { if (option == selected) SymbolMark("checkmark", RaceColors.text, 17.dp) }
                    },
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

private fun sendText(context: Context, text: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, title))
}
