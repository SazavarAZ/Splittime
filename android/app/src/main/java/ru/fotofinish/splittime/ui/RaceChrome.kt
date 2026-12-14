package ru.fotofinish.splittime.ui

import android.graphics.Typeface
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
 * Цифры как `Theme.digits`: системное скруглённое начертание, тяжёлое, табличные цифры.
 * `sans-serif-rounded` есть на телефоне; если семейства нет, система подставит обычный гротеск.
 */
object RaceType {
    private val rounded: Typeface = Typeface.create("sans-serif-rounded", Typeface.BOLD)
    val face: FontFamily = FontFamily(rounded)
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
 * когда тело листа прокручивается. `expanded` — лист на весь экран, без половины.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RaceSheet(
    onDismiss: () -> Unit,
    title: String,
    dismissLabel: String = "Закрыть",
    expanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = expanded)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = RaceColors.card,
        contentColor = RaceColors.text,
    ) {
        Column(Modifier.fillMaxWidth().then(if (expanded) Modifier.fillMaxHeight() else Modifier)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Text(title, color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(dismissLabel, color = RaceColors.accent, fontSize = 17.sp) }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (expanded) Modifier.weight(1f) else Modifier)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
                content = content,
            )
        }
    }
}
