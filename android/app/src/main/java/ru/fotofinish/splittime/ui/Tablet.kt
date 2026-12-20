package ru.fotofinish.splittime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Размеры для планшета. На телефоне в вертикальном положении ничего из этого не действует. */
internal object TabletLayout {
    /** Планшет — меньшая сторона от 520 dp: у дешёвых 8–10″ (800×1280, 240 dpi) она 533, у больших телефонов — до 480. */
    const val TABLET = 520
    /** От этой ширины экран гонки — в две колонки. Телефон боком сюда не попадает: он не планшет. */
    const val TWO_COLUMNS = 840
    const val LOW = 600
    /** Шире тексты и формы не растягиваются: длинную строку трудно читать. */
    val page = 840.dp
    val protocol = 960.dp
    val race = 1280.dp
    val sheetHeight = 860.dp

    fun isTablet(smallestWidth: Int) = smallestWidth >= TABLET
    fun twoColumns(smallestWidth: Int, width: Int) = isTablet(smallestWidth) && width >= TWO_COLUMNS
}

@Composable
internal fun isTablet(): Boolean = TabletLayout.isTablet(LocalConfiguration.current.smallestScreenWidthDp)

@Composable
internal fun raceInTwoColumns(): Boolean =
    LocalConfiguration.current.let { TabletLayout.twoColumns(it.smallestScreenWidthDp, it.screenWidthDp) }

/** Небольшой планшет боком (7–10″, высота до 600 dp): экран гонки плотнее, чтобы «СТАРТ» помещался без прокрутки. */
@Composable
internal fun isLowTablet(): Boolean = raceInTwoColumns() && LocalConfiguration.current.screenHeightDp < TabletLayout.LOW

/** Содержимое по центру и не шире [max]; на узком экране — на всю ширину. */
internal fun Modifier.readable(max: Dp = TabletLayout.page): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max).fillMaxWidth()

/**
 * Тело листа. На телефоне — на всю высоту от низа экрана, на планшете — карточка посередине, как лист на iPad.
 * Касание мимо карточки закрывает лист, если в нём нет несохранённого ввода.
 */
@Composable
internal fun SheetFrame(ground: Color, onDismiss: () -> Unit, locked: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    if (!isTablet()) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .statusBarsPadding()
                .padding(top = 10.dp)
                .background(ground, RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
                .padding(top = 6.dp),
            content = content,
        )
        return
    }
    val close by rememberUpdatedState { if (!locked) onDismiss() }
    // Отступ под клавиатуру — снаружи карточки: она поднимается целиком, внутри отступ уже не нужен.
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } }.imePadding().statusBarsPadding().padding(vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = TabletLayout.sheetHeight)
                .fillMaxHeight()
                .clip(RoundedCornerShape(34.dp))
                .background(ground)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(top = 6.dp),
            content = content,
        )
    }
}
