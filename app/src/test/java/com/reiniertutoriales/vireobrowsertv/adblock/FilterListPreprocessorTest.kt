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
}
