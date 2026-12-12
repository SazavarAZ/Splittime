package ru.fotofinish.splittime.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Нижняя панель, как iOS `BigTabBar`: те же четыре пункта, тот же порядок,
 * те же подписи и те же имена SF Symbols.
 */
internal enum class JudgeTab(val title: String, val symbol: String) {
    TRAIN("Тренировка", "figure.skiing.downhill"),
    PROTOCOL("Протокол", "list.number"),
    ATHLETES("Спортсмены", "person.2.fill"),
    MORE("Ещё", "square.grid.2x2.fill"),
    ;

    fun icon(): ImageVector = tabIcon(symbol)
}

internal fun tabIcon(symbol: String): ImageVector = when (symbol) {
    "figure.skiing.downhill" -> pathIcon(SKI)
    "list.number" -> pathIcon(LIST)
    "person.2.fill" -> pathIcon(PEOPLE)
    "square.grid.2x2.fill" -> pathIcon(GRID)
    else -> pathIcon(GRID)
}

/** Значки над номеронабирателем: `camera.viewfinder` и `circle.grid.3x3.fill`. */
internal fun startToolIcon(symbol: String): ImageVector = when (symbol) {
    "camera.viewfinder" -> pathIcon(CAMERA)
    "circle.grid.3x3.fill" -> pathIcon(KEYPAD_GRID)
    else -> pathIcon(GRID)
}

private fun pathIcon(path: String): ImageVector =
    ImageVector.Builder(
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
    }.build()

/** Material downhill skiing — ближайший знак к `figure.skiing.downhill`. */
private const val SKI =
    "M18.5,4.5c0,1.1-0.9,2-2,2s-2-0.9-2-2s0.9-2,2-2S18.5,3.4,18.5,4.5z " +
        "M15.78,20.9l0.76,0.27c0.62,0.21,1.27,0.33,1.96,0.33c0.84,0,1.65-0.18,2.38-0.5L22,22.13" +
        "C20.95,22.68,19.76,23,18.5,23c-0.86,0-1.68-0.14-2.45-0.41L2,17.47l0.5-1.41l6.9,2.51" +
        "l1.72-4.44L7.55,10.4C6.66,9.46,6.88,7.93,8,7.28l3.48-2.01c1.1-0.64,2.52-0.1,2.91,1.11" +
        "l0.33,1.08c0.44,1.42,1.48,2.57,2.83,3.14L18.07,9l1.43,0.46l-1.12,3.45" +
        "c-2.45-0.4-4.48-2.07-5.38-4.32l-2.53,1.45l3.03,3.46l-2.22,5.76l3.09,1.12l2.1-6.44" +
        "c0.46,0.18,0.94,0.31,1.44,0.41L15.78,20.9z"

/** Material format list numbered — ближайший знак к `list.number`. */
private const val LIST =
    "M2 17h2v.5H3v1h1v.5H2v1h3v-4H2v1zm1-9h1V4H2v1h1v3zm-1 3h1.8L2 13.1v.9h3v-1H3.2L5 10.9V10H2v1z" +
        "m5-6v2h14V5H7zm0 14h14v-2H7v2zm0-6h14v-2H7v2z"

/** Material people — ближайший знак к `person.2.fill`. */
private const val PEOPLE =
    "M16 11c1.66 0 2.99-1.34 2.99-3S17.66 5 16 5c-1.66 0-3 1.34-3 3s1.34 3 3 3z" +
        "m-8 0c1.66 0 2.99-1.34 2.99-3S9.66 5 8 5C6.34 5 5 6.34 5 8s1.34 3 3 3z" +
        "m0 2c-2.33 0-7 1.17-7 3.5V19h14v-2.5c0-2.33-4.67-3.5-7-3.5z" +
        "m8 0c-.29 0-.62.02-.97.05 1.16.84 1.97 1.97 1.97 3.45V19h6v-2.5c0-2.33-4.67-3.5-7-3.5z"

/** Четыре квадрата, как `square.grid.2x2.fill`. */
private const val GRID = "M3 3h8v8H3z M13 3h8v8h-8z M3 13h8v8H3z M13 13h8v8h-8z"

/** Камера, как `camera.viewfinder`. */
private const val CAMERA =
    "M9,3 L7.17,5 H4 C2.9,5 2,5.9 2,7 v12 c0,1.1 0.9,2 2,2 h16 c1.1,0 2,-0.9 2,-2 V7 c0,-1.1 -0.9,-2 -2,-2 h-3.17 L15,3 H9 z " +
        "M12,17 c-2.21,0 -4,-1.79 -4,-4 s1.79,-4 4,-4 s4,1.79 4,4 s-1.79,4 -4,4 z"

/** Девять клеток, как `circle.grid.3x3.fill`. */
private const val KEYPAD_GRID =
    "M2,2 h6 v6 h-6 z M9,2 h6 v6 h-6 z M16,2 h6 v6 h-6 z " +
        "M2,9 h6 v6 h-6 z M9,9 h6 v6 h-6 z M16,9 h6 v6 h-6 z " +
        "M2,16 h6 v6 h-6 z M9,16 h6 v6 h-6 z M16,16 h6 v6 h-6 z"
