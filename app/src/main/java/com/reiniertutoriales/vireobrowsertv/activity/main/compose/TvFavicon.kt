package com.reiniertutoriales.vireobrowsertv.activity.main.compose

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.core.net.toUri
import com.reiniertutoriales.vireobrowsertv.Config
import com.reiniertutoriales.vireobrowsertv.R
import com.reiniertutoriales.vireobrowsertv.singleton.Favicons

/**
 * The stored site icon of [url], or a globe tinted [tint]. Opening a list does not contact sites.
 * The home page shows the app icon.
 */
@Composable
fun TvFavicon(url: String?, modifier: Modifier = Modifier, tint: Color = tvContentColor()) {
    val home = url == Config.HOME_PAGE_URL || url == Config.HOME_URL_ALIAS
    val initial = remember(url) {
        if (home || url == null) null else runCatching { url.toUri().host }.getOrNull()?.let(Favicons::cached)
    }
    var icon by remember(url) { mutableStateOf<Bitmap?>(initial) }
    if (!home && url != null && icon == null) LaunchedEffect(url) { icon = Favicons.stored(url) }
    val loaded = icon
    when {
        home -> Image(painterResource(R.drawable.brand_symbol), contentDescription = null, modifier = modifier)
        loaded != null -> Image(loaded.asImageBitmap(), contentDescription = null, modifier = modifier)
        else -> TvSymbolIcon(TvSymbol.Globe, modifier, tint = tint)
    }
}
