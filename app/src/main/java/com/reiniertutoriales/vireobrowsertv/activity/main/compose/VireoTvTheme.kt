package com.reiniertutoriales.vireobrowsertv.activity.main.compose

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.res.colorResource
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.reiniertutoriales.vireobrowsertv.AppContext
import com.reiniertutoriales.vireobrowsertv.R
import com.reiniertutoriales.vireobrowsertv.utils.forgetTyping

/** TV Material 3 dark scheme on the app's AMOLED colors (res/values/colors.xml), with [ChromeMetrics]. */
@Composable
fun VireoTvTheme(content: @Composable () -> Unit) {
    val black = colorResource(R.color.background)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = colorResource(R.color.brand_foreground),
            onPrimary = colorResource(R.color.brand_on_primary),
            primaryContainer = colorResource(R.color.brand_container),
            onPrimaryContainer = colorResource(R.color.brand_on_container),
            background = black,
            onBackground = colorResource(R.color.on_surface),
            surface = black,
            onSurface = colorResource(R.color.on_surface),
            surfaceVariant = colorResource(R.color.surface_variant),
            onSurfaceVariant = colorResource(R.color.on_surface_variant),
        ),
    ) {
        ProvideChromeMetrics {
            if (AppContext.config.privateBrowsing) PrivateKeyboard(content) else content()
        }
    }
}

/** The browser's own text fields in private mode, like its pages: the keyboard learns nothing from them. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PrivateKeyboard(content: @Composable () -> Unit) = InterceptPlatformTextInput(
    interceptor = { request, next ->
        next.startInputMethod(object : PlatformTextInputMethodRequest {
            override fun createInputConnection(outAttributes: EditorInfo): InputConnection =
                request.createInputConnection(outAttributes).also { outAttributes.forgetTyping() }
        })
    },
    content = content,
)
