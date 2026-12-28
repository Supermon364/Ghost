package com.pharaohghost.browser.core

/**
 * Phase 16 pure logic (no Android types, unit-tested on the JVM):
 * HTTPS upgrade for main-frame navigation, known tracking-parameter
 * removal, external-app destination classification, single-site data
 * clearing helpers, and hardware-keyboard shortcuts.
 *
 * Boundaries that must not drift:
 * - Only main-frame, user-initiated GET navigations are rewritten by
 *   the caller; subresources, POST bodies and server redirects are
 *   never touched here.
 * - An HTTPS upgrade never becomes a silent downgrade: the caller
 *   may only offer the plain-HTTP original after a connection error,
 *   with an explicit user choice. Certificate (SSL) errors never
 *   reach this code and keep their no-proceed warning page.
 * - Tracking removal deletes only the explicit parameter names
 *   below (plus the utm_ prefix). Login codes, tokens, state,
 *   search queries and every other parameter survive byte-for-byte.
 */

/** Approved slim-menu width (owner design 1); font size unchanged. */
const val PHASE16_MENU_WIDTH_DP = 252

/**
 * Slim-menu label size: unchanged from the pre-16 menu (owner:
 * width only, font size stays). MenuRow reads this constant so a
 * test can pin the spec.
 */
const val PHASE16_MENU_LABEL_SP = 15

/** Minimum touch target for every interactive element (phase 16). */
const val PHASE16_MIN_TOUCH_DP = 48

// ------------------------------------------------------------------
// Phase 16.02 slim chrome (owner-approved preview, 2026-12-26:
// «اعتمد الشكل ده ونفّذ 16.02»). UI only, before the 16.1 download
// engine. These constants are the single source the Compose chrome
// reads, so acceptance tests pin the approved numbers exactly:
// - Tablet: tab strip 40 + toolbar 52 = 92dp (was 128).
// - Phone: bottom toolbar 52 + tab bar 44 = 96dp (was 136).
// - The address bar itself is 40dp; toolbar button touch areas
//   stay a full 48dp inside the 52dp toolbar.
// - Menu: tablet stays 252dp with the font unchanged (owner said
//   the tablet shape is good); phone shrinks to 224dp wide and at
//   most 58% of the screen tall, the rest scrolls inside it.
// - The layer behind the menu is fully transparent (alpha 0): the
//   old 20%-black layer (0x33000000) greyed the whole page. An
//   outside tap still closes the menu; the menu carries shadow only.
// - The History clock button is fixed in the toolbar on home and on
//   web pages alike and never turns into PG/ش; returning home moved
//   to a Home row at the top of the menu.
// ------------------------------------------------------------------

const val PHASE1602_TABLET_TAB_STRIP_DP = 40
const val PHASE1602_TOOLBAR_DP = 52
const val PHASE1602_TABLET_CHROME_DP =
    PHASE1602_TABLET_TAB_STRIP_DP + PHASE1602_TOOLBAR_DP // 92
const val PHASE1602_PHONE_TAB_BAR_DP = 44
const val PHASE1602_PHONE_CHROME_DP =
    PHASE1602_TOOLBAR_DP + PHASE1602_PHONE_TAB_BAR_DP // 96
const val PHASE1602_OMNIBOX_DP = 40
const val PHASE1602_HISTORY_VISUAL_DP = 40
const val PHASE1602_TOUCH_DP = PHASE16_MIN_TOUCH_DP // 48
const val PHASE1602_TAB_CHIP_DP = 36
const val PHASE1602_TABLET_MENU_WIDTH_DP = PHASE16_MENU_WIDTH_DP // 252
const val PHASE1602_PHONE_MENU_WIDTH_DP = 224
const val PHASE1602_PHONE_MENU_MAX_HEIGHT_FRACTION = 0.58f

/** Fully transparent menu scrim (ARGB): page colours never change. */
const val PHASE1602_MENU_SCRIM_ARGB = 0x00000000L

/** Approved menu width for the current layout (tablet 252, phone 224). */
fun phase1602MenuWidthDp(tablet: Boolean): Int =
    if (tablet) PHASE1602_TABLET_MENU_WIDTH_DP
    else PHASE1602_PHONE_MENU_WIDTH_DP

