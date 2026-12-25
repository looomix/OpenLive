package io.github.looomix.openlive.feature.live

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import io.github.looomix.openlive.core.data.PresetStatus
import io.github.looomix.openlive.core.model.Channel
import io.github.looomix.openlive.core.player.PlaybackController
import io.github.looomix.openlive.core.player.PlaybackFailure
import io.github.looomix.openlive.core.player.PlaybackStatus
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 直播页入口。
 *
 * 三种形态共用一套状态与频道数据：
 * - 手机：上方 16:9 播放卡 + 当前频道/节目单卡片 + 搜索/分组 + 频道列表（圆角卡片、状态指示）；
 * - TV（uiMode = TELEVISION）：全屏视频为底，左侧半透明频道面板（分组 + 频道列表）+ 顶部频道/节目信息与底部操作，
 *   布局参考电视家的「左侧选台 + 全屏播放」；遥控器方向键移动焦点，确认键换台；
 * - 宽屏平板：左侧频道面板 + 右侧大播放区。
 */
@Composable
fun LiveScreen(
    viewModel: LiveViewModel,
    onOpenSources: () -> Unit,
    presetStatus: PresetStatus = PresetStatus.Idle,
    modifier: Modifier = Modifier,
) {
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val selectedChannelId by viewModel.selectedChannelId.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val nowNext by viewModel.nowNext.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current

    // 进入直播页恢复上次频道；页面销毁（去源管理页）时暂停播放并保留缓冲
    LaunchedEffect(Unit) { viewModel.onLiveVisible() }
    DisposableEffect(Unit) {
        onDispose { viewModel.onLiveHidden() }
    }
    // 应用退到后台（按 Home / 切到其它 App）时暂停播放，回到前台再续播，避免无通知栏的后台出声
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onLiveVisible()
                Lifecycle.Event.ON_STOP -> viewModel.onLiveHidden()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val visibleChannels = remember(channels, filter) { ChannelFiltering.apply(channels, filter) }
    val groups = remember(channels) { ChannelFiltering.groups(channels) }
    val selectedChannel = channels.firstOrNull { it.id == selectedChannelId }

    if (channels.isEmpty()) {
        EmptyState(onImport = onOpenSources, presetStatus = presetStatus, modifier = modifier)
        return
    }

    val configuration = LocalConfiguration.current
    val isTv = configuration.uiMode and Configuration.UI_MODE_TYPE_MASK ==
        Configuration.UI_MODE_TYPE_TELEVISION
    val isWide = configuration.screenWidthDp >= 840
    val listState = rememberLazyListState()
    val selectedFocusRequester = remember { FocusRequester() }
    var isFullscreen by rememberSaveable { mutableStateOf(false) }
    var linesTarget by remember { mutableStateOf<Channel?>(null) }
    val channelNumbers = remember(channels) {
        channels.withIndex().associate { (index, channel) -> channel.id to (index + 1) }
    }

    val onSelectChannel: (String) -> Unit = { id ->
        focusManager.clearFocus()
        viewModel.selectChannel(id)
    }
    val onToggleFavoriteById: (String) -> Unit = { id -> viewModel.toggleFavorite(id) }
    val onStartPlay: () -> Unit = viewModel::startFirstPlay

    // 筛选条件变化时统一回到列表顶部；仅换台 / 恢复选中时才滚动到选中频道行
    LaunchedEffect(filter.query, filter.group, filter.favoriteOnly) {
        listState.scrollToItem(0)
    }
    LaunchedEffect(selectedChannelId) {
        val id = selectedChannelId ?: return@LaunchedEffect
        val index = visibleChannels.indexOfFirst { it.id == id }
        if (index >= 0) listState.scrollToItem((index - 1).coerceAtLeast(0))
    }
    // TV：进入页面 / 筛选变化 / 换台后把焦点落到当前频道行；当前频道被过滤掉时落到第一行
    LaunchedEffect(isTv, filter, selectedChannelId, visibleChannels.size) {
        if (isTv && visibleChannels.isNotEmpty()) {
            delay(80)
            val selectedIndex = visibleChannels.indexOfFirst { it.id == selectedChannelId }
            if (selectedIndex >= 0) {
                // 保证目标行已进入 LazyColumn 组合范围，否则 focusRequester 没有附着节点
                runCatching { listState.scrollToItem(selectedIndex.coerceAtLeast(0)) }
            }
            delay(160)
            runCatching { selectedFocusRequester.requestFocus() }
        }
    }
    // 全屏时返回键先退出全屏（TV 无全屏态）
    BackHandler(enabled = !isTv && isFullscreen) { isFullscreen = false }
    // 离开直播页（路由切到源管理）时退出全屏状态，下次进入保持普通页面
    DisposableEffect(Unit) {
        onDispose { isFullscreen = false }
    }

    Box(modifier = modifier.fillMaxSize().background(AppBackgroundBrush)) {
        if (!isTv && isFullscreen && selectedChannel != null) {
            FullscreenPlayer(
                channel = selectedChannel,
                playback = playback,
                mediaPlayer = viewModel.mediaPlayer,
                onStartPlay = onStartPlay,
                onRetry = viewModel::retry,
                onShowLines = { linesTarget = selectedChannel },
                onExit = { isFullscreen = false },
            )
        } else {
            when {
                isTv -> TvLiveLayout(
                    channels = visibleChannels,
                    totalChannels = channels.size,
                    groups = groups,
                    filter = filter,
                    selectedChannelId = selectedChannelId,
                    selectedChannel = selectedChannel,
                    playback = playback,
                    nowNext = nowNext,
                    listState = listState,
                    selectedFocusRequester = selectedFocusRequester,
                    channelNumbers = channelNumbers,
                    onQueryChange = viewModel::setQuery,
                    onSelectGroup = viewModel::selectGroup,
                    onToggleFavoriteOnly = viewModel::toggleFavoriteOnly,
                    onResetFilter = viewModel::resetFilter,
                    onSelectChannel = onSelectChannel,
                    onOpenSources = onOpenSources,
                    onToggleFavorite = { selectedChannel?.let { viewModel.toggleFavorite(it.id) } },
                    onToggleFavoriteById = onToggleFavoriteById,
                    onRetry = viewModel::retry,
                    onStartPlay = onStartPlay,
                    onShowLines = { selectedChannel?.let { linesTarget = it } },
                    mediaPlayer = viewModel.mediaPlayer,
                )

                isWide -> WideLiveLayout(
                    channels = visibleChannels,
                    totalChannels = channels.size,
                    groups = groups,
                    filter = filter,
                    selectedChannelId = selectedChannelId,
                    selectedChannel = selectedChannel,
                    playback = playback,
                    nowNext = nowNext,
                    listState = listState,
                    channelNumbers = channelNumbers,
                    onQueryChange = viewModel::setQuery,
                    onSelectGroup = viewModel::selectGroup,
                    onToggleFavoriteOnly = viewModel::toggleFavoriteOnly,
                    onResetFilter = viewModel::resetFilter,
                    onSelectChannel = onSelectChannel,
                    onOpenSources = onOpenSources,
                    onToggleFavorite = { selectedChannel?.let { viewModel.toggleFavorite(it.id) } },
                    onToggleFavoriteById = onToggleFavoriteById,
                    onRetry = viewModel::retry,
                    onStartPlay = onStartPlay,
                    onShowLines = { selectedChannel?.let { linesTarget = it } },
                    onEnterFullscreen = { isFullscreen = true },
                    mediaPlayer = viewModel.mediaPlayer,
                )

                else -> MobileLiveLayout(
                    channels = visibleChannels,
                    totalChannels = channels.size,
                    groups = groups,
                    filter = filter,
                    selectedChannelId = selectedChannelId,
                    selectedChannel = selectedChannel,
                    playback = playback,
                    nowNext = nowNext,
                    listState = listState,
                    channelNumbers = channelNumbers,
                    onQueryChange = viewModel::setQuery,
                    onSelectGroup = viewModel::selectGroup,
                    onToggleFavoriteOnly = viewModel::toggleFavoriteOnly,
                    onResetFilter = viewModel::resetFilter,
                    onSelectChannel = onSelectChannel,
                    onOpenSources = onOpenSources,
                    onToggleFavorite = { selectedChannel?.let { viewModel.toggleFavorite(it.id) } },
                    onToggleFavoriteById = onToggleFavoriteById,
                    onRetry = viewModel::retry,
                    onStartPlay = onStartPlay,
                    onShowLines = { selectedChannel?.let { linesTarget = it } },
                    onEnterFullscreen = { isFullscreen = true },
                    mediaPlayer = viewModel.mediaPlayer,
                )
            }
        }

        linesTarget?.let { channel ->
            LinesDialog(
                channel = channel,
                activeStreamId = playback.stream?.id,
                onSelect = { id ->
                    linesTarget = null
                    viewModel.selectStream(id)
                },
                onDismiss = { linesTarget = null },
            )
        }
    }
}

