package ru.fotofinish.splittime.protocol

/**
 * Логотип клуба, как iOS `TeamLogo`: свой файл `team-logo.png`, иначе встроенный Ski&Board Liberty.
 * Длинная сторона своего файла — не больше 600 точек.
 */
object TeamLogo {
    const val FILE_NAME = "team-logo.png"
    const val MAX_SIDE = 600

    fun fitted(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 1 to 1
        val side = maxOf(width, height)
        val scale = if (side > MAX_SIDE) MAX_SIDE.toDouble() / side else 1.0
        return maxOf(1, kotlin.math.round(width * scale).toInt()) to maxOf(1, kotlin.math.round(height * scale).toInt())
    }
}
