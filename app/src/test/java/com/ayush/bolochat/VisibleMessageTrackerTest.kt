package com.ayush.bolochat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisibleMessageTrackerTest {
    @Test
    fun firstSnapshotIsOnlyABaseline() {
        val tracker = VisibleMessageTracker()
        val update = tracker.observe("Mummy", listOf("Hello"), 100L)

        assertTrue(update.newMessages.isEmpty())
        assertFalse(update.chatChanged)
    }

    @Test
    fun newlyAppearingMessageIsReturnedOnce() {
        val tracker = VisibleMessageTracker()
        tracker.observe("Mummy", listOf("Old message"), 100L)

        val update = tracker.observe("Mummy", listOf("Old message", "New message"), 200L)

        assertEquals(listOf("New message"), update.newMessages)
    }

    @Test
    fun scrollingOnlyUpdatesTheBaseline() {
        val tracker = VisibleMessageTracker()
        tracker.observe("Mummy", listOf("First screen"), 100L)

        val scrolled = tracker.observe(
            "Mummy",
            listOf("Older message", "First screen"),
            200L,
            baselineOnly = true
        )
        val next = tracker.observe(
            "Mummy",
            listOf("Older message", "First screen", "Incoming"),
            300L
        )

        assertTrue(scrolled.newMessages.isEmpty())
        assertEquals(listOf("Incoming"), next.newMessages)
    }

    @Test
    fun changingChatResetsBaselineAndReportsTheSwitch() {
        val tracker = VisibleMessageTracker()
        tracker.observe("Mummy", listOf("Hello"), 100L)

        val switched = tracker.observe("Rahul", listOf("Existing message"), 200L)
        val next = tracker.observe("Rahul", listOf("Existing message", "New"), 300L)

        assertTrue(switched.chatChanged)
        assertTrue(switched.newMessages.isEmpty())
        assertEquals(listOf("New"), next.newMessages)
    }

    @Test
    fun disallowedChatIsBaselinedWithoutReturningMessages() {
        val tracker = VisibleMessageTracker()
        tracker.observe("Mummy", listOf("Hello"), 100L)

        val blocked = tracker.observe("College Group", listOf("Visible old text"), 200L, allowed = false)
        val stillBlocked = tracker.observe(
            "College Group",
            listOf("Visible old text", "Another old text"),
            300L,
            allowed = false
        )

        assertTrue(blocked.chatChanged)
        assertTrue(blocked.newMessages.isEmpty())
        assertTrue(stillBlocked.newMessages.isEmpty())
    }

    @Test
    fun duplicateMessageWithinWindowIsSuppressedButCanReturnAfterExpiry() {
        val tracker = VisibleMessageTracker(dedupeWindowMs = 1_000L)
        tracker.observe("Mummy", listOf("One"), 100L)
        assertEquals(listOf("Repeat"), tracker.observe("Mummy", listOf("One", "Repeat"), 200L).newMessages)

        tracker.observe("Mummy", listOf("One"), 300L)
        assertTrue(tracker.observe("Mummy", listOf("One", "Repeat"), 500L).newMessages.isEmpty())

        tracker.observe("Mummy", listOf("One"), 1_300L)
        assertEquals(listOf("Repeat"), tracker.observe("Mummy", listOf("One", "Repeat"), 1_301L).newMessages)
    }

    @Test
    fun resetMakesNextSnapshotSilent() {
        val tracker = VisibleMessageTracker()
        tracker.observe("Mummy", listOf("Hello"), 100L)
        tracker.resetBaseline()

        assertTrue(tracker.observe("Mummy", listOf("Hello", "New"), 200L).newMessages.isEmpty())
    }
}
