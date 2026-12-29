package com.reiniertutoriales.vireobrowsertv.adblock

import java.util.Locale

object AdblockFilterListValidator {
    private const val MIN_DEFAULT_FILTER_LINES = 100
    private const val MIN_CUSTOM_FILTER_LINES = 1

    fun isValid(content: String, requiresAdblockHeader: Boolean): Boolean {
        val normalizedContent = content.removePrefix("\uFEFF")
        val trimmedStart = normalizedContent.trimStart()
        if (looksLikeHtml(trimmedStart)) return false
        val firstRule = normalizedContent.lineSequence().map { it.trim() }.firstOrNull {
            it.isNotEmpty() && !it.startsWith("!") && !it.startsWith("[Adblock Plus")
        } ?: return false
        // An error document may have leading comments, and parse() can accept zero blocking rules.
        if (firstRule.startsWith("<")) return false
        val lineCount = normalizedContent.lineSequence().take(MIN_DEFAULT_FILTER_LINES).count()
        if (requiresAdblockHeader) {
            val firstNonBlankLine = normalizedContent.lineSequence().firstOrNull { it.isNotBlank() } ?: return false
            return firstNonBlankLine.startsWith("[Adblock Plus") && lineCount >= MIN_DEFAULT_FILTER_LINES
        }
        return normalizedContent.isNotBlank() && lineCount >= MIN_CUSTOM_FILTER_LINES
    }

    /**
     * A titled list without rules yet: uBlock Origin publishes next year's sub-list (`filters-2027.txt`)
     * before it has any. Rejecting it would keep the whole list that includes it from updating.
     */
    fun isPlaceholder(content: String): Boolean {
        val lines = content.removePrefix("\uFEFF").lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
        return lines.firstOrNull()?.startsWith("! Title:") == true && lines.all { it.startsWith("!") }
    }

    private fun looksLikeHtml(trimmedStart: String): Boolean {
        val lowerStart = trimmedStart.take(32).lowercase(Locale.US)
        return lowerStart.startsWith("<!doctype html") || lowerStart.startsWith("<html")
    }
}
