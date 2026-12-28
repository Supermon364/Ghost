package com.pharaohghost.browser.core

import java.net.URI
import java.net.URLDecoder

/**
 * Phase 16.03 (security P0) pure decision logic.
 *
 * Everything in this file is Android-free on purpose: the Compose UI,
 * WebView callbacks and download listener in MainActivity call these
 * exact functions, so JVM tests exercise the same decisions a real tap
 * or page navigation reaches. No new libraries are used.
 */

// ------------------------------------------------------------------
// Sync / backup security downgrade preview
// ------------------------------------------------------------------

const val MAX_SYNC_ALLOW_HOST_ADDITIONS = 20
const val MAX_ALLOW_HOSTS_TOTAL = 100
const val MAX_ALLOW_HOST_LENGTH = 253

/**
 * Common multi-label public suffixes. This is deliberately a small,
 * explicit guard list, not a claim to embed the whole Public Suffix
 * List: a single label is always rejected, and a host that is exactly
 * one of these suffixes (or has no registrable label left of it) is
 * rejected too. `example.co.uk` is a real host; `co.uk` is not.
 */
private val MULTI_LABEL_PUBLIC_SUFFIXES = setOf(
    "ac.uk", "co.uk", "gov.uk", "ltd.uk", "me.uk", "net.uk", "nhs.uk",
    "org.uk", "plc.uk", "police.uk", "sch.uk",
    "com.eg", "edu.eg", "gov.eg", "net.eg", "org.eg", "sci.eg",
    "com.sa", "edu.sa", "gov.sa", "net.sa", "org.sa",
    "com.ae", "gov.ae", "net.ae", "org.ae",
    "com.kw", "gov.kw", "net.kw", "org.kw",
    "com.qa", "gov.qa", "net.qa", "org.qa",
    "com.bh", "gov.bh", "net.bh", "org.bh",
    "com.om", "gov.om", "net.om", "org.om",
    "com.jo", "gov.jo", "net.jo", "org.jo",
    "com.lb", "gov.lb", "net.lb", "org.lb",
    "com.au", "net.au", "org.au", "edu.au", "gov.au",
    "co.nz", "net.nz", "org.nz", "govt.nz",
    "co.jp", "ne.jp", "or.jp", "ac.jp", "go.jp",
    "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn",
    "com.tw", "net.tw", "org.tw", "gov.tw",
    "com.hk", "net.hk", "org.hk", "gov.hk",
    "com.sg", "net.sg", "org.sg", "gov.sg",
    "com.my", "net.my", "org.my", "gov.my",
    "co.in", "com.in", "net.in", "org.in", "gov.in",
    "com.br", "net.br", "org.br", "gov.br",
    "com.mx", "net.mx", "org.mx", "gob.mx",
    "com.ar", "net.ar", "org.ar", "gob.ar",
    "com.co", "net.co", "org.co", "gov.co",
    "co.za", "net.za", "org.za", "gov.za",
    "com.tr", "net.tr", "org.tr", "gov.tr",
    "com.pl", "net.pl", "org.pl", "gov.pl",
    "co.kr", "ne.kr", "or.kr", "go.kr",
    "com.vn", "net.vn", "org.vn", "gov.vn",
    "com.ph", "net.ph", "org.ph", "gov.ph",
    "com.pk", "net.pk", "org.pk", "gov.pk",
    "com.bd", "net.bd", "org.bd", "gov.bd",
    "com.ng", "net.ng", "org.ng", "gov.ng",
    "co.ke", "net.ke", "org.ke", "go.ke",
    "com.gh", "net.gh", "org.gh", "gov.gh",
    "github.io", "gitlab.io", "appspot.com", "firebaseapp.com",
    "herokuapp.com", "netlify.app", "vercel.app", "pages.dev",
    "workers.dev", "s3.amazonaws.com",
)

