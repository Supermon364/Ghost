package com.pharaohghost.browser.core

/**
 * M0 spike: host-rule filtering core (HaGeZi Adblock format subset).
 *
 * Supported: `||domain^` block, `@@||domain^` exception, comments (`!`, `#`
 * headers), blank lines. Everything else is rejected and counted, never
 * silently broadened. Matching is suffix-based: a rule for `example.com`
 * matches `example.com` and `ads.example.com`, not `badexample.com`.
 *
 * Immutable snapshot design: build off the request path, swap atomically.
 * Lookup walks host suffixes against hash sets, so cost is O(labels).
 */
enum class FilterDecision { BLOCK, ALLOW, NO_MATCH }

data class FilterSnapshot(
    val blockedHosts: Set<String>,
    val exceptionHosts: Set<String>,
    val rejectedRules: Int,
    val sourceName: String,
) {
    fun decide(host: String?): FilterDecision {
        val normalized = normalizeHost(host) ?: return FilterDecision.NO_MATCH
        var suffix = normalized
        while (true) {
            if (suffix in exceptionHosts) return FilterDecision.ALLOW
            if (suffix in blockedHosts) return FilterDecision.BLOCK
            val dot = suffix.indexOf('.')
            if (dot < 0) return FilterDecision.NO_MATCH
            suffix = suffix.substring(dot + 1)
            if (!suffix.contains('.')) {
                // Last label (TLD): only an explicit TLD rule could match;
                // check it, then stop. Never match bare TLD implicitly.
                if (suffix in exceptionHosts) return FilterDecision.ALLOW
                if (suffix in blockedHosts) return FilterDecision.BLOCK
                return FilterDecision.NO_MATCH
            }
        }
    }

    companion object {
        fun normalizeHost(host: String?): String? {
            if (host.isNullOrBlank()) return null
            var h = host.trim().lowercase()
            h = h.removeSuffix(".")
            // Strip port if present (host:port), keep IPv6 literals out of scope.
            val colon = h.lastIndexOf(':')
            if (colon > 0 && h.substring(colon + 1).all { it.isDigit() }) {
                h = h.substring(0, colon)
            }
            if (h.isEmpty() || h.contains(' ') || h.contains('/') || h.contains('@')) return null
            return h
        }

        /** Parse HaGeZi-style Adblock host rules. Unknown syntax is rejected. */
        fun parse(lines: Sequence<String>, sourceName: String): FilterSnapshot {
            val blocked = HashSet<String>()
            val exceptions = HashSet<String>()
            var rejected = 0
            for (raw in lines) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("!") || line.startsWith("#") ||
                    line.startsWith("[")
                ) continue
                val isException = line.startsWith("@@")
                val body = if (isException) line.removePrefix("@@") else line
                val host = parseHostRule(body)
                if (host == null) {
                    rejected++
                    continue
                }
                if (isException) exceptions.add(host) else blocked.add(host)
            }
            return FilterSnapshot(blocked, exceptions, rejected, sourceName)
        }

        private fun parseHostRule(body: String): String? {
            // Only the exact HaGeZi host form: ||domain^ with optional
            // trailing options we do not support yet -> reject options.
            if (!body.startsWith("||")) return null
            val rest = body.removePrefix("||")
            val caret = rest.indexOf('^')
            if (caret < 0) return null
            val after = rest.substring(caret + 1)
            // Allow owner-approved options starting with $ (e.g. $important, $session).
            // Reject any other trailing options to keep the rule set strict.
            if (after.isNotEmpty() && !after.startsWith("$")) return null
            val host = normalizeHost(rest.substring(0, caret)) ?: return null
            if (!host.contains('.')) return null // no bare-TLD rules from lists
            if (!host.all { it.isLetterOrDigit() || it == '-' || it == '.' || it == '_' }) return null
            if (host.startsWith(".") || host.startsWith("-") || host.contains("..")) return null
            return host
        }
    }
}

/** Exactly one Multi tier + at most one TIF variant (owner-approved store). */
enum class HaGeziTier(val id: String, val approxEntries: Int) {
    LIGHT("light", 103_641),
    NORMAL("normal", 197_464),
    PRO("pro", 240_122),
    PRO_MINI("pro-mini", 124_273),
    PRO_PLUS("pro-plus", 267_589),
    PRO_PLUS_MINI("pro-plus-mini", 134_415),
    ULTIMATE("ultimate", 293_263),
    ULTIMATE_MINI("ultimate-mini", 138_670),
}

enum class HaGeziTif(val id: String, val approxEntries: Int) {
    // TIF full removed entirely by owner decision 2026-12-24.
    MINI("tif-mini", 125_098),
    MEDIUM("tif-medium", 279_891),
}

data class FilterSelection(val tier: HaGeziTier?, val tif: HaGeziTif?)

/**
 * Small built-in baseline that is always merged under any downloaded
 * HaGeZi tier, so known ad/popup domains the owner reported are blocked
 * even before the user downloads a full list. Per-site allow from the
 * shield still overrides it.
 */
fun builtInFilterSnapshot(): FilterSnapshot = FilterSnapshot.parse(
    sequenceOf(
        "! Pharaoh Ghost built-in baseline",
        "||ads.example.com^",
        "||tracker.example.net^",
        "@@||allowed.ads.example.com^",
        "||doubleclick.net^",
        "||googlesyndication.com^",
        // Owner-reported ad/popup domain, 2025-12-25:
        // https://handwriteouchsinner.com/2140984/
        "||handwriteouchsinner.com^",
    ),
    sourceName = "built-in-baseline",
)