// ---------- 手机布局 ----------

@Composable
private fun MobileLiveLayout(
    channels: List<Channel>,
    totalChannels: Int,
    groups: List<String>,
    filter: LiveFilter,
    selectedChannelId: String?,
    selectedChannel: Channel?,
    playback: PlaybackUiState,
    nowNext: NowNext,
    listState: LazyListState,
    channelNumbers: Map<String, Int>,
    onQueryChange: (String) -> Unit,
    onSelectGroup: (String?) -> Unit,
    onToggleFavoriteOnly: () -> Unit,
    onResetFilter: () -> Unit,
    onSelectChannel: (String) -> Unit,
    onOpenSources: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleFavoriteById: (String) -> Unit,
    onRetry: () -> Unit,
    onStartPlay: () -> Unit,
    onShowLines: () -> Unit,
    onEnterFullscreen: () -> Unit,
    mediaPlayer: Player,
) {
    Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        // 输入法弹出时收起品牌栏/播放卡/当前频道面板，把空间让给搜索结果列表
        val density = LocalDensity.current
        val imeVisible = WindowInsets.ime.getBottom(density) > 0
        if (!imeVisible) {
            MobileTopBar(totalChannels = totalChannels, onOpenSources = onOpenSources)
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                PlayerCard(
                    player = mediaPlayer,
                    channel = selectedChannel,
                    playback = playback,
                    onRetry = onRetry,
                    onStartPlay = onStartPlay,
                    onShowLines = onShowLines,
                    onEnterFullscreen = onEnterFullscreen,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                )
            }
            NowPlayingPanel(
                channel = selectedChannel,
                playback = playback,
                nowNext = nowNext,
                onToggleFavorite = onToggleFavorite,
                onRetry = onRetry,
                onShowLines = onShowLines,
                compact = true,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
        }
        SearchField(
            value = filter.query,
            onValueChange = onQueryChange,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = if (imeVisible) 4.dp else 8.dp),
        )
        GroupChips(
            groups = groups,
            filter = filter,
            onSelectGroup = onSelectGroup,
            onToggleFavoriteOnly = onToggleFavoriteOnly,
            modifier = Modifier.padding(top = 2.dp),
        )
        ChannelList(
            channels = channels,
            selectedChannelId = selectedChannelId,
            playback = playback,
            listState = listState,
            channelNumbers = channelNumbers,
            onSelectChannel = onSelectChannel,
            onToggleFavorite = onToggleFavoriteById,
            emptyContent = {
                FilterEmptyState(onReset = onResetFilter)
            },
            modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 2.dp),
        )
    }
}

@Composable
private fun MobileTopBar(
    totalChannels: Int,
    onOpenSources: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 5.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BrandLockup(emblemSize = 26.dp, wordSize = 18.sp)
            Text(
                text = stringResource(R.string.live_channel_count, totalChannels),
                style = MaterialTheme.typography.labelSmall,
                color = OpenLiveColors.textSecondary,
                modifier = Modifier.padding(start = 34.dp),
            )
        }
        Surface(
            onClick = onOpenSources,
            shape = RoundedCornerShape(50),
            color = OpenLiveColors.cardElevated,
            border = BorderStroke(1.dp, OpenLiveColors.stroke),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = null,
                    tint = OpenLiveColors.accent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.live_sources_button),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

// ---------- 宽屏（平板）布局 ----------

