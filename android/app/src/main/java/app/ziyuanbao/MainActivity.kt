package app.ziyuanbao

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import app.ziyuanbao.ui.RootScreen
import app.ziyuanbao.ui.theme.IdjTheme
import app.ziyuanbao.ui.theme.IdjThemeColors
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

object PipHost {
    val isInPip = mutableStateOf(false)
    var onUserLeaveHint: (() -> Unit)? = null
}

class MainActivity : ComponentActivity() {
    private var startedOnce = false
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val autoRefreshSubsRunnable = Runnable {
        IdjApp.instance.plugins.autoRefreshSubscriptionsIfNeeded()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (app.ziyuanbao.ui.tv.TvModePrefs.shouldRedirectToTv(this, intent)) {
            app.ziyuanbao.ui.tv.TvModePrefs.openTvActivity(this)
            return
        }
        enableEdgeToEdge()
        val defaultOrientation = app.ziyuanbao.ui.player.defaultAppOrientation(this)
        if (requestedOrientation != defaultOrientation) runCatching { requestedOrientation = defaultOrientation }
        if(BuildConfig.DEBUG) {
            app.ziyuanbao.ui.UiEvidence.keepChrome=intent?.getBooleanExtra("qaKeepChrome",false) ?: false
            app.ziyuanbao.ui.UiEvidence.page=intent?.getStringExtra("qaPage").orEmpty()
            if(app.ziyuanbao.ui.UiEvidence.page=="novel")app.ziyuanbao.ui.home.HomeJump.label="小说"
            app.ziyuanbao.ui.UiEvidence.panel=intent?.getStringExtra("qaPanel")
            app.ziyuanbao.ui.UiEvidence.scroll=intent?.getBooleanExtra("qaScroll",false) ?: false
            app.ziyuanbao.ui.UiEvidence.landscape=intent?.getBooleanExtra("qaLandscape",false) ?: false
            app.ziyuanbao.ui.UiEvidence.switchEpisode=intent?.getBooleanExtra("qaSwitch",false) ?: false
        }
        app.ziyuanbao.ui.components.GlassRenderSafety.beginStartupRenderProbe()
        setContent {
            IdjTheme {
                Surface(Modifier.fillMaxSize(), color = IdjThemeColors.bg) {
                    RootScreen(initialRoute = intent?.getStringExtra("route"))
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        mainHandler.removeCallbacks(autoRefreshSubsRunnable)
        if (!startedOnce) {
            startedOnce = true
            mainHandler.postDelayed(autoRefreshSubsRunnable, 2_500L)
            lifecycleScope.launch {
                val rss = IdjApp.instance.rssRepository
                if (rss.feeds.isNotEmpty()) rss.refresh()
            }
        } else {
            IdjApp.instance.plugins.autoRefreshSubscriptionsIfNeeded()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        PipHost.onUserLeaveHint?.invoke()
    }

    override fun onStop() {
        super.onStop()
        mainHandler.removeCallbacks(autoRefreshSubsRunnable)
        app.ziyuanbao.ui.components.GlassRenderSafety.cancelPendingStartupProbe()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!app.ziyuanbao.ui.player.isPlayerWindowActive()) {
            val want = app.ziyuanbao.ui.player.defaultAppOrientation(newConfig.smallestScreenWidthDp)
            if (requestedOrientation != want) runCatching { requestedOrientation = want }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipHost.isInPip.value = isInPictureInPictureMode
    }
}
