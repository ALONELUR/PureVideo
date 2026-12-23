package dev.njzy.purevideo.platform

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import dev.njzy.purevideo.core.offline.EXTRA_OFFLINE_TASK_ID
import dev.njzy.purevideo.core.offline.EXTRA_OPEN_OFFLINE_DOWNLOADS
import dev.njzy.purevideo.core.offline.OfflineDownloadManager
import dev.njzy.purevideo.core.offline.parseOfflineDeepLink

class LaunchActivity : SpatialLaunchActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Enable wide color gamut + HDR window color mode on B3110 Micro-OLED (PXR-HWUI enableWideColorSpace[1])
        runCatching {
            window.colorMode = ActivityInfo.COLOR_MODE_HDR
        }.onFailure {
            runCatching { window.colorMode = ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT }
        }
        handleOfflineDeepLinkIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOfflineDeepLinkIntent(intent)
    }

    private fun handleOfflineDeepLinkIntent(intent: Intent?) {
        if (intent == null) return
        val deepLink =
            parseOfflineDeepLink(
                openFlag = intent.getBooleanExtra(EXTRA_OPEN_OFFLINE_DOWNLOADS, false),
                taskId = intent.getStringExtra(EXTRA_OFFLINE_TASK_ID),
            )
        if (deepLink != null) {
            OfflineDownloadManager.publishDeepLink(deepLink)
            intent.removeExtra(EXTRA_OPEN_OFFLINE_DOWNLOADS)
            intent.removeExtra(EXTRA_OFFLINE_TASK_ID)
        }
    }
}
