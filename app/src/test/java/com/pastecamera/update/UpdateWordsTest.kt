package com.pastecamera.update

import com.pastecamera.update.UpdateState.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the panel says at each step, and what its buttons do. */
class UpdateWordsTest {
    private val idle = UpdateState(Phase.Idle, installed = "0.1.0", newest = true)
    private val offer = idle.copy(available = "0.2.0", bytes = 6_815_744, newest = false)

    @Test
    fun `claims the newest version only when GitHub said so`() {
        assertEquals("That's the newest version.", idle.words().note)
        assertEquals("", idle.copy(newest = false).words().note)
        assertEquals("", idle.copy(error = "No connection.").words().note)
        assertEquals("Checking\u2026", idle.copy(checking = true).words().note)
        assertEquals("Check for updates" to UpdatePress.Check, idle.words().other)
    }

    @Test
    fun `offers an update with both versions and its size`() {
        val words = offer.words()
        assertTrue("0.2.0" in words.title && "0.1.0" in words.note)
        assertEquals("Update \u00b7 6.5 MB" to UpdatePress.Update, words.main)
        assertEquals("Try again \u00b7 6.5 MB", offer.copy(error = "It broke.").words().main?.first)
    }

    @Test
    fun `gives every step the right way on and out`() {
        val permission = offer.copy(phase = Phase.Permission).words()
        assertEquals(UpdatePress.OpenPermission, permission.main?.second)
        assertEquals(UpdatePress.Cancel, permission.other?.second)
        val downloading = offer.copy(phase = Phase.Downloading, percent = 40).words()
        assertEquals("40% of 6.5 MB", downloading.note)
        assertEquals(UpdatePress.Cancel, downloading.other?.second)
        val installing = offer.copy(phase = Phase.Installing).words()
        assertNull(installing.main ?: installing.other)
        assertEquals(UpdatePress.Update, offer.copy(phase = Phase.Confirming).words().main?.second)
    }

    @Test
    fun `names Android's reasons`() {
        assertEquals(UpdateProblem.OTHER_KEY, UpdateProblem.forStatus(UpdateProblem.CONFLICT, "x"))
        assertEquals(UpdateProblem.NO_SPACE, UpdateProblem.forStatus(UpdateProblem.STORAGE, "x"))
        assertEquals("Android couldn't install it: why", UpdateProblem.forStatus(1, "why"))
        assertEquals("Android couldn't install it.", UpdateProblem.forStatus(1, null))
    }
}
