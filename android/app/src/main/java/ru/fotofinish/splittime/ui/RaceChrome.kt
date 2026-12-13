package ru.fotofinish.splittime.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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

/** Скругления `UI` на iPhone: карточка 18, кнопка 12. */
object RaceShape {
    val card = RoundedCornerShape(18.dp)
    val control = RoundedCornerShape(12.dp)
}

/** Цифры как `Theme.digits`: тяжёлые, табличные. На Android ближайшее системное начертание. */
object RaceType {
    val face: FontFamily = FontFamily.SansSerif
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
        fontWeight = FontWeight.Black,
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

/** Нижний лист, как sheet на iPhone: средняя высота и на весь экран. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RaceSheet(onDismiss: () -> Unit, title: String, content: @Composable ColumnScope.() -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = RaceColors.card,
        contentColor = RaceColors.text,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
        ) {
            Text(title, color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            content()
        }
    }
}
