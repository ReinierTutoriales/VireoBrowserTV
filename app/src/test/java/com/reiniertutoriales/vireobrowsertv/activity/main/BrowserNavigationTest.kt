package com.reiniertutoriales.vireobrowsertv.activity.main

import com.reiniertutoriales.vireobrowsertv.webengine.webview.PageScripts
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.widget.ImageView
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.cancel
import com.reiniertutoriales.vireobrowsertv.R
import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import com.reiniertutoriales.vireobrowsertv.databinding.BrowserWindowBinding
import com.reiniertutoriales.vireobrowsertv.model.BrowserTab
import com.reiniertutoriales.vireobrowsertv.utils.activemodel.ScreenModels
import com.reiniertutoriales.vireobrowsertv.webengine.PageEngine
import com.reiniertutoriales.vireobrowsertv.webengine.webview.WebViewPageEngine
import com.reiniertutoriales.vireobrowsertv.webengine.webview.UserActivation
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import java.lang.reflect.Proxy

/** Exercise MainActivity's real handlers and XML hierarchy without loading a network page. */
@RunWith(RobolectricTestRunner::class)
@Config(application = VireoBrowserTVApp::class, sdk = [28])
class BrowserNavigationTest {
    @Test fun filePickerResultsStayWithTheirOwnerAfterATabChange() = Fixture().use { f ->
        f.tabs.workScope.cancel()
        f.activity.filePickerOwner = f.engine
        f.tabs.currentTab.value = BrowserTab(url = "https://other.test/")
        f.activity.onFilePicked(android.app.Activity.RESULT_OK, null)
        assertEquals(listOf(android.app.Activity.RESULT_OK), f.fileResults)
        assertNull(f.activity.filePickerOwner)
        f.activity.onFilePicked(android.app.Activity.RESULT_CANCELED, null)
        assertEquals(1, f.fileResults.size)
    }

    @Test fun anOutstandingPickerRejectsAnotherTabsRequest() = Fixture().use { f ->
        f.activity.filePickerOwner = f.engine
        assertFalse(TabWindow(f.activity, BrowserTab()).pickFile(android.content.Intent()))
        assertSame(f.engine, f.activity.filePickerOwner)
    }

    @Test fun downFromTheCommandHostDoesNotCloseTheCapsule() = Fixture().use { f ->
        f.activity.openCapsule()
        // Exercise window dispatch with focus in the host, outside the tab focus group.
        // This View-only fixture has no Compose frame to give its host a measured height.
        f.vb.controlsHost.layout(0, 0, 1280, 120)
        f.vb.controlsHost.isFocusableInTouchMode = true
        assertTrue("The laid-out command host must take focus", f.vb.controlsHost.requestFocus())
        assertTrue(f.vb.controlsHost.hasFocus())
        f.activity.onAttachedToWindow()
        f.activity.window.callback.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(View.VISIBLE, f.vb.controlsOverlay.visibility)
    }

    @Test fun thePageBehindTheOpenCapsuleCannotTakeFocusUntilItCloses() = Fixture().use { f ->
        f.activity.openCapsule()
        // A page attached on a tab change asks for focus behind the open capsule.
        assertFalse(f.page.requestFocus())
        f.activity.closeCapsule()
        assertTrue(f.page.hasFocus() || f.page.requestFocus())
    }

    @Test fun arrowSearchStopsAtTheCapsuleEdge() = Fixture().use { f ->
        f.activity.openCapsule()
        // A focusable View of the page behind the capsule, below the controls.
        val behind = View(f.activity).apply { isFocusable = true; isFocusableInTouchMode = true }
        f.vb.pageContainer.addView(behind, android.widget.FrameLayout.LayoutParams(400, 200, android.view.Gravity.BOTTOM))
        relayout(f)
        f.vb.controlsHost.layout(0, 0, 600, 120)
        f.vb.controlsHost.isFocusableInTouchMode = true
        assertTrue(f.vb.controlsHost.requestFocus())
        assertNull("Arrow search must not leave the capsule for the page behind it",
            f.vb.controlsHost.focusSearch(f.vb.controlsHost, View.FOCUS_DOWN))
    }

    private fun tabCommand(activity: MainActivity, command: com.reiniertutoriales.vireobrowsertv.activity.main.view.tabs.TabCommand) {
        MainActivity::class.java.getDeclaredMethod("onTabCommand",
            com.reiniertutoriales.vireobrowsertv.activity.main.view.tabs.TabCommand::class.java)
            .apply { isAccessible = true }.invoke(activity, command)
    }

    @Test fun tabFocusUpdatesThePreviewSelectionWithoutChangingTheLiveTab() = Fixture().use { f ->
        f.tabs.workScope.cancel()
        val background = BrowserTab(url = "https://background.test")
        f.tabs.openTabs.add(background)
        f.activity.openCapsule()
        tabCommand(f.activity, com.reiniertutoriales.vireobrowsertv.activity.main.view.tabs.TabCommand.Focus(1))
        assertSame(background, f.activity.tabAtStripSelection())
        assertSame(f.tab, f.tabs.currentTab.value)
    }

