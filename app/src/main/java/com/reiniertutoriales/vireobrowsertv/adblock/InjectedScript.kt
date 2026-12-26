package com.reiniertutoriales.vireobrowsertv.adblock

import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/** Prepares the scripts that pages receive: smaller, and without a text that identifies the browser. */
internal object InjectedScript {
    // Handles the scripts share through `window`. A page can list them even when not enumerable.
    private val HANDLES = Regex("\\b(?:__vireo\\w+|[vV]ireoBrowserTV\\w+|VIREOBROWSERTV_\\w+|VireoDownload)\\b")
    private val names = ConcurrentHashMap<String, String>()
    private val random = SecureRandom()

    /** Name of [handle] during this process: random, so no site can look for a fixed one. */
    fun nameOf(handle: String): String = names.getOrPut(handle) {
        String(CharArray(12) { 'a' + random.nextInt(26) })
    }

    /**
     * Drops indentation and whole-line comments (about a quarter of the text) and renames the
     * handles. Safe for these assets: they contain no multi-line strings or template literals, and
     * line breaks are kept.
     */
    fun prepare(script: String): String = script.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("//") }
        .joinToString("\n")
        .let { text -> HANDLES.replace(text) { nameOf(it.value) } }
}
