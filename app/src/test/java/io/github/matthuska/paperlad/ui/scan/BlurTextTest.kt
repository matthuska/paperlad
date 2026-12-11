package io.github.matthuska.paperlad.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Test

class BlurTextTest {
    @Test fun messages() {
        assertEquals("This scan looks blurry.", blurText(listOf(1), 1))
        assertEquals("All pages look blurry.", blurText(listOf(1, 2), 2))
        assertEquals("Page 2 looks blurry.", blurText(listOf(2), 3))
        assertEquals("Pages 1, 3 and 4 look blurry.", blurText(listOf(1, 3, 4), 5))
    }
}
