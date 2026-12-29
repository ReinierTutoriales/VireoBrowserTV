package com.reiniertutoriales.vireobrowsertv.activity.main

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.webkit.MimeTypeMap
import android.webkit.WebView
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.reiniertutoriales.vireobrowsertv.Config
import com.reiniertutoriales.vireobrowsertv.R
import com.reiniertutoriales.vireobrowsertv.activity.main.compose.TvDialog
import com.reiniertutoriales.vireobrowsertv.model.Download
import com.reiniertutoriales.vireobrowsertv.model.SiteSettings
import com.reiniertutoriales.vireobrowsertv.model.PopupGuard
import com.reiniertutoriales.vireobrowsertv.model.BrowserTab
import com.reiniertutoriales.vireobrowsertv.service.downloads.FileTransfer
import com.reiniertutoriales.vireobrowsertv.utils.FileNames
import com.reiniertutoriales.vireobrowsertv.utils.FullscreenBack
import com.reiniertutoriales.vireobrowsertv.utils.VideoFrameRate
import com.reiniertutoriales.vireobrowsertv.utils.toast
import com.reiniertutoriales.vireobrowsertv.webengine.PageEngine
import com.reiniertutoriales.vireobrowsertv.webengine.PagePoint
import com.reiniertutoriales.vireobrowsertv.webengine.PageWindow
import com.reiniertutoriales.vireobrowsertv.webengine.webview.PageScripts
import com.reiniertutoriales.vireobrowsertv.webengine.webview.UserActivation
import com.reiniertutoriales.vireobrowsertv.widgets.cursor.PointerController
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.reiniertutoriales.vireobrowsertv.adblock.AdVerdict

/**
 * The browser window as seen by one [tab]'s page: address and title updates, downloads, pop-ups
 * and dialogs under the site's rules, ads, fullscreen, links to other apps and the pointer menu.
 */
internal class TabWindow(private val browser: MainActivity, private val tab: BrowserTab) : PageWindow {
    private val vb get() = browser.vb
    private val tabs get() = browser.tabStore
    private val ui get() = browser.mainThread
    private val isShownTab get() = tabs.currentTab.value === tab

    override val activity: Activity get() = browser

    override fun openInNewTab(url: String, load: Boolean): PageEngine? {
        val current = tabs.openTabs.indexOf(tabs.currentTab.value)
        return browser.openInNewTab(url, if (current == -1) tabs.openTabs.size else current + 1, true, load)
    }

    // Downloads

    /** A download the page itself starts: only a fresh remote press may allow it, once. */
    override fun onPageDownload(url: String, userAgent: String?, contentDisposition: String, mimeType: String?, length: Long) {
        if (!UserActivation.consume()) {
            Log.i(TAG, "Download without a recent press ignored")
            return
        }
        startDownload(url, FileNames.guessFileName(url, contentDisposition, mimeType), mimeType, userAgent, length)
    }

    override fun download(download: Download) = browser.downloads.request(download)

    /** The link menu's download: the user chose it; the name and type come from the address. */
    private fun downloadLink(url: String) {
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(MimeTypeMap.getFileExtensionFromUrl(url))
        startDownload(url, FileNames.guessFileName(url, null, type), type, tab.engine.userAgent, 0L)
    }

    private fun startDownload(url: String, name: String, mimeType: String?, userAgent: String?, length: Long) {
        val request = Download(url, name, null, Download.AfterDownload.NOP, mimeType, tab.url, userAgent, null, length)
        // A window opened only for the download has no address of its own.
        val page = tab.url.takeUnless { it.isBlank() || it == "about:blank" } ?: tab.opener?.url
        if (FileTransfer.losesEncryption(page, url)) confirmUnencrypted(request) else download(request)
    }

    private var unencryptedPrompt: TvDialog? = null

    /** One question at a time; the safe answer has the focus. */
    private fun confirmUnencrypted(request: Download) {
        if (unencryptedPrompt != null) return
        unencryptedPrompt = TvDialog.Builder(browser)
            .setTitle(R.string.warning_title)
            .setMessage(browser.getString(R.string.download_unencrypted) + "\n\n" + request.filename +
                "\n" + request.url.toUri().host.orEmpty())
            .setPositiveButton(R.string.link_download) { _, _ -> download(request) }
            .setNegativeButton(R.string.action_cancel, null)
            .setOnDismissListener { unencryptedPrompt = null }
            .show()
    }

    // Page state

    override fun onProgress(percent: Int) = browser.showLoadProgress(percent)

    private fun refreshTabStrip() {
        if (vb.controlsOverlay.isVisible) {
            vb.controlsHost.refreshTab(tab)
        }
    }

