package com.reiniertutoriales.vireobrowsertv.activity.main.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The drawn width of focused controls: they grow by their TV focus step without moving their bounds. */
@RunWith(RobolectricTestRunner::class)
@Config(application = VireoBrowserTVApp::class, sdk = [28], qualifiers = "w960dp-h540dp-television-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvFocusScaleTest {
    @get:Rule val compose = createComposeRule(ComposeUiTestConfig(inputMode = InputMode.Keyboard))

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        VireoTvTheme {
            Box(Modifier.size(400.dp, 120.dp).testTag("stage").background(Color.Blue), contentAlignment = Alignment.Center) { content() }
        }
    }

    /** Pixels of the stage's middle line that the control covers. */
    private fun drawnWidth(): Int {
        compose.waitForIdle()
        val pixels = compose.onNodeWithTag("stage").captureToImage().toPixelMap()
        val covered = (0 until pixels.width).filter { pixels[it, pixels.height / 2] != Color.Blue }
        return covered.last() - covered.first() + 1
    }

    @OptIn(ExperimentalTestApi::class)
    private fun check(layout: Dp, focusedWidth: Int, content: @Composable () -> Unit) {
        show(content)
        val control = compose.onNodeWithTag("control")
        val bounds = control.getBoundsInRoot()
        assertEquals(layout, bounds.right - bounds.left)
        assertEquals(layout.value.toInt(), drawnWidth())
        control.requestFocus()
        control.assertIsFocused()
        assertEquals("Grows with focus", focusedWidth.toFloat(), drawnWidth().toFloat(), 1f)
        assertEquals("Focus search and clicks keep the same bounds", bounds, control.getBoundsInRoot())
        control.performKeyInput { keyDown(Key.DirectionCenter) }
        assertEquals("A press returns it to its size", layout.value, drawnWidth().toFloat(), 1f)
        control.performKeyInput { keyUp(Key.DirectionCenter) }
        assertEquals("Releasing it restores the focused size", focusedWidth.toFloat(), drawnWidth().toFloat(), 1f)
    }

    @Test fun commandsGrowByATenth() = check(40.dp, 44) {
        TvBrowserAction("Home", TvSymbol.Home, onClick = {}, testTag = "control")
    }

    @Test fun textButtonsGrowByATwentieth() = check(200.dp, 210) {
        TvTextButton("OK", onClick = {}, modifier = Modifier.width(200.dp).testTag("control"))
    }

    // Selected: a resting row has no fill of its own to measure.
    @Test fun rowsGrowByAFortieth() = check(320.dp, 328) {
        Box(Modifier.width(320.dp)) { TvListRow("Row", onClick = {}, modifier = Modifier.testTag("control"), selected = true) }
    }
}
