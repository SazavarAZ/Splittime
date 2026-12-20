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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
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
object RaceFonts {
    // Отдельный файл на каждую толщину: «переменный» шрифт Android кэширует по файлу
    // и мог подставить не то начертание (цифры номеронабирателя выходили тонкими).
    val text: FontFamily = FontFamily(
        Font(R.font.inter_400, FontWeight.Normal),
        Font(R.font.inter_500, FontWeight.Medium),
        Font(R.font.inter_600, FontWeight.SemiBold),
        Font(R.font.inter_700, FontWeight.Bold),
        Font(R.font.inter_800, FontWeight.ExtraBold),
        Font(R.font.inter_900, FontWeight.Black),
    )

    /** Скруглённые цифры вместо SF Pro Rounded. */
    val digits: FontFamily = FontFamily(
        Font(R.font.nunito_400, FontWeight.Normal),
        Font(R.font.nunito_500, FontWeight.Medium),
        Font(R.font.nunito_600, FontWeight.SemiBold),
        Font(R.font.nunito_700, FontWeight.Bold),
        Font(R.font.nunito_800, FontWeight.ExtraBold),
        Font(R.font.nunito_900, FontWeight.Black),
    )

    val symbolsOutline: FontFamily = FontFamily(Font(R.font.material_symbols_rounded))
    val symbolsFilled: FontFamily = FontFamily(Font(R.font.material_symbols_rounded_filled))
}

/** true внутри листа: там фон — `card`, а карточки списков светлее (`cardHi`), как «приподнятые» цвета iOS. */
val LocalElevated = staticCompositionLocalOf { false }

/** Цвет карточки списка с учётом листа. */
val groupedCard: Color
    @Composable get() = if (LocalElevated.current && isDark) RaceColors.cardHi else RaceColors.card

private val isDark: Boolean get() = RaceColors.background.luminance() < 0.5f

/** Фон листа: в тёмной теме «приподнятый», в светлых — обычный фон, карточки на нём белые (в «Снеге» серые). */
val sheetGround: Color get() = if (isDark) RaceColors.card else RaceColors.background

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
    // Часы и значки сверху — по теме приложения, а не телефона: «Снег» днём при тёмной теме телефона и наоборот.
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        val bars = androidx.core.view.WindowCompat.getInsetsController(window, view)
        bars.isAppearanceLightStatusBars = !dark
        bars.isAppearanceLightNavigationBars = !dark
        // До Android 10 полосу кнопок красит приложение, и её цвет шёл от темы системы: белая полоса под тёмным экраном.
        if (android.os.Build.VERSION.SDK_INT < 29) {
            @Suppress("DEPRECATION")
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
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
    val off = if (dark) Color(0x39, 0x39, 0x3D) else Color(0xC9, 0xC9, 0xCE)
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
                .then(if (enabled) Modifier.shadow(2.dp, CircleShape) else Modifier)
                .background(if (enabled) Color.White else Color.White.copy(alpha = 0.55f), CircleShape),
        )
    }
}

/**
 * Подпись в одну строку, которая при нехватке места уменьшается, как `minimumScaleFactor` на iPhone:
 * узкий экран и крупный шрифт в системе не должны обрезать слова. Мельче [minScale] — уже многоточие.
 */
@Composable
fun FitText(
    text: androidx.compose.ui.text.AnnotatedString,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    fontFamily: androidx.compose.ui.text.font.FontFamily? = null,
    textAlign: TextAlign? = null,
    minScale: Float = 0.65f,
) {
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    var scale by remember(text, config.screenWidthDp, config.fontScale) { androidx.compose.runtime.mutableFloatStateOf(1f) }
    Text(
        text,
        color = color,
        fontSize = fontSize * scale,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        textAlign = textAlign,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (it.hasVisualOverflow && scale > minScale) scale = (scale - 0.05f).coerceAtLeast(minScale) },
        modifier = modifier,
    )
}

@Composable
fun FitText(
    text: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    fontFamily: androidx.compose.ui.text.font.FontFamily? = null,
    textAlign: TextAlign? = null,
    minScale: Float = 0.65f,
) = FitText(remember(text) { androidx.compose.ui.text.AnnotatedString(text) }, color, fontSize, modifier, fontWeight, fontFamily, textAlign, minScale)

