package com.pharaohghost.browser.core

/**
 * Integration helpers for the original AdGuard Popup Blocker userscript
 * (bundled unmodified in assets/adguard/, LGPL-3.0).
 *
 * A userscript manager normally honours the script's @exclude list and
 * provides GM_* APIs. WebView provides neither, so the injection wrapper
 * built here adds: a GM storage shim backed by the site's localStorage,
 * GM_getResourceURL returning empty (no CDN font fetch), unsafeWindow,
 * and a guard that skips the script on its own @exclude sites.
 */
data class PopupExcludePattern(val hostPattern: String, val pathPrefix: String)

fun parsePopupExcludePatterns(script: String): List<PopupExcludePattern> {
    val result = mutableListOf<PopupExcludePattern>()
    for (line in script.lineSequence()) {
        val trimmed = line.trim()
        if (!trimmed.startsWith("// @exclude ")) continue
        val pattern = trimmed.removePrefix("// @exclude ").trim()
        val withoutScheme = pattern.substringAfter("://", pattern)
        val slash = withoutScheme.indexOf('/')
        val host = if (slash >= 0) withoutScheme.substring(0, slash) else withoutScheme
        var path = if (slash >= 0) withoutScheme.substring(slash) else "/*"
        path = path.removeSuffix("*")
        if (host.isNotEmpty()) result.add(PopupExcludePattern(host.lowercase(), path))
    }
    return result
}

fun popupExcludeMatches(
    pattern: PopupExcludePattern,
    host: String?,
    path: String?,
): Boolean {
    val normalizedHost = host?.lowercase() ?: return false
    val hostMatches = if (pattern.hostPattern.startsWith("*.")) {
        val base = pattern.hostPattern.removePrefix("*.")
        normalizedHost == base || normalizedHost.endsWith(".$base")
    } else {
        normalizedHost == pattern.hostPattern
    }
    if (!hostMatches) return false
    val normalizedPath = path?.takeIf { it.isNotEmpty() } ?: "/"
    return pattern.pathPrefix.isEmpty() || pattern.pathPrefix == "/" ||
        normalizedPath.startsWith(pattern.pathPrefix)
}

fun isPopupBlockerExcluded(
    host: String?,
    path: String?,
    patterns: List<PopupExcludePattern>,
): Boolean = patterns.any { popupExcludeMatches(it, host, path) }

/** Wrap the unmodified script with the compatibility shim + exclude guard. */
fun buildPopupBlockerInjection(script: String): String {
    val patterns = parsePopupExcludePatterns(script)
    val patternsJson = patterns.joinToString(",", "[", "]") { pattern ->
        "[\"${pattern.hostPattern}\",\"${pattern.pathPrefix}\"]"
    }
    return """
(function () {
  var __pgExcludes = $patternsJson;
  var __pgHost = location.hostname.toLowerCase();
  var __pgPath = location.pathname || "/";
  for (var i = 0; i < __pgExcludes.length; i++) {
    var __pgPattern = __pgExcludes[i][0];
    var __pgPrefix = __pgExcludes[i][1];
    var __pgHostOk = __pgPattern.indexOf("*.") === 0
      ? (__pgHost === __pgPattern.slice(2) ||
         __pgHost.slice(-(__pgPattern.length - 1)) === __pgPattern.slice(1))
      : __pgHost === __pgPattern;
    if (__pgHostOk && (__pgPrefix === "" || __pgPrefix === "/" ||
        __pgPath.indexOf(__pgPrefix) === 0)) {
      return;
    }
  }
  var GM_getValue = function (key) {
    try {
      var value = localStorage.getItem("__pg_adguard_popup_" + key);
      return value === null ? undefined : value;
    } catch (e) { return undefined; }
  };
  var GM_setValue = function (key, value) {
    try { localStorage.setItem("__pg_adguard_popup_" + key, String(value)); }
    catch (e) {}
  };
  var GM_getResourceURL = function () { return ""; };
  var unsafeWindow = window;
$script
})();
""".trimIndent()
}
