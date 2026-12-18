package app.olauncher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlphabetIndexTest {
    @Test fun foldsLatinAccentsAndKeepsNonLatinReachable() {
        assertEquals('E', AlphabetIndex.section(" Éclair"))
        assertEquals('Z', AlphabetIndex.section("Žabka"))
        assertEquals('#', AlphabetIndex.section("日本語"))
        assertEquals('#', AlphabetIndex.section("1Password"))
    }

    @Test fun indexPreservesAdapterPositionsAndSkipsBlankRows() {
        assertEquals(mapOf('A' to 0, 'M' to 3, '#' to 5),
            AlphabetIndex.positions(listOf("Alarm", "Apps", "", "MeshCore", "Monzo", "音楽", "")))
    }

    @Test fun pointerClampsAtBothEndsAndHandlesEmptyLayout() {
        val letters = listOf('A', 'M', '#')
        assertEquals('A', AlphabetIndex.at(-5f, 90, letters))
        assertEquals('M', AlphabetIndex.at(31f, 90, letters))
        assertEquals('#', AlphabetIndex.at(90f, 90, letters))
        assertNull(AlphabetIndex.at(0f, 0, letters))
        assertNull(AlphabetIndex.at(0f, 90, emptyList()))
        assertNull(AlphabetIndex.at(Float.NaN, 90, letters))
    }
}