    override fun onTitle(title: String) {
        tab.title = title
        refreshTabStrip()
        browser.visitLog.onTabTitle(tab)
    }

    override fun onIcon(icon: Bitmap) = Unit // The strip displays labels, not favicons.

    override fun requestPermissions(permissions: Array<String>): Int = browser.requestPagePermissions(permissions)

    override fun pickFile(intent: Intent): Boolean {
        if (browser.filePickerOwner != null) return false
        browser.filePickerOwner = tab.engine
        val shown = try {
            browser.filePickerResult.launch(intent)
            true
        } catch (_: ActivityNotFoundException) {
            // Pickers often declare no specific types yet accept any: try once more with */*.
            try {
                browser.filePickerResult.launch(intent.setType("*/*"))
                true
            } catch (_: ActivityNotFoundException) {
                browser.applicationContext.toast(browser.getString(R.string.error_no_file_picker))
                false
            }
        }
        if (!shown) browser.filePickerOwner = null
        return shown
    }

    override fun interceptNavigation(url: String, userGesture: Boolean): Boolean {
        val navigation = browser.external.classify(url)
        if (navigation == ExternalApps.Navigation.LOAD) return false
        // An ad frame or a timer could otherwise repeat the question as fast as it is answered.
        if (navigation != ExternalApps.Navigation.BLOCK && !userGesture) {
            Log.i(TAG, "Another app requested without a press")
            onDialogBlocked(newTab = false)
            return true
        }
        return when (navigation) {
            ExternalApps.Navigation.LOAD -> false
            ExternalApps.Navigation.BLOCK -> true
            ExternalApps.Navigation.ASK_INTENT -> true.also { browser.runOnUiThread { browser.external.askToOpenIntentUrl(url) } }
            ExternalApps.Navigation.ASK_EXTERNAL -> true.also { browser.runOnUiThread { browser.external.askToOpenInApp(url) } }
        }
    }

    override fun onPageStarted(url: String?) {
        updateAddress(url)
        tab.blockedAds = 0
        tab.blockedPopups = 0
        previewDeferredForFullscreen = false
        ui.removeCallbacks(capturePreview)
        // After the address is updated, so redirects look up the right site.
        browser.lifecycleScope.launch { tabs.siteSettingsFor(tab, false) }
        browser.onPageViewChanged(tab)
    }

    override fun onPageFinished(url: String?) {
        if (tabs.currentTab.value == null) return
        updateAddress(url)
        browser.onPageViewChanged(tab)
        browser.nativeHome?.documentReady(tab)
        tabs.saveOpenedTab(tab)
        tabs.openTabs.forEach { if (it !== tab) it.thumbnail = null }
        // Drawing a WebView in software is slow on TV chips: one preview once the page has settled,
        // not one per redirect, frame or single-page navigation.
        ui.removeCallbacks(capturePreview)
        ui.postDelayed(capturePreview, PREVIEW_DELAY_MS)
    }

    private fun updateAddress(reported: String?) {
        (tab.engine.url ?: reported)?.let { url ->
            if (tab.url != url) {
                tab.url = url
                refreshTabStrip()
                if (isShownTab) browser.publishShownSite()
            }
        }
        if (browser.tabAtStripSelection() === tab) vb.controlsHost.showAddress(tab)
    }

    private var previewJob: Job? = null
    private var previewDeferredForFullscreen = false

    private val capturePreview: Runnable = Runnable {
        if (browser.isFinishing || browser.isDestroyed || tab.closed || !isShownTab ||
            tab.engine.view?.isAttachedToWindow != true) return@Runnable
        if (browser.isFullscreen) {
            previewDeferredForFullscreen = true
            return@Runnable
        }
        if (previewJob?.isActive == true) {
            ui.removeCallbacks(capturePreview)
            ui.postDelayed(capturePreview, PREVIEW_DELAY_MS)
            return@Runnable
        }
        previewJob = browser.lifecycleScope.launch {
            val preview = (if (browser.nativeHome?.isVisible == true) browser.nativeHome?.preview(tab.thumbnail)
                else tab.engine.preview(tab.thumbnail)) ?: return@launch
            tab.refreshPreview(browser, preview)
            if (vb.controlsOverlay.isVisible && isShownTab) browser.showPreview(tab)
        }
    }


    override fun onRendererGone() {
        val repeated = tab.losesRendererRepeatedly(SystemClock.elapsedRealtime())
        if (!isShownTab) return
        if (repeated) browser.offerCrashedPage(tab) else browser.changeTab(tab)
    }

    override fun onMainFrameNetworkError(url: String) = browser.localNetwork.onMainFrameNetworkError(tab, url)

    override fun onScale(scale: Float) {
        tab.scale = scale
    }