/** Подпись кнопки в несколько строк: переносится по словам, а если слово шире кнопки — уменьшается, но не рвётся. */
@Composable
fun WordText(
    text: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = TextAlign.Center,
) {
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    var scale by remember(text, config.screenWidthDp, config.fontScale) { androidx.compose.runtime.mutableFloatStateOf(1f) }
    Text(
        text,
        color = color,
        fontSize = fontSize * scale,
        fontWeight = fontWeight,
        textAlign = textAlign,
        onTextLayout = { layout ->
            val torn = (0 until layout.lineCount - 1).any { line ->
                val end = layout.getLineEnd(line)
                end in 1 until text.length && text[end - 1].isLetter() && text[end].isLetter()
            }
            if (torn && scale > 0.6f) scale -= 0.05f
        },
        modifier = modifier,
    )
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

/** Овальная кнопка шапки с подписью: «Закрыть», «Отмена», «Готово». Заливки у неё нет, недоступная — серая. */
@Composable
fun BarCapsuleButton(label: String, onClick: () -> Unit, tint: Color = RaceColors.accent, enabled: Boolean = true) {
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .widthIn(min = 44.dp)
            .background(barButtonFill(), CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (enabled) tint else RaceColors.text.copy(alpha = 0.3f),
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
internal fun barButtonFill(): Color =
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
    // Заголовок по центру экрана, а если там не помещается — по центру между кнопками (как в iOS 26).
    // Длинный заголовок сначала немного уменьшается и только потом обрезается.
    var scale by androidx.compose.runtime.remember(title) { androidx.compose.runtime.mutableFloatStateOf(1f) }
    androidx.compose.ui.layout.Layout(
        content = {
            Box { if (leading != null) leading() }
            Box { if (trailing != null) trailing() }
            Text(
                title,
                color = RaceColors.text,
                fontSize = (17 * scale).sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                // Совсем не помещается — две строки помельче вместо «Тре…».
                maxLines = if (scale > 0.8f) 1 else 2,
                lineHeight = (21 * scale).sp,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (it.hasVisualOverflow && scale > 0.65f) scale -= 0.05f },
            )
        },
        modifier = Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 16.dp),
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val lead = measurables[0].measure(loose)
        val trail = measurables[1].measure(loose)
        val gap = 12.dp.roundToPx()
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val side = maxOf(lead.width, trail.width)
        val free = (w - lead.width - trail.width - 2 * gap).coerceAtLeast(0)
        val title = measurables[2].measure(loose.copy(maxWidth = free))
        val centered = (w - title.width) / 2
        val x = if (centered >= side + gap || (lead.width == 0 && trail.width == 0)) {
            centered
        } else {
            lead.width + gap + (free - title.width) / 2
        }
        layout(w, h) {
            lead.place(0, (h - lead.height) / 2)
            trail.place(w - trail.width, (h - trail.height) / 2)
            title.place(x, (h - title.height) / 2)
        }
    }
}

/** Кнопка закрытия по подписи, как на iPhone: «Готово» справа, «Назад» — круг «‹», остальное — овал слева. */
object BarDismiss {
    fun isConfirm(label: String) = label == "Готово" || label == "Сохранить" || label == "Добавить"
}

@Composable
fun DismissButton(label: String, onClick: () -> Unit) {
    when {
        label == "Назад" -> BarCircleButton("chevron.left", onClick)
        else -> BarCapsuleButton(label, onClick)
    }
}

/** Значения отступов списков iOS. */
object IosList {
    val cornerRadius = 26.dp
    val rowPadding = 16.dp
}

/**
 * Предупреждение как `.alert` на iPhone (iOS 26): карточка со скруглением 34, заголовок и текст,
 * кнопки — серые капсулы в ряд. Те же параметры, что у AlertDialog, чтобы заменить его один в один.
 */
@Composable
fun RaceAlert(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") containerColor: Color = RaceColors.card,
    properties: androidx.compose.ui.window.DialogProperties = androidx.compose.ui.window.DialogProperties(),
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        androidx.compose.runtime.CompositionLocalProvider(LocalElevated provides true) {
            androidx.compose.foundation.layout.Column(
                modifier
                    .widthIn(max = 320.dp)
                    .fillMaxWidth()
                    .background(RaceColors.card, androidx.compose.foundation.shape.RoundedCornerShape(34.dp))
                    .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 16.dp),
            ) {
                if (title != null) {
                    androidx.compose.material3.ProvideTextStyle(
                        TextStyle(fontFamily = RaceFonts.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = RaceColors.text),
                    ) { title() }
                }
                if (text != null) {
                    Spacer(Modifier.height(6.dp))
                    androidx.compose.material3.ProvideTextStyle(
                        TextStyle(fontFamily = RaceFonts.text, fontSize = 15.sp, lineHeight = 20.sp, color = RaceColors.secondary),
                    ) {
                        Box(Modifier.heightIn(max = 420.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) { text() }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                    if (dismissButton != null) AlertCapsule(Modifier.weight(1f), dismissButton)
                    AlertCapsule(Modifier.weight(1f), confirmButton)
                }
            }
        }
    }
}

@Composable
private fun AlertCapsule(modifier: Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .background(RaceColors.text.copy(alpha = 0.10f), CircleShape),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,
    ) { content() }
}

/**
 * Поле ввода как `TextField` в форме iPhone: строка без рамки на карточке списка,
 * подпись — серой подсказкой внутри пустого поля.
 */
@Composable
fun IosTextField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    lines: Int = 1,
    style: TextStyle = TextStyle(fontFamily = RaceFonts.text, color = RaceColors.text, fontSize = 17.sp),
    keyboard: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    visual: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
) {
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = lines <= 1,
        minLines = lines,
        maxLines = if (lines <= 1) 1 else lines,
        textStyle = style,
        keyboardOptions = keyboard,
        visualTransformation = visual,
        cursorBrush = androidx.compose.ui.graphics.SolidColor(RaceColors.accent),
        modifier = modifier
            .fillMaxWidth()
            .background(groupedCard, androidx.compose.foundation.shape.RoundedCornerShape(IosList.cornerRadius))
            .padding(horizontal = 16.dp, vertical = 13.dp),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = style.copy(color = RaceColors.text.copy(alpha = 0.3f)), maxLines = lines)
                }
                inner()
            }
        },
    )
}
