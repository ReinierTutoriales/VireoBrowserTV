package com.reiniertutoriales.vireobrowsertv.activity.downloads

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import com.reiniertutoriales.vireobrowsertv.model.Download
import com.reiniertutoriales.vireobrowsertv.utils.activemodel.ScreenModels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = VireoBrowserTVApp::class, sdk = [28])
class DownloadsBehindAnotherAppTest {
    private fun download(received: Long) = Download().apply {
        id = 7
        filename = "film.mp4"
        size = 10
        bytesReceived = received
    }

    @Test fun aDownloadThatEndsBehindAnotherAppIsShownAsSaved() {
        ActivityScenario.launch(DownloadsActivity::class.java).use { scenario ->
            lateinit var board: TransferBoard
            val row = download(4)
            scenario.onActivity {
                board = ScreenModels.get(TransferBoard::class, it)
                it.list.addItems(listOf(row))
            }
            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.onActivity { board.changed.value = download(10) }
            assertEquals(DownloadState.SAVED, DownloadState.of(row))
            scenario.moveToState(Lifecycle.State.DESTROYED)
            assertTrue("A closed screen is not kept by the board", board.changed.watchers.isEmpty())
        }
    }
}