/**
 * Explicit known tracking parameters. Deliberately conservative:
 * generic names such as ref, source, campaign, id or token are NOT
 * listed, because real sites (including login and payment flows)
 * use them for their own routing.
 */
val TRACKING_PARAMETERS: Set<String> = setOf(
    // Google Ads / Analytics click ids
    "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "gad_source",
    "gad_medium", "gad_campaignid",
    // Meta / social click ids
    "fbclid", "igshid", "twclid", "ttclid", "li_fat_id", "scclid",
    "epik", "rdt_cid", "qclid",
    // Microsoft / Yandex / other ad networks
    "msclkid", "yclid", "ymclid", "openstat", "rb_clickid", "s_cid",
    "vero_id", "wickedid", "tblci", "oly_anon_id", "oly_enc_id",
    // Mailchimp / HubSpot / email campaign ids
    "mc_cid", "mc_eid", "_hsenc", "_hsmi", "hsctatracking",
    "mkt_tok", "elq", "elqtrackid",
    // Matomo / Piwik / generic campaign tagging (explicit names only)
    "pk_campaign", "pk_kwd", "pk_source", "pk_medium",
    "piwik_campaign", "piwik_kwd", "matomo_campaign", "matomo_kwd",
    "mtm_campaign", "mtm_kwd", "mtm_source", "mtm_medium",
    // HubSpot Ads (hsa_*) explicit names
    "hsa_acc", "hsa_cam", "hsa_grp", "hsa_ad", "hsa_src", "hsa_tgt",
    "hsa_kw", "hsa_mt", "hsa_net", "hsa_ver",
)

fun isTrackingParameter(rawName: String): Boolean {
    val name = percentDecodeName(rawName).lowercase()
    return name.startsWith("utm_") || name in TRACKING_PARAMETERS
}

private fun percentDecodeName(name: String): String {
    if ('%' !in name) return name
    val out = StringBuilder(name.length)
    var i = 0
    while (i < name.length) {
        val c = name[i]
        if (c == '%' && i + 2 < name.length) {
            val hex = name.substring(i + 1, i + 3).toIntOrNull(16)
            if (hex != null) {
                out.append(hex.toChar())
                i += 3
                continue
            }
        }
        out.append(c)
        i++
    }
    return out.toString()
}

private data class UrlParts(
    val scheme: String,
    val authority: String,
    val rest: String, // path + query + fragment, exactly as written
)

private fun splitUrl(url: String): UrlParts? {
    val schemeEnd = url.indexOf("://")
    if (schemeEnd <= 0) return null
    val scheme = url.substring(0, schemeEnd).lowercase()
    val afterScheme = url.substring(schemeEnd + 3)
    val authorityEnd = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
    return if (authorityEnd < 0) {
        UrlParts(scheme, afterScheme, "")
    } else {
        UrlParts(
            scheme,
            afterScheme.substring(0, authorityEnd),
            afterScheme.substring(authorityEnd),
        )
    }
}

/** Host and explicit port from an authority, userinfo stripped. */
private fun hostAndPort(authority: String): Pair<String, Int?>? {
    val hostPort = authority.substringAfterLast('@')
    if (hostPort.isEmpty()) return null
    if (hostPort.startsWith("[")) {
        val close = hostPort.indexOf(']')
        if (close < 0) return null
        val host = hostPort.substring(1, close).lowercase()
        val portPart = hostPort.substring(close + 1)
        val port = when {
            portPart.isEmpty() -> null
            portPart.startsWith(":") -> portPart.drop(1).toIntOrNull() ?: return null
            else -> return null
        }
        return host to port
    }
    val colon = hostPort.lastIndexOf(':')
    return if (colon >= 0) {
        val port = hostPort.substring(colon + 1).toIntOrNull() ?: return null
        hostPort.substring(0, colon).lowercase() to port
    } else {
        hostPort.lowercase() to null
    }
}

fun hostOfHttpUrl(url: String): String? {
    val parts = splitUrl(url) ?: return null
    if (parts.scheme != "http" && parts.scheme != "https") return null
    return hostAndPort(parts.authority)?.first?.takeIf { it.isNotEmpty() }
}

