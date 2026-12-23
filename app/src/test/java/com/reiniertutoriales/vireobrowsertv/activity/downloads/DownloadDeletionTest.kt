package com.reiniertutoriales.vireobrowsertv.activity.downloads

import androidx.compose.ui.input.InputMode
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ActivityScenario
import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import com.reiniertutoriales.vireobrowsertv.model.Download
import com.reiniertutoriales.vireobrowsertv.singleton.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = VireoBrowserTVApp::class, sdk = [28])
class DownloadDeletionTest {
    @get:Rule val compose = createEmptyComposeRule(ComposeUiTestConfig(inputMode = InputMode.Keyboard))

    @Test fun deletingTheFocusedDownloadMovesTheFocusToItsNeighbour() {
        val ids = runBlocking(Dispatchers.IO) {
            AppDatabase.db.clearAllTables()
            listOf(3L, 2L, 1L).map { time ->
                AppDatabase.db.downloadDao().insert(Download().apply {
                    this.time = time; filename = "f$time.zip"; url = "https://f.test/$time"; filepath = "/missing/$time"
                    size = 10; bytesReceived = 10
                })
            }
        }
        ActivityScenario.launch(DownloadsActivity::class.java).use { scenario ->
            for ((deleted, next) in listOf(ids[1] to ids[2], ids[2] to ids[0])) {
                val row = "download_row_$deleted"
                compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(row)).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag(row).requestFocus()
                scenario.onActivity { it.offerActions(it.list.rows.first { item -> item.id == deleted }) }
                compose.onNodeWithTag("dialog_item_1").performClick()
                compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(row)).fetchSemanticsNodes().isEmpty() }
                compose.waitUntil(5_000) {
                    compose.onAllNodes(hasTestTag("download_row_$next") and isFocused()).fetchSemanticsNodes().isNotEmpty()
                }
            }
        }
    }
}
