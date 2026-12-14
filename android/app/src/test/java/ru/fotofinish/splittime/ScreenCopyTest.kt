package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.GuideBook
import ru.fotofinish.splittime.protocol.ScreenCopy

class ScreenCopyTest {
    @Test
    fun verdictAndDialogsUseTheIphoneSentences() {
        assertEquals("Можно стартовать — датчик на связи", ScreenCopy.CAN_START)
        assertTrue(ScreenCopy.OVERRIDE_BODY.contains("Последовательный старт"))
        assertFalse(ScreenCopy.OVERRIDE_BODY.contains("Это «Последовательный старт»"))
        assertEquals("Стартовать — его время пропадёт", ScreenCopy.OVERRIDE_CONFIRM)
        assertTrue(ScreenCopy.TRIAL_BIB_BODY.contains("Дайте спортсмену другой номер"))
        assertEquals("В этом соревновании у каждого 2 попытки.", ScreenCopy.attemptsUsed(2))
        assertEquals("№ 007 · Иванов — сошёл или не стартовал?", ScreenCopy.dnfTitle(7, "Иванов"))
        assertEquals("Начать попытку 2?" to "Начать попытку 2", ScreenCopy.attemptAsk("Попытка 2 из 3. Порядок как в старт-листе."))
    }

    @Test
    fun emptyStatesAndDeletesMatchTheIphoneBook() {
        assertTrue(ScreenCopy.PROTOCOL_EMPTY.contains("Статистика появится после первых попыток"))
        assertEquals("Роликов пока нет.", ScreenCopy.CLIPS_EMPTY)
        assertEquals("Пока пусто", ScreenCopy.START_ORDER_EMPTY)
        assertTrue(ScreenCopy.canShowSample(false, false, false))
        assertFalse(ScreenCopy.canShowSample(true, false, false))
        assertFalse(ScreenCopy.canShowSample(false, true, false))
        assertFalse(ScreenCopy.canShowSample(false, false, true))
        assertEquals("результат", ScreenCopy.resultsWord(1))
        assertEquals("результата", ScreenCopy.resultsWord(2))
        assertEquals("результатов", ScreenCopy.resultsWord(5))
        assertEquals("результатов", ScreenCopy.resultsWord(11))
        assertEquals("Удалить 21 результат — насовсем", ScreenCopy.deleteProtocolButton(21))
        assertTrue(ScreenCopy.FIS_SUM.contains("до сотых без округления (FIS)"))
        assertTrue(ScreenCopy.DSQ_FOOTER.contains("смахиванием влево"))
    }

    @Test
    fun guideMarksAreNotSwapped() {
        assertEquals("dot.radiowaves.left.and.right", GuideBook.mark("bt"))
        assertEquals("antenna.radiowaves.left.and.right", GuideBook.mark("ap"))
        assertEquals("scope", GuideBook.mark("range"))
        assertEquals("checklist", GuideBook.mark("roster"))
        assertEquals("list.number", GuideBook.mark("startlist"))
        assertEquals("nosign", GuideBook.mark("judging"))
        assertEquals("externaldrive.fill", GuideBook.mark("journal"))
        assertEquals("cloud.sun", GuideBook.mark("weather"))
    }
}
