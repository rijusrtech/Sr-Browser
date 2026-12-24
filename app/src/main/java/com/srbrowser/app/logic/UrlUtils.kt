package com.srbrowser.app.logic

import java.net.URLEncoder

object UrlUtils {
    const val GOOGLE = "https://www.google.com/search?q=%s"
    private val scheme = Regex("^(https?|file|about|moz-extension|data):", RegexOption.IGNORE_CASE)
    private val host = Regex(
        "^(localhost|(\\d{1,3}\\.){3}\\d{1,3}|([\\p{L}\\p{M}\\p{N}-]+\\.)+[\\p{L}\\p{M}]{2,})(:\\d{1,5})?([/?#].*)?$"
    )

    /** Turns address bar text into a URL: either the address itself or a search. */
    fun resolve(input: String, searchTemplate: String = GOOGLE): String {
        val text = input.trim()
        if (text.isEmpty()) return ""
        val hasSpace = text.any { it.isWhitespace() }
        // javascript: is never run from the address bar; it becomes a search.
        if (!hasSpace && scheme.containsMatchIn(text)) return text
        if (!hasSpace && host.matches(text)) return "https://$text"
        return searchTemplate.replace("%s", URLEncoder.encode(text, "UTF-8"))
    }

    fun hostOf(url: String): String =
        url.substringAfter("://", "").substringBefore('/').substringBefore('?')
            .substringBefore('#').substringAfterLast('@').substringBefore(':').lowercase()
}
