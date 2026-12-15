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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Кружок «?» как `GuidesButton`: 22, жирный, акцент. */
@Composable
fun GuidesMark(onClick: () -> Unit) {
    // Как на iPhone 26: круглая кнопка панели на подложке, внутри оранжевый кружок с «?».
    Box(
        Modifier.size(44.dp).background(RaceColors.cardHi, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(26.dp).background(RaceColors.accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // На iPhone «?» — прорезь в кружке: сквозь неё видна подложка кнопки.
            Text("?", color = if (RaceColors.text == Color.White) Color.Black else RaceColors.cardHi, fontSize = 17.sp, fontWeight = FontWeight.Bold)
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
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IosBar(
            title,
            leading = when {
                onBack != null -> ({ DismissButton(if (backLabel == "Закрыть") backLabel else "Назад", onBack) })
                onGuides != null -> ({ GuidesMark(onGuides) })
                else -> null
            },
            trailing = { Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.CenterEnd) { trailing() } },
        )
    }
}

/** Крупный заголовок вкладки: 34, жирный, слева; уезжает вместе с содержимым. */
@Composable
fun LargeTitle(title: String) {
    Text(title, color = RaceColors.text, fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (header != null) {
            // Заголовок секции iOS 26: обычный регистр, 17, полужирный, серый.
            Text(
                header,
                color = RaceColors.secondary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp).padding(top = 8.dp),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(IosList.cornerRadius))
                .background(groupedCard)
                .padding(horizontal = IosList.rowPadding, vertical = 2.dp),
            content = content,
        )
        if (footer != null) {
            Text(footer, color = RaceColors.secondary, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(horizontal = 20.dp))
        }
    }
}

@Composable
fun GroupDivider(startIndent: androidx.compose.ui.unit.Dp = 0.dp) {
    HorizontalDivider(Modifier.padding(start = startIndent), thickness = 0.5.dp, color = RaceColors.text.copy(alpha = 0.16f))
}

/** Сегмент как `.pickerStyle(.segmented)`. Скругление кнопки — 12. */
@Composable
fun Segmented(options: List<String>, selected: String, fontSize: androidx.compose.ui.unit.TextUnit = 14.sp, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(segmentTrack(), CircleShape).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { option ->
            val on = option == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (on) segmentThumb() else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(vertical = 7.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    option,
                    color = RaceColors.text,
                    fontSize = fontSize,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Подложка и выбранная «таблетка» сегмента, как у `.pickerStyle(.segmented)` в тёмной и светлой теме. */
@Composable
private fun segmentTrack(): Color = RaceColors.text.copy(alpha = if (RaceColors.background.luminance() < 0.5f) 0.12f else 0.06f)

@Composable
private fun segmentThumb(): Color = if (RaceColors.background.luminance() < 0.5f) Color(0x63, 0x63, 0x66) else Color.White

@Composable
fun SwitchRow(title: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
        IosSwitch(checked = on, onCheckedChange = { onClick() })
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
    // Шеврон строки iOS: серый, примерно в 0.8 кегля строки.
    val box = with(androidx.compose.ui.platform.LocalDensity.current) { (size * 0.95f).toDp() }
    SymbolGlyph("chevron_right", RaceColors.text.copy(alpha = 0.3f), box)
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
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { SymbolMark(symbol, box = 30.dp) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = RaceColors.secondary, fontSize = 13.sp)
        }
        SymbolMark("chevron.right", RaceColors.secondary, 17.dp)
    }
}

@Composable
fun GridTile(title: String, subtitle: String, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .heightIn(min = 140.dp)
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
        SymbolMark("chevron.right", RaceColors.secondary, 17.dp)
    }
}

/** Строка настроек: значок 20 в колодце 42, заголовок и подпись. */
@Composable
fun SettingsRow(title: String, subtitle: String, symbol: String, onClick: () -> Unit) {
    Row(
        // Как SettingsTopicRow: .padding(.vertical, 6) плюс 11 — отступ строки списка iOS.
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 17.dp),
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
            Text(title, color = RaceColors.text, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = RaceColors.secondary, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Chevron()
    }
}

