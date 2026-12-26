package com.reiniertutoriales.vireobrowsertv.activity.main.compose

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/** How much a control grows while focused: the steps of the TV focus system, smaller for larger controls. */
internal object TvFocusScale {
    const val CONTROL = 1.1f
    /** The focused scale of TV Material's CardDefaults. */
    const val CARD = 1.1f
    const val CHIP = 1.05f
    const val ROW = 1.025f
    const val DURATION_MS = 120
}

/**
 * Grows the drawing after this modifier while the control is focused; a press returns it to its
 * size, as TV Material does. Place it after `clickable`: focus search, clicks and accessibility
 * then keep the unscaled bounds. Only the layer changes, so the animation neither recomposes nor
 * lays out, and Compose skips it when the system animations are off.
 */
@Composable
internal fun Modifier.tvFocusScale(focused: Boolean, pressed: Boolean, scale: Float): Modifier {
    val current = animateFloatAsState(if (focused && !pressed) scale else 1f, tween(TvFocusScale.DURATION_MS), label = "tv-focus-scale")
    return graphicsLayer {
        scaleX = current.value
        scaleY = current.value
    }
}
