package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.ui.SensorAnswers
import ru.fotofinish.splittime.ui.SettingsTopics

class SensorAnswersTest {
    @Test
    fun answersAreExplainedLikeOnIphone() {
        assertEquals("Аккумулятор 3.92 В — заряжен" to false, SensorAnswers.of("Vbat= 3.92", "#e"))
        assertEquals("Датчик принял команду #f00" to false, SensorAnswers.of("Ok", "#f00"))
        assertTrue(SensorAnswers.of("Invalid action", "#f00")!!.second)
        assertNull(SensorAnswers.of("Ok", "#T"))
    }

    @Test
    fun everySettingsTopicHasTitle() {
        for (id in listOf("race", "phone", "sound", "data", "sensor", "service", "link")) assertTrue(id, SettingsTopics.title(id) != null)
        assertNull(SettingsTopics.title("pult"))
    }
}