/**
 * Normalizes and validates one allow-host exception, or returns null.
 *
 * A valid exception is a full DNS host name with at least one
 * registrable label: no single labels (`com`), no public suffixes
 * (`co.uk`), no IP addresses, no wildcards, ports, paths, userinfo,
 * underscores, empty/overlong labels, or leading/trailing hyphens.
 * Punycode labels (`xn--…`) are accepted; raw non-ASCII is not,
 * because the filter engine compares ASCII hosts.
 */
fun normalizeAllowHost(raw: String?): String? {
    val host = raw?.trim()?.lowercase()?.removeSuffix(".") ?: return null
    if (host.isEmpty() || host.length > MAX_ALLOW_HOST_LENGTH) return null
    if (host.any { it.code > 127 || it.isWhitespace() || it.isISOControl() }) {
        return null
    }
    if (host.contains("..") || host.startsWith(".") || host.startsWith("-")) {
        return null
    }
    val labels = host.split('.')
    if (labels.size < 2) return null
    // IPv4 / all-numeric hosts are not domain exceptions; the filter
    // engine's suffix match would make them behave surprisingly.
    if (labels.all { label -> label.all { it.isDigit() } }) return null
    for (label in labels) {
        if (label.isEmpty() || label.length > 63) return null
        if (label.startsWith("-") || label.endsWith("-")) return null
        if (!label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) {
            return null
        }
    }
    val tld = labels.last()
    if (tld.length < 2 || tld.all { it.isDigit() }) return null
    if (host in MULTI_LABEL_PUBLIC_SUFFIXES) return null
    // `example.co.uk` has a registrable label left of the suffix;
    // anything whose last two labels are a known suffix needs one.
    val lastTwo = labels.takeLast(2).joinToString(".")
    if (lastTwo in MULTI_LABEL_PUBLIC_SUFFIXES && labels.size < 3) return null
    return host
}

fun isValidAllowHost(raw: String?): Boolean = normalizeAllowHost(raw) != null

/**
 * Drops every invalid legacy exception (for example a stored `com`
 * from before 16.03) so it can never reach the filter engine again.
 */
fun sanitizeAllowHosts(hosts: Collection<String>): Set<String> =
    hosts.mapNotNull { normalizeAllowHost(it) }.toSet()

/**
 * True only for an RFC 1918 private IPv4 address (10/8, 172.16/12,
 * 192.168/16). LiveSync is same-Wi-Fi only: a public address typed
 * into the join field, or a public peer connecting to the host, is
 * refused before any handshake bytes move. Hostnames are refused too,
 * so DNS can never redirect the pairing off the local network.
 */
fun isPrivateLanIpv4(raw: String?): Boolean {
    val value = raw?.trim().orEmpty()
    val parts = value.split('.')
    if (parts.size != 4) return false
    val octets = parts.map { part ->
        if (part.isEmpty() || part.length > 3) return false
        if (!part.all { it.isDigit() }) return false
        if (part.length > 1 && part.startsWith("0")) return false
        part.toIntOrNull()?.takeIf { it in 0..255 } ?: return false
    }
    return when (octets[0]) {
        10 -> true
        172 -> octets[1] in 16..31
        192 -> octets[1] == 168
        else -> false
    }
}

/** One exact security-relevant change a sync bundle would make. */
sealed interface SyncSecurityChange {
    data object DisableProtection : SyncSecurityChange
    data object DisablePopupBlocker : SyncSecurityChange
    data class AddAllowHosts(val hosts: List<String>) : SyncSecurityChange
    data class RejectAllowHosts(val entries: List<String>) : SyncSecurityChange
}

/**
 * The result of inspecting a received bundle before anything is
 * applied. [requiresConfirmation] is true when applying would weaken
 * security; the caller must show [changes] and apply nothing at all
 * if the user cancels.
 */
data class SyncSecurityPreview(
    val changes: List<SyncSecurityChange>,
    val validNewAllowHosts: List<String>,
    val rejectedAllowHosts: List<String>,
    val requiresConfirmation: Boolean,
)

/**
 * Compares [bundle] against the current local security state.
 *
 * Turning protection or the popup blocker off, or adding any new
 * allow-host exception, requires explicit confirmation. Invalid or
 * over-limit allow-host entries are never added; they are reported in
 * the preview so the dialog can say exactly what will be refused.
 */
