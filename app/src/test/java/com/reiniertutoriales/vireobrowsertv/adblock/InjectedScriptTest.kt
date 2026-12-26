package com.reiniertutoriales.vireobrowsertv.adblock

import org.junit.Assert.*
import org.junit.Test

class InjectedScriptTest {
    @Test fun scriptsShareRandomHandlesInsteadOfNamesAPageCouldLookFor() {
        val defined = InjectedScript.prepare("// comment\n    expose('vireoBrowserTVPlay', f);")
        val called = InjectedScript.prepare("vireoBrowserTVPlay()")
        val name = InjectedScript.nameOf("vireoBrowserTVPlay")
        assertEquals("expose('$name', f);", defined)
        assertEquals("$name()", called)
        assertTrue(name.matches(Regex("[a-z]{12}")))
        assertNotEquals(name, InjectedScript.nameOf("vireoBrowserTVPause"))
        assertEquals("window.${InjectedScript.nameOf("__vireoPageFilters")};", InjectedScript.prepare("window.__vireoPageFilters;"))
        assertEquals("The native engine's marker and the policy placeholder are not handles",
            "/@VIREO@/ __VIREO_MEDIA_POLICY__", InjectedScript.prepare("/@VIREO@/ __VIREO_MEDIA_POLICY__"))
    }
}
