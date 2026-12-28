package com.pharaohghost.browser.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Data-only theme files (.pgtheme.json, schema v2). No code, scripts,
 * remote URLs or external assets are ever read from a theme. Warning and
 * destructive colours are locked in the UI and ignored here.
 */
data class ThemeFile(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val author: String,
    val phone: DesignTokens?,
    val tablet: DesignTokens?,
) {
    fun forDevice(deviceClass: DeviceClass): DesignTokens? = when (deviceClass) {
        DeviceClass.PHONE -> phone
        DeviceClass.TABLET -> tablet
    }
}

data class ThemePreset(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val profiles: DesignProfiles,
)

private fun tokens(
    background: Long,
    surface: Long,
    primary: Long,
    accent: Long,
    text: Long,
    corner: Int,
    columns: Int,
    tablet: Boolean,
) = DesignTokens(
    backgroundArgb = background,
    surfaceArgb = surface,
    primaryArgb = primary,
    accentArgb = accent,
    textArgb = text,
    cornerRadiusDp = corner,
    barAtBottom = !tablet,
    expandedRow = !tablet,
    shortcutColumns = columns,
    tabletTabChipCompact = true,
    mascotVisible = true,
)

private fun preset(
    id: String,
    nameAr: String,
    nameEn: String,
    background: Long,
    surface: Long,
    primary: Long,
    accent: Long,
    text: Long,
    corner: Int,
) = ThemePreset(
    id, nameAr, nameEn,
    DesignProfiles(
        phone = tokens(background, surface, primary, accent, text, corner, 4, false),
        tablet = tokens(background, surface, primary, accent, text, corner, 6, true),
    ),
)

val themePresets: List<ThemePreset> = listOf(
    preset(
        "royal-shabahoo", "شبحو الملكي", "Royal Shabahoo",
        0xFFFFF4DC, 0xFFFFFCF2, 0xFF06424A, 0xFFB8860B, 0xFF17302E, 22,
    ),
    preset(
        "pharaoh-classic", "الفرعوني الكلاسيكي", "Pharaoh Classic",
        0xFFFFF9EA, 0xFFFFFDF6, 0xFF0B3B39, 0xFFE8B33D, 0xFF17302E, 20,
    ),
    preset(
        "midnight-nile", "نيل منتصف الليل", "Midnight Nile",
        0xFF0D1420, 0xFF141D2E, 0xFF111A2A, 0xFFE8B33D, 0xFFF2EFE6, 22,
    ),
    preset(
        "sand-minimal", "رملي بسيط", "Sand Minimal",
        0xFFFFFFFF, 0xFFFFFFFF, 0xFF17302E, 0xFFB7791F, 0xFF1A1D1B, 14,
    ),
    preset(
        "playful-shabahoo", "شبحو المرح", "Playful Shabahoo",
        0xFFFFF3D6, 0xFFFFFDF6, 0xFF0B3B39, 0xFFE86A4A, 0xFF17302E, 28,
    ),
)