    @Test fun aPopupThatComesAndGoesKeepsTheStripOnThePreviewedTab() = Fixture().use { f ->
        f.tabs.workScope.cancel()
        val previewed = BrowserTab(url = "https://previewed.test")
        val popup = BrowserTab(url = "https://popup.test")
        f.tabs.openTabs.observe({ f.activity.showTabsInStrip(it) })
        f.tabs.openTabs.add(0, previewed)
        assertSame("With the capsule closed it follows the shown tab", f.tab, f.activity.tabAtStripSelection())
        f.activity.openCapsule()
        tabCommand(f.activity, com.reiniertutoriales.vireobrowsertv.activity.main.view.tabs.TabCommand.Focus(0))
        f.tabs.openTabs.add(popup)
        assertSame(previewed, f.activity.tabAtStripSelection())
        f.tabs.openTabs.remove(popup)
        assertSame(previewed, f.activity.tabAtStripSelection())
        f.tabs.openTabs.add(0, popup)
        assertSame("Its position changed, not the tab", previewed, f.activity.tabAtStripSelection())
        f.tabs.openTabs.remove(previewed)
        assertSame("Without it, the shown tab", f.tab, f.activity.tabAtStripSelection())
    }

    @Test fun livePageMetadataDoesNotReplaceTheTabUnderTheRemoteFocus() = Fixture().use { f ->
        f.tabs.workScope.cancel()
        val previewed = BrowserTab(url = "https://background.test")
        f.tabs.openTabs.add(previewed)
        f.activity.visitLog = com.reiniertutoriales.vireobrowsertv.utils.activemodel.ScreenModels.get(VisitLog::class, f.activity)
        f.activity.openCapsule()
        tabCommand(f.activity, com.reiniertutoriales.vireobrowsertv.activity.main.view.tabs.TabCommand.Focus(1))

        val window = TabWindow(f.activity, f.tab)
        window.onTitle("Updated title")
        window.onIcon(f.thumbnail)
        window.onPageFinished("https://example.test/redirect")

        assertSame(previewed, f.activity.tabAtStripSelection())
        assertSame(f.tab, f.tabs.currentTab.value)
        assertEquals("Updated title", f.vb.controlsHost.shownTabs.first().label)
        assertEquals("https://example.test/redirect", f.tab.url)
    }

    @Test fun tabActivationUsesItsIndexWithoutAPrecedingFocusEvent() = Fixture().use { f ->
        f.tabs.workScope.cancel()
        val background = BrowserTab(url = "https://background.test")
        BrowserTab::class.java.getDeclaredField("engine\$delegate").apply { isAccessible = true }
            .set(background, lazyOf(f.engine))
        f.tabs.openTabs.add(background)
        tabCommand(f.activity, com.reiniertutoriales.vireobrowsertv.activity.main.view.tabs.TabCommand.Show(1))
        assertSame(background, f.tabs.currentTab.value)
        assertSame(background, f.activity.tabAtStripSelection())
    }

    private fun commands(f: Fixture) = (f.vb.controlsHost.javaClass.getDeclaredField("actions")
        .apply { isAccessible = true }.get(f.vb.controlsHost) as androidx.compose.runtime.State<*>)
        .value as com.reiniertutoriales.vireobrowsertv.activity.main.compose.BrowserCommandActions

    /** Runs [command] with the capsule open and a second tab only previewed; returns what its engine did. */
    private fun onPreviewedTab(f: Fixture, command: () -> Unit): List<String> {
        f.tabs.workScope.cancel()
        val done = mutableListOf<String>()
        val view = View(f.activity)
        val engine = Proxy.newProxyInstance(PageEngine::class.java.classLoader, arrayOf(PageEngine::class.java)) { _, method, args ->
            when (method.name) {
                "getView" -> view
                "back", "forward", "reload" -> { done += method.name; null }
                "load" -> { done += "load ${args!![0]}"; null }
                "getCanGoBack", "getCanGoForward" -> true
                "isVirtualCursorMode", "getShowsCertificateWarning" -> false
                else -> null
            }
        } as PageEngine
        val previewed = tabWith(engine, "https://previewed.test")
        f.tabs.openTabs.add(previewed)
        f.activity.openCapsule()
        tabCommand(f.activity, com.reiniertutoriales.vireobrowsertv.activity.main.view.tabs.TabCommand.Focus(1))
        assertSame(f.tab, f.tabs.currentTab.value)
        command()
        assertSame("The command opens the tab the strip shows", previewed, f.tabs.currentTab.value)
        assertSame(previewed, f.activity.tabAtStripSelection())
        assertEquals("The other tab is left alone", listOf(0, 0, null), listOf(f.wentBack, f.refreshed, f.loadedUrl))
        return done
    }

    // N06: tab A shown, tab B previewed, then a capsule command: it belongs to B.
    @Test fun capsuleCommandsActOnThePreviewedTab() {
        Fixture().use { f -> assertEquals(listOf("back"), onPreviewedTab(f) { commands(f).back() }) }
        Fixture().use { f -> assertEquals(listOf("forward"), onPreviewedTab(f) { commands(f).forward() }) }
        Fixture().use { f ->
            assertEquals(listOf("reload"), onPreviewedTab(f) { commands(f).reload() })
            assertEquals(View.INVISIBLE, f.vb.controlsOverlay.visibility)
        }
        Fixture().use { f ->
            assertEquals(listOf("load ${f.activity.browserSettings.homePage}"), onPreviewedTab(f) { commands(f).home() })
        }
        Fixture().use { f ->
            assertEquals(listOf("load https://typed.test/"),
                onPreviewedTab(f) { f.vb.controlsHost.onSubmitAddress!!.invoke("https://typed.test/") })
        }
    }