fun assessSyncSecurity(
    bundle: SyncBundle,
    protectionOn: Boolean,
    popupBlockerOn: Boolean,
    existingAllowHosts: Set<String>,
): SyncSecurityPreview {
    val changes = mutableListOf<SyncSecurityChange>()
    val settings = bundle.settings
    if (protectionOn &&
        settings["protection"]?.toBooleanStrictOrNull() == false
    ) {
        changes += SyncSecurityChange.DisableProtection
    }
    if (popupBlockerOn &&
        settings["popup_blocker"]?.toBooleanStrictOrNull() == false
    ) {
        changes += SyncSecurityChange.DisablePopupBlocker
    }

    val existing = existingAllowHosts
        .mapNotNull { normalizeAllowHost(it) }
        .toSet()
    val rawEntries = settings["allow_hosts"]
        ?.split(',')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        .orEmpty()
    val validNew = mutableListOf<String>()
    val rejected = mutableListOf<String>()
    for (raw in rawEntries) {
        val normalized = normalizeAllowHost(raw)
        when {
            normalized == null -> rejected += raw.take(80)
            normalized in existing || normalized in validNew -> Unit
            validNew.size >= MAX_SYNC_ALLOW_HOST_ADDITIONS -> {
                rejected += normalized
            }
            existing.size + validNew.size >= MAX_ALLOW_HOSTS_TOTAL -> {
                rejected += normalized
            }
            else -> validNew += normalized
        }
    }
    if (validNew.isNotEmpty()) {
        changes += SyncSecurityChange.AddAllowHosts(validNew.toList())
    }
    if (rejected.isNotEmpty()) {
        changes += SyncSecurityChange.RejectAllowHosts(rejected.toList())
    }
    val requiresConfirmation = changes.any {
        it is SyncSecurityChange.DisableProtection ||
            it is SyncSecurityChange.DisablePopupBlocker ||
            it is SyncSecurityChange.AddAllowHosts
    }
    return SyncSecurityPreview(
        changes = changes,
        validNewAllowHosts = validNew.toList(),
        rejectedAllowHosts = rejected.toList(),
        requiresConfirmation = requiresConfirmation,
    )
}

/** Human-readable exact change lines for the approval dialog. */
fun syncSecurityChangeLines(
    preview: SyncSecurityPreview,
    arabic: Boolean,
): List<String> = preview.changes.map { change ->
    when (change) {
        SyncSecurityChange.DisableProtection -> if (arabic) {
            "إطفاء حماية الحجب بالكامل"
        } else {
            "Turn block protection completely off"
        }
        SyncSecurityChange.DisablePopupBlocker -> if (arabic) {
            "إطفاء مانع النوافذ المنبثقة"
        } else {
            "Turn the popup blocker off"
        }
        is SyncSecurityChange.AddAllowHosts -> if (arabic) {
            "إضافة استثناءات حماية لهذه النطاقات: " +
                change.hosts.joinToString("، ")
        } else {
            "Add protection exceptions for: " + change.hosts.joinToString(", ")
        }
        is SyncSecurityChange.RejectAllowHosts -> if (arabic) {
            "رفض استثناءات غير صالحة أو زائدة ولن تُضاف: " +
                change.entries.joinToString("، ")
        } else {
            "Refuse invalid or excess exceptions (not added): " +
                change.entries.joinToString(", ")
        }
    }
}

// ------------------------------------------------------------------
// Main-frame identity: data/blob/about must not spoof the last site
// ------------------------------------------------------------------

const val OPAQUE_BLOB_URL = "blob:opaque"
const val OPAQUE_ABOUT_URL = "about:opaque"

enum class MainFrameIdentity {
    WEB, HOME, OPAQUE_BLOB, OPAQUE_ABOUT, BLOCKED_DATA, OTHER,
}