/**
 * Local, private-network and intranet hosts are never upgraded:
 * a router page, a NAS, or a dev server on the LAN usually has no
 * HTTPS at all, and upgrading it would only break the address the
 * user typed. Public hostnames always upgrade.
 */
fun isLocalOrPrivateHost(hostRaw: String): Boolean {
    val host = hostRaw.lowercase().trimEnd('.')
    if (host.isEmpty()) return true
    if (host == "localhost" || host.endsWith(".localhost")) return true
    if (host.endsWith(".local") || host.endsWith(".lan") ||
        host.endsWith(".home") || host.endsWith(".internal")
    ) return true
    if (':' in host) {
        // IPv6 literal: loopback, link-local and unique-local stay HTTP.
        return host == "::1" || host == "::" ||
            host.startsWith("fe8") || host.startsWith("fe9") ||
            host.startsWith("fea") || host.startsWith("feb") ||
            host.startsWith("fc") || host.startsWith("fd")
    }
    val octets = host.split('.').map { it.toIntOrNull() }
    if (octets.size == 4 && octets.all { it != null && it in 0..255 }) {
        val a = octets[0]!!; val b = octets[1]!!
        return a == 10 || a == 127 || a == 0 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 169 && b == 254) ||
            (a == 100 && b in 64..127)
    }
    // Single-label intranet name (no dot): not a public site.
    return '.' !in host
}

/**
 * Removes only known tracking parameters from an http(s) URL.
 * Everything else — parameter order, duplicates, raw encoding,
 * valueless parameters, path and fragment — is preserved exactly.
 * Non-http(s) input returns unchanged.
 */
fun stripTrackingParameters(url: String): String {
    val parts = splitUrl(url) ?: return url
    if (parts.scheme != "http" && parts.scheme != "https") return url
    val fragmentStart = parts.rest.indexOf('#')
    val beforeFragment = if (fragmentStart >= 0) {
        parts.rest.substring(0, fragmentStart)
    } else parts.rest
    val fragment = if (fragmentStart >= 0) parts.rest.substring(fragmentStart) else ""
    val queryStart = beforeFragment.indexOf('?')
    if (queryStart < 0) return url
    val path = beforeFragment.substring(0, queryStart)
    val query = beforeFragment.substring(queryStart + 1)
    if (query.isEmpty()) return url
    val kept = query.split('&').filter { segment ->
        if (segment.isEmpty()) return@filter true
        val name = segment.substringBefore('=')
        !isTrackingParameter(name)
    }
    if (kept.size == query.split('&').size) return url
    val newQuery = kept.joinToString("&")
    return buildString {
        append(parts.scheme).append("://").append(parts.authority).append(path)
        if (newQuery.isNotEmpty()) append('?').append(newQuery)
        append(fragment)
    }
}

/**
 * Upgrades one http URL to https, or returns it unchanged when the
 * host is local/private, carries a non-standard port (an explicit
 * service port is the user's own choice), or the user already chose
 * plain HTTP for this host in this session ([exemptHosts]).
 */
fun upgradeHttpToHttps(url: String, exemptHosts: Set<String> = emptySet()): String {
    val parts = splitUrl(url) ?: return url
    if (parts.scheme != "http") return url
    val (host, port) = hostAndPort(parts.authority) ?: return url
    if (host.isEmpty() || isLocalOrPrivateHost(host)) return url
    if (host in exemptHosts) return url
    if (port != null && port != 80) return url
    val authority = if (port == 80) {
        // Drop the now-wrong explicit :80, keep any userinfo.
        val userinfo = parts.authority.substringBeforeLast('@', "")
        val hostPart = parts.authority.substringAfterLast('@')
        val bareHost = hostPart.substringBeforeLast(':')
        if (userinfo.isEmpty()) bareHost else "$userinfo@$bareHost"
    } else {
        parts.authority
    }
    return "https://$authority${parts.rest}"
}

data class CleanedNavigation(
    val url: String,
    /** The cleaned plain-HTTP original when [url] was upgraded. */
    val upgradedFromHttp: String?,
    val host: String?,
)

/** Tracking removal + HTTPS upgrade for one main-frame navigation. */
fun cleanMainFrameUrl(
    url: String,
    exemptHosts: Set<String> = emptySet(),
): CleanedNavigation {
    val stripped = stripTrackingParameters(url)
    val upgraded = upgradeHttpToHttps(stripped, exemptHosts)
    return CleanedNavigation(
        url = upgraded,
        upgradedFromHttp = if (upgraded != stripped) stripped else null,
        host = hostOfHttpUrl(upgraded),
    )
}