@Composable
private fun WideLiveLayout(
    channels: List<Channel>,
    totalChannels: Int,
    groups: List<String>,
    filter: LiveFilter,
    selectedChannelId: String?,
    selectedChannel: Channel?,
    playback: PlaybackUiState,
    nowNext: NowNext,
    listState: LazyListState,
    channelNumbers: Map<String, Int>,
    onQueryChange: (String) -> Unit,
    onSelectGroup: (String?) -> Unit,
    onToggleFavoriteOnly: () -> Unit,
    onResetFilter: () -> Unit,
    onSelectChannel: (String) -> Unit,
    onOpenSources: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleFavoriteById: (String) -> Unit,
    onRetry: () -> Unit,
    onStartPlay: () -> Unit,
    onShowLines: () -> Unit,
    onEnterFullscreen: () -> Unit,
    mediaPlayer: Player,
) {
    Row(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        ChannelPanel(
            channels = channels,
            totalChannels = totalChannels,
            groups = groups,
            filter = filter,
            selectedChannelId = selectedChannelId,
            playback = playback,
            listState = listState,
            focusRequester = null,
            channelNumbers = channelNumbers,
            onQueryChange = onQueryChange,
            onSelectGroup = onSelectGroup,
            onToggleFavoriteOnly = onToggleFavoriteOnly,
            onResetFilter = onResetFilter,
            onSelectChannel = onSelectChannel,
            onToggleFavorite = onToggleFavoriteById,
            onOpenSources = onOpenSources,
            modifier = Modifier.width(360.dp).fillMaxHeight(),
        )
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PlayerCard(
                player = mediaPlayer,
                channel = selectedChannel,
                playback = playback,
                onRetry = onRetry,
                onStartPlay = onStartPlay,
                onShowLines = onShowLines,
                onEnterFullscreen = onEnterFullscreen,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            NowPlayingPanel(
                channel = selectedChannel,
                playback = playback,
                nowNext = nowNext,
                onToggleFavorite = onToggleFavorite,
                onRetry = onRetry,
                onShowLines = onShowLines,
            )
        }
    }
}

// ---------- TV 布局（电视家风格：全屏视频 + 左侧频道面板 + 叠加频道信息） ----------

@Composable
private fun TvLiveLayout(
    channels: List<Channel>,
    totalChannels: Int,
    groups: List<String>,
    filter: LiveFilter,
    selectedChannelId: String?,
    selectedChannel: Channel?,
    playback: PlaybackUiState,
    nowNext: NowNext,
    listState: LazyListState,
    selectedFocusRequester: FocusRequester,
    channelNumbers: Map<String, Int>,
    onQueryChange: (String) -> Unit,
    onSelectGroup: (String?) -> Unit,
    onToggleFavoriteOnly: () -> Unit,
    onResetFilter: () -> Unit,
    onSelectChannel: (String) -> Unit,
    onOpenSources: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleFavoriteById: (String) -> Unit,
    onRetry: () -> Unit,
    onStartPlay: () -> Unit,
    onShowLines: () -> Unit,
    mediaPlayer: Player,
) {
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        PlayerSurface(
            player = mediaPlayer,
            keepScreenOn = playback.status.isActive(),
            modifier = Modifier.fillMaxSize(),
        )

        // 顶部渐变信息层（从左侧面板右边开始，避免压住频道列表）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(OpenLiveColors.scrimTop, Color.Transparent),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 436.dp, top = 44.dp, end = 48.dp)
                .fillMaxWidth(0.78f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (playback.status is PlaybackStatus.Playing) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(OpenLiveColors.success, CircleShape),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = selectedChannel?.name ?: stringResource(R.string.live_no_channel),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                selectedChannel?.let { channel ->
                    Spacer(modifier = Modifier.width(12.dp))
                    TvPillButton(
                        text = if (channel.favorite) {
                            stringResource(R.string.live_unfavorite)
                        } else {
                            stringResource(R.string.live_favorite)
                        },
                        onClick = onToggleFavorite,
                        prominent = channel.favorite,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = if (channel.favorite) OpenLiveColors.gold else Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                    if (channel.streams.size > 1) {
                        Spacer(modifier = Modifier.width(8.dp))
                        TvPillButton(
                            text = stringResource(R.string.live_lines_button, channel.streams.size),
                            onClick = onShowLines,
                        )
                    }
                }
                val status = playback.status
                if (status is PlaybackStatus.Failed || status is PlaybackStatus.Idle || status is PlaybackStatus.Ended) {
                    Spacer(modifier = Modifier.width(8.dp))
                    TvPillButton(
                        text = if (status is PlaybackStatus.Idle) {
                            stringResource(R.string.live_tap_to_play)
                        } else {
                            stringResource(R.string.live_retry)
                        },
                        onClick = if (status is PlaybackStatus.Idle) onStartPlay else onRetry,
                        prominent = true,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(status = playback.status)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = playbackStatusText(playback),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 16.sp),
                    color = if (playback.status is PlaybackStatus.Failed) {
                        OpenLiveColors.danger
                    } else {
                        Color(0xFFDDE7F6)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selectedChannel != null) {
                EpgLine(
                    nowNext = nowNext,
                    textColor = Color(0xFFDDE7F6),
                    secondaryColor = Color(0xFFB5C4DA),
                    progressTrack = Color(0x55FFFFFF),
                    progressColor = OpenLiveColors.accent,
                    largeText = true,
                )
            }
        }

        // 左侧频道面板（内容留出 TV 过扫描安全边距）
        Surface(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(384.dp),
            color = Color(0xF20A1424),
        ) {
            Box(modifier = Modifier.fillMaxSize().padding(start = 24.dp, top = 36.dp, bottom = 44.dp)) {
                ChannelPanel(
                    channels = channels,
                    totalChannels = totalChannels,
                    groups = groups,
                    filter = filter,
                    selectedChannelId = selectedChannelId,
                    playback = playback,
                    listState = listState,
                    focusRequester = selectedFocusRequester,
                    channelNumbers = channelNumbers,
                    onQueryChange = onQueryChange,
                    onSelectGroup = onSelectGroup,
                    onToggleFavoriteOnly = onToggleFavoriteOnly,
                    onResetFilter = onResetFilter,
                    onSelectChannel = onSelectChannel,
                    onToggleFavorite = onToggleFavoriteById,
                    onOpenSources = onOpenSources,
                    modifier = Modifier.fillMaxSize(),
                    compact = true,
                )
            }
        }

        // 底部遥控提示
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 436.dp, end = 48.dp, bottom = 44.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.live_tv_remote_hint),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 15.sp),
                color = Color(0xB3DDE7F6),
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = OpenLiveLinks.GITHUB_DISPLAY + "  ·  " + OpenLiveLinks.EMAIL,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                color = Color(0x99DDE7F6),
            )
        }
    }
}

