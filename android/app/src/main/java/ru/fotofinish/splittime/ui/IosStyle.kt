package ru.fotofinish.splittime.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.fotofinish.splittime.R

/**
 * Шрифты вместо системных шрифтов iPhone (SF Pro по лицензии Apple нельзя использовать на Android):
 * Inter для текста, Material Symbols Rounded для значков.
 */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
object RaceFonts {
    private fun inter(weight: Int) = Font(
        R.font.inter_variable,
        FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
    )

    val text: FontFamily = FontFamily((100..900 step 100).map { inter(it) })

    val symbolsOutline: FontFamily = FontFamily(Font(R.font.material_symbols_rounded))
    val symbolsFilled: FontFamily = FontFamily(Font(R.font.material_symbols_rounded_filled))
}

/** true внутри листа: там фон — `card`, а карточки списков светлее (`cardHi`), как «приподнятые» цвета iOS. */
val LocalElevated = staticCompositionLocalOf { false }

/** Цвет карточки списка с учётом листа. */
val groupedCard: Color
    @Composable get() = if (LocalElevated.current) RaceColors.cardHi else RaceColors.card

/** Тема всего приложения: шрифт Inter, оранжевый акцент у стандартных деталей (как `.tint(Theme.accent)` на iPhone). */
@Composable
fun SplitTimeTheme(content: @Composable () -> Unit) {
    val dark = RaceColors.background.luminance() < 0.5f
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = RaceColors.accent,
        onPrimary = Color.White,
        secondary = RaceColors.accent,
        onSecondary = Color.White,
        tertiary = RaceColors.accent,
        background = RaceColors.background,
        onBackground = RaceColors.text,
        surface = RaceColors.card,
        onSurface = RaceColors.text,
        surfaceVariant = RaceColors.cardHi,
        onSurfaceVariant = RaceColors.secondary,
        surfaceContainer = RaceColors.card,
        surfaceContainerLow = RaceColors.card,
        surfaceContainerLowest = RaceColors.card,
        surfaceContainerHigh = RaceColors.card,
        surfaceContainerHighest = RaceColors.cardHi,
        outline = RaceColors.secondary.copy(alpha = 0.4f),
        outlineVariant = RaceColors.text.copy(alpha = 0.12f),
        error = RaceColors.worst,
    )
    val type = remember {
        val t = Typography()
        fun TextStyle.inter() = copy(fontFamily = RaceFonts.text)
        Typography(
            displayLarge = t.displayLarge.inter(), displayMedium = t.displayMedium.inter(), displaySmall = t.displaySmall.inter(),
            headlineLarge = t.headlineLarge.inter(), headlineMedium = t.headlineMedium.inter(), headlineSmall = t.headlineSmall.inter(),
            titleLarge = t.titleLarge.inter(), titleMedium = t.titleMedium.inter(), titleSmall = t.titleSmall.inter(),
            // Основной текст, как Body на iPhone: 17, без разрядки.
            bodyLarge = t.bodyLarge.inter().copy(fontSize = 17.sp, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified, letterSpacing = (-0.2).sp),
            bodyMedium = t.bodyMedium.inter(), bodySmall = t.bodySmall.inter(),
            labelLarge = t.labelLarge.inter().copy(fontSize = 17.sp, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified, letterSpacing = (-0.2).sp),
            labelMedium = t.labelMedium.inter(), labelSmall = t.labelSmall.inter(),
        )
    }
    MaterialTheme(colorScheme = colors, typography = type, content = content)
}

/** Значок шрифта Material Symbols размером `box`, не зависящим от крупности шрифта в системе. */
@Composable
fun SymbolGlyph(name: String, tint: Color, box: Dp, filled: Boolean = false) {
    val size = with(LocalDensity.current) { box.toSp() }
    Text(
        name,
        color = tint,
        fontFamily = if (filled) RaceFonts.symbolsFilled else RaceFonts.symbolsOutline,
        fontSize = size,
        maxLines = 1,
        softWrap = false,
        style = TextStyle(
            lineHeight = size,
            letterSpacing = 0.sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
    )
}

/** Переключатель как `Toggle` на iPhone: дорожка 51×31, белый кружок 27, включённый — акцент. */
@Composable
fun IosSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val dark = RaceColors.background.luminance() < 0.5f
    val off = if (dark) Color(0x39, 0x39, 0x3D) else Color(0xE9, 0xE9, 0xEA)
    val track by animateColorAsState(if (checked) RaceColors.accent else off, label = "track")
    val x by animateDpAsState(if (checked) 22.dp else 2.dp, label = "thumb")
    Box(
        modifier
            .size(51.dp, 31.dp)
            .background(track.copy(alpha = if (enabled) 1f else 0.5f), CircleShape)
            .then(
                if (onCheckedChange != null && enabled) {
                    Modifier.clickable(remember { MutableInteractionSource() }, null) { onCheckedChange(!checked) }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset(x = x)
                .size(27.dp)
                .shadow(2.dp, CircleShape)
                .background(Color.White, CircleShape),
        )
    }
}

/** Круглая кнопка шапки на подложке, как кнопки панели iOS 26: «‹», «×», «…». */
@Composable
fun BarCircleButton(symbol: String, onClick: () -> Unit, tint: Color = RaceColors.text) {
    Box(
        Modifier
            .size(44.dp)
            .background(barButtonFill(), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SymbolMark(symbol, tint, 24.dp)
    }
}

/** Овальная кнопка шапки с подписью: «Закрыть», «Отмена»; `prominent` — оранжевая, как «Готово». */
@Composable
fun BarCapsuleButton(label: String, onClick: () -> Unit, prominent: Boolean = false) {
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .widthIn(min = 44.dp)
            .background(if (prominent) RaceColors.accent else barButtonFill(), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (prominent) Color.White else RaceColors.text,
            fontSize = 17.sp,
            fontWeight = if (prominent) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun barButtonFill(): Color =
    if (LocalElevated.current) RaceColors.text.copy(alpha = 0.10f) else RaceColors.cardHi

/**
 * Шапка экрана или листа, как панель навигации iPhone: слева «‹» или «Закрыть»,
 * заголовок 17 по центру, справа «Готово» или свои кнопки.
 */
@Composable
fun IosBar(
    title: String,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Box(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) leading() else Spacer(Modifier.width(44.dp))
            Spacer(Modifier.weight(1f))
            if (trailing != null) trailing() else Spacer(Modifier.width(44.dp))
        }
        Text(
            title,
            color = RaceColors.text,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 96.dp),
        )
    }
}

/** Кнопка закрытия по подписи, как на iPhone: «Готово» справа и оранжевая, «Назад» — круг «‹», остальное — овал слева. */
object BarDismiss {
    fun isConfirm(label: String) = label == "Готово" || label == "Сохранить" || label == "Добавить"
}

@Composable
fun DismissButton(label: String, onClick: () -> Unit) {
    when {
        BarDismiss.isConfirm(label) -> BarCapsuleButton(label, onClick, prominent = true)
        label == "Назад" -> BarCircleButton("chevron.left", onClick)
        else -> BarCapsuleButton(label, onClick)
    }
}

/** Значения отступов списков iOS. */
object IosList {
    val cornerRadius = 24.dp
    val rowPadding = 16.dp
}
