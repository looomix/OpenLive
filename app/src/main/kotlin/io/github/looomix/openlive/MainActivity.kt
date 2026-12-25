package io.github.looomix.openlive

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.looomix.openlive.feature.live.LiveScreen
import io.github.looomix.openlive.feature.live.LiveViewModel
import io.github.looomix.openlive.feature.live.SourcesScreen
import io.github.looomix.openlive.feature.live.SourcesViewModel
import io.github.looomix.openlive.ui.theme.OpenLiveTheme

private const val ROUTE_LIVE = "live"
private const val ROUTE_SOURCES = "sources"

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as OpenLiveApp).container
        val app = application

        setContent {
            OpenLiveTheme {
                // 两个 ViewModel 都挂在 Activity 作用域：切换页面不会打断导入，播放由 LiveViewModel 依据页面可见性自行暂停/恢复。
                val liveViewModel = viewModel<LiveViewModel>(
                    factory = LiveViewModel.factory(
                        application = app,
                        channelRepository = container.channelRepository,
                        epgRepository = container.epgRepository,
                        playbackMemory = container.playbackMemory,
                    ),
                )
                val sourcesViewModel = viewModel<SourcesViewModel>(
                    factory = SourcesViewModel.factory(
                        application = app,
                        subscriptionRepository = container.subscriptionRepository,
                        channelRepository = container.channelRepository,
                        importer = container.sourceImporter,
                        presetFlag = container.presetFlag,
                    ),
                )

                var route by rememberSaveable { mutableStateOf(ROUTE_LIVE) }
                val presetStatus by container.presetStatus.collectAsStateWithLifecycle()

                BackHandler(enabled = route != ROUTE_LIVE) {
                    route = ROUTE_LIVE
                }

                // targetSdk 35 强制 edge-to-edge：内容避开状态栏 / 刘海 / 导航栏（背景仍延伸到系统栏下方）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                ) {
                    when (route) {
                        ROUTE_SOURCES -> SourcesScreen(
                            viewModel = sourcesViewModel,
                            onBack = { route = ROUTE_LIVE },
                            presetStatus = presetStatus,
                        )

                        else -> LiveScreen(
                            viewModel = liveViewModel,
                            onOpenSources = { route = ROUTE_SOURCES },
                            presetStatus = presetStatus,
                        )
                    }
                }
            }
        }
    }
}