// ---------- 频道面板（TV / 宽屏共用） ----------

@Composable
private fun ChannelPanel(
    channels: List<Channel>,
    totalChannels: Int,
    groups: List<String>,
    filter: LiveFilter,
    selectedChannelId: String?,
    playback: PlaybackUiState,
    listState: LazyListState,
    focusRequester: FocusRequester?,
    channelNumbers: Map<String, Int>,
    onQueryChange: (String) -> Unit,
    onSelectGroup: (String?) -> Unit,
    onToggleFavoriteOnly: () -> Unit,
    onResetFilter: () -> Unit,
    onSelectChannel: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenSources: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Column(modifier = modifier.background(Color.Transparent)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandLockup(
                emblemSize = if (compact) 28.dp else 26.dp,
                wordSize = if (compact) 19.sp else 17.sp,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.live_channel_count, totalChannels),
                style = if (compact) {
                    MaterialTheme.typography.labelSmall.copy(fontSize = 13.sp)
                } else {
                    MaterialTheme.typography.labelSmall
                },
                color = OpenLiveColors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            if (compact) {
                TvPillButton(
                    text = stringResource(R.string.live_sources_button),
                    onClick = onOpenSources,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = OpenLiveColors.accent,
                            modifier = Modifier.size(15.dp),
                        )
                    },
                )
            } else {
                Surface(
                    onClick = onOpenSources,
                    shape = RoundedCornerShape(50),
                    color = OpenLiveColors.cardElevated,
                    border = BorderStroke(1.dp, OpenLiveColors.stroke),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = OpenLiveColors.accent,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.live_sources_short),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
        SearchField(
            value = filter.query,
            onValueChange = onQueryChange,
            compact = true,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp),
        )
        GroupChips(
            groups = groups,
            filter = filter,
            onSelectGroup = onSelectGroup,
            onToggleFavoriteOnly = onToggleFavoriteOnly,
            modifier = Modifier.padding(top = 2.dp),
        )
        ChannelList(
            channels = channels,
            selectedChannelId = selectedChannelId,
            playback = playback,
            listState = listState,
            focusRequester = focusRequester,
            channelNumbers = channelNumbers,
            onSelectChannel = onSelectChannel,
            onToggleFavorite = onToggleFavorite,
            emptyContent = { FilterEmptyState(onReset = onResetFilter) },
            modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 2.dp),
        )
    }
}

// ---------- 播放区 ----------

@Composable
private fun FullscreenIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(18.dp)) {
        val sizePx = this.size.minDimension
        val inset = sizePx * 0.12f
        val arm = sizePx * 0.34f
        val strokeWidth = sizePx * 0.12f
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(
                color = tint,
                start = Offset(x1, y1),
                end = Offset(x2, y2),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }
        // 左上
        line(inset, arm, inset, inset)
        line(inset, inset, arm, inset)
        // 右上
        line(sizePx - arm, inset, sizePx - inset, inset)
        line(sizePx - inset, inset, sizePx - inset, arm)
        // 左下
        line(inset, sizePx - arm, inset, sizePx - inset)
        line(inset, sizePx - inset, arm, sizePx - inset)
        // 右下
        line(sizePx - arm, sizePx - inset, sizePx - inset, sizePx - inset)
        line(sizePx - inset, sizePx - inset, sizePx - inset, sizePx - arm)
    }
}

@Composable
private fun FullscreenPlayer(
    channel: Channel,
    playback: PlaybackUiState,
    mediaPlayer: Player,
    onStartPlay: () -> Unit,
    onRetry: () -> Unit,
    onShowLines: () -> Unit,
    onExit: () -> Unit,
) {
    var controlsVisible by remember { mutableStateOf(true) }
    LaunchedEffect(controlsVisible) {
        if (controlsVisible) {
            delay(3000)
            controlsVisible = false
        }
    }
    val interaction = remember { MutableInteractionSource() }
    val exitDesc = stringResource(R.string.live_fullscreen_exit)
    val status = playback.status

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) { controlsVisible = !controlsVisible },
    ) {
        PlayerSurface(
            player = mediaPlayer,
            keepScreenOn = status.isActive(),
            modifier = Modifier.fillMaxSize(),
        )

        when (status) {
            PlaybackStatus.Buffering -> Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    color = OpenLiveColors.accent,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = playbackStatusText(playback),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }

            is PlaybackStatus.Failed -> Column(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = playbackFailureText(status.failure),
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpenLiveColors.danger,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvPillButton(
                        text = stringResource(R.string.live_retry),
                        onClick = onRetry,
                        prominent = true,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                        },
                    )
                    if (channel.streams.size > 1) {
                        TvPillButton(
                            text = stringResource(R.string.live_switch_line),
                            onClick = onShowLines,
                        )
                    }
                }
            }

            PlaybackStatus.Idle -> Column(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.live_tap_to_play_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFDDE7F6),
                    textAlign = TextAlign.Center,
                )
                TvPillButton(
                    text = stringResource(R.string.live_tap_to_play),
                    onClick = onStartPlay,
                    prominent = true,
                )
            }

            PlaybackStatus.Ended -> Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.live_status_ended),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                )
                TvPillButton(
                    text = stringResource(R.string.live_retry),
                    onClick = onRetry,
                    prominent = true,
                )
            }

            PlaybackStatus.Playing -> Unit
        }

        if (controlsVisible) {
            // 控件层单独避开刘海/挖孔/手势条；视频本身铺满整屏
            Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0x99040A14),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            StatusDot(status = status)
                            Text(
                                text = channel.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 200.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Surface(
                        onClick = onExit,
                        shape = CircleShape,
                        color = Color(0x99040A14),
                        border = BorderStroke(1.dp, Color(0x55FFFFFF)),
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = exitDesc },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
                if (status is PlaybackStatus.Playing) {
                    Text(
                        text = playbackStatusText(playback),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xCCFFFFFF),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .background(Color(0x99040A14), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PlayerSurface(
    player: Player,
    keepScreenOn: Boolean,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier.background(Color.Black),
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                this.player = player
                this.keepScreenOn = keepScreenOn
            }
        },
        update = { view ->
            if (view.player !== player) view.player = player
            view.keepScreenOn = keepScreenOn
        },
    )
}

