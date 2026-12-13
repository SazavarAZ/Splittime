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

    private enum class Tone { DARK, LIGHT, SNOW }

    private val tone: Tone
        get() = when (appearance) {
            ConsoleAppearance.SNOW -> Tone.SNOW
            ConsoleAppearance.LIGHT -> Tone.LIGHT
            ConsoleAppearance.DARK -> Tone.DARK
            ConsoleAppearance.SYSTEM -> if (systemInDark) Tone.DARK else Tone.LIGHT
        }

    val accent: Color
        get() = if (tone == Tone.SNOW) Color(0.66f, 0.26f, 0f) else Color(1f, 0.48f, 0f)
    val background: Color
        get() = when (tone) {
            Tone.DARK -> Color(0.05f, 0.05f, 0.06f)
            Tone.LIGHT -> Color(0.95f, 0.95f, 0.97f)
            Tone.SNOW -> Color.White
        }
    val card: Color
        get() = when (tone) {
            Tone.DARK -> Color(0.11f, 0.11f, 0.13f)
            Tone.LIGHT -> Color.White
            Tone.SNOW -> Color(0.93f, 0.93f, 0.93f)
        }
    val cardHi: Color
        get() = when (tone) {
            Tone.DARK -> Color(0.16f, 0.16f, 0.19f)
            Tone.LIGHT -> Color(0.90f, 0.90f, 0.93f)
            Tone.SNOW -> Color(0.84f, 0.84f, 0.84f)
        }
    val best: Color
        get() = when (tone) {
            Tone.DARK -> Color(0.20f, 0.85f, 0.40f)
            Tone.LIGHT -> Color(0.07f, 0.58f, 0.24f)
            Tone.SNOW -> Color(0f, 0.42f, 0.14f)
        }
    val wait: Color
        get() = when (tone) {
            Tone.DARK -> Color(1f, 0.80f, 0.10f)
            Tone.LIGHT -> Color(0.70f, 0.50f, 0f)
            Tone.SNOW -> Color(0.50f, 0.34f, 0f)
        }
    val worst: Color
        get() = when (tone) {
            Tone.DARK -> Color(1f, 0.30f, 0.30f)
            Tone.LIGHT -> Color(0.86f, 0.15f, 0.15f)
            Tone.SNOW -> Color(0.72f, 0f, 0f)
        }
    val text: Color
        get() = when (tone) {
            Tone.DARK -> Color.White
            Tone.LIGHT -> Color(0.08f, 0.08f, 0.10f)
            Tone.SNOW -> Color.Black
        }
    val secondary: Color
        get() = if (tone == Tone.SNOW) Color.Black else text.copy(alpha = 0.72f)
}
