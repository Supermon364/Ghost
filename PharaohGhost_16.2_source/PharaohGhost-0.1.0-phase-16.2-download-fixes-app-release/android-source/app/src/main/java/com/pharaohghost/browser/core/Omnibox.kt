package com.pharaohghost.browser.core

import java.net.URLEncoder

/**
 * Pure omnibox parsing, unit-tested. Search provider: Google only
 * (owner decision 2026-12-24, replacing DuckDuckGo). The search URL is
 * the plain user-facing Google Search endpoint with only q + hl, no
 * automation/scraping parameters.
 */
fun parseOmniboxInput(input: String, arabic: Boolean = true): String {
    val text = input.trim()
    if (text.isEmpty()) return "about:home"
    if (text.startsWith("http://") || text.startsWith("https://")) return text
    val hostPart = text.substringBefore('/').substringBefore('?').substringBefore('#')
    val looksLikeHost = !text.contains(' ') && !text.contains('@') && (
        hostPart.contains('.') ||
            hostPart == "localhost" ||
            hostPart.startsWith("localhost:") ||
            hostPart.matches(Regex("""\d{1,3}(\.\d{1,3}){3}(:\d+)?"""))
        )
    return if (looksLikeHost) {
        "https://$text"
    } else {
        "https://www.google.com/search?q=" + URLEncoder.encode(text, "UTF-8") +
            "&hl=" + if (arabic) "ar" else "en"
    }
}

/** Tab/newline-safe line codec for bookmarks, history and tab session. */
object LinkCodec {
    fun encode(items: List<Pair<String, String>>): String =
        items.joinToString("\n") { (title, url) -> "${clean(title)}\t${clean(url)}" }

    fun decode(raw: String?): List<Pair<String, String>> =
        raw.orEmpty().lineSequence()
            .filter { it.contains('\t') }
            .mapNotNull { line ->
                val parts = line.split('\t', limit = 2)
                if (parts.size == 2 && parts[1].isNotBlank()) parts[0] to parts[1] else null
            }
            .toList()

    fun clean(value: String): String =
        value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
}
