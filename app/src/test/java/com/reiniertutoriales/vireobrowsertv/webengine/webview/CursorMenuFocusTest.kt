package com.reiniertutoriales.vireobrowsertv.webengine.webview

import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.reiniertutoriales.vireobrowsertv.AppContext
import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import com.reiniertutoriales.vireobrowsertv.activity.main.view.PointerMenu
import com.reiniertutoriales.vireobrowsertv.model.BrowserTab
import com.reiniertutoriales.vireobrowsertv.utils.BackPresses
import com.reiniertutoriales.vireobrowsertv.webengine.PageEngine
import com.reiniertutoriales.vireobrowsertv.webengine.PagePoint
import com.reiniertutoriales.vireobrowsertv.webengine.PageWindow
import com.reiniertutoriales.vireobrowsertv.widgets.cursor.PointerLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(application = VireoBrowserTVApp::class, sdk = [28], qualifiers = "w960dp-h540dp-mdpi")
class CursorMenuFocusTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(ComposeUiTestConfig(inputMode = InputMode.Keyboard))
    private lateinit var page: View
    private lateinit var cursor: PointerLayout
    private lateinit var menu: PointerMenu
    private var directMode = false

    @Before fun build() {
        compose.runOnUiThread {
            val activity = compose.activity
            val root = FrameLayout(activity)
            cursor = PointerLayout(activity)
            page = View(activity).apply { isFocusableInTouchMode = true; isFocusable = true }
            cursor.addView(page)
            root.addView(cursor)
            menu = PointerMenu(activity).apply { visibility = View.GONE }
            root.addView(menu)
            activity.setContentView(root)
        }
        compose.waitForIdle()
    }

    private fun open() {
        val engine = Proxy.newProxyInstance(PageEngine::class.java.classLoader, arrayOf(PageEngine::class.java)) { _, method, args ->
            when (method.name) {
                "getView" -> page
                "setPointerMode" -> { directMode = args!![0] == false; null }
                "getShowsCertificateWarning" -> false
                else -> null
            }
        } as PageEngine
        val provider = Proxy.newProxyInstance(PageWindow::class.java.classLoader,
            arrayOf(PageWindow::class.java)) { _, _, _ -> null } as PageWindow
        val tab = BrowserTab()
        BrowserTab::class.java.getDeclaredField("engine\$delegate").apply { isAccessible = true }.set(tab, lazyOf(engine))
        compose.runOnUiThread {
            menu.show(tab, provider, cursor.pointerController, PagePoint(null, null, 400, 400), BackPresses(onBackKey = {}))
        }
        compose.waitForIdle()
    }

    private fun focusedTag(): String =
        compose.onNode(isFocused()).fetchSemanticsNode().config[SemanticsProperties.TestTag]

    private fun press(key: Key) = compose.onNode(isFocused()).performKeyInput { pressKey(key) }

    @Test fun selectingDirectNavigationReturnsFocusToThePage() {
        val config = AppContext.config
        val previous = config.keyModeHintSeen
        config.keyModeHintSeen = true
        try {
            open()
            assertEquals("Grab, in the centre, has the focus", "pointer_move_page", focusedTag())
            assertFalse(page.hasFocus())
            compose.onNodeWithTag("pointer_dpad_mode").requestFocus()
            press(Key.DirectionCenter)
            assertEquals(View.GONE, menu.visibility)
            assertTrue("The closed pointer menu must return focus to the page", page.hasFocus())
            assertTrue(directMode)
        } finally {
            config.keyModeHintSeen = previous
        }
    }

    @Test fun theCrossLeadsFromTheCentreToEachArmAndBack() {
        open()
        for ((key, arm, back) in listOf(
            Triple(Key.DirectionUp, "pointer_link_options", Key.DirectionDown),
            Triple(Key.DirectionDown, "pointer_dpad_mode", Key.DirectionUp),
            Triple(Key.DirectionLeft, "pointer_zoom_out", Key.DirectionRight),
            Triple(Key.DirectionRight, "pointer_zoom_in", Key.DirectionLeft),
        )) {
            press(key)
            assertEquals(arm, focusedTag())
            press(back)
            assertEquals("pointer_move_page", focusedTag())
        }
    }

    @Test fun heldKeyThatOpenedTheMenuDoesNotStartGrabModeOnRelease() {
        open()
        assertEquals("pointer_move_page", focusedTag())
        for (code in listOf(android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_BUTTON_A)) {
            compose.runOnUiThread {
                val now = android.os.SystemClock.uptimeMillis()
                menu.dispatchKeyEvent(android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, code, 3))
                menu.dispatchKeyEvent(android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, code, 0))
            }
            compose.waitForIdle()
            assertEquals(View.VISIBLE, menu.visibility)
            assertFalse(cursor.pointerController.canGoBackInPage())
        }
        compose.runOnUiThread {
            val now = android.os.SystemClock.uptimeMillis()
            menu.dispatchKeyEvent(android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN,
                android.view.KeyEvent.KEYCODE_DPAD_CENTER, 0))
            menu.dispatchKeyEvent(android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP,
                android.view.KeyEvent.KEYCODE_DPAD_CENTER, 0))
        }
        compose.waitForIdle()
        assertTrue(cursor.pointerController.canGoBackInPage())
    }
}