fun urlScheme(url: String?): String? {
    val value = url?.trim().orEmpty()
    val colon = value.indexOf(':')
    if (colon <= 0) return null
    val scheme = value.substring(0, colon).lowercase()
    return scheme.takeIf {
        it.first().isLetter() &&
            it.all { c -> c.isLetterOrDigit() || c == '+' || c == '-' || c == '.' }
    }
}

/**
 * Classifies a navigation for address-bar/shield identity.
 *
 * Only a real http(s) main frame may present a site identity. A
 * top-level `blob:`/`about:` page gets an explicit opaque identity;
 * top-level `data:` is blocked. The same schemes in a subframe are
 * ordinary page content and do not change the top-level identity.
 */
fun mainFrameIdentity(url: String?, isMainFrame: Boolean): MainFrameIdentity {
    if (!isMainFrame) return MainFrameIdentity.OTHER
    return when (urlScheme(url)) {
        "http", "https" -> MainFrameIdentity.WEB
        "blob" -> MainFrameIdentity.OPAQUE_BLOB
        "about" -> if (url?.trim() == HOME_URL_CORE) {
            MainFrameIdentity.HOME
        } else {
            MainFrameIdentity.OPAQUE_ABOUT
        }
        "data" -> MainFrameIdentity.BLOCKED_DATA
        else -> MainFrameIdentity.OTHER
    }
}

fun opaqueTabUrl(identity: MainFrameIdentity): String? = when (identity) {
    MainFrameIdentity.OPAQUE_BLOB -> OPAQUE_BLOB_URL
    // A top-level data: page that arrives by redirect/POST (where
    // shouldOverrideUrlLoading may not fire) still loses the
    // previous site's identity immediately.
    MainFrameIdentity.OPAQUE_ABOUT, MainFrameIdentity.BLOCKED_DATA ->
        OPAQUE_ABOUT_URL
    else -> null
}

fun isOpaqueTabUrl(url: String?): Boolean =
    url == OPAQUE_BLOB_URL || url == OPAQUE_ABOUT_URL

fun opaqueTabTitle(url: String?, arabic: Boolean): String = when {
    url == OPAQUE_BLOB_URL && arabic -> "صفحة blob غير موثوقة"
    url == OPAQUE_BLOB_URL -> "Untrusted blob page"
    arabic -> "صفحة داخلية غير موثوقة"
    else -> "Untrusted internal page"
}

/** What the address bar shows; never the previous site for opaque. */
fun displayAddressForTab(url: String, arabic: Boolean): String = when (url) {
    HOME_URL_CORE -> ""
    OPAQUE_BLOB_URL -> if (arabic) {
        "blob:opaque — صفحة من موقع، هوية غير موثوقة"
    } else {
        "blob:opaque — page-created, untrusted identity"
    }
    OPAQUE_ABOUT_URL -> if (arabic) {
        "about:opaque — صفحة داخلية، هوية غير موثوقة"
    } else {
        "about:opaque — internal page, untrusted identity"
    }
    else -> url
}

// ------------------------------------------------------------------
// intent:// sanitizer: rebuild, never launch the page's Intent
// ------------------------------------------------------------------

private val BLOCKED_INTENT_SCHEMES = setOf(
    "file", "content", "javascript", "data", "blob", "about",
    "intent", "android-app", "view-source", "vbscript",
)

private val PACKAGE_REGEX = Regex(
    """[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+""",
)

fun isValidPackageName(raw: String?): Boolean {
    val value = raw?.trim().orEmpty()
    return value.length in 3..255 && PACKAGE_REGEX.matches(value)
}

fun isAllowedExternalDataScheme(schemeRaw: String?): Boolean {
    val scheme = schemeRaw?.trim()?.lowercase().orEmpty()
    if (scheme.length !in 2..32) return false
    if (!scheme.first().isLetter()) return false
    if (!scheme.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) {
        return false
    }
    return scheme !in BLOCKED_INTENT_SCHEMES
}

/**
 * A sanitized external-app request. The Android layer builds exactly
 * `ACTION_VIEW` + [dataUri] + fixed categories/flags from this; no
 * page-supplied action, extras, type, component, selector or
 * launchFlags survive. [fallbackUrl] is kept separate and is only
 * ever a validated http(s) URL.
 */
