package com.reiniertutoriales.vireobrowsertv.adblock

import org.junit.Assert.*
import org.junit.Test

class FilterListPreprocessorTest {
    @Test fun uBlockDirectivesKeepOnlyBranchesForAnAndroidChromiumBrowser() {
        val text = """
            a
            !#if env_firefox
            firefox-only
            !#else
            not-firefox
            !#endif
            !#if env_mobile && !cap_html_filtering
            mobile
            !#if ext_ubol
            lite
            !#endif
            !#include filters-mobile.txt
            !#endif
            !#if (env_safari || env_chromium)
            chromium
            !#endif
            !#include ../escape.txt
            !#include https://evil.example/list.txt
            z
        """.trimIndent()
        val kept = FilterListPreprocessor.applyDirectives(text).lines().filter { it.isNotEmpty() }
        assertEquals(listOf("a", "not-firefox", "mobile", "!#include filters-mobile.txt", "chromium",
            "!#include ../escape.txt", "!#include https://evil.example/list.txt", "z"), kept)
        assertEquals(listOf("filters-mobile.txt"), FilterListPreprocessor.includes(kept.joinToString("\n")))
    }

    @Test fun listsWithoutHidingKeepTheTitleRequestsScriptletsAndExceptions() {
        val kept = listOf("![Adblock Plus 2.0]", "! Title: Example", "||ads.test^${'$'}script", "a.test##+js(set, x, 1)",
            "a.test#@#.ad", "a.test#@#+js(set, x, 1)", "||b.test/#frag", "@@||c.test^")
        val dropped = listOf("##.banner", "a.test##.ad:has(> b)", "a.test#?#.ad:contains(x)", "a.test#${'$'}#.ad { top: 0 }",
            "! comment inside the list", "")
        val text = (kept.take(3) + dropped + kept.drop(3)).joinToString("\n")
        assertEquals(kept, FilterListPreprocessor.withoutHidingRules(text).trimEnd().lines())
    }
}
