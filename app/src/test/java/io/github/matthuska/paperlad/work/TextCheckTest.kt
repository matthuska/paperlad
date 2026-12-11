package io.github.matthuska.paperlad.work

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextCheckTest {
    private val letter = """
        Insurance Company Ltd, Main Street 12
        Dear customer, we are pleased to confirm your new policy number 4711.
        The annual premium of 312.40 EUR is due on 1 March.
    """.trimIndent()

    @Test fun `a normal page has enough text`() = assertFalse(TextCheck.isLowText(letter, pageCount = 1))

    @Test fun `empty or near-empty OCR is low`() {
        assertTrue(TextCheck.isLowText("", pageCount = 1))
        assertTrue(TextCheck.isLowText("Invoice", pageCount = 1))
    }

    @Test fun `OCR junk from an unreadable image doesn't count as words`() {
        val junk = "l1 ;: ,. ii | rn 0O - _ ~ e3 :: 1l ' a. ,i 11 |/ ` ri ."
        assertEquals(0, TextCheck.wordCount(junk))
        assertTrue(TextCheck.isLowText(junk, pageCount = 1))
    }

    @Test fun `more pages need more words`() {
        // ~25 words: fine for 1 page, too few for 6 (5 per page).
        assertFalse(TextCheck.isLowText(letter, pageCount = 1))
        assertTrue(TextCheck.isLowText(letter, pageCount = 6))
    }

    @Test fun `non-Latin letters count`() =
        assertFalse(TextCheck.isLowText("Счёт номер пять оплатить до первого марта рублей сумма итого всего банк", pageCount = 1))

    @Test fun `unknown page count uses the minimum`() = assertFalse(TextCheck.isLowText(letter, pageCount = 0))
}