data class SanitizedExternalRequest(
    val dataUri: String,
    val scheme: String,
    val packageName: String?,
    val fallbackUrl: String?,
    val wasIntentUri: Boolean,
)

private fun decodeIntentValue(value: String): String? = runCatching {
    URLDecoder.decode(value, Charsets.UTF_8.name())
}.getOrNull()?.takeIf { decoded ->
    decoded.none { it.isISOControl() }
}

private fun validatedFallback(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty() || value.length > 4096) return null
    if (value.any { it.isWhitespace() || it.isISOControl() }) return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return null
    if (uri.host.isNullOrBlank() || uri.userInfo != null) return null
    return value
}

/**
 * Parses an `intent://…#Intent;…;end` URI without `Intent.parseUri`.
 *
 * Only `scheme`, a syntactically valid `package`, and a validated
 * `S.browser_fallback_url` are read. Every other parameter — action,
 * category, type, component, selector, launchFlags and all extras —
 * is discarded by construction.
 */
fun sanitizeIntentUri(url: String): SanitizedExternalRequest? {
    val value = url.trim()
    if (value.length > 8192 || value.any { it.isISOControl() }) return null
    if (!value.startsWith("intent:", ignoreCase = true)) return null
    val fragmentStart = value.indexOf("#Intent;")
    if (fragmentStart < 0) return null
    val base = value.substring(0, fragmentStart)
    val fragment = value.substring(fragmentStart + 1)
    val parts = fragment.split(';')
    if (parts.firstOrNull() != "Intent" || parts.lastOrNull() != "end") {
        return null
    }
    var scheme: String? = null
    var packageName: String? = null
    var fallback: String? = null
    for (part in parts.drop(1).dropLast(1)) {
        val equals = part.indexOf('=')
        if (equals <= 0) continue
        val key = part.substring(0, equals)
        val rawValue = part.substring(equals + 1)
        when (key) {
            "scheme" -> scheme = decodeIntentValue(rawValue)?.lowercase()
            "package" -> packageName = decodeIntentValue(rawValue)
            "S.browser_fallback_url" -> {
                fallback = validatedFallback(decodeIntentValue(rawValue))
            }
            // action/category/type/component/selector/launchFlags and
            // every extra are intentionally not read at all.
            else -> Unit
        }
    }
    val innerScheme = scheme ?: return null
    if (!isAllowedExternalDataScheme(innerScheme)) return null
    if (packageName != null && !isValidPackageName(packageName)) return null

    // Rebuild the data URI from the part before #Intent. The common
    // shape is intent://host/path?query with scheme=<inner>.
    val afterIntentScheme = base.substringAfter(':', "")
    val dataUri = when {
        afterIntentScheme.startsWith("//") -> {
            innerScheme + ":" + afterIntentScheme
        }
        afterIntentScheme.isNotBlank() -> {
            innerScheme + ":" + afterIntentScheme
        }
        else -> return null
    }
    if (dataUri.length > 8192 || dataUri.any { it.isWhitespace() }) return null
    if (innerScheme == "http" || innerScheme == "https") {
        val uri = runCatching { URI(dataUri) }.getOrNull() ?: return null
        if (uri.host.isNullOrBlank()) return null
    }
    return SanitizedExternalRequest(
        dataUri = dataUri,
        scheme = innerScheme,
        packageName = packageName,
        fallbackUrl = fallback,
        wasIntentUri = true,
    )
}

/** Sanitizes an ordinary external link (tel:, mailto:, app scheme…). */
fun sanitizeExternalUrl(url: String): SanitizedExternalRequest? {
    val value = url.trim()
    if (value.length > 8192 || value.any { it.isISOControl() }) return null
    val scheme = urlScheme(value) ?: return null
    if (scheme == "intent") return sanitizeIntentUri(value)
    if (!isAllowedExternalDataScheme(scheme)) return null
    if (scheme == "http" || scheme == "https") return null
    return SanitizedExternalRequest(
        dataUri = value,
        scheme = scheme,
        packageName = null,
        fallbackUrl = null,
        wasIntentUri = false,
    )
}

