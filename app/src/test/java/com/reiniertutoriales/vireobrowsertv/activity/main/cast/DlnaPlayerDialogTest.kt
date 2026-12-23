package com.reiniertutoriales.vireobrowsertv.activity.main.cast

import org.robolectric.shadows.ShadowVideoView
import org.robolectric.Shadows
import android.widget.VideoView
import android.view.ViewGroup
import android.view.View
import android.media.MediaPlayer
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.lifecycleScope
import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import com.reiniertutoriales.vireobrowsertv.activity.main.cast.DlnaMediaRendererServer.MediaKind
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(application = VireoBrowserTVApp::class, sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DlnaPlayerDialogTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(ComposeUiTestConfig(inputMode = InputMode.Keyboard))

    private fun show(uri: String, kind: MediaKind): DlnaPlayerDialog {
        lateinit var dialog: DlnaPlayerDialog
        compose.runOnUiThread {
            dialog = DlnaPlayerDialog(compose.activity, compose.activity.lifecycleScope) {}
            dialog.load(uri, "Media", kind)
            dialog.show()
        }
        return dialog
    }

    private fun controls() = compose.onAllNodesWithText("+10s").fetchSemanticsNodes().size

    /** In steps, as the first one only composes the dialog and starts its timer. */
    private fun advance(seconds: Int) = repeat(seconds * 2) { compose.mainClock.advanceTimeBy(500) }

    @Test fun theControlsStayWhileTheRemoteMovesAmongThem() {
        // The position reader never ends, so the clock only moves by hand.
        compose.mainClock.autoAdvance = false
        val dialog = show("http://192.168.1.5/video.mp4", MediaKind.VIDEO)
        advance(4)
        assertEquals(1, controls())
        // Moves from Play to +10s: the button row takes this press.
        compose.runOnUiThread {
            dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
            dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT))
        }
        advance(3)
        compose.onNodeWithText("+10s").assertIsFocused()
        advance(3)
        assertEquals(0, controls())
        compose.runOnUiThread { dialog.dismiss() }
    }

    @Test fun aPauseWhileTheVideoLoadsIsKeptWhenItIsReady() {
        compose.mainClock.autoAdvance = false
        val dialog = show("http://192.168.1.5/video.mp4", MediaKind.VIDEO)
        advance(1)
        assertEquals(1, controls())
        compose.runOnUiThread {
            dialog.pause()
            val video = checkNotNull(find(dialog.window!!.decorView))
            Shadows.shadowOf(video).onPreparedListener.onPrepared(MediaPlayer())
            assertEquals(DlnaMediaRendererServer.TransportState.PAUSED_PLAYBACK, dialog.snapshot().transportState)
            assertEquals(ShadowVideoView.PAUSE, Shadows.shadowOf(video).currentVideoState)
            dialog.dismiss()
        }
    }

    private fun find(view: View): VideoView? = view as? VideoView
        ?: (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it)) } }

    @Test fun aPhotoBehindARedirectIsShown() {
        val photo = ByteArrayOutputStream().also {
            Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/moved") { exchange ->
            exchange.responseHeaders.add("Location", "/photo.png")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/photo.png") { exchange ->
            exchange.sendResponseHeaders(200, photo.size.toLong())
            exchange.responseBody.use { it.write(photo) }
        }
        server.start()
        try {
            val dialog = show("http://127.0.0.1:${server.address.port}/moved", MediaKind.IMAGE)
            compose.waitUntil(5_000) {
                compose.onAllNodesWithContentDescription("Media").fetchSemanticsNodes().size == 1
            }
            compose.runOnUiThread { dialog.dismiss() }
        } finally {
            server.stop(0)
        }
    }
}
