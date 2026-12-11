package io.github.matthuska.paperlad.work

import kotlin.math.max

/**
 * Did Paperless's OCR find a reasonable amount of text? A page of text gives
 * hundreds of words, a receipt dozens. Counts only "words" of 3 or more
 * letters, because OCR on an unreadable image produces scattered junk
 * characters rather than words.
 */
object TextCheck {
    private val WORD = Regex("""\p{L}{3,}""")

    /** Fewer words than this, in total, is "almost no text"… */
    internal const val MIN_WORDS = 10

    /** …or fewer than this per scanned page. */
    internal const val MIN_WORDS_PER_PAGE = 5

    fun wordCount(content: String) = WORD.findAll(content).count()

    /** [pageCount] is 0 when unknown (shared files). */
    fun isLowText(content: String, pageCount: Int): Boolean =
        wordCount(content) < max(MIN_WORDS, MIN_WORDS_PER_PAGE * pageCount)
}
