package com.pharaohghost.browser

import com.pharaohghost.browser.core.LinkCodec
import com.pharaohghost.browser.core.parseOmniboxInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OmniboxTest {
    @Test fun urlsAndHosts() {
        assertEquals("https://example.com/a?b=1", parseOmniboxInput("https://example.com/a?b=1"))
        assertEquals("http://example.com", parseOmniboxInput("http://example.com"))
        assertEquals("https://example.com/path", parseOmniboxInput("example.com/path"))
        assertEquals("https://sub.example.co.uk", parseOmniboxInput(" sub.example.co.uk "))
        assertEquals("https://localhost:8080", parseOmniboxInput("localhost:8080"))
        assertEquals("https://192.168.1.1/admin", parseOmniboxInput("192.168.1.1/admin"))
    }

    @Test fun searchesAreEncoded() {
        val arabic = parseOmniboxInput("أخبار مصر اليوم")
        assertTrue(arabic.startsWith("https://www.google.com/search?q="))
        assertTrue(arabic.endsWith("&hl=ar"))
        assertTrue(parseOmniboxInput("news today", arabic = false).endsWith("&hl=en"))
        assertTrue(!arabic.contains(' '))
        // Userinfo-looking input must not become a trusted-looking host.
        assertTrue(parseOmniboxInput("google.com@evil.com").startsWith("https://www.google.com/search?q="))
        assertEquals("about:home", parseOmniboxInput("   "))
    }

    @Test fun linkCodecSurvivesHostileTitles() {
        val items = listOf(
            "Title\twith\ttabs\nand lines" to "https://example.com",
            "عربي" to "https://ar.wikipedia.org",
        )
        val decoded = LinkCodec.decode(LinkCodec.encode(items))
        assertEquals(2, decoded.size)
        assertEquals("Title with tabs and lines", decoded[0].first)
        assertEquals("https://example.com", decoded[0].second)
        assertEquals("عربي", decoded[1].first)
        assertTrue(LinkCodec.decode(null).isEmpty())
        assertTrue(LinkCodec.decode("garbage without tab").isEmpty())
    }
}
