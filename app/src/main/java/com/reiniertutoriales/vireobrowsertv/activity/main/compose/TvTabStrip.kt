package com.reiniertutoriales.vireobrowsertv.activity.main.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reiniertutoriales.vireobrowsertv.R
import com.reiniertutoriales.vireobrowsertv.model.BrowserTab

/**
 * What the strip draws for one tab. [BrowserTab] is mutable and not observable, so the host passes a
 * new value whenever the label changes; equality compares the tab by identity and the label by value.
 */
@Immutable
data class TabChip(val tab: BrowserTab, val label: String) {
    constructor(tab: BrowserTab) : this(tab, tab.title.ifBlank { tab.url })
}

/**
 * Native Compose TV tab strip; browser operations stay in the host. A new [focusRequest] value
 * (count, index) moves focus to that tab's title, e.g. after the focused tab was closed.
 */
@Composable
fun TvTabStrip(
    tabs: List<TabChip>,
    selected: Int,
    onFocus: (Int) -> Unit,
    onActivate: (Int) -> Unit,
    onClose: (BrowserTab) -> Unit,
    onOptions: (BrowserTab) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    onFocusWithinChanged: (Boolean) -> Unit = {},
    focusRequest: Pair<Int, Int> = 0 to 0,
) {
    val metrics = LocalChromeMetrics.current
    val titleFocus = remember { HashMap<BrowserTab, FocusRequester>() }
    // A request made while the strip was hidden is stale when it comes back: start from the current one.
    var handledFocus by remember { mutableIntStateOf(focusRequest.first) }
    val target = tabs.getOrNull(focusRequest.second)?.tab
    LaunchedEffect(focusRequest, target) {
        if (focusRequest.first == handledFocus) return@LaunchedEffect
        val requester = titleFocus[target ?: return@LaunchedEffect] ?: return@LaunchedEffect
        if (requester.requestFocus()) handledFocus = focusRequest.first
    }
    val currentOnFocus by rememberUpdatedState(onFocus)
    val reportFocus = remember { { index: Int -> currentOnFocus(index) } }
    Row(
        modifier = modifier.semantics { testTagsAsResourceId = true }.background(Color.Black).horizontalScroll(rememberScrollState())
            .onFocusChanged { onFocusWithinChanged(it.hasFocus) }
            // Inside the scroll: the first tab lines up with the address, later ones may scroll to the edge.
            .focusGroup().padding(horizontal = metrics.edge, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(metrics.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, chip ->
            key(chip.tab) {
                val focus = remember { FocusRequester() }
                DisposableEffect(chip.tab) {
                    titleFocus[chip.tab] = focus
                    onDispose { titleFocus.remove(chip.tab) }
                }
                TabPill(chip, index, selected == index, focus, reportFocus, onActivate, onClose, onOptions)
            }
        }
        TvBrowserAction(stringResource(R.string.tabs_new), TvSymbol.Add, onAdd, testTag = "new_tab_button")
    }
}

/**
 * One tab: its title and its X. It is its own composable so a focus move recomposes the two tabs
 * involved and not the whole strip.
 */
@Composable
private fun TabPill(
    chip: TabChip,
    index: Int,
    selected: Boolean,
    focus: FocusRequester,
    onFocus: (Int) -> Unit,
    onActivate: (Int) -> Unit,
    onClose: (BrowserTab) -> Unit,
    onOptions: (BrowserTab) -> Unit,
) {
    val metrics = LocalChromeMetrics.current
    val tab = chip.tab
    val label = chip.label.ifBlank { stringResource(R.string.tabs_new) }
    val closeTab = stringResource(R.string.menu_close_tab)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val closeInteraction = remember { MutableInteractionSource() }
    val closeFocused by closeInteraction.collectIsFocusedAsState()
    val closeHovered by closeInteraction.collectIsHoveredAsState()
    val closePressed by closeInteraction.collectIsPressedAsState()
    LaunchedEffect(focused, index) { if (focused) onFocus(index) }
    // The pill is not a focus target: the title and its X are sibling targets, so D-pad
    // Right moves title -> X -> next title. A nested X lies inside the title's bounds and
    // two-dimensional focus search would skip it.
    val rest = if (selected || closeFocused) TvControlColors.Selected else TvControlColors.Idle
    Row(
        modifier = Modifier.heightIn(min = metrics.control).widthIn(max = metrics.tabMaxWidth)
            .tvFocusScale(focused || closeFocused, pressed || closePressed, TvFocusScale.CHIP)
            .background(TvControlColors.surface(focused, hovered || closeHovered, pressed, rest), CircleShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.heightIn(min = metrics.control).weight(1f, fill = false)
                .testTag("tab_${index}_${System.identityHashCode(tab)}")
                .focusRequester(focus)
                .semantics { role = Role.Tab; this.selected = selected }
                .combinedClickable(interactionSource = interaction, indication = null,
                    onClick = { onActivate(index) }, onLongClick = { onOptions(tab) })
                .padding(start = 16.dp, end = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(label, color = TvControlColors.content(focused || pressed),
                style = MaterialTheme.typography.labelLarge, fontSize = metrics.label, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        Box(
            modifier = Modifier.sizeIn(minWidth = metrics.control, minHeight = metrics.control)
                .testTag("tab_close_$index")
                .semantics { role = Role.Button; contentDescription = "$closeTab: $label" }
                .combinedClickable(interactionSource = closeInteraction, indication = null,
                    onClick = { onClose(tab) }, onLongClick = { onOptions(tab) })
                .padding(4.dp)
                .background(TvControlColors.surface(closeFocused, closeHovered, closePressed, Color.Transparent), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            TvSymbolIcon(
                symbol = TvSymbol.TabClose,
                tint = TvControlColors.content(focused || pressed || closeFocused || closePressed),
                modifier = Modifier.size(metrics.icon),
            )
        }
    }
}
