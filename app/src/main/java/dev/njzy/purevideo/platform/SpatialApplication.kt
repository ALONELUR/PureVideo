package dev.njzy.purevideo.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import dev.njzy.purevideo.core.source.pureVideoAppVersion
import dev.njzy.purevideo.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
                ?.substringBefore('-')
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()?.let { pureVideoAppVersion = it }
        androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
        launch(::mainApp)
    }
}
