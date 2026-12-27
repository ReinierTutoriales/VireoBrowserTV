package com.reiniertutoriales.vireobrowsertv.activity.main.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Surfaces and contents of the native controls, as in TV Material: tonal fills instead of outlines
 * at rest, and an inverted (light) fill for the D-pad focus, readable from across the room. Hover
 * (mouse or pointer remote) is only a lighter tone. The page backdrop stays black.
 */
internal object TvControlColors {
    val Idle = Color(0xFF2A2A2A)
    val Hovered = Color(0xFF3A3A3A)
    val Focused = Color(0xFFF2F2F2)
    val Pressed = Color(0xFFCFCFCF)
    /** The current item of a list (selected tab, chosen option) while not focused. */
    val Selected = Color(0xFF424242)
    val Disabled = Color(0xFF151515)
    /** Cards keep a dark container and take an outline on focus, as TV Material's CardDefaults. */
    val Card = Color(0xFF1F1F1F)
    val CardFocused = Color(0xFF2A2A2A)
    val BorderFocused = Color.White

    val Content = Color(0xFFF2F2F2)
    val SecondaryContent = Color(0xFFB5B5B5)
    val FocusedContent = Color(0xFF1A1A1A)
    val FocusedSecondaryContent = Color(0xFF474747)

    /** [rest] is the fill without interaction: list rows and menu buttons show their panel through it. */
    fun surface(focused: Boolean, hovered: Boolean, pressed: Boolean = false, rest: Color = Idle) = when {
        pressed -> Pressed
        focused -> Focused
        hovered -> Hovered
        else -> rest
    }

    fun content(inverted: Boolean) = if (inverted) FocusedContent else Content
}

/** True inside a control drawn on the light focused surface, so its contents pick the dark tones. */
internal val LocalTvInverted = compositionLocalOf { false }

/** Main and secondary text and icon colors for the surface they are drawn on. */
@Composable
internal fun tvContentColor() = TvControlColors.content(LocalTvInverted.current)

@Composable
internal fun tvSecondaryColor() =
    if (LocalTvInverted.current) TvControlColors.FocusedSecondaryContent else TvControlColors.SecondaryContent
