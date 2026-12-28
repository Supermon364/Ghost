package com.pharaohghost.browser.core

import java.util.Base64

/**
 * What local sync and the encrypted backup carry: bookmarks, optional
 * history, plain settings, protection exceptions, HaGeZi choice and the
 * phone/tablet designs. Never Google or website passwords, cookies,
 * session tokens or autofill data; setting keys are allowlisted and any
 * secret-looking key rejects the whole payload.
 */
data class SyncBundle(
    val bookmarks: List<Pair<String, String>>,
    val history: List<Pair<String, String>>,
    val settings: Map<String, String>,
    val theme: ThemeFile?,
)

val syncSettingKeys = setOf(
    "arabic", "protection", "popup_blocker", "history_retention_days",
    "desktop_mode", "text_zoom", "hagezi_tier", "hagezi_tif",
    "allow_hosts",
)

/**
 * Setting keys of features removed in 14.1 (the EasyList-family
 * toggle set and cosmetic hiding). An older backup or sync peer
 * may still carry them; they are ignored, never applied, and do
 * not reject the rest of an otherwise valid bundle. They are not
 * in [syncSettingKeys], so this build never sends them.
 */
val legacySyncSettingKeys = setOf("lists13_enabled", "cosmetic_hiding")

private fun cleanField(value: String): String =
    value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').take(2048)

fun buildSyncPayload(
    bookmarks: List<Pair<String, String>>,
    history: List<Pair<String, String>>,
    settings: Map<String, String>,
    themeJson: String?,
): ByteArray {
    val lines = mutableListOf("PHARAOH-GHOST-SYNC-1")
    bookmarks.take(1000).forEach { (title, url) ->
        lines.add("B\t${cleanField(title)}\t${cleanField(url)}")
    }
    history.take(300).forEach { (title, url) ->
        lines.add("H\t${cleanField(title)}\t${cleanField(url)}")
    }
    settings.entries
        .filter { it.key in syncSettingKeys }
        .sortedBy { it.key }
        .forEach { (key, value) -> lines.add("S\t$key\t${cleanField(value)}") }
    if (!themeJson.isNullOrBlank()) {
        val encoded = Base64.getEncoder().encodeToString(themeJson.toByteArray(Charsets.UTF_8))
        lines.add("T\t$encoded")
    }
    lines.add("END")
    return lines.joinToString("\n").toByteArray(Charsets.UTF_8)
}

fun parseSyncPayload(bytes: ByteArray): SyncBundle? {
    if (bytes.size > 2 * 1024 * 1024) return null
    val text = runCatching { bytes.decodeToString() }.getOrNull() ?: return null
    val lines = text.lineSequence().toList()
    if (lines.firstOrNull() != "PHARAOH-GHOST-SYNC-1") return null
    val bookmarks = mutableListOf<Pair<String, String>>()
    val history = mutableListOf<Pair<String, String>>()
    val settings = mutableMapOf<String, String>()
    var theme: ThemeFile? = null
    for (line in lines.drop(1)) {
        val parts = line.split('\t')
        when (parts.firstOrNull()) {
            "B", "H" -> {
                if (parts.size < 3) continue
                val url = parts[2]
                if (!url.startsWith("https://") && !url.startsWith("http://")) continue
                val item = parts[1].take(300) to url.take(2048)
                if (parts[0] == "B") {
                    if (bookmarks.size < 1000) bookmarks.add(item)
                } else if (history.size < 300) {
                    history.add(item)
                }
            }
            "S" -> {
                if (parts.size < 3) continue
                val key = parts[1].lowercase()
                // A removed legacy feature's setting (older backup or
                // sync peer) is ignored, never applied, and does not
                // reject the rest of an otherwise valid bundle.
                if (key.endsWith("_ads") || key in legacySyncSettingKeys) continue
                // Hard rule: a secret-looking key rejects the whole payload.
                if (key !in syncSettingKeys) return null
                settings[key] = parts[2].take(4096)
            }
            "T" -> {
                if (parts.size < 2) continue
                val decoded = runCatching {
                    Base64.getDecoder().decode(parts[1]).decodeToString()
                }.getOrNull() ?: return null
                theme = parseThemeFile(decoded) ?: return null
            }
            "END" -> Unit
            "" -> Unit
            else -> return null
        }
    }
    return SyncBundle(bookmarks, history, settings, theme)
}
