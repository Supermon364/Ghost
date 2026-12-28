package com.pharaohghost.browser.core

import java.security.MessageDigest

/**
 * Phase 11.1 theme store: background-only themes from the owner's
 * public GitHub repo. The catalog is data only; every file path must
 * be the flat layout themes/<id>-portrait.webp / -landscape.webp /
 * -preview.jpg, and every downloaded file is verified by size and
 * SHA-256 against the catalog before it can be activated. No token
 * is ever embedded; reads are anonymous raw GitHub URLs.
 */
const val THEME_CATALOG_URL =
    "https://raw.githubusercontent.com/Supermon364/pharaoh-ghost-themes/main/catalog.json"
const val THEME_RAW_BASE =
    "https://raw.githubusercontent.com/Supermon364/pharaoh-ghost-themes/main/"

/**
 * Phase 16.2 (owner-approved): Pirate Phantom is the default theme
 * on a brand-new install only, bundled in the APK so it works from
 * the first open with no network. An existing install updating to
 * 16.2 keeps whatever theme it already has (including none).
 */
const val DEFAULT_THEME_ID = "pirate-phantom"

/** Themes offered in the welcome step; previews are bundled. */
val ONBOARDING_THEME_IDS = listOf(
    "pirate-phantom", "anubis-moon-temple", "moon-ronin",
    "imperial-dragon",
)

fun onboardingThemeName(themeId: String, arabic: Boolean): String =
    when (themeId) {
        "pirate-phantom" -> if (arabic) "شبح القراصنة" else "Pirate Phantom"
        "anubis-moon-temple" ->
            if (arabic) "معبد أنوبيس" else "Anubis Moon Temple"
        "moon-ronin" -> if (arabic) "رونين القمر" else "Moon Ronin"
        "imperial-dragon" ->
            if (arabic) "التنين الإمبراطوري" else "Imperial Dragon"
        else -> themeId
    }

/**
 * The active theme at startup: a saved choice always wins; a fresh
 * install (welcome not done yet, nothing saved) defaults to Pirate
 * Phantom; an existing install with no saved theme stays themeless.
 */
fun initialStoreThemeId(
    savedThemeId: String?,
    onboardingDone: Boolean,
): String? = when {
    !savedThemeId.isNullOrBlank() -> savedThemeId
    !onboardingDone -> DEFAULT_THEME_ID
    else -> null
}

data class StoreThemeFile(
    val path: String,
    val sizeBytes: Long,
    val sha256: String,
)

data class StoreTheme(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val descriptionAr: String,
    val descriptionEn: String,
    val downloadSizeBytes: Long,
    val portrait: StoreThemeFile,
    val landscape: StoreThemeFile,
    val preview: StoreThemeFile,
)

data class ThemeCatalog(
    val licenseName: String,
    val themes: List<StoreTheme>,
)

private val THEME_ID = Regex("[a-z0-9][a-z0-9-]{1,63}")
private val SHA256_HEX = Regex("[0-9a-f]{64}")

@Suppress("UNCHECKED_CAST")
private fun Map<String, Any?>.obj(key: String): Map<String, Any?> =
    (this[key] as? Map<String, Any?>) ?: emptyMap()

private fun parseStoreFile(value: Any?, expectedPath: String): StoreThemeFile? {
    val map = value as? Map<*, *> ?: return null
    @Suppress("UNCHECKED_CAST")
    val file = map as Map<String, Any?>
    val path = file["path"] as? String ?: return null
    // Flat layout only: any nested or renamed path is rejected whole.
    if (path != expectedPath) return null
    val size = (file["sizeBytes"] as? Number)?.toLong() ?: return null
    if (size <= 0 || size > 8L * 1024 * 1024) return null
    val sha = (file["sha256"] as? String)?.lowercase() ?: return null
    if (!SHA256_HEX.matches(sha)) return null
    return StoreThemeFile(path, size, sha)
}

/**
 * Parse and validate the store catalog. Returns null for anything
 * that is not schema pharaoh-ghost-theme-store v2, is oversized, has
 * no themes, duplicate ids, or any file outside the flat layout.
 * theme.json entries are ignored: metadata lives in the catalog.
 */
fun parseThemeCatalog(text: String): ThemeCatalog? {
    if (text.length > 512 * 1024) return null
    val root = MiniJson.parse(text) as? Map<*, *> ?: return null
    @Suppress("UNCHECKED_CAST")
    val map = root as Map<String, Any?>
    if (map["schema"] != "pharaoh-ghost-theme-store") return null
    val version = (map["version"] as? Number)?.toInt() ?: return null
    if (version != 2) return null
    val rawThemes = map["imageThemes"] as? List<*> ?: return null
    if (rawThemes.isEmpty() || rawThemes.size > 64) return null
    val themes = mutableListOf<StoreTheme>()
    val seen = mutableSetOf<String>()
    for (raw in rawThemes) {
        val theme = raw as? Map<*, *> ?: return null
        @Suppress("UNCHECKED_CAST")
        val entry = theme as Map<String, Any?>
        val id = entry["id"] as? String ?: return null
        if (!THEME_ID.matches(id) || !seen.add(id)) return null
        if ((entry["kind"] as? String) != "background") return null
        val files = entry.obj("files")
        val portrait = parseStoreFile(files["portrait.webp"], "themes/$id-portrait.webp")
            ?: return null
        val landscape = parseStoreFile(files["landscape.webp"], "themes/$id-landscape.webp")
            ?: return null
        val preview = parseStoreFile(files["preview.jpg"], "themes/$id-preview.jpg")
            ?: return null
        val name = entry.obj("name")
        val description = entry.obj("description")
        themes.add(
            StoreTheme(
                id = id,
                nameAr = (name["ar"] as? String)?.take(80)?.ifBlank { id } ?: id,
                nameEn = (name["en"] as? String)?.take(80)?.ifBlank { id } ?: id,
                descriptionAr = (description["ar"] as? String)?.take(240) ?: "",
                descriptionEn = (description["en"] as? String)?.take(240) ?: "",
                downloadSizeBytes = portrait.sizeBytes + landscape.sizeBytes,
                portrait = portrait,
                landscape = landscape,
                preview = preview,
            ),
        )
    }
    return ThemeCatalog(
        licenseName = (map["licenseName"] as? String)?.take(120)
            ?: "Pharaoh Ghost Theme License 1.0",
        themes = themes,
    )
}

fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }

/** A downloaded file is trusted only when size and SHA-256 both match. */
fun verifyThemeFile(bytes: ByteArray, file: StoreThemeFile): Boolean =
    bytes.size.toLong() == file.sizeBytes && sha256Hex(bytes) == file.sha256

/** Raw URL for a catalog path; anything outside themes/ is refused. */
fun themeFileUrl(path: String): String? {
    if (!path.startsWith("themes/") || path.contains("..") || path.count { it == '/' } != 1) {
        return null
    }
    return THEME_RAW_BASE + path
}

/** Gallery navigation wraps around both ends. */
fun galleryIndexAfter(current: Int, count: Int, delta: Int): Int {
    if (count <= 0) return 0
    return ((current + delta) % count + count) % count
}

fun formatThemeSize(bytes: Long, arabic: Boolean): String {
    val mb = bytes / 1_000_000.0
    val text = if (mb >= 10) "%.0f".format(mb) else "%.1f".format(mb)
    return if (arabic) "$text ميجا · مجاني" else "$text MB · Free"
}