    /** Runs a remote shortcut the way a key press does. */
    private fun shortcut(f: Fixture, shortcut: com.reiniertutoriales.vireobrowsertv.singleton.shortcuts.RemoteShortcut) {
        val shortcuts = com.reiniertutoriales.vireobrowsertv.singleton.shortcuts.Shortcuts(
            f.activity.getSharedPreferences("shortcut-target-test", android.content.Context.MODE_PRIVATE)
                .apply { edit().clear().commit() }) // One key, one shortcut.
        shortcuts.set(shortcut, com.reiniertutoriales.vireobrowsertv.singleton.shortcuts.KeyBinding(KeyEvent.KEYCODE_F1))
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            shortcuts.handle(KeyEvent(action, KeyEvent.KEYCODE_F1), f.activity, f.tabs.currentTab.value)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun remoteShortcutsActOnThePreviewedTab() {
        val remote = com.reiniertutoriales.vireobrowsertv.singleton.shortcuts.RemoteShortcut.REFRESH_PAGE
        val back = com.reiniertutoriales.vireobrowsertv.singleton.shortcuts.RemoteShortcut.NAVIGATE_BACK
        val home = com.reiniertutoriales.vireobrowsertv.singleton.shortcuts.RemoteShortcut.NAVIGATE_HOME
        Fixture().use { f -> assertEquals(listOf("reload"), onPreviewedTab(f) { shortcut(f, remote) }) }
        Fixture().use { f -> assertEquals(listOf("back"), onPreviewedTab(f) { shortcut(f, back) }) }
        Fixture().use { f ->
            assertEquals(listOf("load ${com.reiniertutoriales.vireobrowsertv.Config.HOME_URL_ALIAS}"),
                onPreviewedTab(f) { shortcut(f, home) })
        }
        Fixture().use { f ->
            f.activity.openCapsule()
            shortcut(f, remote)
            assertEquals("On the shown tab it runs with the capsule still open", 1, f.refreshed)
            assertEquals(View.VISIBLE, f.vb.controlsOverlay.visibility)
        }
    }

    @Test fun closeTabInTheMenuClosesThePreviewedTab() = Fixture().use { f ->
        f.tabs.workScope.cancel()
        val previewed = BrowserTab(url = "https://previewed.test")
        f.tabs.openTabs.add(previewed)
        f.activity.openCapsule()
        tabCommand(f.activity, com.reiniertutoriales.vireobrowsertv.activity.main.view.tabs.TabCommand.Focus(1))
        MainActivity::class.java.getDeclaredMethod("runAppMenuEntry", AppMenuEntry::class.java)
            .apply { isAccessible = true }.invoke(f.activity, AppMenuEntry.CLOSE_TAB)
        assertTrue(previewed.closed)
        assertEquals(listOf(f.tab), f.tabs.openTabs.toList())
        assertSame(f.tab, f.tabs.currentTab.value)
    }

    @Test fun aPageThatKeepsEndingItsRendererIsReloadedOnlyOnRequest() = Fixture().use { f ->
        f.tabs.workScope.cancel()
        f.activity.adBlocker = AdBlocker(autoLoad = false)
        // Robolectric has no location store to clear.
        f.activity.config.prefs.edit().putBoolean("legacy_location_grants_cleared:${android.app.Application.getProcessName()}", true).commit()
        var view: View? = null
        val loads = mutableListOf<String>()
        val engine = Proxy.newProxyInstance(PageEngine::class.java.classLoader, arrayOf(PageEngine::class.java)) { _, method, args ->
            when (method.name) {
                "getView" -> view
                "createView" -> View(f.activity).also { view = it }
                "load" -> { loads += args!![0] as String; null }
                "isVirtualCursorMode", "getCanGoBack", "getCanGoForward", "getShowsCertificateWarning" -> false
                else -> null
            }
        } as PageEngine
        val tab = tabWith(engine, "https://crash.test/")
        f.tabs.openTabs.add(tab)
        f.tabs.currentTab.value = tab
        fun crash() {
            view = null
            tab.rendererLost = true
            TabWindow(f.activity, tab).onRendererGone()
        }
        fun answer(button: Int) =
            (org.robolectric.shadows.ShadowDialog.getLatestDialog() as com.reiniertutoriales.vireobrowsertv.activity.main.compose.TvDialog).press(button)
        val page = "https://crash.test/"
        crash()
        assertEquals("The first loss recovers by itself", listOf(page), loads)
        crash()
        assertEquals("The second in a row waits for the user", listOf(page), loads)
        answer(android.content.DialogInterface.BUTTON_POSITIVE)
        assertEquals(listOf(page, page), loads)
        crash()
        assertEquals("A failed retry asks again", 2, loads.size)
        val restore = com.reiniertutoriales.vireobrowsertv.webengine.Engines.replaceForTest(object :
            com.reiniertutoriales.vireobrowsertv.webengine.EngineBackend {
            override fun create(tab: BrowserTab): PageEngine = f.engine
            override suspend fun clearCache(context: android.content.Context) {}
            override val version = "test"
        })
        try { answer(android.content.DialogInterface.BUTTON_NEGATIVE) } finally { restore() }
        assertEquals("Home opens in its own tab", com.reiniertutoriales.vireobrowsertv.Config.HOME_URL_ALIAS, f.loadedUrl)
        assertEquals("The page is not loaded again", 2, loads.size)
        assertEquals("It keeps its address", page, tab.url)
        assertEquals(3, f.tabs.openTabs.size)
        assertTrue(f.tab in f.tabs.openTabs && tab in f.tabs.openTabs)
        assertNotSame(tab, f.tabs.currentTab.value)
    }

    @Test fun aCommandWaitsForTheHistoryStillBeingRead() = Fixture().use { f ->
        val reading = kotlinx.coroutines.Job()
        TabStore::class.java.getDeclaredField("restoreJob").apply { isAccessible = true }.set(f.tabs, reading)
        f.activity.openCapsule()
        commands(f).reload()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Reloading now would discard the history", 0, f.refreshed)
        reading.complete()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, f.refreshed)
    }