@Composable
private fun PlayerCard(
    player: Player,
    channel: Channel?,
    playback: PlaybackUiState,
    onRetry: () -> Unit,
    onStartPlay: () -> Unit,
    onShowLines: () -> Unit,
    onEnterFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    val status = playback.status
    val interaction = remember { MutableInteractionSource() }
    val fullscreenDesc = stringResource(R.string.live_fullscreen_enter)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color.Black)
            .border(1.dp, OpenLiveColors.stroke, shape),
    ) {
        PlayerSurface(
            player = player,
            keepScreenOn = status.isActive(),
            modifier = Modifier.fillMaxSize(),
        )

        // 视频区域的点击层：放在覆盖层下方，避免与播放/重试/换线/全屏按钮抢同一次点击
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = channel != null && status !is PlaybackStatus.Failed,
                ) {
                    if (status is PlaybackStatus.Idle) onStartPlay() else onEnterFullscreen()
                },
        )

        // 顶部台标条
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .background(Color(0x99040A14), RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (channel != null) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(statusColor(status), CircleShape),
                )
                Text(
                    text = channel.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp),
                )
            } else {
                Text(
                    text = stringResource(R.string.live_no_channel),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }
        }

        // 右上角全屏入口（手机 / 平板；TV 无全屏按钮）
        Surface(
            onClick = onEnterFullscreen,
            shape = CircleShape,
            color = Color(0x99040A14),
            border = BorderStroke(1.dp, Color(0x44FFFFFF)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(48.dp)
                .semantics { contentDescription = fullscreenDesc },
        ) {
            Box(contentAlignment = Alignment.Center) {
                FullscreenIcon(tint = Color.White, modifier = Modifier.size(17.dp))
            }
        }

        when (status) {
            PlaybackStatus.Buffering -> Box(
                modifier = Modifier.fillMaxSize().background(Color(0x66000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        color = OpenLiveColors.accent,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(30.dp),
                    )
                    Text(
                        text = playbackStatusText(playback),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
            }

            PlaybackStatus.Idle -> Box(
                modifier = Modifier.fillMaxSize().background(Color(0x88000000)),
                contentAlignment = Alignment.Center,
            ) {
                if (channel != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 24.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.live_tap_to_play_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFDDE7F6),
                            textAlign = TextAlign.Center,
                        )
                        TvPillButton(
                            text = stringResource(R.string.live_tap_to_play),
                            onClick = onStartPlay,
                            prominent = true,
                        )
                    }
                }
            }

            is PlaybackStatus.Failed -> Box(
                modifier = Modifier.fillMaxSize().background(Color(0x99000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) {
                    Text(
                        text = playbackFailureText(status.failure),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenLiveColors.danger,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (channel != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TvPillButton(
                                text = stringResource(R.string.live_retry),
                                onClick = onRetry,
                                prominent = true,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp),
                                    )
                                },
                            )
                            if (channel.streams.size > 1) {
                                TvPillButton(
                                    text = stringResource(R.string.live_switch_line),
                                    onClick = onShowLines,
                                )
                            }
                        }
                    }
                }
            }

            PlaybackStatus.Ended -> Box(
                modifier = Modifier.fillMaxSize().background(Color(0x99000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.live_status_ended),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                    TvPillButton(
                        text = stringResource(R.string.live_retry),
                        onClick = onRetry,
                    )
                }
            }

            PlaybackStatus.Playing -> Unit
        }
    }
}

@Composable
private fun NowPlayingPanel(
    channel: Channel?,
    playback: PlaybackUiState,
    nowNext: NowNext,
    onToggleFavorite: () -> Unit,
    onRetry: () -> Unit,
    onShowLines: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val status = playback.status
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (compact) 18.dp else 22.dp),
        color = OpenLiveColors.card,
        border = BorderStroke(1.dp, OpenLiveColors.strokeSoft),
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = 14.dp,
                vertical = if (compact) 7.dp else 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = channel?.name ?: stringResource(R.string.live_no_channel),
                        style = if (compact) {
                            MaterialTheme.typography.titleSmall
                        } else {
                            MaterialTheme.typography.titleMedium
                        },
                        fontWeight = FontWeight.Bold,
                        color = OpenLiveColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    StatusDot(status = status)
                    Spacer(modifier = Modifier.width(5.dp))
                    val statusLabel = if (compact && status is PlaybackStatus.Failed) {
                        // 紧凑面板只显示短状态，完整失败原因在播放器遮罩上
                        stringResource(R.string.live_status_failed)
                    } else {
                        playbackStatusText(playback)
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = if (compact) 12.sp else 13.sp,
                        ),
                        color = if (status is PlaybackStatus.Failed) {
                            OpenLiveColors.danger
                        } else {
                            OpenLiveColors.textSecondary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (channel != null) {
                    if (status is PlaybackStatus.Failed) {
                        Spacer(modifier = Modifier.width(4.dp))
                        TvPillButton(
                            text = stringResource(R.string.live_retry),
                            onClick = onRetry,
                            prominent = true,
                        )
                    }
                    if (channel.streams.size > 1) {
                        Spacer(modifier = Modifier.width(6.dp))
                        TvPillButton(
                            text = stringResource(R.string.live_lines_button, channel.streams.size),
                            onClick = onShowLines,
                        )
                    }
                    Spacer(modifier = Modifier.width(2.dp))
                    val favDesc = stringResource(
                        if (channel.favorite) R.string.live_unfavorite_desc else R.string.live_favorite_desc,
                    )
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.size(48.dp).semantics { contentDescription = favDesc },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = if (channel.favorite) OpenLiveColors.gold else OpenLiveColors.textMuted,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            if (channel != null) {
                EpgLine(nowNext = nowNext, compact = compact)
            }
        }
    }
}