    override fun onVisited(url: String) {
        updateAddress(url)
        val shown = tabs.currentTab.value ?: return
        if (!browser.config.privateBrowsing) browser.visitLog.recordVisit(shown.title, url, shown.faviconHash)
    }

    // Ads, dialogs and pop-ups

    override fun adVerdict(url: Uri, requestType: String?, page: Uri, method: String): AdVerdict =
        browser.adBlocker.verdict(url, requestType, page, method)

    override val blocksAds: Boolean get() = tab.adblock ?: browser.config.adBlockEnabled

    /** The home page may show dialogs; other pages follow their site's pop-up level. */
    override val blocksDialogs: Boolean get() = tab.url != Config.HOME_PAGE_URL && blocksNewWindow(dialog = true, userGesture = false)

    private fun blocksNewWindow(dialog: Boolean, userGesture: Boolean): Boolean = when (tabs.popupBlockingLevel(tab)) {
        SiteSettings.POPUPS_ALLOWED -> false
        SiteSettings.POPUPS_ASK -> dialog
        SiteSettings.POPUPS_BLOCK_AUTOMATIC -> dialog || !userGesture
        else -> true
    }

    override fun isTabUnderAd(url: Uri, page: Uri?): Boolean {
        if (!blocksAds || !browser.adBlocker.isTabUnderAd(url, page)) return false
        Log.i(TAG, "Blocked tab-under navigation to ${url.host}")
        tab.blockedPopups++
        browser.showBlockedPopup(tab, newTab = true)
        return true
    }

    override fun onAdsBlocked(count: Int) {
        if (!blocksAds || count <= 0) return
        tab.blockedAds += count
        if (isShownTab) browser.updateAdblockStatus(tab)
    }

    override fun onDialogBlocked(newTab: Boolean) {
        tab.blockedPopups++
        browser.runOnUiThread { browser.showBlockedPopup(tab, newTab) }
    }

    /**
     * A page asks for a new window. It is refused by the site's pop-up level, or while the page plays
     * media (on video sites that is a popunder). Otherwise it opens as a tab next to its opener; with
     * ad blocking the opener stays alive until the pop-up's destination is known to be no ad.
     */
    override fun createWindow(dialog: Boolean, userGesture: Boolean): View? {
        if (blocksNewWindow(dialog, userGesture) || (tabs.popupBlockingLevel(tab) != SiteSettings.POPUPS_ALLOWED && !UserActivation.consume())) {
            onDialogBlocked(!dialog)
            return null
        }
        val opener = tab
        if (opener.closed || tabs.currentTab.value !== opener) return null
        if (blocksAds && opener.mediaStarted) {
            // The page gets an inert window (window_open_decoy.js); the player is never replaced.
            Log.i(TAG, "Blocked a new window from a page playing media")
            onDialogBlocked(!dialog)
            return null
        }
        val popup = BrowserTab(incognito = browser.config.privateBrowsing).apply { this.opener = opener }
        val view = browser.createWebView(popup) ?: return null
        tabs.openTabs.add(tabs.openTabs.indexOf(opener) + 1, popup)
        val show = Runnable {
            if (popup.closed) return@Runnable
            if (browser.isFinishing || browser.isDestroyed || tabs.currentTab.value !== opener) tabs.onCloseTab(popup)
            else browser.changeTab(popup, loadInitialUrl = false)
        }
        if (blocksAds) {
            val openerUrl = runCatching { opener.url.toUri() }.getOrNull()
            val model = browser.adBlocker
            popup.popupGuard = PopupGuard(
                isAd = { url -> model.isPopupAd(url, openerUrl) },
                onBlocked = { ui.post { browser.onPopupAdBlocked(popup, opener) } },
                onAllowed = { ui.post(show) },
            )
            decidePopup(popup, view as WebView, POPUP_CHECKS_MS)
        } else {
            // Let Chromium finish handing the window over before the opener's WebView may go.
            vb.pageContainer.post(show)
        }
        return view
    }

    /**
     * A hidden pop-up that has not navigated is looked at after each of [waits]: shown once it holds
     * content of its own, closed if it is still blank at the end. Sign-in and payment pages open it
     * blank on the click and fill it when their server answers.
     */
    private fun decidePopup(popup: BrowserTab, view: WebView, waits: List<Long>) {
        val guard = popup.popupGuard ?: return
        ui.postDelayed({
            if (popup.closed || !guard.isPending) return@postDelayed
            view.evaluateJavascript(PageScripts.OWN_CONTENT_SCRIPT) { shown ->
                when {
                    shown == "true" -> guard.allow()
                    waits.size > 1 -> decidePopup(popup, view, waits.drop(1))
                    else -> guard.expire()
                }
            }
        }, waits.first())
    }

