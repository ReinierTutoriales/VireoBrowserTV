package com.reiniertutoriales.vireobrowsertv.utils

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class AppLanguagesTest {
    @Test fun everyBundledTranslationCanBeChosenAndNothingElse() {
        // values-iw is the resource name of Hebrew; values-zh serves simplified Chinese.
        val folders = File("src/main/res").list()!!.filter { it.matches(Regex("values-[a-z]{2}(-r[A-Z]{2})?")) }
        val fromFolders = folders.map {
            when (val q = it.removePrefix("values-")) {
                "iw" -> "he"
                "zh" -> "zh-CN"
                else -> q.replace("-r", "-")
            }
        }.toSet() + "en"
        assertEquals(fromFolders, AppLanguages.TAGS.toSet())
        assertEquals("No duplicates", AppLanguages.TAGS.size, AppLanguages.TAGS.toSet().size)
    }

    @Test fun languagesAreListedInTheirOwnNamesAfterTheSystemChoice() {
        val names = AppLanguages.names("System")
        assertEquals("System", names[0])
        assertEquals(AppLanguages.TAGS.size + 1, names.size)
        assertEquals(Locale.forLanguageTag("de").getDisplayName(Locale.GERMAN).replaceFirstChar { it.titlecase(Locale.GERMAN) },
            names[AppLanguages.TAGS.indexOf("de") + 1])
        assertTrue(names.drop(1).none { it.isBlank() })
    }

    @Test fun withNothingChosenTheSystemLanguageApplies() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        assertEquals(0, AppLanguages.chosen(app))
        assertTrue("With nothing chosen the system language stays", AppLanguages.localized(app) === app)
    }

    @Test fun beforeAndroid13ScreensServicesAndToastsUseTheChosenLanguage() {
        val controller = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup()
        val activity = controller.get()
        try {
            AppLanguages.choose(activity, AppLanguages.TAGS.indexOf("es") + 1)
            assertEquals(AppLanguages.TAGS.indexOf("es") + 1, AppLanguages.chosen(activity))
            val localized = AppLanguages.localized(activity.applicationContext)
            assertEquals("Listo", localized.getString(com.reiniertutoriales.vireobrowsertv.R.string.home_done))
            assertEquals("es", AppLanguages.localeOf(localized).language)
            AppLanguages.choose(activity, 0)
            assertEquals(0, AppLanguages.chosen(activity))
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun aLanguageChosenThroughAppCompatIsKeptAfterTheUpgrade() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val record = File(app.filesDir, "androidx.appcompat.app.AppCompatDelegate.application_locales_record_file")
        record.writeText("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><locales application_locales=\"de\" />")
        assertEquals(AppLanguages.TAGS.indexOf("de") + 1, AppLanguages.chosen(app))
        assertTrue("The old record is read once", !record.exists())
        assertEquals(AppLanguages.TAGS.indexOf("de") + 1, AppLanguages.chosen(app))
    }

    @Test fun everyBundledTranslationDefinesEveryTranslatableResourceAndPlaceholder() {
        val res = File("src/main/res")
        val builder = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
        fun parse(file: File): Triple<Map<String, String>, Map<String, Int>, Set<String>> {
            val doc = builder.parse(file)
            val strings = HashMap<String, String>()
            val sNodes = doc.getElementsByTagName("string")
            for (i in 0 until sNodes.length) {
                val el = sNodes.item(i) as org.w3c.dom.Element
                if (el.getAttribute("translatable") != "false") strings[el.getAttribute("name")] = el.textContent
            }
            val arrays = HashMap<String, Int>()
            val aNodes = doc.getElementsByTagName("string-array")
            for (i in 0 until aNodes.length) {
                val el = aNodes.item(i) as org.w3c.dom.Element
                if (el.getAttribute("translatable") != "false") {
                    arrays[el.getAttribute("name")] = el.getElementsByTagName("item").length
                }
            }
            val plurals = HashSet<String>()
            val pNodes = doc.getElementsByTagName("plurals")
            for (i in 0 until pNodes.length) plurals += (pNodes.item(i) as org.w3c.dom.Element).getAttribute("name")
            return Triple(strings, arrays, plurals)
        }
        val specifiers = Regex("%(?:\\d+\\$)?[-#+ 0,(]*\\d*(?:\\.\\d+)?[a-zA-Z]")
        fun placeholders(text: String) = specifiers.findAll(text.replace("%%", "")).map { it.value }.sorted().toList()
        val (baseStrings, baseArrays, basePlurals) = parse(File(res, "values/strings.xml"))
        for (folder in res.list()!!.filter { it.matches(Regex("values-[a-z]{2}(-r[A-Z]{2})?")) }.sorted()) {
            val (strings, arrays, plurals) = parse(File(res, "$folder/strings.xml"))
            assertEquals("Missing strings in $folder", emptySet<String>(), baseStrings.keys - strings.keys)
            assertEquals("Mismatched string-arrays in $folder", baseArrays, arrays)
            assertEquals("Missing plurals in $folder", emptySet<String>(), basePlurals - plurals)
            for ((key, baseText) in baseStrings) {
                assertEquals("Mismatched format placeholders for $key in $folder",
                    placeholders(baseText), placeholders(strings.getValue(key)))
            }
        }
    }
}
