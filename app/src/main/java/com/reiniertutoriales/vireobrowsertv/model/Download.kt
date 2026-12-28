package com.reiniertutoriales.vireobrowsertv.model

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Ignore
import androidx.room3.Index
import androidx.room3.PrimaryKey
import java.io.InputStream

/**
 * One download. The stored columns are the "download_entries" table; the other fields only
 * live while the download runs or while a list shows it. [size] is the byte total, or
 * [SIZE_UNKNOWN] until the server states it, [SIZE_FAILED] or [SIZE_CANCELLED].
 */
@Entity(
    tableName = "download_entries",
    indices = [Index(value = ["started_at"], name = "download_entries_started_idx")],
)
class Download {
    @PrimaryKey(autoGenerate = true) var id: Long = 0
    @ColumnInfo(name = "started_at") var time: Long = 0
    @ColumnInfo(name = "file_name") var filename: String = ""
    /** A file path before Android 11, a MediaStore URI from Android 11. */
    @ColumnInfo(name = "location") var filepath: String = ""
    @ColumnInfo(name = "address") var url: String = ""
    @Volatile @ColumnInfo(name = "total_bytes") var size: Long = 0
    @Volatile @ColumnInfo(name = "received_bytes") var bytesReceived: Long = 0

    @Ignore var afterDownload = AfterDownload.NOP
    @Ignore @Volatile var cancelled = false
    /** Private downloads are never stored, so they all keep id 0. */
    @Ignore var incognito = false
    /** A day heading row in the download list, not a download. */
    @Ignore var isDayHeader = false
    @Ignore var mimeType: String? = null
    @Ignore var referer: String? = null
    @Ignore var userAgent: String? = null
    /** Content the page already opened; closed once written. */
    @Ignore var stream: InputStream? = null

    /** Room builds rows from stored columns only. */
    constructor()

    /** A new download asked for by a page or the browser; nothing about it is stored yet. */
    @Ignore constructor(
        url: String, filename: String, filepath: String?, afterDownload: AfterDownload,
        mimeType: String?, referer: String?, userAgent: String?,
        stream: InputStream?, size: Long = SIZE_UNKNOWN,
    ) {
        this.url = url
        this.filename = filename
        this.filepath = filepath.orEmpty()
        this.afterDownload = afterDownload
        this.mimeType = mimeType
        this.referer = referer
        this.userAgent = userAgent
        this.stream = stream
        // Callers without a length pass 0 or less; zero bytes of zero would read as already saved.
        this.size = if (size > 0) size else SIZE_UNKNOWN
    }

    /** Releases payloads which were rejected or abandoned before a worker took ownership. */
    internal fun discardPayload() {
        try { stream?.close() } catch (_: java.io.IOException) { }
        stream = null
    }

    /** The same download: the same object, or the same stored row (a history copy of a running one). */
    fun matches(other: Download?): Boolean = other != null && (this === other || (id != 0L && id == other.id))

    enum class AfterDownload { NOP, INSTALL }

    companion object {
        const val SIZE_UNKNOWN = -1L
        const val SIZE_FAILED = -2L
        const val SIZE_CANCELLED = -3L

        fun dayHeader(time: Long) = Download().apply {
            this.time = time
            isDayHeader = true
        }
    }
}
