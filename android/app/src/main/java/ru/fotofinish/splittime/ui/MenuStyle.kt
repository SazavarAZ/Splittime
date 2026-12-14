package ru.fotofinish.splittime.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Кружок «?» как `GuidesButton`: 22, жирный, акцент. */
@Composable
fun GuidesMark(onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(22.dp).background(RaceColors.accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("?", color = RaceColors.background, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Заголовок как `.navigationBarTitleDisplayMode(.inline)`: 17, по центру, «?» слева. */
@Composable
fun InlineBar(
    title: String,
    onGuides: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    backLabel: String = "Назад",
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            onBack != null -> Text(
                backLabel,
                color = RaceColors.accent,
                fontSize = 17.sp,
                modifier = Modifier.clickable(onClick = onBack).padding(8.dp),
            )
            onGuides != null -> GuidesMark(onGuides)
            else -> Spacer(Modifier.width(44.dp))
        }
        Text(
            title,
            color = RaceColors.text,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.CenterEnd) { trailing() }
    }
}

/** Секция списка inset grouped: шапка над блоком, строки на одной карточке 18. `inset` выключен внутри страницы, у которой отступ уже есть. */
@Composable
fun GroupedSection(
    header: String? = null,
    footer: String? = null,
    inset: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().then(if (inset) Modifier.padding(horizontal = 16.dp) else Modifier),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (header != null) {
            SectionLabel(header, RaceColors.secondary)
        }
        Column(
            Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(horizontal = 16.dp, vertical = 4.dp),
            content = content,
        )
        if (footer != null) {
            Text(footer, color = RaceColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

@Composable
fun GroupDivider() {
    HorizontalDivider(color = RaceColors.text.copy(alpha = 0.08f))
}

/** Сегмент как `.pickerStyle(.segmented)`. Скругление кнопки — 12. */
@Composable
fun Segmented(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(RaceColors.cardHi, RaceShape.control).padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { option ->
            val on = option == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RaceShape.control)
                    .background(if (on) RaceColors.accent else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    option,
                    color = if (on) Color.Black else RaceColors.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun SwitchRow(title: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = { onClick() })
    }
}

/** Плитка режима: значок, «ВЫБРАН», подпись. Карточка 18. */
@Composable
fun ModeTile(title: String, subtitle: String, selected: Boolean, symbol: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(RaceColors.card, RaceShape.card)
            .border(if (selected) 2.dp else 0.dp, if (selected) RaceColors.best.copy(alpha = 0.7f) else Color.Transparent, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(52.dp).background(RaceColors.cardHi, RaceShape.chip),
                contentAlignment = Alignment.Center,
            ) {
                SymbolMark(symbol, box = 24.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    if (selected) {
                        Text(
                            "ВЫБРАН",
                            color = Color.Black,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.background(RaceColors.best, CircleShape).padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(subtitle, color = RaceColors.secondary, fontSize = 13.sp)
            }
            SymbolMark("info.circle", RaceColors.secondary, 18.dp)
        }
    }
}

@Composable
fun Chevron(size: androidx.compose.ui.unit.TextUnit = 17.sp) {
    Text("›", color = RaceColors.secondary, fontSize = size, fontWeight = FontWeight.SemiBold)
}

/** Широкая плитка «Ещё»: значок, заголовок, подпись, шеврон. Радиус карточки остаётся 18. */
@Composable
fun WideTile(title: String, subtitle: String, symbol: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(RaceColors.card, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { SymbolMark(symbol, box = 28.dp) }
        Column(Modifier.weight(1f)) {
            Text(title, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = RaceColors.secondary, fontSize = 13.sp)
        }
        Chevron()
    }
}

@Composable
fun GridTile(title: String, subtitle: String, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .heightIn(min = 112.dp)
            .background(RaceColors.card, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SymbolMark(symbol, box = 26.dp)
        Spacer(Modifier.weight(1f))
        Text(title, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        Text(subtitle, color = RaceColors.secondary, fontSize = 12.sp, maxLines = 2)
    }
}

@Composable
fun HubTile(title: String, subtitle: String, symbol: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 104.dp)
            .background(RaceColors.card, RaceShape.card)
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(56.dp).background(RaceColors.accent.copy(alpha = 0.15f), RaceShape.chip),
            contentAlignment = Alignment.Center,
        ) {
            SymbolMark(symbol, box = 30.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = RaceColors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = RaceColors.secondary, fontSize = 15.sp)
        }
        Chevron()
    }
}

/** Строка настроек: значок 20 в колодце 42, заголовок и подпись. */
@Composable
fun SettingsRow(title: String, subtitle: String, symbol: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(42.dp).background(RaceColors.accent.copy(alpha = 0.15f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            SymbolMark(symbol, box = 20.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = RaceColors.secondary, fontSize = 13.sp)
        }
        Chevron()
    }
}

/** Свой знак у каждой плитки. Это не SF Symbol: простая фигура по имени пункта. */
@Composable
fun SymbolMark(symbol: String, tint: Color = RaceColors.accent, box: androidx.compose.ui.unit.Dp = 24.dp) {
    Canvas(Modifier.size(box)) {
        val w = size.minDimension
        val c = Offset(size.width / 2f, size.height / 2f)
        fun line(a: Offset, b: Offset, width: Float = w * 0.08f) = drawLine(tint, a, b, width, cap = StrokeCap.Round)
        when (symbol) {
            "qrcode" -> {
                val s = w * 0.22f
                listOf(0f, w - s).forEach { x ->
                    listOf(0f, w - s).forEach { y ->
                        drawRect(tint, Offset(x + w * 0.08f, y + w * 0.08f), androidx.compose.ui.geometry.Size(s, s))
                    }
                }
                drawCircle(tint, w * 0.08f, c)
            }
            "person.crop.circle.badge.plus" -> {
                drawCircle(tint, w * 0.14f, Offset(c.x - w * 0.06f, c.y - w * 0.16f))
                drawCircle(tint, w * 0.24f, Offset(c.x - w * 0.06f, c.y + w * 0.16f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                drawCircle(tint, w * 0.12f, Offset(w * 0.78f, w * 0.72f))
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.78f, w * 0.64f), Offset(w * 0.78f, w * 0.8f), w * 0.045f, cap = StrokeCap.Round)
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.7f, w * 0.72f), Offset(w * 0.86f, w * 0.72f), w * 0.045f, cap = StrokeCap.Round)
            }
            "chart.xyaxis.line" -> {
                line(Offset(w * 0.15f, w * 0.8f), Offset(w * 0.85f, w * 0.8f))
                line(Offset(w * 0.15f, w * 0.8f), Offset(w * 0.15f, w * 0.15f))
                line(Offset(w * 0.15f, w * 0.7f), Offset(w * 0.85f, w * 0.25f))
            }
            "flag.checkered" -> {
                line(Offset(w * 0.22f, w * 0.12f), Offset(w * 0.22f, w * 0.88f), w * 0.07f)
                val cell = w * 0.11f
                for (row in 0..2) {
                    for (col in 0..3) {
                        if ((row + col) % 2 == 0) {
                            drawRect(tint, Offset(w * 0.28f + col * cell, w * 0.16f + row * cell), androidx.compose.ui.geometry.Size(cell, cell))
                        }
                    }
                }
            }
            "figure.skiing.downhill", "ski" -> {
                drawCircle(tint, w * 0.1f, Offset(w * 0.62f, w * 0.22f))
                line(Offset(w * 0.55f, w * 0.34f), Offset(w * 0.28f, w * 0.78f))
                line(Offset(w * 0.18f, w * 0.82f), Offset(w * 0.82f, w * 0.55f))
            }
            "checkmark.shield.fill" -> {
                line(Offset(c.x, w * 0.12f), Offset(w * 0.82f, w * 0.28f), w * 0.08f)
                line(Offset(w * 0.82f, w * 0.28f), Offset(w * 0.72f, w * 0.72f), w * 0.08f)
                line(Offset(w * 0.72f, w * 0.72f), Offset(c.x, w * 0.88f), w * 0.08f)
                line(Offset(c.x, w * 0.88f), Offset(w * 0.28f, w * 0.72f), w * 0.08f)
                line(Offset(w * 0.28f, w * 0.72f), Offset(w * 0.18f, w * 0.28f), w * 0.08f)
                line(Offset(w * 0.18f, w * 0.28f), Offset(c.x, w * 0.12f), w * 0.08f)
                line(Offset(w * 0.38f, w * 0.5f), Offset(w * 0.48f, w * 0.62f), w * 0.07f)
                line(Offset(w * 0.48f, w * 0.62f), Offset(w * 0.68f, w * 0.38f), w * 0.07f)
            }
            "keyboard" -> {
                drawRoundRect(
                    tint, Offset(w * 0.08f, w * 0.22f), androidx.compose.ui.geometry.Size(w * 0.84f, w * 0.56f),
                    androidx.compose.ui.geometry.CornerRadius(w * 0.08f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f),
                )
                repeat(3) { row ->
                    repeat(4) { col ->
                        drawRoundRect(
                            tint,
                            Offset(w * (0.16f + col * 0.18f), w * (0.32f + row * 0.14f)),
                            androidx.compose.ui.geometry.Size(w * 0.12f, w * 0.08f),
                            androidx.compose.ui.geometry.CornerRadius(w * 0.02f),
                        )
                    }
                }
            }
            "gearshape.fill" -> {
                drawCircle(tint, w * 0.12f, c)
                drawCircle(tint, w * 0.28f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.08f))
                repeat(8) { i ->
                    val a = i * 3.14159f / 4f
                    val x = kotlin.math.cos(a)
                    val y = kotlin.math.sin(a)
                    line(Offset(c.x + x * w * 0.28f, c.y + y * w * 0.28f), Offset(c.x + x * w * 0.42f, c.y + y * w * 0.42f), w * 0.08f)
                }
            }
            "book.fill" -> {
                drawRoundRect(
                    tint, Offset(w * 0.22f, w * 0.14f), androidx.compose.ui.geometry.Size(w * 0.56f, w * 0.72f),
                    androidx.compose.ui.geometry.CornerRadius(w * 0.06f),
                )
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.34f, w * 0.18f), Offset(w * 0.34f, w * 0.82f), w * 0.045f, cap = StrokeCap.Round)
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.46f, w * 0.32f), Offset(w * 0.68f, w * 0.32f), w * 0.035f, cap = StrokeCap.Round)
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.46f, w * 0.46f), Offset(w * 0.68f, w * 0.46f), w * 0.035f, cap = StrokeCap.Round)
            }
            "slider.horizontal.3" -> repeat(3) { i ->
                val y = w * (0.25f + i * 0.25f)
                line(Offset(w * 0.15f, y), Offset(w * 0.85f, y))
                drawCircle(tint, w * 0.08f, Offset(w * (0.3f + i * 0.2f), y))
            }
            "dot.radiowaves.left.and.right" -> {
                drawCircle(tint, w * 0.08f, c)
                drawCircle(tint, w * 0.24f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
                drawCircle(tint, w * 0.4f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
            }
            "wifi" -> {
                line(Offset(w * 0.15f, w * 0.62f), Offset(c.x, w * 0.28f), w * 0.08f)
                line(Offset(c.x, w * 0.28f), Offset(w * 0.85f, w * 0.62f), w * 0.08f)
                drawCircle(tint, w * 0.08f, Offset(c.x, w * 0.75f))
            }
            "battery" -> {
                drawRoundRect(
                    tint, Offset(w * 0.18f, w * 0.28f), androidx.compose.ui.geometry.Size(w * 0.58f, w * 0.44f),
                    androidx.compose.ui.geometry.CornerRadius(w * 0.06f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f),
                )
                drawRect(tint, Offset(w * 0.78f, w * 0.4f), androidx.compose.ui.geometry.Size(w * 0.08f, w * 0.2f))
            }
            "antenna" -> {
                line(Offset(c.x, w * 0.85f), Offset(c.x, w * 0.22f), w * 0.07f)
                line(Offset(c.x, w * 0.22f), Offset(w * 0.72f, w * 0.4f), w * 0.07f)
                drawCircle(tint, w * 0.08f, Offset(c.x, w * 0.18f))
            }
            "clock.arrow.circlepath" -> {
                drawCircle(tint, w * 0.34f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                line(c, Offset(c.x, c.y - w * 0.18f))
            }
            "iphone" -> drawRoundRect(
                tint, Offset(w * 0.28f, w * 0.08f), androidx.compose.ui.geometry.Size(w * 0.44f, w * 0.84f),
                androidx.compose.ui.geometry.CornerRadius(w * 0.08f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f),
            )
            "speaker.wave.2.fill" -> {
                val cone = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.16f, w * 0.4f)
                    lineTo(w * 0.16f, w * 0.6f)
                    lineTo(w * 0.34f, w * 0.72f)
                    lineTo(w * 0.34f, w * 0.28f)
                    close()
                }
                drawPath(cone, tint)
                drawArc(tint, -50f, 100f, false, Offset(w * 0.32f, w * 0.28f), androidx.compose.ui.geometry.Size(w * 0.36f, w * 0.44f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
                drawArc(tint, -50f, 100f, false, Offset(w * 0.4f, w * 0.16f), androidx.compose.ui.geometry.Size(w * 0.48f, w * 0.68f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
            }
            "tray.full.fill" -> {
                line(Offset(w * 0.12f, w * 0.38f), Offset(w * 0.28f, w * 0.72f), w * 0.07f)
                line(Offset(w * 0.28f, w * 0.72f), Offset(w * 0.72f, w * 0.72f), w * 0.07f)
                line(Offset(w * 0.72f, w * 0.72f), Offset(w * 0.88f, w * 0.38f), w * 0.07f)
                line(Offset(w * 0.22f, w * 0.28f), Offset(w * 0.78f, w * 0.28f), w * 0.05f)
                line(Offset(w * 0.28f, w * 0.42f), Offset(w * 0.72f, w * 0.42f), w * 0.05f)
            }
            "timeTrial", "stopwatch" -> {
                drawCircle(tint, w * 0.32f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                line(c, Offset(c.x, w * 0.22f))
                line(c, Offset(w * 0.68f, c.y))
            }
            "shortTrack" -> {
                drawArc(tint, 200f, 220f, false, Offset(w * 0.16f, w * 0.16f), androidx.compose.ui.geometry.Size(w * 0.68f, w * 0.68f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                drawArc(tint, 20f, 220f, false, Offset(w * 0.16f, w * 0.16f), androidx.compose.ui.geometry.Size(w * 0.68f, w * 0.68f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                line(Offset(w * 0.72f, w * 0.22f), Offset(w * 0.84f, w * 0.18f), w * 0.07f)
                line(Offset(w * 0.84f, w * 0.18f), Offset(w * 0.78f, w * 0.34f), w * 0.07f)
                line(Offset(w * 0.22f, w * 0.72f), Offset(w * 0.16f, w * 0.84f), w * 0.07f)
                line(Offset(w * 0.16f, w * 0.84f), Offset(w * 0.32f, w * 0.78f), w * 0.07f)
            }
            "shuttle" -> {
                line(Offset(w * 0.15f, w * 0.35f), Offset(w * 0.75f, w * 0.35f), w * 0.08f)
                line(Offset(w * 0.55f, w * 0.2f), Offset(w * 0.82f, w * 0.35f))
                line(Offset(w * 0.82f, w * 0.35f), Offset(w * 0.55f, w * 0.5f))
                line(Offset(w * 0.85f, w * 0.65f), Offset(w * 0.25f, w * 0.65f), w * 0.08f)
                line(Offset(w * 0.45f, w * 0.5f), Offset(w * 0.18f, w * 0.65f))
                line(Offset(w * 0.18f, w * 0.65f), Offset(w * 0.45f, w * 0.8f))
            }
            "turn", "list.number" -> {
                repeat(3) { i ->
                    val y = w * (0.28f + i * 0.22f)
                    line(Offset(w * 0.22f, y), Offset(w * 0.82f, y), w * 0.07f)
                    drawCircle(tint, w * 0.05f, Offset(w * 0.12f, y))
                }
            }
            "parallel" -> {
                line(Offset(w * 0.22f, c.y), Offset(w * 0.78f, c.y), w * 0.1f)
                line(Offset(w * 0.22f, w * 0.32f), Offset(w * 0.78f, w * 0.32f), w * 0.1f)
            }
            "stop.circle.fill" -> {
                drawCircle(tint, w * 0.4f, c)
                drawRoundRect(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.35f, w * 0.35f), androidx.compose.ui.geometry.Size(w * 0.3f, w * 0.3f), androidx.compose.ui.geometry.CornerRadius(w * 0.04f))
            }
            "play.fill", "play.circle.fill" -> {
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.32f, w * 0.22f)
                    lineTo(w * 0.78f, c.y)
                    lineTo(w * 0.32f, w * 0.78f)
                    close()
                }
                drawPath(path, tint)
            }
            "info.circle" -> {
                drawCircle(tint, w * 0.38f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                drawCircle(tint, w * 0.05f, Offset(c.x, w * 0.32f))
                line(Offset(c.x, w * 0.44f), Offset(c.x, w * 0.7f), w * 0.07f)
            }
            "exclamationmark.triangle.fill" -> {
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(c.x, w * 0.12f)
                    lineTo(w * 0.88f, w * 0.84f)
                    lineTo(w * 0.12f, w * 0.84f)
                    close()
                }
                drawPath(path, tint)
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(c.x, w * 0.38f), Offset(c.x, w * 0.62f), w * 0.07f, cap = StrokeCap.Round)
                drawCircle(androidx.compose.ui.graphics.Color.Black, w * 0.045f, Offset(c.x, w * 0.72f))
            }
            "checkmark.circle.fill" -> {
                drawCircle(tint, w * 0.4f, c)
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.3f, c.y), Offset(w * 0.45f, w * 0.66f), w * 0.08f, cap = StrokeCap.Round)
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.45f, w * 0.66f), Offset(w * 0.72f, w * 0.36f), w * 0.08f, cap = StrokeCap.Round)
            }
            "xmark.octagon.fill" -> {
                val octagon = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.32f, w * 0.08f)
                    lineTo(w * 0.68f, w * 0.08f)
                    lineTo(w * 0.92f, w * 0.32f)
                    lineTo(w * 0.92f, w * 0.68f)
                    lineTo(w * 0.68f, w * 0.92f)
                    lineTo(w * 0.32f, w * 0.92f)
                    lineTo(w * 0.08f, w * 0.68f)
                    lineTo(w * 0.08f, w * 0.32f)
                    close()
                }
                drawPath(octagon, tint)
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.34f, w * 0.34f), Offset(w * 0.66f, w * 0.66f), w * 0.07f, cap = StrokeCap.Round)
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.66f, w * 0.34f), Offset(w * 0.34f, w * 0.66f), w * 0.07f, cap = StrokeCap.Round)
            }
            "questionmark.circle" -> {
                drawCircle(tint, w * 0.38f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                drawCircle(tint, w * 0.05f, Offset(c.x, w * 0.7f))
                line(Offset(c.x, w * 0.32f), Offset(c.x, w * 0.55f), w * 0.07f)
            }
            "eye" -> {
                drawOval(tint, Offset(w * 0.1f, w * 0.32f), androidx.compose.ui.geometry.Size(w * 0.8f, w * 0.36f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                drawCircle(tint, w * 0.1f, c)
            }
            "video.fill" -> {
                drawRoundRect(tint, Offset(w * 0.08f, w * 0.28f), androidx.compose.ui.geometry.Size(w * 0.58f, w * 0.44f), androidx.compose.ui.geometry.CornerRadius(w * 0.08f))
                val lens = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.66f, w * 0.38f)
                    lineTo(w * 0.9f, w * 0.28f)
                    lineTo(w * 0.9f, w * 0.72f)
                    lineTo(w * 0.66f, w * 0.62f)
                    close()
                }
                drawPath(lens, tint)
            }
            "person.2.wave.2.fill" -> {
                drawCircle(tint, w * 0.09f, Offset(w * 0.32f, w * 0.3f))
                drawCircle(tint, w * 0.09f, Offset(w * 0.55f, w * 0.3f))
                line(Offset(w * 0.2f, w * 0.78f), Offset(w * 0.4f, w * 0.5f))
                line(Offset(w * 0.46f, w * 0.5f), Offset(w * 0.66f, w * 0.78f))
                drawArc(tint, -40f, 80f, false, Offset(w * 0.62f, w * 0.22f), androidx.compose.ui.geometry.Size(w * 0.28f, w * 0.36f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.05f))
                drawArc(tint, -40f, 80f, false, Offset(w * 0.7f, w * 0.28f), androidx.compose.ui.geometry.Size(w * 0.22f, w * 0.28f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.05f))
            }
            "person.3.fill" -> {
                drawCircle(tint, w * 0.08f, Offset(w * 0.28f, w * 0.32f))
                drawCircle(tint, w * 0.1f, Offset(w * 0.5f, w * 0.26f))
                drawCircle(tint, w * 0.08f, Offset(w * 0.72f, w * 0.32f))
                line(Offset(w * 0.16f, w * 0.8f), Offset(w * 0.36f, w * 0.52f))
                line(Offset(w * 0.38f, w * 0.48f), Offset(w * 0.62f, w * 0.48f))
                line(Offset(w * 0.64f, w * 0.52f), Offset(w * 0.84f, w * 0.8f))
            }
            "cloud.sun.fill", "cloud.sun" -> {
                drawCircle(tint, w * 0.12f, Offset(w * 0.7f, w * 0.3f))
                line(Offset(w * 0.7f, w * 0.08f), Offset(w * 0.7f, w * 0.16f), w * 0.05f)
                line(Offset(w * 0.88f, w * 0.3f), Offset(w * 0.82f, w * 0.3f), w * 0.05f)
                line(Offset(w * 0.82f, w * 0.14f), Offset(w * 0.76f, w * 0.18f), w * 0.05f)
                drawCircle(tint, w * 0.16f, Offset(w * 0.32f, w * 0.58f))
                drawCircle(tint, w * 0.2f, Offset(w * 0.5f, w * 0.62f))
                drawCircle(tint, w * 0.14f, Offset(w * 0.66f, w * 0.58f))
            }
            "checklist" -> {
                repeat(3) { i ->
                    val y = w * (0.28f + i * 0.22f)
                    line(Offset(w * 0.18f, y), Offset(w * 0.32f, y + w * 0.08f), w * 0.06f)
                    line(Offset(w * 0.4f, y), Offset(w * 0.82f, y), w * 0.06f)
                }
            }
            "calendar" -> drawRoundRect(tint, Offset(w * 0.18f, w * 0.22f), androidx.compose.ui.geometry.Size(w * 0.64f, w * 0.58f), androidx.compose.ui.geometry.CornerRadius(w * 0.08f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
            "clock" -> {
                drawCircle(tint, w * 0.34f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                line(c, Offset(c.x, w * 0.28f))
                line(c, Offset(w * 0.68f, c.y))
            }
            "arrow.up.left.and.arrow.down.right" -> {
                line(Offset(w * 0.22f, w * 0.42f), Offset(w * 0.22f, w * 0.22f))
                line(Offset(w * 0.22f, w * 0.22f), Offset(w * 0.42f, w * 0.22f))
                line(Offset(w * 0.78f, w * 0.58f), Offset(w * 0.78f, w * 0.78f))
                line(Offset(w * 0.78f, w * 0.78f), Offset(w * 0.58f, w * 0.78f))
            }
            "square.and.arrow.up" -> {
                drawRoundRect(tint, Offset(w * 0.22f, w * 0.38f), androidx.compose.ui.geometry.Size(w * 0.56f, w * 0.46f), androidx.compose.ui.geometry.CornerRadius(w * 0.06f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                line(Offset(c.x, w * 0.55f), Offset(c.x, w * 0.16f))
            }
            "trash" -> {
                line(Offset(w * 0.28f, w * 0.28f), Offset(w * 0.72f, w * 0.28f))
                line(Offset(w * 0.32f, w * 0.28f), Offset(w * 0.38f, w * 0.82f))
                line(Offset(w * 0.68f, w * 0.28f), Offset(w * 0.62f, w * 0.82f))
            }
            "speaker.slash.fill" -> {
                val cone = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.14f, w * 0.4f)
                    lineTo(w * 0.14f, w * 0.6f)
                    lineTo(w * 0.32f, w * 0.72f)
                    lineTo(w * 0.32f, w * 0.28f)
                    close()
                }
                drawPath(cone, tint)
                line(Offset(w * 0.42f, w * 0.28f), Offset(w * 0.82f, w * 0.72f), w * 0.07f)
            }
            "bolt.fill" -> {
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.58f, w * 0.1f)
                    lineTo(w * 0.28f, w * 0.55f)
                    lineTo(w * 0.48f, w * 0.55f)
                    lineTo(w * 0.4f, w * 0.9f)
                    lineTo(w * 0.74f, w * 0.42f)
                    lineTo(w * 0.52f, w * 0.42f)
                    close()
                }
                drawPath(path, tint)
            }
            "cpu" -> {
                drawRoundRect(tint, Offset(w * 0.28f, w * 0.28f), androidx.compose.ui.geometry.Size(w * 0.44f, w * 0.44f), androidx.compose.ui.geometry.CornerRadius(w * 0.04f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                listOf(0.38f, 0.5f, 0.62f).forEach { t ->
                    line(Offset(w * t, w * 0.18f), Offset(w * t, w * 0.28f), w * 0.05f)
                    line(Offset(w * t, w * 0.72f), Offset(w * t, w * 0.82f), w * 0.05f)
                    line(Offset(w * 0.18f, w * t), Offset(w * 0.28f, w * t), w * 0.05f)
                    line(Offset(w * 0.72f, w * t), Offset(w * 0.82f, w * t), w * 0.05f)
                }
            }
            "iphone.radiowaves.left.and.right", "antenna.radiowaves.left.and.right" -> {
                drawRoundRect(tint, Offset(w * 0.38f, w * 0.22f), androidx.compose.ui.geometry.Size(w * 0.24f, w * 0.56f), androidx.compose.ui.geometry.CornerRadius(w * 0.04f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
                drawCircle(tint, w * 0.28f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.05f))
            }
            "scope" -> {
                drawCircle(tint, w * 0.28f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
                line(Offset(c.x, w * 0.12f), Offset(c.x, w * 0.28f))
                line(Offset(c.x, w * 0.72f), Offset(c.x, w * 0.88f))
            }
            "lock.fill" -> {
                drawArc(tint, 180f, 180f, false, Offset(w * 0.3f, w * 0.16f), androidx.compose.ui.geometry.Size(w * 0.4f, w * 0.4f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                drawRoundRect(tint, Offset(w * 0.26f, w * 0.42f), androidx.compose.ui.geometry.Size(w * 0.48f, w * 0.4f), androidx.compose.ui.geometry.CornerRadius(w * 0.06f))
            }
            "square.grid.2x2" -> {
                val s = w * 0.28f
                listOf(0.18f to 0.18f, 0.54f to 0.18f, 0.18f to 0.54f, 0.54f to 0.54f).forEach { (x, y) ->
                    drawRoundRect(tint, Offset(w * x, w * y), androidx.compose.ui.geometry.Size(s, s), androidx.compose.ui.geometry.CornerRadius(w * 0.04f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.05f))
                }
            }
            "plus.circle.fill" -> {
                drawCircle(tint, w * 0.4f, c)
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(c.x, w * 0.32f), Offset(c.x, w * 0.68f), w * 0.08f, cap = StrokeCap.Round)
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.32f, c.y), Offset(w * 0.68f, c.y), w * 0.08f, cap = StrokeCap.Round)
            }
            "trophy.fill", "trophy" -> {
                line(Offset(w * 0.3f, w * 0.22f), Offset(w * 0.7f, w * 0.22f), w * 0.08f)
                line(Offset(c.x, w * 0.22f), Offset(c.x, w * 0.62f))
                line(Offset(w * 0.35f, w * 0.78f), Offset(w * 0.65f, w * 0.78f), w * 0.08f)
            }
            "nosign" -> {
                drawCircle(tint, w * 0.36f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                line(Offset(w * 0.28f, w * 0.72f), Offset(w * 0.72f, w * 0.28f), w * 0.07f)
            }
            "tv" -> {
                drawRoundRect(tint, Offset(w * 0.1f, w * 0.18f), androidx.compose.ui.geometry.Size(w * 0.8f, w * 0.5f), androidx.compose.ui.geometry.CornerRadius(w * 0.06f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                line(Offset(c.x, w * 0.68f), Offset(c.x, w * 0.8f), w * 0.07f)
                line(Offset(w * 0.32f, w * 0.82f), Offset(w * 0.68f, w * 0.82f), w * 0.07f)
            }
            "checkmark.seal.fill" -> {
                val seal = androidx.compose.ui.graphics.Path().apply {
                    moveTo(c.x, w * 0.08f)
                    lineTo(w * 0.62f, w * 0.18f)
                    lineTo(w * 0.82f, w * 0.38f)
                    lineTo(w * 0.92f, w * 0.62f)
                    lineTo(w * 0.72f, w * 0.82f)
                    lineTo(c.x, w * 0.92f)
                    lineTo(w * 0.28f, w * 0.82f)
                    lineTo(w * 0.08f, w * 0.62f)
                    lineTo(w * 0.18f, w * 0.38f)
                    lineTo(w * 0.38f, w * 0.18f)
                    close()
                }
                drawPath(seal, tint)
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.34f, w * 0.52f), Offset(w * 0.46f, w * 0.66f), w * 0.07f, cap = StrokeCap.Round)
                drawLine(androidx.compose.ui.graphics.Color.Black, Offset(w * 0.46f, w * 0.66f), Offset(w * 0.68f, w * 0.38f), w * 0.07f, cap = StrokeCap.Round)
            }
            "externaldrive.fill" -> {
                drawRoundRect(tint, Offset(w * 0.18f, w * 0.22f), androidx.compose.ui.geometry.Size(w * 0.64f, w * 0.5f), androidx.compose.ui.geometry.CornerRadius(w * 0.08f))
                drawCircle(androidx.compose.ui.graphics.Color.Black, w * 0.06f, Offset(w * 0.38f, w * 0.47f))
                line(Offset(w * 0.28f, w * 0.78f), Offset(w * 0.72f, w * 0.78f), w * 0.06f)
            }
            "wrench.and.screwdriver.fill" -> {
                line(Offset(w * 0.22f, w * 0.78f), Offset(w * 0.62f, w * 0.38f), w * 0.08f)
                drawCircle(tint, w * 0.1f, Offset(w * 0.7f, w * 0.28f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
                line(Offset(w * 0.72f, w * 0.78f), Offset(w * 0.42f, w * 0.32f), w * 0.06f)
                line(Offset(w * 0.36f, w * 0.26f), Offset(w * 0.5f, w * 0.4f), w * 0.06f)
            }
            "lightbulb.fill" -> {
                drawCircle(tint, w * 0.22f, Offset(c.x, w * 0.38f))
                line(Offset(w * 0.4f, w * 0.72f), Offset(w * 0.6f, w * 0.72f), w * 0.08f)
            }
            "book" -> {
                drawRoundRect(tint, Offset(w * 0.22f, w * 0.16f), androidx.compose.ui.geometry.Size(w * 0.56f, w * 0.68f), androidx.compose.ui.geometry.CornerRadius(w * 0.04f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                line(Offset(w * 0.36f, w * 0.16f), Offset(w * 0.36f, w * 0.84f), w * 0.05f)
            }
            "camera.viewfinder" -> {
                drawRoundRect(tint, Offset(w * 0.18f, w * 0.28f), androidx.compose.ui.geometry.Size(w * 0.64f, w * 0.46f), androidx.compose.ui.geometry.CornerRadius(w * 0.08f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                drawCircle(tint, w * 0.12f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
            }
            "pause.fill" -> {
                drawRect(tint, Offset(w * 0.28f, w * 0.22f), androidx.compose.ui.geometry.Size(w * 0.14f, w * 0.56f))
                drawRect(tint, Offset(w * 0.58f, w * 0.22f), androidx.compose.ui.geometry.Size(w * 0.14f, w * 0.56f))
            }
            "backward.frame.fill" -> {
                line(Offset(w * 0.28f, w * 0.22f), Offset(w * 0.28f, w * 0.78f), w * 0.08f)
                val head = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.78f, w * 0.22f)
                    lineTo(w * 0.4f, c.y)
                    lineTo(w * 0.78f, w * 0.78f)
                    close()
                }
                drawPath(head, tint)
            }
            "forward.frame.fill" -> {
                line(Offset(w * 0.72f, w * 0.22f), Offset(w * 0.72f, w * 0.78f), w * 0.08f)
                val head = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.22f, w * 0.22f)
                    lineTo(w * 0.6f, c.y)
                    lineTo(w * 0.22f, w * 0.78f)
                    close()
                }
                drawPath(head, tint)
            }
            "xmark" -> {
                line(Offset(w * 0.28f, w * 0.28f), Offset(w * 0.72f, w * 0.72f), w * 0.08f)
                line(Offset(w * 0.72f, w * 0.28f), Offset(w * 0.28f, w * 0.72f), w * 0.08f)
            }
            "iphone.and.arrow.forward" -> {
                drawRoundRect(tint, Offset(w * 0.22f, w * 0.16f), androidx.compose.ui.geometry.Size(w * 0.36f, w * 0.68f), androidx.compose.ui.geometry.CornerRadius(w * 0.06f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
                line(Offset(w * 0.62f, c.y), Offset(w * 0.86f, c.y), w * 0.07f)
            }
            "battery.100" -> {
                drawRoundRect(tint, Offset(w * 0.16f, w * 0.3f), androidx.compose.ui.geometry.Size(w * 0.6f, w * 0.4f), androidx.compose.ui.geometry.CornerRadius(w * 0.06f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
                drawRect(tint, Offset(w * 0.22f, w * 0.38f), androidx.compose.ui.geometry.Size(w * 0.42f, w * 0.24f))
            }
            "tablecells" -> {
                drawRoundRect(tint, Offset(w * 0.16f, w * 0.18f), androidx.compose.ui.geometry.Size(w * 0.68f, w * 0.64f), androidx.compose.ui.geometry.CornerRadius(w * 0.04f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
                line(Offset(w * 0.5f, w * 0.18f), Offset(w * 0.5f, w * 0.82f), w * 0.05f)
                line(Offset(w * 0.16f, w * 0.5f), Offset(w * 0.84f, w * 0.5f), w * 0.05f)
            }
            "doc.richtext" -> {
                drawRoundRect(tint, Offset(w * 0.24f, w * 0.12f), androidx.compose.ui.geometry.Size(w * 0.52f, w * 0.76f), androidx.compose.ui.geometry.CornerRadius(w * 0.04f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
                line(Offset(w * 0.34f, w * 0.32f), Offset(w * 0.66f, w * 0.32f), w * 0.05f)
                line(Offset(w * 0.34f, w * 0.46f), Offset(w * 0.66f, w * 0.46f), w * 0.05f)
                line(Offset(w * 0.34f, w * 0.6f), Offset(w * 0.54f, w * 0.6f), w * 0.05f)
            }
            "doc.plaintext" -> {
                drawRoundRect(tint, Offset(w * 0.24f, w * 0.12f), androidx.compose.ui.geometry.Size(w * 0.52f, w * 0.76f), androidx.compose.ui.geometry.CornerRadius(w * 0.04f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
                line(Offset(w * 0.34f, w * 0.4f), Offset(w * 0.66f, w * 0.4f), w * 0.05f)
                line(Offset(w * 0.34f, w * 0.56f), Offset(w * 0.66f, w * 0.56f), w * 0.05f)
            }
            "chevron.left.forwardslash.chevron.right" -> {
                line(Offset(w * 0.28f, w * 0.32f), Offset(w * 0.16f, c.y), w * 0.07f)
                line(Offset(w * 0.16f, c.y), Offset(w * 0.28f, w * 0.68f), w * 0.07f)
                line(Offset(w * 0.58f, w * 0.28f), Offset(w * 0.42f, w * 0.72f), w * 0.07f)
                line(Offset(w * 0.72f, w * 0.32f), Offset(w * 0.84f, c.y), w * 0.07f)
                line(Offset(w * 0.84f, c.y), Offset(w * 0.72f, w * 0.68f), w * 0.07f)
            }
            "icloud.and.arrow.up" -> {
                drawCircle(tint, w * 0.16f, Offset(w * 0.38f, w * 0.58f))
                drawCircle(tint, w * 0.12f, Offset(w * 0.58f, w * 0.62f))
                line(Offset(c.x, w * 0.22f), Offset(c.x, w * 0.48f), w * 0.07f)
                line(Offset(w * 0.4f, w * 0.34f), Offset(c.x, w * 0.18f), w * 0.07f)
                line(Offset(w * 0.6f, w * 0.34f), Offset(c.x, w * 0.18f), w * 0.07f)
            }
            "link" -> {
                drawRoundRect(tint, Offset(w * 0.12f, w * 0.38f), androidx.compose.ui.geometry.Size(w * 0.36f, w * 0.24f), androidx.compose.ui.geometry.CornerRadius(w * 0.1f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
                drawRoundRect(tint, Offset(w * 0.52f, w * 0.38f), androidx.compose.ui.geometry.Size(w * 0.36f, w * 0.24f), androidx.compose.ui.geometry.CornerRadius(w * 0.1f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f))
            }
            "chart.bar.fill" -> {
                drawRect(tint, Offset(w * 0.18f, w * 0.48f), androidx.compose.ui.geometry.Size(w * 0.16f, w * 0.34f))
                drawRect(tint, Offset(w * 0.42f, w * 0.28f), androidx.compose.ui.geometry.Size(w * 0.16f, w * 0.54f))
                drawRect(tint, Offset(w * 0.66f, w * 0.4f), androidx.compose.ui.geometry.Size(w * 0.16f, w * 0.42f))
            }
            "chart.bar.xaxis" -> {
                line(Offset(w * 0.14f, w * 0.82f), Offset(w * 0.88f, w * 0.82f), w * 0.06f)
                drawRect(tint, Offset(w * 0.22f, w * 0.46f), androidx.compose.ui.geometry.Size(w * 0.14f, w * 0.36f))
                drawRect(tint, Offset(w * 0.44f, w * 0.28f), androidx.compose.ui.geometry.Size(w * 0.14f, w * 0.54f))
                drawRect(tint, Offset(w * 0.66f, w * 0.4f), androidx.compose.ui.geometry.Size(w * 0.14f, w * 0.42f))
            }
            "wand.and.stars" -> {
                line(Offset(w * 0.22f, w * 0.78f), Offset(w * 0.62f, w * 0.28f), w * 0.08f)
                drawCircle(tint, w * 0.06f, Offset(w * 0.74f, w * 0.24f))
                drawCircle(tint, w * 0.04f, Offset(w * 0.58f, w * 0.16f))
                drawCircle(tint, w * 0.035f, Offset(w * 0.82f, w * 0.4f))
            }
            "location.circle" -> {
                drawCircle(tint, w * 0.34f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.06f))
                drawCircle(tint, w * 0.08f, Offset(c.x, w * 0.4f))
                line(Offset(c.x, w * 0.48f), Offset(c.x, w * 0.7f), w * 0.06f)
            }
            else -> drawCircle(tint, w * 0.28f, c)
        }
    }
}

/**
 * Смахивание влево открывает действия справа, вправо — слева.
 * Кнопки остаются, пока их не нажмут. Короткий жест возвращает строку.
 */
@Composable
fun SwipeRow(
    label: String,
    onSwipe: () -> Unit,
    leading: String? = null,
    onLeading: (() -> Unit)? = null,
    second: String? = null,
    onSecond: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var offset by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxWidth().clip(RaceShape.control)) {
        Row(Modifier.matchParentSize()) {
            if (leading != null && onLeading != null) {
                Box(
                    Modifier.width(120.dp).fillMaxHeight().background(RaceColors.accent).clickable {
                        onLeading()
                        offset = 0f
                    },
                    contentAlignment = Alignment.Center,
                ) { Text(leading, color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.weight(1f))
            if (second != null && onSecond != null) {
                Box(
                    Modifier.width(88.dp).fillMaxHeight().background(RaceColors.wait).clickable {
                        onSecond()
                        offset = 0f
                    },
                    contentAlignment = Alignment.Center,
                ) { Text(second, color = Color.Black, fontWeight = FontWeight.SemiBold) }
            }
            Box(
                Modifier.width(100.dp).fillMaxHeight().background(RaceColors.worst).clickable {
                    onSwipe()
                    offset = 0f
                },
                contentAlignment = Alignment.Center,
            ) { Text(label, color = Color.White, fontWeight = FontWeight.SemiBold) }
        }
        Box(
            Modifier.fillMaxWidth().offset { IntOffset(offset.toInt(), 0) }.background(RaceColors.card).pointerInput(onSwipe, onLeading, onSecond) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { _, dx ->
                        val min = if (second != null) -280f else -180f
                        val max = if (leading != null) 160f else 0f
                        offset = (offset + dx).coerceIn(min, max)
                    },
                    onDragEnd = {
                        offset = when {
                            offset < -80f -> if (second != null) -220f else -140f
                            offset > 80f && leading != null -> 140f
                            else -> 0f
                        }
                    },
                    onDragCancel = { offset = 0f },
                )
            },
        ) { content() }
    }
}
