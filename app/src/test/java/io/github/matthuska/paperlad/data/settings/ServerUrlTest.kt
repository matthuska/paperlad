package io.github.matthuska.paperlad.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUrlTest {
    private fun valid(input: String) = (parseServerUrl(input) as ServerUrlResult.Valid).url.toString()

    @Test fun `adds trailing slash`() = assertEquals("http://paperless.tail1.ts.net:8000/", valid("http://paperless.tail1.ts.net:8000"))

    @Test fun `trims whitespace`() = assertEquals("https://p.example.org/", valid("  https://p.example.org  "))

    @Test fun `strips api suffix`() = assertEquals("http://p.tail1.ts.net/", valid("http://p.tail1.ts.net/api/"))

    @Test fun `keeps reverse proxy prefix`() = assertEquals("https://h.example.org/paperless/", valid("https://h.example.org/paperless/api"))

    @Test fun `drops query and fragment`() = assertEquals("https://h.example.org/", valid("https://h.example.org/?x=1#top"))

    @Test fun `requires scheme`() = assertTrue(parseServerUrl("paperless.tail1.ts.net") is ServerUrlResult.Invalid)

    @Test fun `rejects empty`() = assertTrue(parseServerUrl("   ") is ServerUrlResult.Invalid)

    @Test fun `rejects garbage`() = assertTrue(parseServerUrl("http://") is ServerUrlResult.Invalid)
}
