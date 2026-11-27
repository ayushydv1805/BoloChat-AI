package com.ayush.bolochat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactMatcherTest {
    @Test
    fun parsesCommaAndNewlineSeparatedNames() {
        assertEquals(setOf("mummy", "college group", "rahul"),
            ContactMatcher.parseAllowedNames("Mummy, College Group\nRahul"))
    }

    @Test
    fun matchingIgnoresCaseAndExtraWhitespace() {
        assertTrue(ContactMatcher.isAllowed(true, "  COLLEGE   GROUP ", "College Group\nMummy"))
    }

    @Test
    fun unknownTitleFailsClosedWhenFilterIsEnabled() {
        assertFalse(ContactMatcher.isAllowed(true, null, "Mummy"))
        assertFalse(ContactMatcher.isAllowed(true, "Unknown Chat", "Mummy"))
        assertFalse(ContactMatcher.isAllowed(true, "Mummy", ""))
    }

    @Test
    fun disabledFilterAllowsAnyChat() {
        assertTrue(ContactMatcher.isAllowed(false, null, ""))
    }
}