@Composable
private fun StatusDot(status: PlaybackStatus) {
    val color = statusColor(status)
    val desc = when (status) {
        PlaybackStatus.Playing -> stringResource(R.string.live_status_playing)
        PlaybackStatus.Buffering -> stringResource(R.string.live_status_buffering)
        is PlaybackStatus.Failed -> stringResource(R.string.live_status_failed)
        PlaybackStatus.Ended -> stringResource(R.string.live_status_ended)
        PlaybackStatus.Idle -> stringResource(R.string.live_status_idle)
    }
    if (status is PlaybackStatus.Buffering) {
        CircularProgressIndicator(
            color = color,
            strokeWidth = 1.5.dp,
            modifier = Modifier
                .size(10.dp)
                .semantics { contentDescription = desc },
        )
    } else {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
                .semantics { contentDescription = desc },
        )
    }
}

private fun statusColor(status: PlaybackStatus): Color = when (status) {
    PlaybackStatus.Playing -> OpenLiveColors.success
    PlaybackStatus.Buffering -> OpenLiveColors.warning
    is PlaybackStatus.Failed -> OpenLiveColors.danger
    PlaybackStatus.Ended -> OpenLiveColors.textMuted
    PlaybackStatus.Idle -> OpenLiveColors.textMuted
}

private fun PlaybackStatus.isActive(): Boolean =
    this is PlaybackStatus.Playing || this is PlaybackStatus.Buffering

// ---------- 搜索 / 分组 / 列表 ----------

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    // 本地输入立即回显，过滤条件做 150ms 轻量防抖；外部重置筛选时同步回输入框
    var text by rememberSaveable { mutableStateOf(value) }
    var lastSent by rememberSaveable { mutableStateOf(value) }
    var clearFocused by remember { mutableStateOf(false) }
    LaunchedEffect(value) {
        if (value != lastSent) {
            text = value
            lastSent = value
        }
    }
    LaunchedEffect(text) {
        if (text != lastSent) {
            delay(150)
            lastSent = text
            onValueChange(text)
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(if (compact) 12.dp else 16.dp),
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = OpenLiveColors.textPrimary,
            fontSize = if (compact) 14.sp else 15.sp,
        ),
        placeholder = {
            Text(
                text = stringResource(R.string.live_search_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = OpenLiveColors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = OpenLiveColors.textMuted,
                modifier = Modifier.size(18.dp),
            )
        },
        trailingIcon = if (text.isNotEmpty()) {
            {
                IconButton(
                    onClick = {
                        text = ""
                        lastSent = ""
                        onValueChange("")
                        focusManager.clearFocus()
                    },
                    modifier = Modifier
                        .onFocusChanged { clearFocused = it.isFocused }
                        .border(
                            width = 1.5.dp,
                            color = if (clearFocused) OpenLiveColors.accent else Color.Transparent,
                            shape = CircleShape,
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = stringResource(R.string.live_search_clear),
                        tint = OpenLiveColors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            // 键盘搜索立即生效，不等待防抖
            lastSent = text
            onValueChange(text)
            focusManager.clearFocus()
        }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = OpenLiveColors.card,
            unfocusedContainerColor = OpenLiveColors.card,
            focusedBorderColor = OpenLiveColors.accent.copy(alpha = 0.75f),
            unfocusedBorderColor = OpenLiveColors.strokeSoft,
            cursorColor = OpenLiveColors.accent,
        ),
    )
}

@Composable
private fun GroupChips(
    groups: List<String>,
    filter: LiveFilter,
    onSelectGroup: (String?) -> Unit,
    onToggleFavoriteOnly: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowState = rememberLazyListState()
    val selectedIndex = when {
        filter.favoriteOnly -> 0
        filter.group == null -> 1
        else -> groups.indexOf(filter.group).takeIf { it >= 0 }?.let { it + 2 } ?: 1
    }
    // 从源管理页返回或筛选条件变化后，把当前选中的分组 chip 完整滚入可见区域（半截露边也算不可见）
    LaunchedEffect(selectedIndex, groups) {
        if (selectedIndex >= 0) {
            val info = rowState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
            val fullyVisible = info != null &&
                info.offset >= rowState.layoutInfo.viewportStartOffset &&
                info.offset + info.size <= rowState.layoutInfo.viewportEndOffset
            if (!fullyVisible) runCatching { rowState.animateScrollToItem(selectedIndex) }
        }
    }
    LazyRow(
        state = rowState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "fav") {
            GroupChip(
                label = stringResource(R.string.live_filter_favorites),
                selected = filter.favoriteOnly,
                onClick = onToggleFavoriteOnly,
                showStar = true,
            )
        }
        item(key = "all") {
            GroupChip(
                label = stringResource(R.string.live_filter_all),
                selected = filter.group == null && !filter.favoriteOnly,
                onClick = { onSelectGroup(null) },
            )
        }
        items(items = groups, key = { "group:$it" }) { group ->
            GroupChip(
                label = group,
                selected = filter.group == group && !filter.favoriteOnly,
                onClick = { onSelectGroup(if (filter.group == group) null else group) },
            )
        }
    }
}

@Composable
private fun GroupChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    showStar: Boolean = false,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(50),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = OpenLiveColors.stroke,
            selectedBorderColor = OpenLiveColors.accent,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.dp,
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = OpenLiveColors.card,
            labelColor = OpenLiveColors.textSecondary,
            selectedContainerColor = OpenLiveColors.accent.copy(alpha = 0.18f),
            selectedLabelColor = OpenLiveColors.accent,
        ),
        label = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showStar) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = if (selected) OpenLiveColors.gold else OpenLiveColors.textMuted,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 140.dp),
                )
            }
        },
    )
}

@Composable
private fun ChannelList(
    channels: List<Channel>,
    selectedChannelId: String?,
    playback: PlaybackUiState,
    listState: LazyListState,
    channelNumbers: Map<String, Int>,
    onSelectChannel: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    emptyContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val focusManager = LocalFocusManager.current
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isDragged) {
        if (isDragged) focusManager.clearFocus()
    }
    if (channels.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            emptyContent()
        }
        return
    }
    val selectedVisible = channels.any { it.id == selectedChannelId }
    val focusRequesterRef = focusRequester
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(items = channels, key = { _, channel -> channel.id }) { index, channel ->
            val selected = channel.id == selectedChannelId
            val focusTarget = focusRequesterRef != null &&
                ((selectedVisible && selected) || (!selectedVisible && index == 0))
            ChannelRow(
                index = index,
                number = channelNumbers[channel.id] ?: (index + 1),
                channel = channel,
                selected = selected,
                status = if (selected) playback.status else null,
                onClick = { onSelectChannel(channel.id) },
                onToggleFavorite = { onToggleFavorite(channel.id) },
                modifier = if (focusTarget) {
                    Modifier.focusRequester(focusRequesterRef!!)
                } else {
                    Modifier
                },
            )
        }
    }
}

