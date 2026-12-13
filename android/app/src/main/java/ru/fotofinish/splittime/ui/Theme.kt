package ru.fotofinish.splittime.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Оформление, как `Appearance` на iPhone: тёмная, светлая, «Снег», как в системе. */
enum class ConsoleAppearance(val storage: String, val title: String) {
    DARK("dark", "Тёмная"),
    LIGHT("light", "Светлая"),
    SNOW("snow", "Снег"),
    SYSTEM("system", "Как в системе");

    companion object {
        fun fromStored(raw: String?): ConsoleAppearance = entries.firstOrNull { it.storage == raw } ?: DARK
    }
}

/**
 * Цвета экрана. «Снег» — чёрное на белом для яркого солнца, акцент остаётся оранжевым,
 * чтобы подпись «СТАРТ» на кнопке читалась. Табло на весь экран в этой сборке отдельного окна не имеет.
 */
object RaceColors {
    var appearance by mutableStateOf(ConsoleAppearance.DARK)
    var systemInDark by mutableStateOf(true)

    private val dark: Boolean
        get() = when (appearance) {
            ConsoleAppearance.DARK -> true
            ConsoleAppearance.LIGHT, ConsoleAppearance.SNOW -> false
            ConsoleAppearance.SYSTEM -> systemInDark
        }

    private val snow: Boolean get() = appearance == ConsoleAppearance.SNOW

    val accent: Color get() = Color(1f, 0.48f, 0f)
    val background: Color get() = if (dark) Color(0.05f, 0.05f, 0.06f) else Color.White
    val card: Color get() = if (dark) Color(0.11f, 0.11f, 0.13f) else Color(0.94f, 0.94f, 0.95f)
    val cardHi: Color get() = if (dark) Color(0.16f, 0.16f, 0.19f) else Color(0.88f, 0.88f, 0.90f)
    val best: Color get() = Color(0.20f, 0.85f, 0.40f)
    val wait: Color get() = Color(1f, 0.80f, 0.10f)
    val worst: Color get() = Color(1f, 0.30f, 0.30f)
    val text: Color get() = if (dark) Color.White else Color.Black
    val secondary: Color
        get() = when {
            snow -> Color.Black
            dark -> Color.White.copy(alpha = 0.72f)
            else -> Color.Black.copy(alpha = 0.62f)
        }
}
