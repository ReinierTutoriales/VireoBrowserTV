package com.reiniertutoriales.vireobrowsertv.activity.main.compose

import android.content.Context
import android.content.DialogInterface
import android.view.KeyEvent
import androidx.activity.ComponentDialog
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.reiniertutoriales.vireobrowsertv.R

/**
 * The app's dialog: a Compose panel in a [ComponentDialog], built like an AlertDialog so existing
 * flows keep their callbacks. Back cancels it unless it is not cancelable. Initial focus follows
 * AlertDialog's default: the checked or first option, else the first field, else the neutral or
 * negative button (the safe answer), else the positive one.
 */
class TvDialog private constructor(context: Context, private val spec: Spec) :
    ComponentDialog(context, R.style.TvDialog) {

    /** A text field of the dialog; read its value with [fieldValue] in a button callback. */
    class Field(@StringRes val hint: Int, val password: Boolean = false, val uri: Boolean = false)

    private class Button(val text: CharSequence, val onClick: DialogInterface.OnClickListener?)

    private class Spec(
        val title: CharSequence?,
        val message: CharSequence?,
        val items: List<CharSequence>,
        val onItem: DialogInterface.OnClickListener?,
        val checked: Int,
        val fields: List<Field>,
        val buttons: Map<Int, Button>,
        val validate: ((TvDialog) -> CharSequence?)?,
    )

    private val values = List(spec.fields.size) { TextFieldState() }

    /** Why the positive button was refused; shown under the fields until the text changes. */
    private var validationError by mutableStateOf<Pair<CharSequence, List<String>>?>(null)
    val error: CharSequence?
        get() = validationError?.let { (message, input) ->
            message.takeIf { values.map { it.text.toString() } == input }
        }

    /** Confirm keys whose press began in this dialog; see [dispatchKeyEvent]. */
    private val confirmKeysDown = HashSet<Int>()

    /**
     * A dialog opened by a long press appears while the remote key is still held: its repeats and
     * release would reach the focused option, which Compose's clickable would run. As a View does,
     * a confirm key only acts here when its press began here (repeat count 0).
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode in ConfirmKeys) when (event.action) {
            KeyEvent.ACTION_DOWN ->
                if (event.repeatCount == 0) confirmKeysDown += event.keyCode
                else if (event.keyCode !in confirmKeysDown) return true
            KeyEvent.ACTION_UP -> if (!confirmKeysDown.remove(event.keyCode)) return true
        }
        return super.dispatchKeyEvent(event.asComposeConfirm())
    }

    init {
        setContentView(ComposeView(context).apply {
            setContent { VireoTvTheme { Panel() } }
        })
    }

    /** The current text of field [index]. */
    fun fieldValue(index: Int): String = values[index].text.toString()

    /** Sets field [index] as if typed: for tests and for prefilled forms. */
    fun setFieldValue(index: Int, value: String) { values[index].setTextAndPlaceCursorAtEnd(value); validationError = null }

    /** The title and message shown. */
    val title: CharSequence? get() = spec.title
    val message: CharSequence? get() = spec.message

    /** The options shown, in order. */
    val items: List<CharSequence> get() = spec.items

    /** Chooses option [index], as a click on its row does: runs the callback, then dismisses. */
    fun choose(index: Int) {
        if (!isShowing) return
        spec.onItem?.onClick(this, index)
        dismiss()
    }

    /**
     * Presses button [which] (DialogInterface.BUTTON_*), as a click on it does. The positive button
     * first asks the validator; a refusal keeps the dialog open and shows its reason.
     */
    fun press(which: Int) {
        if (!isShowing) return
        val button = spec.buttons[which] ?: return
        if (which == DialogInterface.BUTTON_POSITIVE) spec.validate?.invoke(this)?.let { validationError = it to values.map { field -> field.text.toString() }; return }
        button.onClick?.onClick(this, which)
        dismiss()
    }

    @Composable
    private fun Panel() {
        LaunchedEffect(Unit) {
            snapshotFlow { validationError?.takeIf { error == null } }.collect { stale ->
                if (stale != null && validationError === stale && error == null) validationError = null
            }
        }
        val first = remember { FocusRequester() }
        val firstButton = ButtonOrder.firstOrNull { it in spec.buttons }
        val firstItem = spec.checked.takeIf { it in spec.items.indices } ?: 0
        val shape = RoundedCornerShape(dimensionResource(R.dimen.corner_panel))
        Column(
            Modifier.semantics { testTagsAsResourceId = true }.widthIn(min = 360.dp, max = 640.dp)
                .background(colorResource(R.color.surface_container), shape)
                .padding(24.dp),
        ) {
            spec.title?.let {
                Text(it.toString(), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge,
                    maxLines = if (spec.items.isEmpty()) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 12.dp))
            }
            spec.message?.let {
                Text(it.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())
                        .padding(bottom = 12.dp))
            }
            if (spec.items.isNotEmpty()) {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    spec.items.forEachIndexed { index, item ->
                        TvListRow(
                            title = item.toString(),
                            onClick = { choose(index) },
                            selected = index == spec.checked,
                            modifier = Modifier.padding(bottom = 4.dp).testTag("dialog_item_$index")
                                .then(if (index == firstItem) Modifier.focusRequester(first) else Modifier),
                        )
                    }
                }
            }
            spec.fields.forEachIndexed { index, field ->
                TvTextField(
                    state = values[index],
                    hint = context.getString(field.hint),
                    password = field.password,
                    uri = field.uri,
                    modifier = Modifier.padding(bottom = 10.dp).testTag("dialog_field_$index")
                        .then(if (index == 0 && spec.items.isEmpty()) Modifier.focusRequester(first) else Modifier),
                )
            }
            error?.let {
                Text(it.toString(), color = ErrorColor, fontSize = 15.sp,
                    modifier = Modifier.padding(bottom = 8.dp).testTag("dialog_error"))
            }
            if (spec.buttons.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                    for (which in ButtonOrder) {
                        val button = spec.buttons[which] ?: continue
                        val takesFocus = spec.items.isEmpty() && spec.fields.isEmpty() && which == firstButton
                        TvTextButton(
                            text = button.text.toString(),
                            onClick = { press(which) },
                            modifier = Modifier.testTag("dialog_button_$which")
                                .then(if (takesFocus) Modifier.focusRequester(first) else Modifier),
                        )
                    }
                }
            }
        }
        if (spec.items.isNotEmpty() || spec.fields.isNotEmpty() || firstButton != null) {
            LaunchedEffect(Unit) { first.requestFocus() }
        }
    }

    /** Same calls as AlertDialog.Builder for the parts the app uses. */
    class Builder(private val context: Context) {
        private var title: CharSequence? = null
        private var message: CharSequence? = null
        private var items: List<CharSequence> = emptyList()
        private var onItem: DialogInterface.OnClickListener? = null
        private var checked = -1
        private var fields: List<Field> = emptyList()
        private val buttons = linkedMapOf<Int, Button>()
        private var cancelable = true
        private var onDismiss: DialogInterface.OnDismissListener? = null
        private var onCancel: DialogInterface.OnCancelListener? = null
        private var onKey: DialogInterface.OnKeyListener? = null
        private var validate: ((TvDialog) -> CharSequence?)? = null

        fun setTitle(@StringRes text: Int) = apply { title = context.getText(text) }
        fun setTitle(text: CharSequence?) = apply { title = text }
        fun setMessage(@StringRes text: Int) = apply { message = context.getText(text) }
        fun setMessage(text: CharSequence?) = apply { message = text }
        fun setItems(options: Array<out CharSequence>, listener: DialogInterface.OnClickListener?) =
            apply { items = options.toList(); onItem = listener }
        fun setItems(@ArrayRes options: Int, listener: DialogInterface.OnClickListener?) =
            setItems(context.resources.getTextArray(options), listener)
        /** Options with the current one marked; focus starts on it. */
        fun setSingleChoiceItems(@ArrayRes options: Int, checkedItem: Int, listener: DialogInterface.OnClickListener?) =
            setItems(options, listener).also { checked = checkedItem }
        fun setSingleChoiceItems(options: Array<out CharSequence>, checkedItem: Int, listener: DialogInterface.OnClickListener?) =
            setItems(options, listener).also { checked = checkedItem }
        fun setFields(vararg field: Field) = apply { fields = field.toList() }
        fun setPositiveButton(@StringRes text: Int, listener: DialogInterface.OnClickListener?) =
            setPositiveButton(context.getText(text), listener)
        fun setPositiveButton(text: CharSequence, listener: DialogInterface.OnClickListener?) =
            apply { buttons[DialogInterface.BUTTON_POSITIVE] = Button(text, listener) }
        fun setNegativeButton(@StringRes text: Int, listener: DialogInterface.OnClickListener?) =
            setNegativeButton(context.getText(text), listener)
        fun setNegativeButton(text: CharSequence, listener: DialogInterface.OnClickListener?) =
            apply { buttons[DialogInterface.BUTTON_NEGATIVE] = Button(text, listener) }
        fun setNeutralButton(@StringRes text: Int, listener: DialogInterface.OnClickListener?) =
            setNeutralButton(context.getText(text), listener)
        fun setNeutralButton(text: CharSequence, listener: DialogInterface.OnClickListener?) =
            apply { buttons[DialogInterface.BUTTON_NEUTRAL] = Button(text, listener) }
        /** Checked before the positive button runs: a non-null reason keeps the dialog open. */
        fun setValidator(check: (TvDialog) -> CharSequence?) = apply { validate = check }
        fun setCancelable(value: Boolean) = apply { cancelable = value }
        fun setOnDismissListener(listener: DialogInterface.OnDismissListener?) = apply { onDismiss = listener }
        fun setOnCancelListener(listener: DialogInterface.OnCancelListener?) = apply { onCancel = listener }
        fun setOnKeyListener(listener: DialogInterface.OnKeyListener?) = apply { onKey = listener }

        fun create(): TvDialog = TvDialog(context, Spec(title, message, items, onItem, checked, fields, buttons.toMap(), validate)).also {
            it.setCancelable(cancelable)
            it.setOnDismissListener(onDismiss)
            it.setOnCancelListener(onCancel)
            onKey?.let(it::setOnKeyListener)
        }

        fun show(): TvDialog = create().also { it.show() }
    }
}

/** Readable on the black panel (contrast above 4.5:1). */
private val ErrorColor = Color(0xFFFF8A80)

private val ButtonOrder = listOf(
    DialogInterface.BUTTON_NEUTRAL, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_POSITIVE,
)

/** Compose clickable handles D-pad center. Keep the original key for tracking held presses. */
internal fun KeyEvent.asComposeConfirm(): KeyEvent {
    if (keyCode != KeyEvent.KEYCODE_BUTTON_A) return this
    return KeyEvent(downTime, eventTime, action, KeyEvent.KEYCODE_DPAD_CENTER, repeatCount,
        metaState, deviceId, scanCode, flags, source)
}

/** The keys Compose's clickable and gamepads treat as a confirm press. */
internal val ConfirmKeys = setOf(
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
    KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_BUTTON_A,
)
