package app.olauncher.helper

import org.junit.Assert.*
import org.junit.Test

class UseSessionTest {
    @Test fun activityTransitionInSameAppCountsAsOneSession() {
        val use = UseSession()
        use.resume("maps", 100)
        use.pause("maps", 50_000)
        assertFalse(use.due(61_000, 60_000, 0))
        use.resume("maps", 50_400)
        assertTrue(use.due(60_100, 60_000, 0))
        assertFalse(use.due(120_000, 60_000, 60_100))
    }

    @Test fun returningAfterAnotherAppRestartsTimer() {
        val use = UseSession()
        use.resume("maps", 10)
        use.resume("mail", 40_000)
        use.pause("maps", 40_100)
        assertEquals("mail", use.activePackage())
        use.resume("maps", 41_000)
        assertFalse(use.due(61_000, 60_000, 0))
        use.pause("maps", 42_000)
        use.resume("maps", 99_000)
        assertEquals(99_000, use.started)
    }

    @Test fun lockedOrIdleScreenDoesNotCount() {
        val use = UseSession()
        use.resume("video", 100)
        use.reset()
        assertNull(use.activePackage())
        assertFalse(use.due(80_000, 60_000, 0))
        use.resume("video", 80_100)
        assertFalse(use.due(80_101, 60_000, 0))
    }
}
