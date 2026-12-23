package com.reiniertutoriales.vireobrowsertv.activity.main.dialogs.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import com.reiniertutoriales.vireobrowsertv.activity.main.compose.LocalChromeMetrics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.net.toUri
import com.reiniertutoriales.vireobrowsertv.AppContext
import com.reiniertutoriales.vireobrowsertv.BuildConfig
import com.reiniertutoriales.vireobrowsertv.R
import com.reiniertutoriales.vireobrowsertv.activity.PrivateBrowserActivity
import com.reiniertutoriales.vireobrowsertv.activity.main.MainActivity
import com.reiniertutoriales.vireobrowsertv.activity.main.compose.TvDialog
import com.reiniertutoriales.vireobrowsertv.activity.main.compose.TvListRow
import com.reiniertutoriales.vireobrowsertv.utils.ReleaseUpdater
import com.reiniertutoriales.vireobrowsertv.utils.toast
import com.reiniertutoriales.vireobrowsertv.webengine.Engines
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.reiniertutoriales.vireobrowsertv.utils.UpdateInstallation

/** Application identity, license, versions, links and updates. [onDone] closes the settings. */
class AboutPage(private val context: Context, private val scope: CoroutineScope, private val onDone: () -> Unit) {
    /** True while an update check, download or install runs; the button ignores presses meanwhile. */
    var updating by mutableStateOf(false)
        private set
    private val owner = context.findActivity() as? MainActivity
    internal val installation = owner?.updateInstallation ?: UpdateInstallation()
    private fun inForeground(): Boolean = owner?.updateForeground ?: true
    private var updateDialog: TvDialog? = null

    @Composable
    fun Content() = Column {
        val metrics = LocalChromeMetrics.current
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(metrics.gap)) {
            Image(painterResource(R.drawable.brand_lockup), contentDescription = null,
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(0.5f)
                    .aspectRatio(1280f / 480f).testTag("aboutBrand"))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.about_tagline), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SettingsValue(stringResource(R.string.about_source), null, "rowProjectSource") { open(SOURCES_URL) }
        SettingsInfo(stringResource(R.string.about_version, BuildConfig.VERSION_NAME))
        SettingsInfo(stringResource(R.string.about_build, BuildConfig.FLAVOR, "WebView"))
        SettingsInfo(stringResource(R.string.about_engine, Engines.version))
        SettingsValue(stringResource(R.string.about_license), null, "rowLicense") { open(LICENSE_URL) }
        SettingsValue(stringResource(R.string.about_privacy), null, "rowPrivacyPolicy") { open(PRIVACY_URL) }
        if (BuildConfig.BUILT_IN_AUTO_UPDATE && !AppContext.config.privateBrowsing) {
            // Stays enabled while busy so focus does not jump; whileUpdating ignores the extra press.
            TvListRow(stringResource(R.string.action_update),
                supporting = if (updating || installation.busy) stringResource(R.string.update_in_progress) else null,
                modifier = Modifier.testTag("btnCheckUpdate").semantics { liveRegion = LiveRegionMode.Polite },
                onClick = ::checkForUpdates)
        }
    }

    /** Opens [url] in a browser tab of the current mode, closing the settings first. */
    private fun open(url: String) {
        onDone()
        val target = if (AppContext.config.privateBrowsing)
            PrivateBrowserActivity::class.java else MainActivity::class.java
        context.startActivity(Intent(context, target).setData(url.toUri()))
    }

    /** Runs [work] while [updating], so a second press cannot start it twice. */
    internal fun whileUpdating(work: suspend () -> Unit) {
        if (updating || installation.busy) return
        updating = true
        scope.launch {
            try {
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                context.toast(R.string.update_failed)
            } finally { updating = false }
        }
    }

    internal fun checkForUpdates() = whileUpdating {
        // Returning from unknown-source settings should retry the verified file, not download it again.
        if (installation.retry(context, ::inForeground)) return@whileUpdating
        val release = withContext(Dispatchers.IO) { ReleaseUpdater.fetchNewerRelease() }
        if (release == null) context.toast(R.string.update_none) else confirmUpdate(release)
    }

    internal fun close() {
        updateDialog?.dismiss()
        updateDialog = null
    }

    private fun confirmUpdate(release: ReleaseUpdater.Release) {
        updateDialog = TvDialog.Builder(context)
            .setTitle(R.string.update_available_title)
            .setMessage(context.getString(R.string.update_available_message, release.version))
            .setPositiveButton(R.string.action_update) { _, _ -> downloadAndInstall(release) }
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener { updateDialog = null }
            .show()
    }

    private fun downloadAndInstall(release: ReleaseUpdater.Release) {
        if (owner != null) owner.installAcceptedUpdate(release)
        else whileUpdating { installation.download(context, release, ::inForeground) }
    }

    private companion object {
        const val SOURCES_URL = "https://github.com/ReinierTutoriales/VireoBrowserTV"
        const val LICENSE_URL = "https://github.com/ReinierTutoriales/VireoBrowserTV/blob/master/LICENSE.md"
        const val PRIVACY_URL = "https://github.com/ReinierTutoriales/VireoBrowserTV/blob/master/PRIVACY.md"
    }
}
