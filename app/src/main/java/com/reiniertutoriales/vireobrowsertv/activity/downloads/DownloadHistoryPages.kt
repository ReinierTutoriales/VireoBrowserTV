package com.reiniertutoriales.vireobrowsertv.activity.downloads

import com.reiniertutoriales.vireobrowsertv.model.Download
import com.reiniertutoriales.vireobrowsertv.singleton.AppDatabase
import com.reiniertutoriales.vireobrowsertv.utils.activemodel.ScreenModel
import com.reiniertutoriales.vireobrowsertv.utils.observable.LiveValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Stored downloads, read a page at a time; [loadedPage] announces each new page. A row that no
 * [running] task owns was cut off with its process: it is listed as failed, so it can be deleted.
 */
class DownloadHistoryPages : ScreenModel() {
    val allItems = ArrayList<Download>()
    val loadedPage = LiveValue<List<Download>>(emptyList())
    private var loading = false
    private var beforeTime: Long? = null
    private var beforeId = 0L
    private var exhausted = false

    fun loadNextItems(running: () -> List<Download>) = workScope.launch(Dispatchers.Main) {
        if (loading || exhausted) return@launch
        loading = true
        try {
            val before = running() // A task may end while its row is being read.
            val page = AppDatabase.db.downloadDao().page(beforeTime, beforeId)
            page.lastOrNull()?.let { beforeTime = it.time; beforeId = it.id }
            failInterrupted(page, before + running())
            exhausted = page.size < 100
            allItems += page
            loadedPage.value = page
        } finally {
            loading = false // A failed page must not block the next one.
        }
    }

    internal companion object {
        fun failInterrupted(rows: List<Download>, running: List<Download>) = rows.forEach { row ->
            if (DownloadState.of(row) == DownloadState.RUNNING && running.none(row::matches)) row.size = Download.SIZE_FAILED
        }
    }
}
