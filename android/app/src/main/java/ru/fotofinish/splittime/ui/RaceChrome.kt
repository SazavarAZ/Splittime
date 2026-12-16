package ru.fotofinish.splittime.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Скругления `UI` на iPhone: карточка 18, чип 14, кнопка 12. */
object RaceShape {
    val card = RoundedCornerShape(18.dp)
    val chip = RoundedCornerShape(14.dp)
    val control = RoundedCornerShape(12.dp)
}

/**
 * Цифры как `Theme.digits` (SF Pro Rounded, тяжёлое начертание): скруглённый Nunito
 * из приложения — системного скруглённого шрифта на Android-телефонах обычно нет.
 * Цифры у Nunito одной ширины, время не «прыгает».
 */
object RaceType {
    val face: FontFamily = RaceFonts.digits
    val weight: FontWeight = FontWeight.ExtraBold
    const val TABULAR = "tnum"
}

@Composable
fun DigitText(
    text: String,
    size: TextUnit,
    color: Color,
    modifier: Modifier = Modifier,
    align: TextAlign? = null,
) {
    Text(
        text,
        color = color,
        fontSize = size,
        fontWeight = RaceType.weight,
        fontFamily = RaceType.face,
        style = TextStyle(fontFeatureSettings = RaceType.TABULAR),
        modifier = modifier,
        textAlign = align,
    )
}

/** Подпись секции: 11 pt, жирная, заглавные, разрядка 1.5 — как `SectionLabel`. */
@Composable
fun SectionLabel(text: String, color: Color = RaceColors.secondary) {
    Text(
        text.uppercase(),
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.5.sp,
    )
}

/**
 * Нижний лист, как sheet на iPhone. Заголовок и кнопка закрытия остаются на месте,
 * когда тело листа прокручивается. Лист всегда на всю высоту, как на iPhone; `expanded` оставлен для совместимости.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RaceSheet(
    onDismiss: () -> Unit,
    title: String,
    dismissLabel: String = "Закрыть",
    @Suppress("UNUSED_PARAMETER") expanded: Boolean = false,
    ground: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Листы на iPhone открываются на всю высоту (detent .large), половинных почти нет.
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        // Лист как на iPhone: не заходит под строку состояния, сверху виден затемнённый экран.
        containerColor = Color.Transparent,
        contentColor = RaceColors.text,
        dragHandle = null,
        shape = androidx.compose.ui.graphics.RectangleShape,
        tonalElevation = 0.dp,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalElevated provides true) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .statusBarsPadding()
                .padding(top = 10.dp)
                .background(ground ?: sheetGround, androidx.compose.foundation.shape.RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
                .padding(top = 6.dp),
        ) {
            // Шапка листа как на iPhone: «Закрыть»/«Отмена» слева на подложке, «Готово» справа оранжевым.
            val confirm = BarDismiss.isConfirm(dismissLabel)
            IosBar(
                title,
                leading = if (confirm) null else ({ DismissButton(dismissLabel, onDismiss) }),
                trailing = if (confirm) ({ DismissButton(dismissLabel, onDismiss) }) else null,
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
                content = content,
            )
        }
        }
    }
}