@Composable
private fun ChannelRow(
    index: Int,
    channel: Channel,
    selected: Boolean,
    status: PlaybackStatus?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    number: Int = index + 1,
    onToggleFavorite: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val background = when {
        focused -> OpenLiveColors.accent
        selected -> OpenLiveColors.cardElevated
        else -> OpenLiveColors.card
    }
    val borderColor = when {
        focused -> OpenLiveColors.accent
        selected -> OpenLiveColors.accent.copy(alpha = 0.55f)
        else -> OpenLiveColors.strokeSoft
    }
    val titleColor = if (focused) Color(0xFF03151E) else OpenLiveColors.textPrimary
    val secondaryColor = if (focused) Color(0xCC03151E) else OpenLiveColors.textSecondary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(background, shape)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (focused) {
                        Brush.linearGradient(listOf(Color(0xFF0B5A82), Color(0xFF08364F)))
                    } else {
                        Brush.linearGradient(listOf(Color(0xFF18305A), Color(0xFF10203A)))
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString().padStart(2, '0'),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (focused) Color.White else OpenLiveColors.accent,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = channel.group,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                color = secondaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (status != null) {
            Spacer(modifier = Modifier.width(4.dp))
            StatusDot(status = status)
        }
        val favDesc = stringResource(
            if (channel.favorite) R.string.live_unfavorite_desc else R.string.live_favorite_desc,
        )
        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = favDesc },
        ) {
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = null,
                tint = when {
                    channel.favorite && focused -> Color(0xFF5A4300)
                    channel.favorite -> OpenLiveColors.gold
                    focused -> Color(0x9903151E)
                    else -> OpenLiveColors.textMuted.copy(alpha = 0.6f)
                },
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun FilterEmptyState(onReset: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(24.dp),
    ) {
        Text(
            text = stringResource(R.string.live_list_empty_filter),
            style = MaterialTheme.typography.bodyMedium,
            color = OpenLiveColors.textSecondary,
            textAlign = TextAlign.Center,
        )
        TvPillButton(
            text = stringResource(R.string.live_list_empty_reset),
            onClick = onReset,
        )
    }
}

// ---------- 线路选择 / EPG / 文本映射 ----------

@Composable
private fun LinesDialog(
    channel: Channel,
    activeStreamId: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.live_lines_dialog_title, channel.name),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.live_lines_click_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = OpenLiveColors.textMuted,
                )
                channel.streams.forEachIndexed { index, stream ->
                    val active = stream.id == activeStreamId
                    var optionFocused by remember(stream.id) { mutableStateOf(false) }
                    val optionShape = RoundedCornerShape(12.dp)
                    val optionBackground = when {
                        optionFocused -> OpenLiveColors.accent
                        active -> OpenLiveColors.accent.copy(alpha = 0.16f)
                        else -> OpenLiveColors.cardElevated
                    }
                    val optionBorder = when {
                        optionFocused || active -> OpenLiveColors.accent
                        else -> OpenLiveColors.strokeSoft
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .onFocusChanged { optionFocused = it.isFocused }
                            .clip(optionShape)
                            .background(optionBackground, optionShape)
                            .border(1.dp, optionBorder, optionShape)
                            .clickable { if (!active) onSelect(stream.id) else onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(
                                    when {
                                        active -> if (optionFocused) Color(0xFF03151E) else OpenLiveColors.accent
                                        optionFocused -> Color(0xFF03151E)
                                        else -> OpenLiveColors.textMuted
                                    },
                                    CircleShape,
                                ),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stream.label.ifBlank { "${index + 1}" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = when {
                                    optionFocused -> Color(0xFF03151E)
                                    active -> OpenLiveColors.accent
                                    else -> OpenLiveColors.textPrimary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stream.protocol.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (optionFocused) Color(0xCC03151E) else OpenLiveColors.textMuted,
                            )
                        }
                        if (active) {
                            Text(
                                text = stringResource(R.string.live_lines_now_playing),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (optionFocused) Color(0xFF03151E) else OpenLiveColors.accent,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.live_cancel))
            }
        },
    )
}

