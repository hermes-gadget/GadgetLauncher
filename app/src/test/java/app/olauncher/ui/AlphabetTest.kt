package app.olauncher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AlphabetTest {
    @Test fun sectionsRespectRenamesAndScripts() {
        assertEquals("É", section(" école"))
        assertEquals("東", section("東京"))
        assertEquals("#", section("123"))
        assertEquals("", section("  "))
    }

    @Test fun dragClampsOutsideRailAndHandlesEmptyList() {
        assertEquals(-1, indexAt(0f, 100f, 0))
        assertEquals(-1, indexAt(0f, 0f, 3))
        assertEquals(0, indexAt(-1f, 100f, 4))
        assertEquals(2, indexAt(50f, 100f, 4))
        assertEquals(3, indexAt(101f, 100f, 4))
    }
}