// WebViewClient error codes (android.webkit.WebViewClient constants,
// duplicated as plain ints so this file stays Android-free):
// ERROR_CONNECT = -6, ERROR_TIMEOUT = -8. Only a site that does not
// answer on HTTPS at all earns the explicit plain-HTTP choice.
// Certificate errors never arrive here (onReceivedSslError keeps its
// no-proceed page), and host-lookup/IO errors would fail the same
// way over HTTP, so they do not earn a downgrade offer either.
val HTTPS_FALLBACK_ERROR_CODES: Set<Int> = setOf(-6, -8)

fun shouldOfferHttpFallback(errorCode: Int, wasUpgraded: Boolean): Boolean =
    wasUpgraded && errorCode in HTTPS_FALLBACK_ERROR_CODES

// ------------------------------------------------------------------
// External apps: a page link must never launch another app silently.
// ------------------------------------------------------------------

enum class ExternalDestination {
    INTERNAL, PHONE, EMAIL, SMS, MAPS, STORE, APP, BLOCKED,
}

fun classifyExternalScheme(schemeRaw: String?): ExternalDestination =
    when (schemeRaw?.lowercase()) {
        "http", "https", "about", "data", "blob" ->
            ExternalDestination.INTERNAL
        "tel" -> ExternalDestination.PHONE
        "mailto" -> ExternalDestination.EMAIL
        "sms", "smsto" -> ExternalDestination.SMS
        "geo" -> ExternalDestination.MAPS
        "market" -> ExternalDestination.STORE
        // Never handed to another app from a web page.
        "file", "content", "javascript", "vbscript", "view-source",
        "android-app" -> ExternalDestination.BLOCKED
        null, "" -> ExternalDestination.BLOCKED
        else -> ExternalDestination.APP
    }

/** Package named by an intent:// URI (…;package=com.example;end). */
fun intentPackageFromUri(url: String): String? {
    val marker = ";package="
    val start = url.indexOf(marker)
    if (start < 0) return null
    val rest = url.substring(start + marker.length)
    val pkg = rest.substringBefore(';').substringBefore('#').trim()
    return pkg.takeIf {
        it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c == '.' || c == '_' }
    }
}

/** Human destination line for the confirmation dialog. */
fun externalDestinationText(
    destination: ExternalDestination,
    scheme: String,
    appLabel: String?,
    packageName: String?,
    arabic: Boolean,
): String {
    val kind = when (destination) {
        ExternalDestination.PHONE -> if (arabic) "تطبيق الاتصال" else "the phone app"
        ExternalDestination.EMAIL -> if (arabic) "تطبيق البريد" else "the email app"
        ExternalDestination.SMS -> if (arabic) "تطبيق الرسائل" else "the messages app"
        ExternalDestination.MAPS -> if (arabic) "تطبيق الخرائط" else "the maps app"
        ExternalDestination.STORE -> if (arabic) "متجر التطبيقات" else "the app store"
        else -> if (arabic) "تطبيق خارجي" else "an external app"
    }
    val named = appLabel?.takeIf { it.isNotBlank() }
        ?: packageName?.takeIf { it.isNotBlank() }
    return when {
        named != null && arabic -> "$kind: $named"
        named != null -> "$kind: $named"
        arabic -> "$kind (رابط $scheme:)"
        else -> "$kind ($scheme: link)"
    }
}

// ------------------------------------------------------------------
// Clearing one site's data (shield). WebView limits, stated plainly
// in the UI: WebStorage.deleteOrigin clears that exact origin's
// local/session storage and databases; cookies can only be expired
// by name for the host and its parent domains at Path=/, because
// CookieManager exposes no per-site listing with paths. Cookies set
// under other paths, and subdomains' own storage, may remain. No
// other site is touched either way.
// ------------------------------------------------------------------

