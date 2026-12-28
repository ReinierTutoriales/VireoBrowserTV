package com.reiniertutoriales.vireobrowsertv.activity.downloads

import android.os.Bundle
import com.reiniertutoriales.vireobrowsertv.activity.hideFromRecents

// Active private download tasks live in the private process alongside their local service.
class IncognitoDownloadsActivity : DownloadsActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideFromRecents()
    }
}