@Composable
private fun EpgLine(
    nowNext: NowNext,
    textColor: Color = OpenLiveColors.textPrimary,
    secondaryColor: Color = OpenLiveColors.textSecondary,
    progressTrack: Color = OpenLiveColors.strokeSoft,
    progressColor: Color = OpenLiveColors.accent,
    compact: Boolean = false,
    largeText: Boolean = false,
) {
    if (!nowNext.hasPrograms) {
        Text(
            text = stringResource(R.string.live_epg_none),
            style = when {
                largeText -> MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp)
                else -> MaterialTheme.typography.bodySmall
            },
            color = secondaryColor,
        )
        return
    }
    val currentStyle = when {
        largeText -> MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp)
        compact -> MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp)
        else -> MaterialTheme.typography.bodySmall
    }
    val nextStyle = when {
        largeText -> MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp)
        compact -> MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp)
        else -> MaterialTheme.typography.labelSmall
    }
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)) {
        nowNext.current?.let { program ->
            val total = (program.endUtcMillis - program.startUtcMillis).coerceAtLeast(1L)
            val elapsed = (nowNext.nowUtcMillis - program.startUtcMillis).coerceIn(0L, total)
            Text(
                text = stringResource(
                    R.string.live_epg_now,
                    formatTime(program.startUtcMillis),
                    formatTime(program.endUtcMillis),
                    program.title,
                ),
                style = currentStyle,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val progressDesc = stringResource(R.string.live_epg_progress_desc)
            LinearProgressIndicator(
                progress = { elapsed.toFloat() / total.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 3.dp else 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .semantics { contentDescription = progressDesc },
                color = progressColor,
                trackColor = progressTrack,
            )
        }
        nowNext.next?.let { program ->
            Text(
                text = stringResource(R.string.live_epg_next, formatTime(program.startUtcMillis), program.title),
                style = nextStyle,
                color = secondaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatTime(utcMillis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(utcMillis))

@Composable
private fun playbackStatusText(playback: PlaybackUiState): String {
    val attempt = playback.attempt
    return when (val status = playback.status) {
        PlaybackStatus.Idle -> stringResource(R.string.live_status_idle)
        PlaybackStatus.Buffering -> if (attempt != null) {
            stringResource(R.string.live_attempt, attempt.number, attempt.total, attempt.stream.label)
        } else {
            stringResource(R.string.live_status_buffering)
        }

        PlaybackStatus.Playing -> {
            val stream = playback.stream
            if (stream != null) {
                stringResource(R.string.live_status_playing_line, stream.label)
            } else {
                stringResource(R.string.live_status_playing)
            }
        }

        PlaybackStatus.Ended -> stringResource(R.string.live_status_ended)
        is PlaybackStatus.Failed -> playbackFailureText(status.failure)
    }
}

@Composable
private fun playbackFailureText(failure: PlaybackFailure): String = when (failure) {
    PlaybackFailure.NoStreams -> stringResource(R.string.live_failure_no_streams)
    PlaybackFailure.FirstFrameTimeout -> stringResource(
        R.string.live_failure_timeout,
        PlaybackController.DEFAULT_FIRST_FRAME_TIMEOUT_MS / 1000,
    )

    PlaybackFailure.StreamEnded -> stringResource(R.string.live_failure_ended)
    PlaybackFailure.MulticastNotSupported -> stringResource(R.string.live_failure_multicast)
    is PlaybackFailure.PlayerError -> {
        val code = failure.codeName
        when {
            code.contains("BAD_HTTP_STATUS") || code.contains("FILE_NOT_FOUND") ||
                code.contains("IO_UNSPECIFIED") -> stringResource(R.string.live_failure_http)

            code.contains("TIMEOUT") -> stringResource(R.string.live_failure_network_timeout)
            code.contains("NETWORK") || code.contains("IO_NETWORK") ->
                stringResource(R.string.live_failure_network)

            code.contains("PARSING") -> stringResource(R.string.live_failure_parsing)
            code.contains("DECODER") || code.contains("DECODING") -> stringResource(R.string.live_failure_decoder)
            else -> stringResource(R.string.live_failure_player)
        }
    }

    is PlaybackFailure.Unknown -> stringResource(R.string.live_failure_unknown)
    is PlaybackFailure.AllStreamsFailed -> stringResource(
        R.string.live_failure_all,
        playbackFailureText(failure.last),
    )
}

// ---------- 通用按钮 / 空态 ----------

@Composable
private fun TvPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    icon: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val background = when {
        focused -> OpenLiveColors.accent
        prominent -> OpenLiveColors.accent.copy(alpha = 0.22f)
        else -> OpenLiveColors.cardElevated
    }
    val contentColor = if (focused) Color(0xFF03151E) else OpenLiveColors.textPrimary
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(background, shape)
            .border(
                1.dp,
                if (focused || prominent) OpenLiveColors.accent else OpenLiveColors.stroke,
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        icon?.invoke()
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmptyState(
    onImport: () -> Unit,
    presetStatus: PresetStatus,
    modifier: Modifier = Modifier,
) {
    val seeding = presetStatus as? PresetStatus.Seeding
    // 频道为空时只要内置源有任一项导入失败，就提示网络/刷新，而不是让用户误以为从未内置
    val failed = presetStatus is PresetStatus.Finished && presetStatus.failed > 0
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppBackgroundBrush)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.widthIn(max = 420.dp),
        ) {
            BrandLockup(emblemSize = 62.dp, wordSize = 36.sp, showDot = true)
            when {
                seeding != null -> {
                    Text(
                        text = stringResource(R.string.live_empty_loading_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.live_empty_loading_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenLiveColors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                    CircularProgressIndicator(
                        color = OpenLiveColors.accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(28.dp).padding(top = 2.dp),
                    )
                    Text(
                        text = stringResource(R.string.live_preset_seeding, seeding.currentName),
                        style = MaterialTheme.typography.labelMedium,
                        color = OpenLiveColors.accent,
                        textAlign = TextAlign.Center,
                    )
                }

                else -> {
                    Text(
                        text = stringResource(
                            if (failed) R.string.live_empty_failed_title else R.string.live_empty_title,
                        ),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    if (failed) {
                        Text(
                            text = stringResource(R.string.live_preset_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = OpenLiveColors.danger,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Text(
                        text = stringResource(R.string.live_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenLiveColors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            // 空态（包括内置源正在载入时）都可以进入直播源管理页查看进度或手动处理
            Surface(
                onClick = onImport,
                shape = RoundedCornerShape(50),
                color = if (seeding != null) OpenLiveColors.cardElevated else OpenLiveColors.accent,
                border = if (seeding != null) BorderStroke(1.dp, OpenLiveColors.accent.copy(alpha = 0.5f)) else null,
            ) {
                Text(
                    text = stringResource(
                        if (seeding != null) R.string.live_empty_view_sources else R.string.live_empty_action,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (seeding != null) OpenLiveColors.accent else Color(0xFF03151D),
                    modifier = Modifier.padding(horizontal = 26.dp, vertical = 12.dp),
                )
            }
            Text(
                text = stringResource(R.string.live_legal_short),
                style = MaterialTheme.typography.labelSmall,
                color = OpenLiveColors.textMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ---------- 仅用于预览的占位数据（不含任何真实频道、来源或播放地址） ----------

@Preview(name = "Channel row", widthDp = 380, heightDp = 80)
@Composable
private fun ChannelRowPreview() {
    MaterialTheme {
        ChannelRow(
            index = 0,
            channel = Channel(id = "demo-1", name = "示例频道 01", group = "预览分组", favorite = true),
            selected = true,
            status = PlaybackStatus.Playing,
            onClick = {},
            modifier = Modifier.background(OpenLiveColors.backgroundBottom).padding(12.dp),
        )
    }
}

@Preview(name = "Empty state", widthDp = 420, heightDp = 760)
@Composable
private fun EmptyStatePreview() {
    MaterialTheme {
        EmptyState(onImport = {}, presetStatus = PresetStatus.Idle)
    }
}