/** WCAG contrast ratio between two ARGB colours, 1.0 to 21.0. */
fun contrastRatio(firstArgb: Long, secondArgb: Long): Double {
    fun luminance(argb: Long): Double {
        fun channel(shift: Int): Double {
            val value = ((argb shr shift) and 0xFF).toDouble() / 255.0
            return if (value <= 0.03928) value / 12.92
            else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
    val first = luminance(firstArgb)
    val second = luminance(secondArgb)
    return (max(first, second) + 0.05) / (min(first, second) + 0.05)
}

/** True when body text on the background falls below WCAG AA 4.5:1. */
fun themeHasLowTextContrast(tokens: DesignTokens): Boolean =
    contrastRatio(tokens.textArgb, tokens.backgroundArgb) < 4.5

private fun parseHexColor(value: Any?): Long? {
    val text = value as? String ?: return null
    val hex = text.trim().removePrefix("#")
    if (hex.length != 6 || hex.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) {
        return null
    }
    return 0xFF000000L or hex.toLong(16)
}

@Suppress("UNCHECKED_CAST")
private fun Map<String, Any?>.obj(key: String): Map<String, Any?> =
    (this[key] as? Map<String, Any?>) ?: emptyMap()

private fun parseProfile(value: Any?, tablet: Boolean): DesignTokens? {
    val profile = value as? Map<*, *> ?: return null
    @Suppress("UNCHECKED_CAST")
    val root = profile as Map<String, Any?>
    val colors = root.obj("colors")
    val shape = root.obj("shape")
    val layout = root.obj("layout")
    val mascot = root.obj("mascot")
    val fallback = DesignProfiles().forDevice(
        if (tablet) DeviceClass.TABLET else DeviceClass.PHONE,
    )
    val bottomBar = parseHexColor(colors["bottomBarBackground"])
    val primary = parseHexColor(colors["primary"])
    // Toolbar labels are light, so a near-white bar colour falls back to
    // the theme primary instead of making the chrome unreadable.
    val barColor = when {
        bottomBar != null && contrastRatio(bottomBar, 0xFFFFF3D6) >= 3.0 -> bottomBar
        primary != null -> primary
        bottomBar != null -> bottomBar
        else -> fallback.primaryArgb
    }
    return fallback.copy(
        backgroundArgb = parseHexColor(colors["background"]) ?: fallback.backgroundArgb,
        surfaceArgb = parseHexColor(colors["surface"]) ?: fallback.surfaceArgb,
        primaryArgb = barColor,
        accentArgb = parseHexColor(colors["accent"]) ?: fallback.accentArgb,
        textArgb = parseHexColor(colors["textPrimary"]) ?: fallback.textArgb,
        cornerRadiusDp = ((shape["cornerRadiusDp"] as? Number)?.toInt()
            ?: fallback.cornerRadiusDp).coerceIn(0, 32),
        barAtBottom = (layout["barPosition"] as? String)?.let { it != "top" }
            ?: fallback.barAtBottom,
        expandedRow = (layout["expandedRow"] as? Boolean) ?: fallback.expandedRow,
        shortcutColumns = ((layout["shortcutColumns"] as? Number)?.toInt()
            ?: fallback.shortcutColumns).coerceIn(3, 8),
        tabletTabChipCompact = (layout["tabletTabChip"] as? String)
            ?.let { it == "compact-title" } ?: fallback.tabletTabChipCompact,
        mascotVisible = (mascot["visible"] as? Boolean) ?: fallback.mascotVisible,
    )
}

/**
 * Parse and validate a theme file. Returns null for anything that is not
 * a schema v1/v2 Pharaoh Ghost theme, is oversized, or is malformed.
 * Unknown fields are ignored; a higher major version is rejected.
 */
fun parseThemeFile(text: String): ThemeFile? {
    if (text.length > 256 * 1024) return null
    val root = MiniJson.parse(text) as? Map<*, *> ?: return null
    @Suppress("UNCHECKED_CAST")
    val map = root as Map<String, Any?>
    if (map["schema"] != "pharaoh-ghost-theme") return null
    val version = (map["version"] as? Number)?.toInt() ?: return null
    if (version < 1 || version > 2) return null
    val name = map.obj("name")
    val profiles = map.obj("profiles")
    val phone = parseProfile(profiles["phone"], tablet = false)
    val tablet = parseProfile(profiles["tablet"], tablet = true)
    // v1 flat files carry one profile at the root; treat it as phone.
    val flat = if (phone == null && tablet == null) parseProfile(map, tablet = false) else null
    if (phone == null && tablet == null && flat == null) return null
    return ThemeFile(
        id = (map["id"] as? String)?.take(64)?.ifBlank { "imported-theme" }
            ?: "imported-theme",
        nameAr = (name["ar"] as? String)?.take(80) ?: "تصميم مستورد",
        nameEn = (name["en"] as? String)?.take(80) ?: "Imported theme",
        author = (map["author"] as? String)?.take(80) ?: "",
        phone = phone ?: flat,
        tablet = tablet,
    )
}

private fun hex(argb: Long): String = "#%06X".format(argb and 0xFFFFFF)

private fun profileJson(tokens: DesignTokens, tablet: Boolean): String = """
    {
      "colors": {
        "background": "${hex(tokens.backgroundArgb)}",
        "surface": "${hex(tokens.surfaceArgb)}",
        "primary": "${hex(tokens.primaryArgb)}",
        "bottomBarBackground": "${hex(tokens.primaryArgb)}",
        "accent": "${hex(tokens.accentArgb)}",
        "textPrimary": "${hex(tokens.textArgb)}"
      },
      "shape": { "cornerRadiusDp": ${tokens.cornerRadiusDp} },
      "layout": {
        "barPosition": "${if (tokens.barAtBottom) "bottom" else "top"}",
        "expandedRow": ${tokens.expandedRow},
        "shortcutColumns": ${tokens.shortcutColumns},
        "tabletChrome": "top-two-row",
        "tabletSidebar": false,
        "tabletTabChip": "${if (tokens.tabletTabChipCompact) "compact-title" else "full-title"}"
      },
      "mascot": { "visible": ${tokens.mascotVisible} }
    }""".trimIndent().prependIndent("    ")

/**
 * Export a theme file. With [onlyDevice] set, only that profile is
 * included; otherwise both phone and tablet profiles are exported.
 */
fun buildThemeFileJson(
    profiles: DesignProfiles,
    onlyDevice: DeviceClass?,
    nameAr: String = "تصميمي",
    nameEn: String = "My design",
): String {
    val parts = mutableListOf<String>()
    if (onlyDevice == null || onlyDevice == DeviceClass.PHONE) {
        parts.add("    \"phone\": ${profileJson(profiles.phone, tablet = false).trim()}")
    }
    if (onlyDevice == null || onlyDevice == DeviceClass.TABLET) {
        parts.add("    \"tablet\": ${profileJson(profiles.tablet, tablet = true).trim()}")
    }
    fun escape(value: String) = value.replace("\\", "\\\\").replace("\"", "\\\"")
    return """
{
  "schema": "pharaoh-ghost-theme",
  "version": 2,
  "id": "my-design",
  "name": { "ar": "${escape(nameAr)}", "en": "${escape(nameEn)}" },
  "author": "Pharaoh Ghost owner",
  "profiles": {
${parts.joinToString(",\n")}
  }
}
""".trimIndent()
}

/** Minimal JSON parser for theme files: objects, arrays, strings, numbers, booleans, null. */
internal object MiniJson {
    fun parse(text: String): Any? {
        val parser = Parser(text)
        val value = parser.value(0) ?: return null
        parser.skipWhitespace()
        return if (parser.atEnd()) value else null
    }

    private class Parser(private val text: String) {
        private var index = 0

        fun atEnd(): Boolean = index >= text.length

        fun skipWhitespace() {
            while (index < text.length && text[index].isWhitespace()) index++
        }

        fun value(depth: Int): Any? {
            if (depth > 24) return null
            skipWhitespace()
            if (atEnd()) return null
            return when (text[index]) {
                '{' -> obj(depth)
                '[' -> array(depth)
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> number()
            }
        }

        private fun literal(word: String, result: Any?): Any? {
            if (!text.startsWith(word, index)) return null
            index += word.length
            return result ?: NULL
        }

        private fun obj(depth: Int): Map<String, Any?>? {
            index++
            val result = mutableMapOf<String, Any?>()
            skipWhitespace()
            if (!atEnd() && text[index] == '}') {
                index++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = string() ?: return null
                skipWhitespace()
                if (atEnd() || text[index] != ':') return null
                index++
                val parsed = value(depth + 1)
                result[key] = if (parsed === NULL) null else parsed
                skipWhitespace()
                if (atEnd()) return null
                when (text[index]) {
                    ',' -> index++
                    '}' -> {
                        index++
                        return result
                    }
                    else -> return null
                }
            }
        }

        private fun array(depth: Int): List<Any?>? {
            index++
            val result = mutableListOf<Any?>()
            skipWhitespace()
            if (!atEnd() && text[index] == ']') {
                index++
                return result
            }
            while (true) {
                val parsed = value(depth + 1)
                result.add(if (parsed === NULL) null else parsed)
                skipWhitespace()
                if (atEnd()) return null
                when (text[index]) {
                    ',' -> index++
                    ']' -> {
                        index++
                        return result
                    }
                    else -> return null
                }
            }
        }

        private fun string(): String? {
            if (atEnd() || text[index] != '"') return null
            index++
            val builder = StringBuilder()
            while (index < text.length) {
                val char = text[index++]
                when (char) {
                    '"' -> return builder.toString()
                    '\\' -> {
                        if (index >= text.length) return null
                        when (val escaped = text[index++]) {
                            '"', '\\', '/' -> builder.append(escaped)
                            'b' -> builder.append('\b')
                            'f' -> builder.append('')
                            'n' -> builder.append('\n')
                            'r' -> builder.append('\r')
                            't' -> builder.append('\t')
                            'u' -> {
                                if (index + 4 > text.length) return null
                                val code = text.substring(index, index + 4)
                                    .toIntOrNull(16) ?: return null
                                builder.append(code.toChar())
                                index += 4
                            }
                            else -> return null
                        }
                    }
                    else -> builder.append(char)
                }
            }
            return null
        }

        private fun number(): Double? {
            val start = index
            while (index < text.length &&
                (text[index].isDigit() || text[index] in "+-.eE")
            ) index++
            if (start == index) return null
            return text.substring(start, index).toDoubleOrNull()
        }

        private companion object {
            val NULL = Any()
        }
    }
}
