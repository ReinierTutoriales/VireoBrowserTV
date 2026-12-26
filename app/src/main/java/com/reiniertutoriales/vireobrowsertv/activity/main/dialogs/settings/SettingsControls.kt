package com.reiniertutoriales.vireobrowsertv.activity.main.dialogs.settings

import android.content.Context
import android.content.DialogInterface
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.reiniertutoriales.vireobrowsertv.R
import com.reiniertutoriales.vireobrowsertv.activity.main.compose.LocalChromeMetrics
import com.reiniertutoriales.vireobrowsertv.activity.main.compose.LocalTvInverted
import com.reiniertutoriales.vireobrowsertv.activity.main.compose.TvDialog
import com.reiniertutoriales.vireobrowsertv.activity.main.compose.TvListRow

/*
 * Settings rows. Each row is one column stop, so the D-pad order is the order of the calls; headings
 * and information text are never focus stops.
 */

private val RowGap = Modifier.padding(bottom = 6.dp)

/** A heading that groups the rows after it; read as a heading by accessibility. */
@Composable
internal fun SettingsSection(@StringRes title: Int) {
    val metrics = LocalChromeMetrics.current
    Text(stringResource(title), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = metrics.gap * 2, bottom = metrics.gap, start = metrics.gap / 2)
            .semantics { heading() })
}

/** Read-only text between rows. */
@Composable
internal fun SettingsInfo(text: String, modifier: Modifier = Modifier) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, modifier = modifier.padding(start = 4.dp, bottom = 10.dp))
}

/** A row that opens or runs something; [value] is shown below the title. */
@Composable
internal fun SettingsValue(title: String, value: String?, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TvListRow(title = title, supporting = value, onClick = onClick, modifier = modifier.then(RowGap).testTag(tag))
}

/** A list choice: the row shows the chosen option and opens a dialog with the current one marked. */
@Composable
internal fun SettingsChoice(context: Context, @StringRes title: Int, tag: String, options: Array<String>,
                            selected: Int, modifier: Modifier = Modifier, onSelected: (Int) -> Unit) {
    SettingsValue(stringResource(title), options.getOrNull(selected), tag, modifier) {
        TvDialog.Builder(context)
            .setTitle(title)
            .setSingleChoiceItems(options, selected) { _, which -> if (which != selected) onSelected(which) }
            .show()
    }
}

/**
 * A text value edited in a dialog, so passing the row with the D-pad never opens the keyboard.
 * [onChanged] receives the confirmed text.
 */
@Composable
internal fun SettingsText(context: Context, @StringRes title: Int, @StringRes hint: Int, tag: String,
                          value: String, onChanged: (String) -> Unit) {
    SettingsValue(stringResource(title), value, tag) { editText(context, title, hint, value, onChanged) }
}

/** Opens the editor of a text value prefilled with [value]. */
internal fun editText(context: Context, @StringRes title: Int, @StringRes hint: Int, value: String,
                      onChanged: (String) -> Unit) {
    TvDialog.Builder(context)
        .setTitle(title)
        .setFields(TvDialog.Field(hint))
        .setPositiveButton(android.R.string.ok) { dialog, _ -> onChanged((dialog as TvDialog).fieldValue(0)) }
        .setNegativeButton(android.R.string.cancel, null)
        .create()
        .apply { setFieldValue(0, value) }
        .show()
}

/** An on/off row: activating it flips [checked]. */
@Composable
internal fun SettingsToggle(@StringRes title: Int, tag: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
    TvListRow(
        title = stringResource(title),
        onClick = { onChanged(!checked) },
        role = Role.Switch,
        modifier = RowGap.testTag(tag).semantics { toggleableState = ToggleableState(checked) },
        trailingContent = { SwitchMark(checked) },
    )
}

/** The accent of a row's control: dark on the light focused row, where the light brand color would fade. */
@Composable
private fun accentOnRow() =
    if (LocalTvInverted.current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.primary

@Composable
private fun SwitchMark(checked: Boolean) {
    val inverted = LocalTvInverted.current
    val track = if (checked) accentOnRow() else if (inverted) Color.Gray else Color(0xFF5C5C5C)
    val thumb = if (inverted) Color.White else if (checked) MaterialTheme.colorScheme.onPrimary else Color.LightGray
    Box(Modifier.width(44.dp).height(24.dp).background(track, CircleShape).padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.size(18.dp).background(thumb, CircleShape))
    }
}

/**
 * A value in [min]..[max]: D-pad Left and Right change it by [step] following visual fill order;
 * a tap or click on the track sets it at that point. [label] prints the value beside the track.
 */
@Composable
internal fun SettingsSlider(@StringRes title: Int, tag: String, min: Int, max: Int, value: Int, step: Int,
                            label: (Int) -> String, onChanged: (Int) -> Unit) {
    fun set(next: Int) = next.coerceIn(min, max).let { if (it != value) onChanged(it) }
    val currentSet = rememberUpdatedState<(Int) -> Unit> { set(it) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val signedStep = if (rtl) -step else step
    val metrics = LocalChromeMetrics.current
    val trackWidth = if (metrics.stacked) metrics.row * 2 else metrics.gap * 20
    val valueLabel = label(value)
    TvListRow(
        title = stringResource(title),
        supporting = if (metrics.stacked) valueLabel else null,
        trailing = if (metrics.stacked) null else valueLabel,
        onClick = {},
        modifier = RowGap.testTag(tag)
            .onKeyEvent { event ->
                val delta = when (event.key) {
                    Key.DirectionLeft -> -signedStep
                    Key.DirectionRight -> signedStep
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) set(value + delta)
                true
            }
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), min.toFloat()..max.toFloat())
                setProgress { target -> set(Math.round(target)); true }
            },
        trailingContent = {
            val fraction = (value - min).toFloat() / (max - min)
            Box(Modifier.width(trackWidth).height(metrics.row / 2).pointerInput(min, max, rtl) {
                detectTapGestures { offset ->
                    val ratio = if (rtl) 1f - offset.x / size.width else offset.x / size.width
                    currentSet.value(min + Math.round(ratio * (max - min)))
                }
            }, contentAlignment = Alignment.CenterStart) {
                val shape = RoundedCornerShape(3.dp)
                Box(Modifier.fillMaxWidth().height(6.dp).background(if (LocalTvInverted.current) Color(0xFFB0B0B0) else Color(0xFF5C5C5C), shape))
                Box(Modifier.fillMaxWidth(fraction).height(6.dp).background(accentOnRow(), shape))
            }
        },
    )
}

/** Runs [onConfirmed] after the warning is accepted, [onCancelled] when it is refused or dismissed. */
internal fun confirmWarning(context: Context, @StringRes title: Int, @StringRes message: Int,
                            onConfirmed: () -> Unit, onCancelled: () -> Unit) {
    TvDialog.Builder(context)
        .setTitle(title)
        .setMessage(message)
        .setPositiveButton(android.R.string.ok) { _, _ -> onConfirmed() }
        .setNegativeButton(R.string.action_cancel) { _, _ -> onCancelled() }
        .setOnCancelListener(DialogInterface.OnCancelListener { onCancelled() })
        .show()
}
