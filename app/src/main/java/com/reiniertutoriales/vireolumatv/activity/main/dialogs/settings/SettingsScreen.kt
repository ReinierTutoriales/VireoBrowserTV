package com.reiniertutoriales.vireolumatv.activity.main.dialogs.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentDialog
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.reiniertutoriales.vireolumatv.R
import com.reiniertutoriales.vireolumatv.activity.main.AdBlocker
import com.reiniertutoriales.vireolumatv.activity.main.BrowserSettings
import com.reiniertutoriales.vireolumatv.activity.main.MainActivity
import com.reiniertutoriales.vireolumatv.activity.main.compose.TvControlColors
import com.reiniertutoriales.vireolumatv.activity.main.compose.LocalChromeMetrics
import com.reiniertutoriales.vireolumatv.activity.main.compose.VireoTvTheme
import com.reiniertutoriales.vireolumatv.utils.activemodel.ScreenModels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** The settings pages, in tab order. */
internal enum class SettingsTab(@StringRes val label: Int, val tag: String) {
    GENERAL(R.string.settings_tab_general, "general_page_tab"),
    SHORTCUTS(R.string.settings_tab_shortcuts, "shortcuts_page_tab"),
    ABOUT(R.string.settings_tab_about, "about_page_tab"),
}

/**
 * Full-screen settings with General, Shortcuts and About pages. Only activating a tab switches the
 * page, never focus alone; the pages' state lives here while the screen is open, so unsaved text
 * survives a page switch. The General text values apply on close, and focus returns where it was.
 */
class SettingsScreen internal constructor(
    context: Context,
    model: BrowserSettings,
    onBlockerChanged: () -> Unit,
    onBlockerReloadRequested: () -> Unit,
) : ComponentDialog(context, R.style.SettingsScreen) {
    constructor(context: Context, model: BrowserSettings) : this(
        context, model,
        { (context.activity() as? MainActivity)?.refreshAdblockSettings() },
        { (context.activity() as? MainActivity)?.requestAdblockDocumentReload() },
    )

    private val blockerAtOpen = model.config.adBlockEnabled
    private val activity = context.activity()
    private val scope = CoroutineScope(SupervisorJob(
        (activity as LifecycleOwner).lifecycleScope.coroutineContext[Job]) + Dispatchers.Main.immediate)
    internal val general = GeneralPage(context, model, ScreenModels.get(AdBlocker::class, activity), scope,
        onBlockerChanged = onBlockerChanged)
    internal val about = AboutPage(context, scope, onDone = ::dismiss)
    private var previousFocus: View? = null

    init {
        setContentView(ComposeView(context).apply {
            setContent { VireoTvTheme { SettingsContent(general, about) } }
        })
        setOnDismissListener {
            general.save()
            if (model.config.adBlockEnabled != blockerAtOpen) onBlockerReloadRequested()
        }
    }

    override fun show() {
        previousFocus = activity.window?.decorView?.findFocus()
        super.show()
    }

    override fun dismiss() {
        scope.cancel()
        about.close()
        super.dismiss()
        previousFocus?.takeIf { it.isAttachedToWindow && it.isFocusable && it.isShown }?.requestFocus()
        previousFocus = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }
}

internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

internal fun Context.activity(): Activity = findActivity() ?: error("Activity context required")

/** Tabs on top and one active page below, inside the overscan-safe area. */
@Composable
internal fun SettingsContent(general: GeneralPage, about: AboutPage) {
    var page by remember { mutableStateOf(SettingsTab.GENERAL) }
    val context = LocalContext.current
    val metrics = LocalChromeMetrics.current
    val requesters = remember { SettingsTab.entries.associateWith { FocusRequester() } }
    Column(
        // The window draws the black backdrop (SettingsScreen style); no second full-screen fill.
        Modifier.semantics { testTagsAsResourceId = true }.fillMaxSize()
            .padding(start = metrics.edge, end = metrics.edge, top = metrics.top),
    ) {
        // One focus group: Up from the page returns to the tab focused last, else the shown one.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .focusRestorer(requesters.getValue(page)).focusGroup().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsTab.entries.forEach { tab ->
                SettingsTabChip(tab, tab == page, Modifier.focusRequester(requesters.getValue(tab))) { page = tab }
            }
        }
        // An outgoing page must not compete with the selected page for D-pad focus.
        key(page) {
            Column(Modifier.fillMaxWidth().weight(1f).padding(top = 16.dp)
                .verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                when (page) {
                    SettingsTab.GENERAL -> general.Content()
                    SettingsTab.SHORTCUTS -> ShortcutsPage(context)
                    SettingsTab.ABOUT -> about.Content()
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { requesters.getValue(SettingsTab.GENERAL).requestFocus() } }
}

@Composable
private fun SettingsTabChip(tab: SettingsTab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(24.dp)
    val metrics = LocalChromeMetrics.current
    Box(
        modifier.testTag(tab.tag).semantics { this.selected = selected }
            .defaultMinSize(minWidth = 120.dp, minHeight = metrics.row)
            .background(if (selected && !focused && !pressed) TvControlColors.Selected
                else TvControlColors.surface(focused, hovered, pressed), shape)
            .then(if (focused || selected) Modifier.border(if (focused) 2.dp else 1.dp,
                TvControlColors.border(focused, hovered || selected), shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(tab.label), fontSize = metrics.body,
            color = if (selected || focused) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
