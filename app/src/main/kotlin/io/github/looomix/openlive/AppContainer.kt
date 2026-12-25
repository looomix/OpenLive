package io.github.looomix.openlive

import android.content.Context
import io.github.looomix.openlive.core.data.AndroidSourceFetcher
import io.github.looomix.openlive.core.data.ChannelRepository
import io.github.looomix.openlive.core.data.EpgRepository
import io.github.looomix.openlive.core.data.ImportCoordinator
import io.github.looomix.openlive.core.data.OpenLiveDatabase
import io.github.looomix.openlive.core.data.PlaybackMemory
import io.github.looomix.openlive.core.data.PresetFlag
import io.github.looomix.openlive.core.data.PresetSeeder
import io.github.looomix.openlive.core.data.PresetStatus
import io.github.looomix.openlive.core.data.RoomChannelRepository
import io.github.looomix.openlive.core.data.RoomEpgRepository
import io.github.looomix.openlive.core.data.RoomSubscriptionRepository
import io.github.looomix.openlive.core.data.SharedPrefsPresetFlag
import io.github.looomix.openlive.core.data.SourceFetcher
import io.github.looomix.openlive.core.data.SourceStatsStore
import io.github.looomix.openlive.core.data.SourceImporter
import io.github.looomix.openlive.core.data.SubscriptionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 手写依赖注入容器。
 *
 * 装配：Room 数据库、三个仓库、播放记忆、源拉取器、导入协调器；
 * 播放器实例由 LiveViewModel 持有并随其生命周期释放。
 * 内置源首次导入在应用级作用域执行（不随页面切换取消），进度通过 [presetStatus] 暴露给界面。
 */
class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext
    private val database: OpenLiveDatabase = OpenLiveDatabase.create(appContext)
    private val liveDao = database.liveDao()

    val channelRepository: ChannelRepository = RoomChannelRepository(database)
    val subscriptionRepository: SubscriptionRepository = RoomSubscriptionRepository(liveDao)
    val epgRepository: EpgRepository = RoomEpgRepository(liveDao)

    val playbackMemory: PlaybackMemory = PlaybackMemory(appContext)

    private val sourceFetcher: SourceFetcher = AndroidSourceFetcher(appContext)

    /** 手动导入、刷新、删除与内置源首次导入共用，保证同一时间只有一个写库操作。 */
    private val importCoordinator = ImportCoordinator()

    val sourceImporter: SourceImporter = SourceImporter(
        fetcher = sourceFetcher,
        subscriptionRepository = subscriptionRepository,
        channelRepository = channelRepository,
        epgRepository = epgRepository,
        coordinator = importCoordinator,
    )

    val presetFlag: PresetFlag = SharedPrefsPresetFlag(appContext)

    /** 最近一次源导入的频道数/线路数/成功状态，内置源与手动刷新共用。 */
    val sourceStatsStore: SourceStatsStore = SourceStatsStore(appContext)

    private val presetSeeder = PresetSeeder(
        subscriptionRepository = subscriptionRepository,
        importer = sourceImporter,
        flag = presetFlag,
        onOutcome = { preset, outcome -> sourceStatsStore.record(preset.id, outcome) },
    )

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _presetStatus = MutableStateFlow<PresetStatus>(PresetStatus.Idle)
    val presetStatus: StateFlow<PresetStatus> = _presetStatus.asStateFlow()

    /** 在 Application.onCreate 中调用一次：首次启动自动导入内置直播源与节目单。 */
    fun startPresetSeeding() {
        appScope.launch {
            presetSeeder.seedIfNeeded { status -> _presetStatus.value = status }
        }
    }
}