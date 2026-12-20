package ru.fotofinish.splittime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.ui.TabletLayout

class TabletLayoutTest {
    @Test
    fun phonesKeepOneColumnAndFullSheets() {
        assertFalse(TabletLayout.isTablet(360))
        assertFalse(TabletLayout.isTablet(480))
        // Большой телефон боком шире 840, но это не планшет.
        assertFalse(TabletLayout.twoColumns(440, 960))
    }

    @Test
    fun tabletsGetTwoColumnsOnlyWhenWide() {
        assertTrue(TabletLayout.isTablet(600))
        assertTrue(TabletLayout.isTablet(800))
        assertFalse(TabletLayout.twoColumns(800, 800))
        assertTrue(TabletLayout.twoColumns(800, 1280))
        assertTrue(TabletLayout.twoColumns(600, 960))
        // Живой планшет G1000: 800×1280, 240 dpi.
        assertFalse(TabletLayout.twoColumns(533, 533))
        assertTrue(TabletLayout.twoColumns(533, 853))
    }
}