    @Test fun closingABackgroundTabKeepsTheLivePageAndTheStripAndIgnoresStaleCloses() = Fixture().use { f ->
        f.tabs.workScope.cancel()
        val background = BrowserTab(url = "https://background.test")
        f.tabs.openTabs.add(background)
        f.activity.openCapsule()
        f.activity.closeTab(background)
        assertSame(f.tab, f.tabs.currentTab.value)
        assertEquals(listOf(f.tab), f.tabs.openTabs.toList())
        assertEquals(View.VISIBLE, f.vb.controlsOverlay.visibility)
        f.activity.closeTab(background)
        assertSame(f.tab, f.tabs.currentTab.value)
        assertEquals(1, f.tabs.openTabs.size)
    }

    /** An engine with a live view that records when it is shown and let go. */
    private fun recordingEngine(f: Fixture, name: String, events: MutableList<String>, address: String? = null) =
        View(f.activity).let { view ->
            Proxy.newProxyInstance(PageEngine::class.java.classLoader, arrayOf(PageEngine::class.java)) { _, method, args ->
                when (method.name) {
                    "getView" -> view
                    "getUrl" -> address
                    "attach" -> { events += "attach $name"; null }
                    "detach" -> { events += "detach $name ${args!![0]}"; null }
                    "isVirtualCursorMode", "getCanGoBack", "getCanGoForward", "getShowsCertificateWarning" -> false
                    else -> null
                }
            } as PageEngine
        }

    private fun tabWith(engine: PageEngine, url: String) = BrowserTab(url = url).also {
        BrowserTab::class.java.getDeclaredField("engine\$delegate").apply { isAccessible = true }.set(it, lazyOf(engine))
    }

    @Test fun closingAnOpenerLetsItsPageGoBeforeItsPopupTakesThePageArea() = Fixture().use { f ->
        f.tabs.workScope.cancel()
        val events = mutableListOf<String>()
        val opener = tabWith(recordingEngine(f, "opener", events), "https://opener.test")
        val popup = tabWith(recordingEngine(f, "popup", events), "https://popup.test").apply { this.opener = opener }
        f.tabs.openTabs.clear()
        f.tabs.openTabs.add(opener)
        f.tabs.openTabs.add(popup)
        f.tabs.currentTab.value = opener
        f.activity.closeTab(opener)
        assertSame(popup, f.tabs.currentTab.value)
        // Letting it go afterwards would clear the pointer menu of the page area the popup now owns.
        assertTrue("$events", events.indexOf("detach opener true") in 0 until events.indexOf("attach popup"))
    }

    @Test fun anOpenerThatNavigatedBehindItsPopupShowsItsNewAddress() = Fixture().use { f ->
        f.tabs.workScope.cancel()
        val opener = tabWith(recordingEngine(f, "opener", mutableListOf(), "https://opener.test/next"), "https://opener.test/")
        f.tab.opener = opener
        f.tabs.openTabs.add(0, opener)
        f.activity.changeTab(opener)
        assertEquals("https://opener.test/next", opener.url)
    }

    @Test fun aNewLoadKeepsTheProgressBarThatWasFadingOut() = Fixture().use { f ->
        val bar = f.vb.loadProgress
        val looper = shadowOf(Looper.getMainLooper())
        // Real frame times, so the fade can be interrupted half-way.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        f.activity.showLoadProgress(100)
        looper.idleFor(java.time.Duration.ofMillis(1_000))
        repeat(6) { looper.idleFor(java.time.Duration.ofMillis(16)) }
        assertTrue("The finished load is fading out: ${bar.alpha}", bar.alpha < 1f && bar.visibility == View.VISIBLE)
        f.activity.showLoadProgress(10)
        repeat(40) { looper.idleFor(java.time.Duration.ofMillis(16)) }
        assertEquals("The bar of the new load stays", View.VISIBLE, bar.visibility)
        assertEquals(1f, bar.alpha)
    }

    private fun openBlankPopup(f: Fixture): BrowserTab {
        f.activity.config.adBlockEnabled = true
        // Robolectric has no location store to clear.
        f.activity.config.prefs.edit().putBoolean("legacy_location_grants_cleared:${android.app.Application.getProcessName()}", true).commit()
        f.activity.adBlocker = AdBlocker(autoLoad = false)
        UserActivation.onKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        assertNotNull(TabWindow(f.activity, f.tab).createWindow(dialog = false, userGesture = true))
        return f.tabs.openTabs.single { it.opener === f.tab }
    }

    /** Lets the browser look at the blank window, whose page answers whether it has content. */
    private fun answerOwnContent(popup: BrowserTab, afterMs: Long, content: Boolean) {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(afterMs))
        val page = shadowOf(popup.engine.view as android.webkit.WebView)
        assertEquals(PageScripts.OWN_CONTENT_SCRIPT, page.lastEvaluatedJavascript)
        page.lastEvaluatedJavascriptCallback.onReceiveValue(content.toString())
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun aWindowWrittenByItsOpenerIsShown() = Fixture().use { f ->
        val popup = openBlankPopup(f)
        answerOwnContent(popup, 1_200, content = false)
        assertSame("Still hidden while it is blank", f.tab, f.tabs.currentTab.value)
        answerOwnContent(popup, 1_800, content = true)
        assertSame(popup, f.tabs.currentTab.value)
        assertFalse(popup.closed)
    }

