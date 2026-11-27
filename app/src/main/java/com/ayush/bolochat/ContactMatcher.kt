package com.ayush.bolochat

import java.util.Locale

/** Exact, case-insensitive chat-title allow-list. Unknown titles fail closed. */
object ContactMatcher {
    fun normalize(value: String): String =
        value.lowercase(Locale.ROOT).replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ").trim()

    fun parseAllowedNames(raw: String): Set<String> =
        raw.split(',', '\n', ';').map(::normalize).filter { it.isNotBlank() }.toSet()

    fun isAllowed(filterEnabled: Boolean, chatTitle: String?, rawAllowedNames: String): Boolean {
        if (!filterEnabled) return true
        if (chatTitle.isNullOrBlank()) return false
        return normalize(chatTitle) in parseAllowedNames(rawAllowedNames)
    }
}
