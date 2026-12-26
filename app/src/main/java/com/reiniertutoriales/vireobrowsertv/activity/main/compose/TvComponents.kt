package com.reiniertutoriales.vireobrowsertv.activity.main.compose

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.reiniertutoriales.vireobrowsertv.R

/*
 * Shared TV controls. Foundation's clickable handles D-pad OK, touch, mouse and pointer-remote
 * clicks and reports hover; TV Material's clickable surfaces (1.1.0) react only to D-pad Enter and
 * accessibility. The fill changes at once, so moving the focus costs one recomposition per control
 * and no color animation; only the scale moves, in its layer (TvFocusScale).
 */

private val RowShape = RoundedCornerShape(12.dp)

/**
 * One row of a TV list: optional leading symbol, a title, an optional supporting line and an
 * optional trailing text or control. [onLongClick] keeps the long-press options of the remote.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvListRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    symbol: TvSymbol? = null,
    supporting: String? = null,
    trailing: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    role: Role = Role.Button,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val inverted = enabled && (focused || pressed)
    val metrics = LocalChromeMetrics.current
    val content = if (enabled) TvControlColors.content(inverted) else Color.Gray
    val secondary = if (!enabled) Color.Gray else if (inverted) TvControlColors.FocusedSecondaryContent
        else TvControlColors.SecondaryContent
    val rest = if (selected) TvControlColors.Selected else Color.Transparent
    CompositionLocalProvider(LocalTvInverted provides inverted) {
        Row(
            modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = metrics.row)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    role = role,
                    onLongClick = onLongClick,
                    onClick = onClick,
                )
                .tvFocusScale(focused, pressed, TvFocusScale.ROW)
                .background(TvControlColors.surface(focused, hovered, pressed, rest), RowShape)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            leadingContent?.invoke()
            if (symbol != null) TvSymbolIcon(symbol, Modifier.size(metrics.icon), tint = content)
            Column(Modifier.weight(1f)) {
                Text(title, color = content, style = MaterialTheme.typography.titleMedium, fontSize = metrics.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!supporting.isNullOrEmpty()) {
                    Text(supporting, color = secondary, style = MaterialTheme.typography.bodyMedium, fontSize = metrics.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!trailing.isNullOrEmpty()) Text(trailing, color = secondary, fontSize = metrics.label, maxLines = 1)
            trailingContent?.invoke()
        }
    }
}

/** A text button for dialogs and screen actions. */
@Composable
fun TvTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val metrics = LocalChromeMetrics.current
    Box(
        modifier = modifier.defaultMinSize(minWidth = 96.dp, minHeight = metrics.control)
            .combinedClickable(interactionSource = interaction, indication = null, enabled = enabled,
                role = Role.Button, onClick = onClick)
            .tvFocusScale(focused, pressed, TvFocusScale.CHIP)
            .background(if (enabled) TvControlColors.surface(focused, hovered, pressed) else TvControlColors.Disabled, CircleShape)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) TvControlColors.content(focused || pressed) else Color.Gray,
            style = MaterialTheme.typography.labelLarge, fontSize = metrics.label, maxLines = 1)
    }
}

/**
 * A single-line text field with a visible focus border; [password] hides the characters and [uri]
 * asks for the keyboard layout made for addresses.
 */
@Composable
fun TvTextField(
    state: TextFieldState,
    hint: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    uri: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val metrics = LocalChromeMetrics.current
    val shape = RoundedCornerShape(10.dp)
    val fieldModifier = modifier.fillMaxWidth().semantics { contentDescription = hint }
    val style = TextStyle(color = Color.White, fontSize = metrics.body)
    val decorator = TextFieldDecorator { inner ->
            Box(
                Modifier.fillMaxWidth().defaultMinSize(minHeight = metrics.row)
                    // Focus means typing here: the dark field with an outline keeps the cursor visible.
                    .background(TvControlColors.surface(false, hovered), shape)
                    .then(if (focused) Modifier.border(2.dp, TvControlColors.BorderFocused, shape) else Modifier)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (state.text.isEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = metrics.body, maxLines = 1)
                inner()
            }
    }
    if (password) {
        BasicSecureTextField(
            state = state,
            modifier = fieldModifier,
            textStyle = style,
            interactionSource = interaction,
            cursorBrush = SolidColor(Color.White),
            textObfuscationMode = TextObfuscationMode.Hidden,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            decorator = decorator,
        )
    } else {
        BasicTextField(
            state = state,
            modifier = fieldModifier,
            lineLimits = TextFieldLineLimits.SingleLine,
            interactionSource = interaction,
            textStyle = style,
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = if (uri) KeyboardOptions(keyboardType = KeyboardType.Uri) else KeyboardOptions.Default,
            decorator = decorator,
        )
    }
}

/** A day heading in a dated list; read as a heading and never a focus stop. */
@Composable
fun TvDayHeader(text: String, modifier: Modifier = Modifier) {
    Text(text, color = colorResource(R.color.brand), fontSize = 14.sp,
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() })
}

/** The name of a full-screen list, read as a heading; it lines up with the text of the rows below. */
@Composable
fun TvScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall, maxLines = 1,
        overflow = TextOverflow.Ellipsis, modifier = modifier.padding(start = 16.dp).semantics { heading() })
}

/** An empty list: what it would hold, and why it is blank. [tag] is on the text. */
@Composable
fun TvEmptyState(symbol: TvSymbol, text: String, tag: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TvSymbolIcon(symbol, Modifier.size(48.dp), tint = Color.Gray)
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.testTag(tag))
    }
}
