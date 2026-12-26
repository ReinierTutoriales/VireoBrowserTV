package com.reiniertutoriales.vireobrowsertv.adblock

/**
 * Filter list text handling that adblock-rust leaves to the embedder.
 *
 * - uBlock Origin preprocessor directives (`!#if env_…`, `!#else`, `!#endif`): adblock-rust treats
 *   them as comments and would apply rules meant for Firefox/Safari or for capabilities the
 *   WebView does not have. [applyDirectives] keeps the branches that apply to this browser.
 * - `!#include file.txt`: sub-lists of the uBlock filters, fetched by the downloader.
 */
object FilterListPreprocessor {
    /** Environment of an Android WebView browser for uBO `!#if` expressions. */
    private val environment = mapOf(
        "env_chromium" to true,
        "env_mobile" to true,
        "cap_user_stylesheet" to true,
        "env_firefox" to false,
        "env_safari" to false,
        "env_edge" to false,
        "env_mv3" to false,
        "ext_ubol" to false,
        "ext_devbuild" to false,
        "cap_html_filtering" to false,
        "cap_ipaddress" to false,
        "false" to false,
        "true" to true
    )

    /** Drops the lines of `!#if` branches that do not apply. Unbalanced directives are tolerated. */
    fun applyDirectives(text: String): String {
        if (!text.contains("!#if")) return text
        val out = StringBuilder(text.length)
        // Each entry: is this branch active (all enclosing branches included)?
        val stack = ArrayDeque<Boolean>()
        forEachLine(text) { line ->
            when {
                line.startsWith("!#if ") -> {
                    val parent = stack.lastOrNull() ?: true
                    stack.addLast(parent && evaluate(line.substring(5).trim()))
                }
                line.startsWith("!#else") -> if (stack.isNotEmpty()) {
                    val current = stack.removeLast()
                    val parent = stack.lastOrNull() ?: true
                    stack.addLast(parent && !current)
                }
                line.startsWith("!#endif") -> stack.removeLastOrNull()
                stack.lastOrNull() != false -> out.append(line).append('\n')
            }
        }
        return out.toString()
    }

    /**
     * Drops element hiding rules (`##selector`, `#?#`, `#$#`) and the comments after the header.
     * Request rules, scriptlets and `#@#` exceptions stay. Hiding rules take more than half of a
     * large list's memory and only close gaps where an advertisement was already blocked or is part
     * of the page itself.
     */
    fun withoutHidingRules(text: String): String {
        val out = StringBuilder(text.length / 2)
        var header = true
        forEachLine(text) { line ->
            val comment = line.startsWith("!")
            if (!comment && line.isNotEmpty()) header = false
            if (line.isNotEmpty() && (if (comment) header else !isHidingRule(line))) out.append(line).append('\n')
        }
        return out.toString()
    }

    private fun isHidingRule(line: String): Boolean {
        val start = line.indexOf('#')
        if (start < 0) return false
        var end = start + 1
        while (end < line.length && (line[end] == '?' || line[end] == '$' || line[end] == '%')) end++
        return end < line.length && line[end] == '#' && !line.startsWith("+js(", end + 1)
    }

    /** Relative file names of `!#include` directives that survive [applyDirectives]. */
    fun includes(text: String): List<String> {
        val result = ArrayList<String>()
        forEachLine(text) { line ->
            if (line.startsWith("!#include ")) {
                val name = line.substring(10).trim()
                // Same-directory sub-lists only: never follow absolute or parent paths.
                if (name.isNotEmpty() && !name.contains("://") && !name.startsWith("/") && !name.contains(".."))
                    result.add(name)
            }
        }
        return result
    }

    private val TOKEN_REGEX = Regex("""\(|\)|!|&&|\|\||[A-Za-z0-9_]+""")

    /** `!`, `&&`, `||` and parentheses over [environment] tokens; unknown tokens are false. */
    internal fun evaluate(expression: String): Boolean {
        val tokens = TOKEN_REGEX.findAll(expression).map { it.value }.toList()
        var index = 0
        fun or(): Boolean {
            fun and(): Boolean {
                fun unary(): Boolean {
                    val token = tokens.getOrNull(index++) ?: return false
                    return when (token) {
                        "!" -> !unary()
                        "(" -> or().also { if (tokens.getOrNull(index) == ")") index++ }
                        else -> environment[token] ?: false
                    }
                }
                var value = unary()
                while (tokens.getOrNull(index) == "&&") { index++; value = unary() && value }
                return value
            }
            var value = and()
            while (tokens.getOrNull(index) == "||") { index++; value = and() || value }
            return value
        }
        return or()
    }

    private inline fun forEachLine(text: String, action: (String) -> Unit) {
        var start = 0
        val length = text.length
        while (start < length) {
            var end = text.indexOf('\n', start)
            if (end < 0) end = length
            action(text.substring(start, end).trim())
            start = end + 1
        }
    }
}