/**
 * Значок по имени SF Symbol, как `Image(systemName:)` на iPhone.
 * Рисуется похожим значком Material Symbols Rounded (см. SfSymbols); ".fill" — залитый.
 */
@Composable
fun SymbolMark(symbol: String, tint: Color = RaceColors.accent, box: androidx.compose.ui.unit.Dp = 24.dp) {
    val glyph = SfSymbols.material(symbol)
    Box(Modifier.size(box), contentAlignment = Alignment.Center) {
        if (glyph == null) {
            Canvas(Modifier.size(box)) { drawCircle(tint, size.minDimension * 0.28f) }
        } else {
            // Знак SF при том же кегле крупнее знака Material: масштаб 1.25 выравнивает их на глаз.
            Box(Modifier.requiredSize(box * 1.25f), contentAlignment = Alignment.Center) {
                SymbolGlyph(glyph, tint, box * 1.25f, SfSymbols.filled(symbol))
            }
        }
    }
}

/** Кнопка действия по смахиванию: цветная капсула со значком и подпись под ней. */
class SwipeAction(val label: String, val symbol: String, val color: Color, val ink: Color = Color.White, val onClick: () -> Unit)

/** Удаление: на iPhone кнопка берёт цвет приложения. */
fun deleteAction(onClick: () -> Unit) = SwipeAction("Удалить", "trash.fill", RaceColors.accent, onClick = onClick)

private val swipeSlot = 62.dp

/**
 * Смахивание влево открывает действия справа, вправо — слева, как `.swipeActions`.
 * Кнопки остаются, пока их не нажмут. Короткий жест возвращает строку.
 */
@Composable
fun SwipeRow(
    trailing: List<SwipeAction> = emptyList(),
    leading: List<SwipeAction> = emptyList(),
    surface: Color = RaceColors.card,
    content: @Composable () -> Unit,
) {
    var offset by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxWidth()) {
        if (offset > 0f) {
            SwipeButtons(leading, Modifier.matchParentSize(), Arrangement.Start) { offset = 0f }
        } else if (offset < 0f) {
            SwipeButtons(trailing, Modifier.matchParentSize(), Arrangement.End) { offset = 0f }
        }
        Box(
            Modifier.fillMaxWidth().offset { IntOffset(offset.toInt(), 0) }.background(surface).pointerInput(trailing.size, leading.size) {
                // Строка останавливается ровно на ширине кнопок.
                val right = (swipeSlot * trailing.size + 10.dp).toPx().takeIf { trailing.isNotEmpty() } ?: 0f
                val left = (swipeSlot * leading.size + 10.dp).toPx().takeIf { leading.isNotEmpty() } ?: 0f
                detectHorizontalDragGestures(
                    onHorizontalDrag = { _, dx -> offset = (offset + dx).coerceIn(-right, left) },
                    onDragEnd = {
                        offset = when {
                            right > 0f && offset < -right / 2 -> -right
                            left > 0f && offset > left / 2 -> left
                            else -> 0f
                        }
                    },
                    onDragCancel = { offset = 0f },
                )
            },
        ) { content() }
    }
}

@Composable
private fun SwipeButtons(actions: List<SwipeAction>, modifier: Modifier, side: Arrangement.Horizontal, close: () -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        // В низкой строке подписи не помещаются: остаётся значок, как на iPhone.
        val tall = maxHeight >= 76.dp
        val height = if (tall) 46.dp else (maxHeight - 8.dp).coerceIn(28.dp, 46.dp)
        Row(Modifier.fillMaxSize(), horizontalArrangement = side, verticalAlignment = Alignment.CenterVertically) {
            actions.forEach { action ->
                Column(
                    Modifier.width(swipeSlot).clickable {
                        action.onClick()
                        close()
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        Modifier.width(54.dp).height(height).clip(androidx.compose.foundation.shape.CircleShape).background(action.color),
                        contentAlignment = Alignment.Center,
                    ) { SymbolMark(action.symbol, action.ink, 20.dp) }
                    if (tall) Text(action.label, color = RaceColors.secondary, fontSize = 12.sp, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