    override fun closeWindow(view: Any) {
        tabs.openTabs.firstOrNull { it.engine.ownsView(view) }?.let(browser::closeTab)
    }

    // Visibility is per inset type: status and navigation bars can have different states.
    private var systemBarsBeforeFullscreen: Int? = null
    private var systemBarsBehaviorBeforeFullscreen = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
    private var keepScreenOnBeforeFullscreen = false
    private var fullscreenBack: FullscreenBack? = null

    // Fullscreen

    override fun onEnterFullscreen() {
        if (systemBarsBeforeFullscreen != null) return
        val window = browser.window
        val decor = window.decorView
        val controller = WindowCompat.getInsetsController(window, decor)
        val insets = ViewCompat.getRootWindowInsets(decor)
        var remaining = WindowInsetsCompat.Type.systemBars()
        var visible = 0
        while (remaining != 0) {
            val type = Integer.lowestOneBit(remaining)
            if (insets?.isVisible(type) == true) visible = visible or type
            remaining = remaining xor type
        }
        systemBarsBeforeFullscreen = visible
        systemBarsBehaviorBeforeFullscreen = controller.systemBarsBehavior
        keepScreenOnBeforeFullscreen = window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
        // A player may enter fullscreen while the capsule is open. Close it now so the
        // fullscreen exit can reopen it and restore focus to an actionable control.
        if (vb.controlsOverlay.isVisible) browser.closeCapsule()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // androidx.core maps this to WindowInsetsController on API 30+ and to the immersive
        // system UI flags below it.
        controller.apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            fullscreenBack = FullscreenBack(window.onBackInvokedDispatcher) { browser.backPresses.sendSystemBack() }
        }
        browser.isFullscreen = true
    }

    override fun onVideoFrameRate(rate: Float) {
        if (isShownTab && browser.config.matchVideoFrameRate) VideoFrameRate.match(browser, rate)
    }

    override fun onExitFullscreen(restoreControls: Boolean) {
        val window = browser.window
        VideoFrameRate.restore(browser)
        if (!keepScreenOnBeforeFullscreen && !browser.config.keepScreenOn) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val visible = systemBarsBeforeFullscreen
        systemBarsBeforeFullscreen = null
        if (visible != null) {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = systemBarsBehaviorBeforeFullscreen
                show(visible)
                hide(WindowInsetsCompat.Type.systemBars() and visible.inv())
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) fullscreenBack?.release()
        fullscreenBack = null
        browser.isFullscreen = false
        if (previewDeferredForFullscreen) {
            previewDeferredForFullscreen = false
            ui.removeCallbacks(capturePreview)
            ui.postDelayed(capturePreview, PREVIEW_DELAY_MS)
        }
        if (restoreControls && isShownTab && !browser.isFinishing && !browser.isDestroyed) browser.openCapsule()
        // Let tab switching and focus restoration finish before opening another window.
        ui.post { browser.showPendingUpdate() }
    }

    // Pointer menu and link actions

    override fun openPointerMenu(cursor: PointerController, target: PagePoint) {
        ui.post { vb.pointerMenu.show(tab, this, cursor, target, browser.backPresses) }
    }

    /** The link actions menu at the pointer: what applies depends on whether a web link is under it. */
    override fun openLinkActions(target: PagePoint) {
        val url = target.link?.removeSurrounding("\"")
        val actions = LinkAction.available(url)
        TvDialog.Builder(browser)
            .setTitle(url?.takeIf { it.isNotBlank() } ?: tab.title.ifBlank { tab.url })
            .setItems(actions.map { browser.getString(it.label) }.toTypedArray()) { _, which ->
                when (actions[which]) {
                    LinkAction.RELOAD -> tab.engine.reload()
                    LinkAction.OPEN_TAB -> url?.let { openInNewTab(it, load = true) }
                    LinkAction.OPEN_APP -> url?.let(browser.external::openInApp)
                    LinkAction.DOWNLOAD -> url?.let(::downloadLink)
                    LinkAction.COPY -> url?.let(browser.external::copyToClipboard)
                    LinkAction.SHARE -> url?.let(browser.external::share)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener {
                if (isShownTab && !vb.controlsOverlay.isVisible && browser.nativeHome?.isVisible != true) {
                    tab.engine.view?.requestFocus()
                    vb.pageContainer.pointerController.fadeIn()
                }
            }
            .show()
    }

    private companion object {
        const val TAG = "TabWindow"
        const val PREVIEW_DELAY_MS = 1500L
        /** Waits before each look at a pop-up that has requested no page: 8 s in total. */
        val POPUP_CHECKS_MS = listOf(1_200L, 1_800L, 5_000L)
    }
}
