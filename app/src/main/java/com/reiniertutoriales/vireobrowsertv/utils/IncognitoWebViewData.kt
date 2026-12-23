package com.reiniertutoriales.vireobrowsertv.utils

import android.content.Context
import android.util.Log
import android.webkit.WebView
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.OverlappingFileLockException

internal class IncognitoWebViewSession {
    // Keep the lock until the private process exits, including while its WebView is closing.
    private var profileFile: RandomAccessFile? = null

    @Synchronized
    fun configure(context: Context, setSuffix: (String) -> Unit) {
        if (profileFile != null) return
        val file = openProfileLock(context)
        try {
            file.channel.lock()
            clear(context)
            setSuffix("incognito")
            profileFile = file
        } finally {
            if (profileFile == null) file.close()
        }
    }

    fun clearStale(context: Context) {
        openProfileLock(context).use { file ->
            val lock = try {
                file.channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            } ?: return
            lock.use { clear(context) }
        }
    }

    private fun openProfileLock(context: Context): RandomAccessFile =
        RandomAccessFile(File(context.filesDir, "incognito-webview.lock"), "rw")

    // Chromium can still write after the last WebView is destroyed. Detach each directory
    // before walking it. A failed deletion must be retried before the next profile opens.
    fun clearOnExit(context: Context) {
        for (directory in directories(context)) {
            val pending = pendingDeletion(directory)
            val target = if (directory.renameTo(pending)) pending else directory
            if (target.exists() && !target.deleteRecursively()) {
                Log.w("IncognitoWebView", "Private profile cleanup deferred until process exit")
            }
        }
    }

    private fun pendingDeletion(directory: File) = File(directory.parentFile, directory.name + ".deleting")

    private fun directories(context: Context): List<File> {
        val root = requireNotNull(context.filesDir.parentFile)
        return listOf(File(root, "app_webview_incognito"),
            File(context.cacheDir, "WebView_incognito"), File(context.cacheDir, "webview_incognito"))
    }

    fun clear(context: Context) {
        for (directory in directories(context).flatMap { listOf(it, pendingDeletion(it)) }) {
            check(!directory.exists() || directory.deleteRecursively()) {
                "Could not clear previous private WebView session"
            }
        }
    }
}

internal object IncognitoWebViewData {
    private val session = IncognitoWebViewSession()
    // Callers check Application.getProcessName(), which is API 28 as well.
    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.P)
    fun configure(context: Context) = session.configure(context, WebView::setDataDirectorySuffix)
    fun clearOnExit(context: Context) = session.clearOnExit(context)
    fun clearStale(context: Context) = session.clearStale(context)
}

/**
 * Up to 2.0.19 private mode also ran before Android 9 by renaming each normal WebView directory
 * to "<name>_backup"; a private session killed before it renamed them back left its own data in
 * their place. Puts every backup back over that data; a directory without a backup is untouched.
 */
internal fun restoreLegacyWebViewBackups(directories: List<File>) {
    for (directory in directories) {
        val backup = File(directory.parentFile, directory.name + "_backup")
        if (!backup.exists()) continue
        if (directory.exists() && !directory.deleteRecursively()) continue
        backup.renameTo(directory)
    }
}