// ------------------------------------------------------------------
// Download gate
// ------------------------------------------------------------------

enum class DownloadWarning { HTTP, DANGEROUS_TYPE, UNKNOWN_SIZE, PAGE_GENERATED }

enum class DownloadRejection { UNSUPPORTED_SCHEME, MISSING_HOST, INVALID_URL }

data class DownloadAssessment(
    val allowed: Boolean,
    val rejection: DownloadRejection?,
    val scheme: String?,
    val host: String?,
    val fileName: String,
    val mimeType: String,
    val contentLength: Long,
    val warnings: List<DownloadWarning>,
)

private val DANGEROUS_DOWNLOAD_EXTENSIONS = setOf(
    "apk", "xapk", "apks", "aab", "html", "htm", "shtml", "svg",
    "js", "mjs", "jar", "dex", "exe", "msi", "dmg", "pkg", "deb",
    "rpm", "bat", "cmd", "ps1", "sh", "bash", "com", "scr", "hta",
    "vbs", "jse", "wsf", "wsh", "cpl", "gadget", "ins", "isp",
    "lib", "lnk", "mde", "msc", "msp", "mst", "nsh", "pif", "reg",
    "rgs", "sct", "shb", "shs", "u3p", "vb", "vbe", "vxd", "wsc",
    "zip", "rar", "7z", "tar", "gz", "xz", "bz2", "iso", "img",
)

private val DANGEROUS_DOWNLOAD_MIMES = setOf(
    "application/vnd.android.package-archive",
    "text/html", "image/svg+xml", "text/javascript",
    "application/javascript", "application/x-javascript",
    "application/x-msdownload", "application/x-executable",
    "application/x-sh", "application/x-shellscript",
    "application/java-archive", "application/zip",
    "application/x-rar-compressed", "application/x-7z-compressed",
    "application/x-tar", "application/gzip",
    "application/x-apple-diskimage", "application/x-iso9660-image",
)

private val BIDI_AND_FORMAT_CHARS = setOf(
    '\u200E', '\u200F', '\u202A', '\u202B', '\u202C', '\u202D',
    '\u202E', '\u2066', '\u2067', '\u2068', '\u2069', '\uFEFF',
    '\u00AD',
)

/**
 * Sanitizes a download file name for the public Downloads folder:
 * no path separators or traversal, no control/bidi/format spoofing
 * characters, no leading dots, bounded length with the extension
 * preserved where possible.
 */
fun sanitizeDownloadFileName(raw: String?, maxLength: Int = 120): String {
    var name = raw.orEmpty()
        .substringAfterLast('/')
        .substringAfterLast('\\')
    name = buildString {
        for (c in name) {
            when {
                c.isISOControl() || c in BIDI_AND_FORMAT_CHARS -> Unit
                c == '/' || c == '\\' || c == ':' || c == '*' ||
                    c == '?' || c == '"' || c == '<' || c == '>' ||
                    c == '|' -> append('_')
                else -> append(c)
            }
        }
    }.trim().trim('.', ' ')
    if (name.isBlank()) name = "download"
    if (name.length > maxLength) {
        val dot = name.lastIndexOf('.')
        val extension = if (dot > 0 && name.length - dot <= 16) {
            name.substring(dot)
        } else {
            ""
        }
        val stemLimit = (maxLength - extension.length).coerceAtLeast(1)
        name = name.substring(0, stemLimit).trim('.', ' ') + extension
    }
    return name.ifBlank { "download" }
}

fun isDangerousDownloadType(fileName: String, mimeType: String?): Boolean {
    val extension = fileName.substringAfterLast('.', "")
        .lowercase()
        .trim()
    val mime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
    return extension in DANGEROUS_DOWNLOAD_EXTENSIONS ||
        mime in DANGEROUS_DOWNLOAD_MIMES
}