/** Origins whose WebStorage is deleted for [host] (both schemes). */
fun siteDataOrigins(hostRaw: String): List<String> {
    val host = hostRaw.lowercase().trim().trimEnd('.')
    if (host.isEmpty() || ' ' in host || '/' in host) return emptyList()
    val displayHost = if (':' in host && !host.startsWith("[")) "[$host]" else host
    return listOf(
        "https://$displayHost",
        "http://$displayHost",
        "https://$displayHost:443",
        "http://$displayHost:80",
    )
}

private val KNOWN_SECOND_LEVEL_SUFFIXES = setOf(
    "co.uk", "org.uk", "ac.uk", "com.eg", "net.eg", "org.eg",
    "com.sa", "com.au", "co.jp", "com.br", "com.tr", "co.in",
)

/**
 * The host itself plus its parent domains, stopping at the
 * registrable domain (never a bare public suffix such as co.uk).
 */
fun parentDomains(hostRaw: String): List<String> {
    val host = hostRaw.lowercase().trim().trimEnd('.')
    if (host.isEmpty() || ':' in host) return listOf(host).filter { it.isNotEmpty() }
    val labels = host.split('.').filter { it.isNotEmpty() }
    if (labels.size <= 2) return listOf(host)
    val minLabels = if (labels.takeLast(2).joinToString(".") in
        KNOWN_SECOND_LEVEL_SUFFIXES
    ) 3 else 2
    return (0..labels.size - minLabels).map { drop ->
        labels.drop(drop).joinToString(".")
    }
}

/** Cookie names visible in a CookieManager header for one URL. */
fun cookieNamesFromHeader(header: String?): List<String> =
    header.orEmpty().split(';').mapNotNull { part ->
        val name = part.substringBefore('=').trim()
        name.takeIf {
            it.isNotEmpty() && it.all { c ->
                c.isLetterOrDigit() || c in "!#$%&'*+-.^_`|~"
            }
        }
    }.distinct()

/**
 * Expiry Set-Cookie values that delete [name] as host-only and for
 * each parent domain, at Path=/ (the only path CookieManager lets
 * us address without knowing the cookie's original path).
 */
fun cookieExpiryHeaders(name: String, host: String): List<String> {
    val base = "$name=; Max-Age=0; " +
        "Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"
    return listOf(base) + parentDomains(host).map { "$base; Domain=$it" }
}

// ------------------------------------------------------------------
// Hardware keyboard (tablet): plain key codes, no Android types.
// Android KeyEvent codes: T=48, W=51, L=40, R=46, TAB=61,
// DPAD_LEFT=21, DPAD_RIGHT=22, PAGE_UP=92, PAGE_DOWN=93.
// ------------------------------------------------------------------

enum class BrowserShortcut {
    NEW_TAB, CLOSE_TAB, FOCUS_ADDRESS, RELOAD,
    NEXT_TAB, PREVIOUS_TAB, BACK, FORWARD,
}

fun shortcutFor(
    keyCode: Int,
    ctrl: Boolean,
    alt: Boolean,
    shift: Boolean,
): BrowserShortcut? = when {
    ctrl && keyCode == 48 -> BrowserShortcut.NEW_TAB
    ctrl && keyCode == 51 -> BrowserShortcut.CLOSE_TAB
    ctrl && keyCode == 40 -> BrowserShortcut.FOCUS_ADDRESS
    ctrl && keyCode == 46 -> BrowserShortcut.RELOAD
    ctrl && keyCode == 61 && shift -> BrowserShortcut.PREVIOUS_TAB
    ctrl && keyCode == 61 -> BrowserShortcut.NEXT_TAB
    ctrl && keyCode == 93 -> BrowserShortcut.NEXT_TAB
    ctrl && keyCode == 92 -> BrowserShortcut.PREVIOUS_TAB
    alt && keyCode == 21 -> BrowserShortcut.BACK
    alt && keyCode == 22 -> BrowserShortcut.FORWARD
    else -> null
}

/** Next tab id in strip order for Ctrl+Tab, wrapping at the ends. */
fun adjacentTabId(tabIds: List<Int>, activeId: Int, forward: Boolean): Int? {
    if (tabIds.size < 2) return null
    val index = tabIds.indexOf(activeId)
    if (index < 0) return null
    val next = if (forward) {
        (index + 1) % tabIds.size
    } else {
        (index - 1 + tabIds.size) % tabIds.size
    }
    return tabIds[next]
}
