package com.reiniertutoriales.vireobrowsertv.activity.main

import com.reiniertutoriales.vireobrowsertv.model.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressSuggestionsTest {
    private fun visit(title: String, url: String) = HistoryItem().apply { this.title = title; this.url = url }

    @Test fun nothingTypedSuggestsNothing() {
        assertTrue(AddressSuggestions.rank("  ", listOf(visit("Ejemplo", "https://example.test"))).isEmpty())
    }

    @Test fun hostPrefixBeatsTitlePrefixAndThatBeatsOtherMatches() {
        val result = AddressSuggestions.rank("you", listOf(
            visit("Noticias para ti", "https://news.test/for-you"), visit("Your garden", "https://garden.test"),
            visit("Música", "https://www.youtube.com/music")))
        assertEquals(listOf("https://www.youtube.com/music", "https://garden.test", "https://news.test/for-you"),
            result.map { it.url })
    }

    @Test fun oneSuggestionPerAddressIgnoringSchemeWwwAndTrailingSlash() {
        val result = AddressSuggestions.rank("example", listOf(visit("Ejemplo", "https://www.example.test/"),
            visit("Ejemplo", "http://example.test"), visit("Otra", "https://example.test/otra")))
        assertEquals(listOf("https://www.example.test/", "https://example.test/otra"), result.map { it.url })
    }

    @Test fun aBlankTitleShowsTheAddressAndNonMatchesAreLeftOut() {
        val result = AddressSuggestions.rank("tv", listOf(visit(" ", "https://tv.test"), visit("Radio", "https://radio.test"), visit("tv", "")))
        assertEquals(listOf(AddressSuggestion("https://tv.test", "https://tv.test")), result)
    }

    @Test fun atMostSixSuggestions() {
        val history = (1..20).map { visit("Página $it", "https://site$it.test") }
        assertEquals(AddressSuggestions.MAX, AddressSuggestions.rank("site", history).size)
    }

    @Test fun strongestMatchesAtTheEndOfALargeHistoryStillWin() {
        val weaker = (1..10_000).map { visit("A page about TV $it", "https://site$it.test") }
        val strongest = (1..6).map { visit("Channel $it", "https://tv$it.test") }
        assertEquals(strongest.map { it.url }, AddressSuggestions.rank("tv", weaker + strongest).map { it.url })
    }

    @Test fun deduplicationKeepsTheHigherPriorityTitleAndStableOrder() {
        val result = AddressSuggestions.rank("tv", listOf(
            visit("A page about tv", "https://example.test"), visit("TV preferred", "http://www.example.test/"),
            visit("TV second", "https://second.test"), visit("TV duplicate", "https://example.test/"),
            visit("TV third", "https://third.test")))
        assertEquals(listOf("TV preferred", "TV second", "TV third"), result.map { it.title })
    }
}
