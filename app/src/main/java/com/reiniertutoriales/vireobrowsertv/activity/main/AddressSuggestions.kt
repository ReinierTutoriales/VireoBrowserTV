package com.reiniertutoriales.vireobrowsertv.activity.main

import com.reiniertutoriales.vireobrowsertv.activity.history.HistoryPages
import com.reiniertutoriales.vireobrowsertv.model.HistoryItem
import com.reiniertutoriales.vireobrowsertv.singleton.AppDatabase
import java.util.Locale

/** One address-bar suggestion. */
data class AddressSuggestion(val title: String, val url: String)

/**
 * Local suggestions for the address being typed, from the history, at most [MAX]. Nothing leaves
 * the device. Addresses whose host starts with the text rank first, then titles that start with
 * it, then any other match, newest visit first within each.
 */
object AddressSuggestions {
    const val MAX = 6

    fun rank(typed: String, history: List<HistoryItem>): List<AddressSuggestion> {
        val query = typed.trim().lowercase(Locale.ROOT)
        if (query.isEmpty()) return emptyList()
        return history.asSequence().filter { it.url.isNotBlank() }
            .map { AddressSuggestion(it.title.ifBlank { it.url }, it.url) }
            .map { it to strength(query, it.title, it.url) }
            .filter { (_, strength) -> strength < NO_MATCH }
            .sortedBy { (_, strength) -> strength } // Stable: the history's order decides ties.
            .map { (suggestion, _) -> suggestion }
            .distinctBy { key(it.url) }
            .take(MAX).toList()
    }

    /** Reads candidates from the database; history is not consulted in incognito mode. */
    suspend fun load(typed: String, incognito: Boolean): List<AddressSuggestion> {
        val query = typed.trim()
        if (query.isEmpty() || incognito) return emptyList()
        return rank(query, AppDatabase.db.visitDao().search(HistoryPages.likePattern(query)))
    }

    private const val NO_MATCH = 3

    private fun strength(query: String, title: String, url: String): Int {
        val host = hostOf(url)
        return when {
            host.startsWith(query) -> 0
            title.lowercase(Locale.ROOT).startsWith(query) -> 1
            url.lowercase(Locale.ROOT).contains(query) ||
                title.lowercase(Locale.ROOT).contains(query) -> 2
            else -> NO_MATCH
        }
    }

    /** "https://www.example.com/a" → "example.com/a": what a user types first. */
    private fun hostOf(url: String): String =
        url.lowercase(Locale.ROOT).substringAfter("://").removePrefix("www.")

    /** One suggestion per address, ignoring the scheme, "www." and a trailing slash. */
    private fun key(url: String): String = hostOf(url).trimEnd('/')
}
