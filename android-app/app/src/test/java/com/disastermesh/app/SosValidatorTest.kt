package com.disastermesh.app

import com.disastermesh.app.util.SosValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SosValidatorTest {

    @Test
    fun `rejects empty and whitespace messages`() {
        val empty = SosValidator.validateMessage("")
        assertFalse(empty.isValid)
        assertEquals(0, empty.wordCount)

        val spaces = SosValidator.validateMessage("   \n\t  ")
        assertFalse(spaces.isValid)
        assertEquals(0, spaces.wordCount)
    }

    @Test
    fun `enforces 20 word maximum limit`() {
        val twentyWords = (1..20).joinToString(" ") { "word$it" }
        val validResult = SosValidator.validateMessage(twentyWords)
        assertTrue(validResult.isValid)
        assertEquals(20, validResult.wordCount)

        val twentyOneWords = "$twentyWords extra"
        val invalidResult = SosValidator.validateMessage(twentyOneWords)
        assertFalse(invalidResult.isValid)
        assertEquals(21, invalidResult.wordCount)
    }

    @Test
    fun `generates unique alert UUIDs`() {
        val ids = (1..100).map { SosValidator.generateAlertId() }.toSet()
        assertEquals(100, ids.size)
        assertNotEquals(SosValidator.generateAlertId(), SosValidator.generateAlertId())
    }
}