/**
 * Decides whether a WebView download may even be offered. Phase
 * 16.1 downloads http(s) plus page-generated `blob:`/`data:` files
 * (fetched from the page itself after confirmation, never silently);
 * every other scheme is refused with a clear message by the caller.
 * An allowed assessment still requires the user's confirmation
 * before anything is enqueued.
 */
fun assessDownload(
    url: String,
    mimeType: String?,
    contentLength: Long,
    guessedFileName: String?,
): DownloadAssessment {
    val scheme = urlScheme(url)
    val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase()
        ?.takeIf { it.matches(Regex("""[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+-]+""")) }
        .orEmpty()
    // Phase 16.2: an APK mime names the file .apk even when the
    // URL/guess said .bin (owner device: "Niagara Launcher v1.bin").
    val fileName = correctedDownloadFileName(
        sanitizeDownloadFileName(guessedFileName), cleanMime,
    )
    if (scheme == "blob" || scheme == "data") {
        // Page-generated file. For blob:, the inner URL names the
        // origin that created it; for data:, the header names the
        // type. Both get the page-generated warning, dangerous types
        // keep their warning, and confirmation is still required.
        val innerHost = if (scheme == "blob") {
            runCatching {
                URI(url.trim().removePrefix("blob:")).host?.lowercase()
            }.getOrNull()
        } else {
            null
        }
        val dataMime = if (scheme == "data") {
            url.substring(5).substringBefore(',').substringBefore(';')
                .trim().lowercase()
                .takeIf {
                    it.matches(
                        Regex("""[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+-]+"""),
                    )
                }
                .orEmpty()
        } else {
            ""
        }
        val effectiveMime = cleanMime.ifBlank { dataMime }
        val size = if (contentLength > 0) {
            contentLength
        } else if (scheme == "data") {
            dataUrlSizeEstimate(url)
        } else {
            -1L
        }
        val warnings = mutableListOf(DownloadWarning.PAGE_GENERATED)
        if (isDangerousDownloadType(fileName, effectiveMime)) {
            warnings += DownloadWarning.DANGEROUS_TYPE
        }
        if (size <= 0L) warnings += DownloadWarning.UNKNOWN_SIZE
        return DownloadAssessment(
            allowed = true,
            rejection = null,
            scheme = scheme,
            host = innerHost,
            fileName = fileName,
            mimeType = effectiveMime,
            contentLength = size,
            warnings = warnings,
        )
    }
    if (scheme != "http" && scheme != "https") {
        return DownloadAssessment(
            allowed = false,
            rejection = DownloadRejection.UNSUPPORTED_SCHEME,
            scheme = scheme,
            host = null,
            fileName = fileName,
            mimeType = cleanMime,
            contentLength = contentLength,
            warnings = emptyList(),
        )
    }
    val uri = runCatching { URI(url.trim()) }.getOrNull()
    val host = uri?.host?.lowercase()
    if (uri == null) {
        return DownloadAssessment(
            allowed = false,
            rejection = DownloadRejection.INVALID_URL,
            scheme = scheme,
            host = null,
            fileName = fileName,
            mimeType = cleanMime,
            contentLength = contentLength,
            warnings = emptyList(),
        )
    }
    if (host.isNullOrBlank()) {
        return DownloadAssessment(
            allowed = false,
            rejection = DownloadRejection.MISSING_HOST,
            scheme = scheme,
            host = null,
            fileName = fileName,
            mimeType = cleanMime,
            contentLength = contentLength,
            warnings = emptyList(),
        )
    }
    val warnings = mutableListOf<DownloadWarning>()
    if (scheme == "http") warnings += DownloadWarning.HTTP
    if (isDangerousDownloadType(fileName, cleanMime)) {
        warnings += DownloadWarning.DANGEROUS_TYPE
    }
    if (contentLength <= 0L) warnings += DownloadWarning.UNKNOWN_SIZE
    return DownloadAssessment(
        allowed = true,
        rejection = null,
        scheme = scheme,
        host = host,
        fileName = fileName,
        mimeType = cleanMime,
        contentLength = contentLength,
        warnings = warnings,
    )
}
