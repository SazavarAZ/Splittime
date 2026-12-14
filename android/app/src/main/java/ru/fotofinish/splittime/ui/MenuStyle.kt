package ru.fotofinish.splittime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            onBack != null -> Text(
                "Назад",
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

/** Секция списка inset grouped: шапка, карточка 18, подпись снизу. Отступ страницы — 16, без второго. */
@Composable
fun GroupedSection(
    header: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (header != null) {
            Text(
                header,
                color = RaceColors.secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Column(
            Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
        Text(if (on) "Вкл" else "Выкл", color = if (on) RaceColors.best else RaceColors.secondary, fontWeight = FontWeight.SemiBold)
    }
}

/** Плитка режима: значок, «ВЫБРАН», подпись. Карточка 18. */
@Composable
fun ModeTile(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(RaceColors.card, RoundedCornerShape(20.dp))
            .border(if (selected) 2.dp else 0.dp, if (selected) RaceColors.best.copy(alpha = 0.7f) else Color.Transparent, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(52.dp).background(RaceColors.cardHi, RaceShape.control),
                contentAlignment = Alignment.Center,
            ) {
                Text("▶", color = RaceColors.accent, fontSize = 24.sp, fontWeight = FontWeight.Bold)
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
            Text("i", color = RaceColors.secondary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun Chevron() {
    Text("›", color = RaceColors.secondary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
}

/** Широкая плитка «Ещё»: значок, заголовок, подпись, шеврон. Радиус карточки остаётся 18. */
@Composable
fun WideTile(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(RaceColors.card, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("▣", color = RaceColors.accent, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(48.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = RaceColors.secondary, fontSize = 13.sp)
        }
        Chevron()
    }
}

@Composable
fun GridTile(title: String, subtitle: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .heightIn(min = 112.dp)
            .background(RaceColors.card, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("▣", color = RaceColors.accent, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Text(title, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        Text(subtitle, color = RaceColors.secondary, fontSize = 12.sp, maxLines = 2)
    }
}

@Composable
fun HubTile(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 104.dp)
            .background(RaceColors.card, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(56.dp).background(RaceColors.accent.copy(alpha = 0.15f), RaceShape.control),
            contentAlignment = Alignment.Center,
        ) {
            Text("▣", color = RaceColors.accent, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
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
fun SettingsRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(42.dp).background(RaceColors.accent.copy(alpha = 0.15f), RaceShape.control),
            contentAlignment = Alignment.Center,
        ) {
            Text("●", color = RaceColors.accent, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = RaceColors.secondary, fontSize = 13.sp)
        }
        Chevron()
    }
}