    @Test fun aWindowThatStaysBlankIsClosed() = Fixture().use { f ->
        val popup = openBlankPopup(f)
        for (wait in listOf(1_200L, 1_800L, 5_000L)) answerOwnContent(popup, wait, content = false)
        assertTrue(popup.closed)
        assertSame(f.tab, f.tabs.currentTab.value)
        assertEquals(1, f.tab.blockedPopups)
    }

    @Test fun aClaimedPopupGestureWithoutNativeActivationIsRejected() = Fixture().use { f ->
        UserActivation.consume()
        val window = TabWindow(f.activity, f.tab)
        val before = f.activity.tabStore.openTabs.size
        assertNull(window.createWindow(dialog = false, userGesture = true))
        assertEquals(before, f.activity.tabStore.openTabs.size)
    }

    @Test fun pageDownloadsRequireAFreshSingleUseActivationBeforeEnteringTheQueue() = Fixture().use { f ->
        val callback = TabWindow(f.activity, f.tab)
        val pending = f.activity.downloads.pending
        // Keep accepted downloads queued without opening a platform permission dialog or service.
        f.activity.downloads.waitingForPermission = true
        UserActivation.consume()
        fun download() = callback.onPageDownload("https://example.test/file.zip", "test-agent",
            "attachment; filename=file.zip", "application/zip", 32L)
        try {
            download()
            assertEquals("A page script cannot enqueue a download", 0, pending.size)
            UserActivation.onKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
            download()
            assertEquals("A recent remote press reaches the real download queue", 1, pending.size)
            download()
            assertEquals("A consumed activation cannot authorize another request", 1, pending.size)
            UserActivation.onKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
            download()
            assertEquals("Releasing the same key cannot grant another download", 1, pending.size)
            UserActivation.onKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A))
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(3))
            download()
            assertEquals("An expired gesture is rejected by the callback", 1, pending.size)
        } finally {
            UserActivation.onKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
            UserActivation.onKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_A))
            UserActivation.consume()
        }
    }

    @Test fun aPageCannotAskForAnotherAppWithoutAPress() = Fixture().use { f ->
        val window = TabWindow(f.activity, f.tab)
        org.robolectric.shadows.ShadowDialog.reset()
        for (address in listOf("market://details?id=ad.app", "intent://ad#Intent;scheme=ad;end")) {
            assertTrue("The page does not load it either", window.interceptNavigation(address, userGesture = false))
        }
        assertNull(org.robolectric.shadows.ShadowDialog.getLatestDialog())
        assertEquals(2, f.tab.blockedPopups)
        assertFalse("Web addresses load with or without a press",
            window.interceptNavigation("https://example.test/next", userGesture = false))
        assertTrue(window.interceptNavigation("market://details?id=wanted.app", userGesture = true))
        assertNotNull("A pressed link still asks", org.robolectric.shadows.ShadowDialog.getLatestDialog())
    }

    @Test fun anUnencryptedFileFromASecurePageWaitsForTheUser() = Fixture().use { f ->
        val window = TabWindow(f.activity, f.tab)
        val pending = f.activity.downloads.pending
        f.activity.downloads.waitingForPermission = true
        fun offer() {
            UserActivation.onKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
            window.onPageDownload("http://files.test/app.apk", null, "", "application/vnd.android.package-archive", 32L)
            UserActivation.onKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        }
        fun answer(button: Int) {
            (org.robolectric.shadows.ShadowDialog.getLatestDialog() as
                com.reiniertutoriales.vireobrowsertv.activity.main.compose.TvDialog).press(button)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        try {
            offer()
            assertEquals(0, pending.size)
            answer(android.content.DialogInterface.BUTTON_NEGATIVE)
            assertEquals("Refused: nothing is downloaded", 0, pending.size)
            offer()
            answer(android.content.DialogInterface.BUTTON_POSITIVE)
            assertEquals("http://files.test/app.apk", pending.single().url)
        } finally { UserActivation.consume() }
    }

    @Test fun changedAddressRefreshesTheTabIconWithoutTitleOrChromiumIconCallbacks() = Fixture().use { f ->
        val callback = TabWindow(f.activity, f.tab)
        // Tab strip is now a Compose host; the old RecyclerView adapter observer no longer applies.
        // Keep the model-level URL update contract.
        val wasPrivate = f.activity.config.privateBrowsing
        f.activity.config.privateBrowsing = true // No history persistence needed for this UI contract.
        try {
            f.tab.title = "Unchanged title"
            callback.onPageFinished("https://redirected.test/page")
            assertEquals("https://redirected.test/page", f.tab.url)
            callback.onVisited("https://redirected.test/another-page")
            assertEquals("https://redirected.test/another-page", f.tab.url)
            assertEquals("Unchanged title", f.tab.title)
            callback.onVisited(f.tab.url)
            callback.onPageFinished(f.tab.url)
            assertEquals("https://redirected.test/another-page", f.tab.url)
        } finally {
            f.activity.config.privateBrowsing = wasPrivate
        }
    }

    @Test fun anotherAppCannotReplaceTheShownPage() = Fixture().use { f ->
        // The extra older versions honoured from any sender; no app may load into the shown tab.
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("https://phishing.test/login"))
            .putExtra("com.reiniertutoriales.vireobrowsertv.EXTRA_OPEN_IN_SAME_TAB", true)
        val restore = com.reiniertutoriales.vireobrowsertv.webengine.Engines.replaceForTest(object :
            com.reiniertutoriales.vireobrowsertv.webengine.EngineBackend {
            override fun create(tab: BrowserTab): PageEngine = f.engine
            override suspend fun clearCache(context: android.content.Context) {}
            override val version = "test"
        })
        try {
            assertTrue(f.activity.shouldConsumeStartupIntent(null, intent))
            assertFalse("Process death / recreation must not re-open the initial VIEW intent",
                f.activity.shouldConsumeStartupIntent(android.os.Bundle(), intent))
            val fromHistory = android.content.Intent(intent).addFlags(android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
            assertFalse("Recents relaunch must not re-open the initial VIEW intent",
                f.activity.shouldConsumeStartupIntent(null, fromHistory))
            f.activity.handleIntent(intent)
            assertNull("Consumed intent data must be cleared so recreation does not reopen the link", intent.data)
            assertFalse(f.activity.consumeStartupIntent)
            f.activity.handleIntent(intent)
        } finally { restore() }
        assertEquals("https://example.test", f.tab.url)
        assertEquals(2, f.tabs.openTabs.size)
        assertEquals("https://phishing.test/login", f.tabs.openTabs[1].url)
        assertNotSame(f.tab, f.tabs.currentTab.value)
        // The strip follows: Back then shows this page selected, and the shield acts on it.
        assertSame(f.tabs.currentTab.value, f.activity.tabAtStripSelection())
    }

    @Test fun theNetworkComingBackReachesTheShownPageOnlyWhenRestored() = Fixture().use { f ->
        f.activity.adBlocker = AdBlocker(autoLoad = false).apply { listLoading.value = true } // no list fetch
        val watcher = MainActivity::class.java.getDeclaredField("networkCallback").apply { isAccessible = true }
            .get(f.activity) as com.reiniertutoriales.vireobrowsertv.utils.NetworkWatcher
        watcher.update("wifi", online = true, validated = false)
        watcher.update("wifi", online = true, validated = false)
        watcher.lost("wifi")
        watcher.update("wifi", online = true, validated = true)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals("A loss shorter than the grace never reaches the page", listOf(true, true), f.online)
        assertEquals("Online, then back after the loss", 2, f.restoredNetwork)
        watcher.lost("wifi")
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(listOf(true, true), f.online)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(3_100))
        assertEquals("A lasting loss is reported", listOf(true, true, false), f.online)
    }

    private class Fixture : AutoCloseable {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).apply {
            get().setTheme(R.style.AppTheme)
            setup()
        }
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        val vb = BrowserWindowBinding.inflate(host.get().layoutInflater)
        val tabs = ScreenModels.get(TabStore::class, host.get())
        val page = View(host.get()).apply { isFocusableInTouchMode = true }
        var virtualCursor = true
        var exitedFullscreen = 0
        var hideFullscreen: (() -> Unit)? = null
        var canGoBack = true
        var wentBack = 0
        var refreshed = 0
        var restoredNetwork = 0
        val online = mutableListOf<Boolean>()
        var thumbnailRenders = 0
        val fileResults = mutableListOf<Int>()
        var loadedUrl: String? = null
        var pageUrl: String? = null
        val thumbnail = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val engine = Proxy.newProxyInstance(PageEngine::class.java.classLoader,
            arrayOf(PageEngine::class.java)) { _, method, args ->
            when (method.name) {
                "getView" -> page
                "isVirtualCursorMode" -> virtualCursor
                "setPointerMode" -> {
                    // Like the real engine: the container follows the mode.
                    virtualCursor = args!![0] as Boolean
                    vb.pageContainer.pointerEnabled = virtualCursor
                    null
                }
                "attach" -> { page.requestFocus(); null } // The real engine focuses its page when shown.
                "getUrl" -> pageUrl
                "getCanGoBack" -> canGoBack
                "getCanGoForward" -> true
                "closeFullscreen" -> { exitedFullscreen++; hideFullscreen?.invoke(); null }
                "back" -> { wentBack++; null }
                "reload" -> { refreshed++; null }
                "onNetworkRestored" -> { restoredNetwork++; null }
                "onFilePicked" -> { fileResults += args!![0] as Int; null }
                "setOnline" -> { online += args!![0] as Boolean; null }
                "load" -> { loadedUrl = args!![0] as String; null }
                "preview" -> { thumbnailRenders++; thumbnail }
                "getShowsCertificateWarning" -> false
                else -> null
            }
        } as PageEngine
        val tab = BrowserTab(url = "https://example.test", selected = true).apply {
            thumbnail = this@Fixture.thumbnail
        }
        init {
            BrowserTab::class.java.getDeclaredField("engine\$delegate").apply { isAccessible = true }
                .set(tab, lazyOf(engine))
            tabs.openTabs.clear()
            tabs.openTabs.add(tab)
            tabs.currentTab.value = tab
            activity.vb = vb
            activity.tabStore = tabs
            activity.browserSettings = ScreenModels.get(BrowserSettings::class, host.get())
            activity.mainThread = Handler(Looper.getMainLooper())
            vb.pageContainer.addView(page)
            vb.controlsOverlay.visibility = View.INVISIBLE
            vb.tabPreview.visibility = View.INVISIBLE
            vb.startupSpinner.visibility = View.GONE
            host.get().setContentView(vb.root)
            vb.root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY))
            vb.root.layout(0, 0, 1280, 720)
            activity.configureBrowserControls()
            page.requestFocus()
        }
        fun key(view: View, code: Int) {
            view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        override fun close() {
            activity.lifecycleScope.cancel()
            vb.root.removeAllViews()
            tabs.currentTab.value = null
            tabs.openTabs.clear()
            host.pause().stop().destroy()
            thumbnail.recycle()
        }
    }

    /** A player view that records the touches the pointer sends it. */
    private class Player(context: android.content.Context) : View(context) {
        val touches = mutableListOf<Int>()
        init { isFocusableInTouchMode = true }
        override fun onTouchEvent(event: MotionEvent): Boolean { touches += event.actionMasked; return true }
    }

    private fun fullscreenEngine(f: Fixture): WebViewPageEngine {
        val engine = WebViewPageEngine(f.tab).apply { window = TabWindow(f.activity, f.tab) }
        WebViewPageEngine::class.java.getDeclaredField("container").apply { isAccessible = true }
            .set(engine, f.vb.pageContainer)
        return engine
    }

    private fun relayout(f: Fixture) {
        f.vb.root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY))
        f.vb.root.layout(0, 0, 1280, 720)
    }

    @Test fun okOverAFullscreenPlayerTapsItsControlsOncePerPress() = Fixture().use { f ->
        val engine = fullscreenEngine(f)
        val player = Player(f.host.get())
        engine.enterFullscreen(player)
        relayout(f)
        f.vb.pageContainer.pointerController.fadeIn()
        f.key(f.vb.pageContainer, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("One OK is one tap on the player, not on the hidden page",
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), player.touches)
        // Enter and gamepad A arriving for the same press still make a single tap.
        f.vb.pageContainer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        f.vb.pageContainer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER).let {
            KeyEvent.changeTimeRepeat(it, it.eventTime, 1) })
        f.vb.pageContainer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(4, player.touches.size)
        engine.closeFullscreen()
    }

    /** Chromium registers its own Back for the fullscreen view; the browser's has to go before it. */
    @Test @Config(sdk = [33]) fun systemBackOverAVideoReachesTheBrowserBeforeChromium() = Fixture().use { f ->
        val dispatcher = f.activity.window.onBackInvokedDispatcher
        fun first(): Any? {
            val callbacks = dispatcher.javaClass.getDeclaredField("mCallbacks").apply { isAccessible = true }.get(dispatcher)
            return (callbacks as List<*>).map { it as android.util.Pair<*, *> }.maxByOrNull { it.second as Int }?.first
        }
        val engine = fullscreenEngine(f)
        engine.enterFullscreen(Player(f.host.get()))
        f.hideFullscreen = { engine.closeFullscreen() }
        val chromium = android.window.OnBackInvokedCallback { engine.onPageLeftFullscreen() }
        dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, chromium)
        (first() as android.window.OnBackInvokedCallback).onBackInvoked()
        assertFalse(f.activity.isFullscreen)
        assertTrue("The same press brings the controls back", f.vb.controlsOverlay.visibility == View.VISIBLE)
        assertSame("Nothing is left in front once the video is closed", chromium, first())
    }

    @Test fun aPressHeldAcrossFullscreenIsCancelledNotReleasedElsewhere() = Fixture().use { f ->
        val engine = fullscreenEngine(f)
        val player = Player(f.host.get())
        engine.enterFullscreen(player)
        relayout(f)
        f.vb.pageContainer.pointerController.fadeIn()
        f.vb.pageContainer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        // The player leaves fullscreen while OK is still held.
        engine.onPageLeftFullscreen()
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), player.touches)
        assertFalse("No finger is left down to be lifted on the page", f.vb.pageContainer.pointerController.isSelectionPressed)
        f.vb.pageContainer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals("The release reaches nobody", 2, player.touches.size)
        assertTrue(f.vb.pageContainer.pointerEnabled)
    }

    @Test fun aLongPressOverTheVideoOpensNoPageMenu() = Fixture().use { f ->
        val engine = fullscreenEngine(f)
        val player = Player(f.host.get())
        engine.enterFullscreen(player)
        engine.openPointerMenuAt(10, 10)
        assertNotEquals(View.VISIBLE, f.vb.pointerMenu.visibility)
        assertTrue(player.hasFocus())
        engine.closeFullscreen()
    }

    @Test fun inDpadModeTheFullscreenPlayerGetsTheKeys() = Fixture().use { f ->
        val engine = fullscreenEngine(f)
        engine.setPointerMode(false)
        val keys = mutableListOf<Int>()
        val player = object : View(f.host.get()) {
            init { isFocusableInTouchMode = true }
            override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean { keys += keyCode; return true }
        }
        engine.enterFullscreen(player)
        relayout(f)
        assertFalse(f.vb.pageContainer.pointerEnabled)
        f.key(f.vb.pageContainer, KeyEvent.KEYCODE_DPAD_RIGHT)
        f.key(f.vb.pageContainer, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER), keys)
        engine.closeFullscreen()
    }

    @Test fun fullscreenExitRestoresThePreviousSystemBarsBehavior() = Fixture().use { f ->
        val controller = WindowCompat.getInsetsController(f.activity.window, f.activity.window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        val callback = TabWindow(f.activity, f.tab)
        callback.onEnterFullscreen()
        assertEquals(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE, controller.systemBarsBehavior)
        callback.onExitFullscreen(restoreControls = false)
        assertEquals(WindowInsetsControllerCompat.BEHAVIOR_DEFAULT, controller.systemBarsBehavior)
    }

    // closeTab() shows the neighbour first and then releases the closed tab, so that tab ends its
    // fullscreen when it is no longer the shown one: the window must still be restored.
    @Test fun closingAFullscreenTabRestoresTheWindowAfterTheNeighbourIsShown() = Fixture().use { f ->
        val window = f.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        val callback = TabWindow(f.activity, f.tab)
        callback.onEnterFullscreen()
        f.tabs.currentTab.value = BrowserTab(url = "https://neighbour.test")
        callback.onExitFullscreen(restoreControls = false)
        assertFalse(f.activity.isFullscreen)
        assertEquals("The screen may sleep again", 0,
            window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        assertEquals(WindowInsetsControllerCompat.BEHAVIOR_DEFAULT, controller.systemBarsBehavior)
    }

    @Test fun fullscreenExitKeepsDirectDpadNavigation() = Fixture().use { f ->
        val callback = TabWindow(f.activity, f.tab)
        val engine = WebViewPageEngine(f.tab).apply { window = callback }
        WebViewPageEngine::class.java.getDeclaredField("container").apply { isAccessible = true }
            .set(engine, f.vb.pageContainer)
        engine.setPointerMode(false)
        val video = View(f.host.get()).apply { isFocusableInTouchMode = true }
        engine.enterFullscreen(video)
        engine.closeFullscreen()
        assertNull(video.parent)
        assertFalse("Leaving a video must not switch D-pad navigation back to the pointer",
            f.vb.pageContainer.pointerEnabled)
        engine.setPointerMode(true)
        engine.enterFullscreen(video)
        engine.closeFullscreen()
        assertTrue(f.vb.pageContainer.pointerEnabled)
    }

    @Test fun backAtTheRootLeavesAfterOpeningTheCapsuleAndOtherwiseClosesIt() = Fixture().use { f ->
        // N08 / TV-DB: page → Back opens the capsule → Back leaves when there is no history.
        f.canGoBack = false
        f.activity.consumeBack()
        assertEquals(View.VISIBLE, f.vb.controlsOverlay.visibility)
        assertFalse(f.activity.isFinishing)
        f.activity.consumeBack()
        assertTrue("Back at the root must reach the launcher", f.activity.isFinishing)
    }

    @Test fun backOnACapsuleWithHistoryOrOpenedOtherwiseOnlyClosesIt() = Fixture().use { f ->
        f.canGoBack = true
        f.activity.consumeBack()
        f.activity.consumeBack()
        assertEquals("With history, the capsule's Back button goes back; Back closes", View.INVISIBLE,
            f.vb.controlsOverlay.visibility)
        assertFalse(f.activity.isFinishing)
        // A capsule opened by the menu or Up is never an exit, even at the root.
        f.canGoBack = false
        f.activity.openCapsule()
        f.activity.consumeBack()
        assertEquals(View.INVISIBLE, f.vb.controlsOverlay.visibility)
        assertFalse(f.activity.isFinishing)
    }

    @Test fun aLateSecondFullscreenEndChangesNothing() = Fixture().use { f ->
        val callback = TabWindow(f.activity, f.tab)
        val engine = WebViewPageEngine(f.tab).apply { window = callback }
        WebViewPageEngine::class.java.getDeclaredField("container").apply { isAccessible = true }
            .set(engine, f.vb.pageContainer)
        engine.setPointerMode(false)
        engine.enterFullscreen(View(f.host.get()).apply { isFocusableInTouchMode = true })
        engine.exitFullscreen(restoreBrowserControls = true)
        f.activity.consumeBack()
        assertEquals(View.INVISIBLE, f.vb.controlsOverlay.visibility)
        // WebView may report the end again (onHideCustomView after the browser closed it).
        engine.exitFullscreen(restoreBrowserControls = true)
        assertFalse("A repeated end must not switch D-pad navigation to the pointer", f.vb.pageContainer.pointerEnabled)
        assertEquals("A repeated end must not reopen the capsule", View.INVISIBLE, f.vb.controlsOverlay.visibility)
    }

    @Test fun fullscreenDefersSoftwarePreviewCaptureUntilVideoExits() = Fixture().use { f ->
        val callback = TabWindow(f.activity, f.tab)
        callback.onEnterFullscreen()
        callback.onPageFinished("https://example.test/video")
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1_600))
        assertEquals("Software preview capture must not run while fullscreen video plays", 0, f.thumbnailRenders)
        callback.onExitFullscreen(restoreControls = false)
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1_600))
        assertEquals("Deferred preview capture runs once fullscreen exits", 1, f.thumbnailRenders)
    }

    @Test fun hiddenCapsuleDefersTabStripSnapshotsUntilOpened() = Fixture().use { f ->
        f.vb.controlsHost.setTabs(f.tabs.openTabs.toList(), 0)
        f.activity.visitLog = com.reiniertutoriales.vireobrowsertv.utils.activemodel.ScreenModels.get(VisitLog::class, f.activity)
        val callback = TabWindow(f.activity, f.tab)
        val wasPrivate = f.activity.config.privateBrowsing
        f.activity.config.privateBrowsing = true
        try {
            assertEquals("https://example.test", f.vb.controlsHost.shownTabs.single().label)
            callback.onTitle("Updated while hidden")
            callback.onVisited("https://example.test/updated")
            assertEquals("Hidden capsule avoids rebuilding tab chips on every page callback",
                "https://example.test", f.vb.controlsHost.shownTabs.single().label)
            f.activity.openCapsule()
            val chip = f.vb.controlsHost.shownTabs.single()
            assertEquals("Updated while hidden", chip.label)
            assertEquals("https://example.test/updated", f.tab.url)
        } finally {
            f.activity.config.privateBrowsing = wasPrivate
        }
    }
}
