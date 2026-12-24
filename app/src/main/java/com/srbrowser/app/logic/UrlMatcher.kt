package com.srbrowser.app.logic

/** @match / @include / @exclude matching. Only http and https pages are ever matched. */
object UrlMatcher {
    fun matches(url: String, patterns: List<String>): Boolean = patterns.any { one(url, it.trim()) }

    private fun glob(g: String) =
        g.split("*").joinToString(".*") { if (it.isEmpty()) "" else Regex.escape(it) }

    private fun one(url: String, p: String): Boolean {
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        if (p.isEmpty()) return false
        if (p == "*" || p == "<all_urls>") return true
        if (p.length > 2 && p.startsWith("/") && p.endsWith("/")) {
            return runCatching { Regex(p.substring(1, p.length - 1)).containsMatchIn(url) }.getOrDefault(false)
        }
        val m = Regex("^(\\*|https?)://([^/]+)(/.*)$").find(p)
            ?: return Regex("^${glob(p)}$").matches(url)
        val (scheme, hostPattern, path) = m.destructured
        if (scheme != "*" && !lower.startsWith("$scheme://")) return false
        val host = UrlUtils.hostOf(url)
        val h = hostPattern.lowercase()
        val hostOk = when {
            h == "*" -> true
            h.startsWith("*.") -> host == h.drop(2) || host.endsWith(h.drop(1))
            else -> host == h
        }
        if (!hostOk) return false
        val rest = url.substringAfter("://")
        val slash = rest.indexOf('/')
        val actual = if (slash < 0) "/" else rest.substring(slash).substringBefore('#')
        return Regex("^${glob(path)}$").matches(actual)
    }
}
