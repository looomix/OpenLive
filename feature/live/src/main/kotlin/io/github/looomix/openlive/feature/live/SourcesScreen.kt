package io.github.looomix.openlive.feature.live

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.looomix.openlive.core.data.EpgUpdate
import io.github.looomix.openlive.core.data.FetchFailure
import io.github.looomix.openlive.core.data.ImportFailure
import io.github.looomix.openlive.core.data.ImportOutcome
import io.github.looomix.openlive.core.data.PresetSources
import io.github.looomix.openlive.core.data.PresetStatus
import io.github.looomix.openlive.core.data.SourceStats
import io.github.looomix.openlive.core.model.SourceKind
import io.github.looomix.openlive.core.model.SourceSubscription
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 直播源管理页：列出订阅（含首次启动自动导入的内置源）、添加（URL 或本地文件）、刷新、删除、展示导入报告。
 *
 * 操作细节：
 * - 所有写操作经协调器串行，导入/内置源载入期间禁用卡片按钮并显示来源名与进度；
 * - 手动导入可取消；新增源失败后会自动回填草稿，不必重新输入；
 * - 「源没有变化」用底部轻提示，不弹模态对话框；
 * - 添加源表单实时校验 URL/EPG 并阻止重复添加；键盘弹出时通过 imePadding 保持内容可见。
 */
@Composable
fun SourcesScreen(
    viewModel: SourcesViewModel,
    onBack: () -> Unit,
    presetStatus: PresetStatus = PresetStatus.Idle,
    modifier: Modifier = Modifier,
) {
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val activeImportId by viewModel.activeImportId.collectAsStateWithLifecycle()
    val lastOutcome by viewModel.lastOutcome.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val restoreDraft by viewModel.restoreDraft.collectAsStateWithLifecycle()
    val sourceStats by viewModel.sourceStats.collectAsStateWithLifecycle()

    val presetSeeding = presetStatus as? PresetStatus.Seeding
    val anyOperation = busy || presetSeeding != null || activeImportId != null

    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var dialogInitialDraft by remember { mutableStateOf<SourceDraft?>(null) }
    var dialogSession by remember { mutableIntStateOf(0) }
    var deleteTarget by remember { mutableStateOf<SourceSubscription?>(null) }

    fun openAddDialog(draft: SourceDraft? = null) {
        dialogInitialDraft = draft
        dialogSession++
        showAddDialog = true
    }

    // 新增源导入失败：先让用户看到失败原因弹窗，点「好的」后再自动打开对话框并回填草稿
    LaunchedEffect(restoreDraft, lastOutcome) {
        val draft = restoreDraft ?: return@LaunchedEffect
        if (lastOutcome != null) return@LaunchedEffect
        openAddDialog(draft)
        viewModel.consumeRestoreDraft()
    }
    // 轻提示自动消失
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(2600)
            viewModel.dismissNotice()
        }
    }

    val sortedSubscriptions = remember(subscriptions) {
        subscriptions.sortedWith(
            compareBy<SourceSubscription> { if (PresetSources.isPreset(it.id)) 0 else 1 }
                .thenBy {
                    if (PresetSources.isPreset(it.id) && it.kind == SourceKind.XMLTV_EPG) 1 else 0
                }
                .thenBy { it.name },
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppBackgroundBrush)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            SourcesTopBar(
                count = subscriptions.size,
                addEnabled = !anyOperation,
                onBack = onBack,
                onAdd = { openAddDialog() },
            )

            // 内置源首次载入用顶部行内横幅提示，不弹模态框，用户可以返回直播页或继续浏览
            if (presetSeeding != null) {
                PresetSeedingBanner(sourceName = presetSeeding.currentName)
            }

            if (sortedSubscriptions.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 28.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.widthIn(max = 420.dp),
                    ) {
                        BrandLockup(emblemSize = 50.dp, wordSize = 29.sp, showDot = true)
                        Text(
                            text = stringResource(R.string.sources_empty_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.sources_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = OpenLiveColors.textSecondary,
                        )
                        Button(
                            onClick = { openAddDialog() },
                            enabled = !anyOperation,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OpenLiveColors.accent,
                                contentColor = Color(0xFF03151E),
                            ),
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.sources_add), fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        AboutSection(modifier = Modifier.fillMaxWidth(), compact = true)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items = sortedSubscriptions, key = { it.id }) { subscription ->
                        val refreshing = progress?.sourceId == subscription.id ||
                            activeImportId == subscription.id
                        SubscriptionCard(
                            subscription = subscription,
                            stats = sourceStats[subscription.id],
                            refreshing = refreshing,
                            enabled = !anyOperation,
                            onRefresh = { viewModel.refresh(subscription) },
                            onDelete = { deleteTarget = subscription },
                        )
                    }
                    item {
                        Spacer(modifier = Modifier.height(2.dp))
                        AboutSection(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        // 底部轻提示（源没有变化 / 删除失败）
        val noticeText = when (notice) {
            SourceNotice.UpToDate -> stringResource(R.string.sources_up_to_date)
            SourceNotice.DeleteFailed -> stringResource(R.string.sources_delete_failed)
            null -> null
        }
        if (noticeText != null) {
            val isError = notice == SourceNotice.DeleteFailed
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                shape = RoundedCornerShape(50),
                color = OpenLiveColors.cardElevated,
                border = BorderStroke(
                    1.dp,
                    if (isError) OpenLiveColors.danger.copy(alpha = 0.6f) else OpenLiveColors.accent.copy(alpha = 0.5f),
                ),
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (isError) Icons.Default.Warning else Icons.Default.Check,
                        contentDescription = null,
                        tint = if (isError) OpenLiveColors.danger else OpenLiveColors.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = noticeText,
                        style = MaterialTheme.typography.labelLarge,
                        color = OpenLiveColors.textPrimary,
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        key(dialogSession) {
            AddSourceDialog(
                initialDraft = dialogInitialDraft,
                busy = anyOperation,
                isDuplicate = viewModel::isDuplicateUrl,
                onDismiss = { if (!busy) showAddDialog = false },
                onConfirm = { draft ->
                    showAddDialog = false
                    viewModel.importNew(draft)
                },
            )
        }
    }

    deleteTarget?.let { target ->
        val builtin = PresetSources.isPreset(target.id)
        val targetStats = sourceStats[target.id]
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.sources_delete_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(
                            if (builtin) R.string.sources_delete_builtin_body else R.string.sources_delete_body,
                            target.name,
                        ),
                    )
                    if (targetStats != null && target.kind != SourceKind.XMLTV_EPG) {
                        Text(
                            text = stringResource(
                                R.string.sources_stats_summary,
                                targetStats.channelCount,
                                targetStats.streamCount,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = OpenLiveColors.textSecondary,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.delete(target)
                        deleteTarget = null
                    },
                ) {
                    Text(
                        text = stringResource(R.string.sources_delete),
                        color = OpenLiveColors.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.live_cancel))
                }
            },
        )
    }

    // 只有「添加源」的新导入才需要可取消的进度对话框；刷新与内置源载入使用卡片/顶部行内进度
    val newImportProgress = progress?.takeIf { it.isNewImport }
    if (newImportProgress != null) {
        ImportProgressDialog(
            sourceName = newImportProgress.sourceName,
            cancellable = newImportProgress.cancellable,
            onCancel = { viewModel.cancelImport() },
        )
    }

    lastOutcome?.let { named ->
        ImportResultDialog(named = named, onDismiss = viewModel::dismissOutcome)
    }
}

@Composable
private fun PresetSeedingBanner(sourceName: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = OpenLiveColors.accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, OpenLiveColors.accent.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(
                color = OpenLiveColors.accent,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.sources_importing_preset, sourceName),
                    style = MaterialTheme.typography.labelLarge,
                    color = OpenLiveColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.sources_importing_wait),
                    style = MaterialTheme.typography.labelSmall,
                    color = OpenLiveColors.textSecondary,
                )
            }
        }
    }
}

/** 软件内展示的项目主页与联系邮箱（README 不放邮箱），点击分别打开浏览器 / 邮件应用。 */
@Composable
private fun AboutSection(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val openFailedText = stringResource(R.string.about_open_failed)
    fun openExternal(uri: String) {
        runCatching { uriHandler.openUri(uri) }.onFailure {
            Toast.makeText(context, openFailedText, Toast.LENGTH_SHORT).show()
        }
    }
    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = OpenLiveColors.card,
        border = BorderStroke(1.dp, OpenLiveColors.strokeSoft),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(if (compact) 14.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandLockup(
                    emblemSize = if (compact) 28.dp else 32.dp,
                    wordSize = if (compact) 18.sp else 20.sp,
                    showDot = true,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (version.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = OpenLiveColors.accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, OpenLiveColors.accent.copy(alpha = 0.35f)),
                    ) {
                        Text(
                            text = stringResource(R.string.about_version, version),
                            style = MaterialTheme.typography.labelSmall,
                            color = OpenLiveColors.accent,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.about_tagline),
                style = MaterialTheme.typography.bodySmall,
                color = OpenLiveColors.textSecondary,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AboutLinkRow(
                    label = stringResource(R.string.about_github_label),
                    value = OpenLiveLinks.GITHUB_DISPLAY,
                    onClick = { openExternal(OpenLiveLinks.GITHUB_URL) },
                )
                AboutLinkRow(
                    label = stringResource(R.string.about_email_label),
                    value = OpenLiveLinks.EMAIL,
                    onClick = { openExternal("mailto:${OpenLiveLinks.EMAIL}") },
                )
            }
        }
    }
}

@Composable
private fun AboutLinkRow(
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (focused) OpenLiveColors.cardElevated else Color.Transparent, shape)
            .border(
                1.dp,
                if (focused) OpenLiveColors.accent.copy(alpha = 0.6f) else OpenLiveColors.strokeSoft,
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = OpenLiveColors.textMuted,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = OpenLiveColors.accent,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = OpenLiveColors.textMuted,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun SourcesTopBar(
    count: Int,
    addEnabled: Boolean,
    onBack: () -> Unit,
    onAdd: () -> Unit,
) {
    var backFocused by remember { mutableStateOf(false) }
    var addFocused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val backDesc = stringResource(R.string.sources_back_desc)
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .onFocusChanged { backFocused = it.isFocused }
                .border(
                    width = 1.5.dp,
                    color = if (backFocused) OpenLiveColors.accent else Color.Transparent,
                    shape = CircleShape,
                )
                .semantics { contentDescription = backDesc },
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = OpenLiveColors.textPrimary,
            )
        }
        Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
            Text(
                text = stringResource(R.string.sources_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.sources_count, count),
                style = MaterialTheme.typography.labelSmall,
                color = OpenLiveColors.textSecondary,
            )
        }
        Button(
            onClick = onAdd,
            enabled = addEnabled,
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier
                .onFocusChanged { addFocused = it.isFocused }
                .border(
                    width = 1.5.dp,
                    color = if (addFocused) OpenLiveColors.textPrimary.copy(alpha = 0.85f) else Color.Transparent,
                    shape = RoundedCornerShape(50),
                ),
            colors = ButtonDefaults.buttonColors(
                containerColor = OpenLiveColors.accent,
                contentColor = Color(0xFF03151E),
                disabledContainerColor = OpenLiveColors.cardElevated,
                disabledContentColor = OpenLiveColors.textMuted,
            ),
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.sources_add),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun SubscriptionCard(
    subscription: SourceSubscription,
    stats: SourceStats?,
    refreshing: Boolean,
    enabled: Boolean,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
) {
    val builtin = PresetSources.isPreset(subscription.id)
    val neverImported = subscription.lastImportedAtMillis <= 0L
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = OpenLiveColors.card,
        border = BorderStroke(
            1.dp,
            if (builtin) OpenLiveColors.accent.copy(alpha = 0.35f) else OpenLiveColors.strokeSoft,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            Brush.linearGradient(
                                if (builtin) {
                                    listOf(OpenLiveColors.accentDeep, Color(0xFF0C3A63))
                                } else {
                                    listOf(Color(0xFF233A63), Color(0xFF14233D))
                                },
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        tint = Color(0xFFE9FBFF),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = subscription.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = OpenLiveColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (builtin) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = OpenLiveColors.accent.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, OpenLiveColors.accent.copy(alpha = 0.45f)),
                            ) {
                                Text(
                                    text = stringResource(R.string.sources_builtin_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OpenLiveColors.accent,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = kindLabel(subscription.kind),
                        style = MaterialTheme.typography.labelSmall,
                        color = OpenLiveColors.accent,
                    )
                }
            }

            Text(
                text = subscription.url,
                style = MaterialTheme.typography.bodySmall,
                color = OpenLiveColors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            subscription.epgUrl?.takeIf { it.isNotBlank() }?.let { epg ->
                Text(
                    text = stringResource(R.string.sources_epg_line, epg),
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenLiveColors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            stats?.let { item ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (item.success) Icons.Default.Check else Icons.Default.Warning,
                            contentDescription = null,
                            tint = if (item.success) OpenLiveColors.accent else OpenLiveColors.danger,
                            modifier = Modifier.size(13.dp),
                        )
                        val summary = if (subscription.kind == SourceKind.XMLTV_EPG) {
                            // 节目单源导入成功时展示实际写入的节目条数；旧版记录没有条数时退回通用标签
                            if (item.success && item.programCount > 0) {
                                stringResource(R.string.sources_stats_epg_updated, item.programCount)
                            } else {
                                stringResource(R.string.sources_stats_epg)
                            }
                        } else {
                            stringResource(R.string.sources_stats_summary, item.channelCount, item.streamCount)
                        }
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.success) OpenLiveColors.textSecondary else OpenLiveColors.danger,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!item.success) {
                        Text(
                            text = stringResource(R.string.sources_stats_failed) +
                                " · " + sourceFailureShortText(item.failureCode),
                            style = MaterialTheme.typography.labelSmall,
                            color = OpenLiveColors.danger,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (neverImported) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = OpenLiveColors.warning,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.sources_not_imported) +
                            " · " + stringResource(R.string.sources_not_imported_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = OpenLiveColors.warning,
                    )
                }
            } else {
                Text(
                    text = stringResource(
                        R.string.sources_last_imported,
                        formatDateTime(subscription.lastImportedAtMillis),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = OpenLiveColors.textMuted,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                SourceActionButton(
                    text = stringResource(
                        if (refreshing) R.string.source_importing_short else R.string.sources_refresh,
                    ),
                    icon = {
                        if (refreshing) {
                            CircularProgressIndicator(
                                color = OpenLiveColors.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    },
                    enabled = enabled && !refreshing,
                    onClick = onRefresh,
                    modifier = Modifier.weight(1f),
                )
                SourceActionButton(
                    text = stringResource(R.string.sources_delete),
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                    },
                    enabled = enabled,
                    danger = true,
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SourceActionButton(
    text: String,
    icon: @Composable () -> Unit,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val contentColor = when {
        !enabled -> OpenLiveColors.textMuted.copy(alpha = 0.6f)
        focused -> Color(0xFF03151E)
        danger -> OpenLiveColors.danger
        else -> OpenLiveColors.textPrimary
    }
    val background = when {
        focused -> if (danger) OpenLiveColors.danger else OpenLiveColors.accent
        danger -> OpenLiveColors.danger.copy(alpha = 0.12f)
        else -> OpenLiveColors.cardElevated
    }
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(background, shape)
            .border(
                1.dp,
                when {
                    focused -> Color.Transparent
                    danger -> OpenLiveColors.danger.copy(alpha = 0.35f)
                    else -> OpenLiveColors.stroke
                },
                shape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides contentColor,
        ) {
            icon()
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AddSourceDialog(
    initialDraft: SourceDraft?,
    busy: Boolean,
    isDuplicate: (String) -> Boolean,
    onDismiss: () -> Unit,
    onConfirm: (SourceDraft) -> Unit,
) {
    val context = LocalContext.current
    var name by remember(initialDraft) { mutableStateOf(initialDraft?.name.orEmpty()) }
    var url by remember(initialDraft) { mutableStateOf(initialDraft?.url.orEmpty()) }
    var epgUrl by remember(initialDraft) { mutableStateOf(initialDraft?.epgUrl.orEmpty()) }
    var userAgent by remember(initialDraft) { mutableStateOf(initialDraft?.userAgent.orEmpty()) }
    var kindName by remember(initialDraft) { mutableStateOf(initialDraft?.kind?.name ?: SourceKind.AUTO.name) }
    var legalConfirmed by remember(initialDraft) { mutableStateOf(false) }
    val kind = SourceKind.valueOf(kindName)
    val localDefaultName = stringResource(R.string.source_local_default_name)

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            url = uri.toString()
            val pickedName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':').orEmpty()
            if (name.isBlank()) {
                name = pickedName
            }
            // 本地选择 .xml / 名称含 epg 的文件时，自动预选 XMLTV 节目单类型
            if (pickedName.endsWith(".xml", ignoreCase = true) || pickedName.contains("epg", ignoreCase = true)) {
                kindName = SourceKind.XMLTV_EPG.name
            }
        }
    }

    val urlInvalid = url.isNotBlank() && !SourceInput.isValidUrl(url)
    val duplicated = url.isNotBlank() && !urlInvalid && isDuplicate(url)
    val epgInvalid = kind != SourceKind.XMLTV_EPG && !SourceInput.isValidEpgUrl(epgUrl)
    val legalNeedsAttention = url.isNotBlank() && !urlInvalid && !duplicated && !epgInvalid && !legalConfirmed
    val canImport = url.isNotBlank() && !urlInvalid && !duplicated && !epgInvalid && legalConfirmed && !busy
    val blockingHint = when {
        canImport || busy -> null
        url.isBlank() -> stringResource(R.string.source_block_hint_url)
        legalNeedsAttention -> stringResource(R.string.source_block_hint_legal)
        else -> null
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val dialogMaxHeight = if (maxHeight < 680.dp) maxHeight else 680.dp
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .heightIn(max = dialogMaxHeight),
                shape = RoundedCornerShape(26.dp),
                color = OpenLiveColors.card,
                border = BorderStroke(1.dp, OpenLiveColors.stroke),
                tonalElevation = 6.dp,
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sources_add),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.source_dialog_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenLiveColors.textSecondary,
                            )
                        }
                        IconButton(onClick = onDismiss, enabled = !busy) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.live_cancel),
                                tint = OpenLiveColors.textSecondary,
                            )
                        }
                    }

                    // 表单内容可滚动，标题与底部操作按钮固定可见
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(top = 10.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.source_name_label)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = sourceFieldColors(),
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = {
                            Text(
                                stringResource(
                                    if (kind == SourceKind.XMLTV_EPG) {
                                        R.string.source_url_label_epg
                                    } else {
                                        R.string.source_url_label
                                    },
                                ),
                            )
                        },
                        placeholder = {
                            Text(
                                stringResource(
                                    if (kind == SourceKind.XMLTV_EPG) {
                                        R.string.source_url_hint_epg
                                    } else {
                                        R.string.source_url_hint
                                    },
                                ),
                            )
                        },
                        isError = urlInvalid || duplicated,
                        supportingText = when {
                            urlInvalid -> {
                                { Text(stringResource(R.string.source_url_error)) }
                            }

                            duplicated -> {
                                { Text(stringResource(R.string.source_url_duplicate)) }
                            }

                            else -> null
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = sourceFieldColors(),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { pickFile.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.source_pick_file),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        Text(
                            text = stringResource(R.string.source_or_file_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = OpenLiveColors.textMuted,
                        )
                    }

                    Text(
                        text = stringResource(R.string.source_kind_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = OpenLiveColors.textSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KindChip(SourceKind.AUTO, kind) { kindName = it.name }
                        KindChip(SourceKind.M3U, kind) { kindName = it.name }
                        KindChip(SourceKind.TXT, kind) { kindName = it.name }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KindChip(SourceKind.XMLTV_EPG, kind) { kindName = it.name }
                    }

                    if (kind != SourceKind.XMLTV_EPG) {
                        OutlinedTextField(
                            value = epgUrl,
                            onValueChange = { epgUrl = it },
                            label = { Text(stringResource(R.string.source_epg_label)) },
                            placeholder = { Text(stringResource(R.string.source_epg_hint)) },
                            isError = epgInvalid,
                            supportingText = if (epgInvalid) {
                                { Text(stringResource(R.string.source_epg_error)) }
                            } else {
                                null
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = sourceFieldColors(),
                        )
                    }
                    OutlinedTextField(
                        value = userAgent,
                        onValueChange = { userAgent = it },
                        label = { Text(stringResource(R.string.source_ua_label)) },
                        placeholder = { Text(stringResource(R.string.source_ua_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = sourceFieldColors(),
                    )

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = OpenLiveColors.cardElevated,
                        border = BorderStroke(
                            1.dp,
                            if (legalNeedsAttention) OpenLiveColors.warning.copy(alpha = 0.7f) else OpenLiveColors.strokeSoft,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { legalConfirmed = !legalConfirmed }.padding(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = legalConfirmed,
                                onCheckedChange = { legalConfirmed = it },
                            )
                            Text(
                                text = stringResource(R.string.source_legal_confirm),
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenLiveColors.textSecondary,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                            )
                        }
                    }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (blockingHint != null) {
                            Text(
                                text = blockingHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = OpenLiveColors.warning,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        TextButton(onClick = onDismiss, enabled = !busy) {
                            Text(stringResource(R.string.live_cancel))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            onClick = {
                                val normalized = SourceInput.normalizeUrl(url)
                                val defaultName = when {
                                    name.isNotBlank() -> name.trim()
                                    SourceInput.isLocal(normalized) -> localDefaultName
                                    else -> normalized.substringAfter("://").substringBefore("/")
                                }
                                onConfirm(
                                    SourceDraft(
                                        name = defaultName,
                                        url = normalized,
                                        kind = kind,
                                        epgUrl = if (kind == SourceKind.XMLTV_EPG) {
                                            null
                                        } else {
                                            epgUrl.trim().takeIf { it.isNotEmpty() }
                                        },
                                        userAgent = userAgent.trim().takeIf { it.isNotEmpty() },
                                    ),
                                )
                            },
                            enabled = canImport,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OpenLiveColors.accent,
                                contentColor = Color(0xFF03151E),
                                disabledContainerColor = OpenLiveColors.cardElevated,
                                disabledContentColor = OpenLiveColors.textMuted,
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.source_import),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun sourceFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = OpenLiveColors.cardElevated,
    unfocusedContainerColor = OpenLiveColors.cardElevated,
    focusedBorderColor = OpenLiveColors.accent,
    unfocusedBorderColor = OpenLiveColors.stroke,
    cursorColor = OpenLiveColors.accent,
    focusedLabelColor = OpenLiveColors.accent,
    unfocusedLabelColor = OpenLiveColors.textSecondary,
)

@Composable
private fun KindChip(option: SourceKind, selected: SourceKind, onSelect: (SourceKind) -> Unit) {
    FilterChip(
        selected = selected == option,
        onClick = { onSelect(option) },
        shape = RoundedCornerShape(50),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected == option,
            borderColor = OpenLiveColors.stroke,
            selectedBorderColor = OpenLiveColors.accent,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.dp,
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = OpenLiveColors.cardElevated,
            labelColor = OpenLiveColors.textSecondary,
            selectedContainerColor = OpenLiveColors.accent.copy(alpha = 0.18f),
            selectedLabelColor = OpenLiveColors.accent,
        ),
        label = { Text(kindLabel(option), style = MaterialTheme.typography.labelMedium) },
    )
}

@Composable
private fun ImportProgressDialog(
    sourceName: String,
    cancellable: Boolean,
    onCancel: () -> Unit,
) {
    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
                shape = RoundedCornerShape(24.dp),
                color = OpenLiveColors.card,
                border = BorderStroke(1.dp, OpenLiveColors.stroke),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        color = OpenLiveColors.accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(34.dp),
                    )
                    Text(
                        text = stringResource(R.string.sources_importing_named, sourceName),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = OpenLiveColors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.sources_importing_wait),
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenLiveColors.textSecondary,
                    )
                    if (cancellable) {
                        TextButton(onClick = onCancel) {
                            Text(
                                text = stringResource(R.string.sources_cancel_import),
                                color = OpenLiveColors.accent,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportResultDialog(
    named: NamedImportOutcome,
    onDismiss: () -> Unit,
) {
    val outcome = named.outcome
    val title: String
    val lines: List<String>
    when (outcome) {
        is ImportOutcome.Success -> {
            title = stringResource(R.string.source_result_title)
            val epgLine = outcome.epg?.let { epgUpdateText(it) }
            // 纯节目单源没有频道/线路，成功时只展示节目单更新结果，避免出现「0 个频道 · 0 条线路」的误导摘要
            val summary = if (outcome.channelCount == 0 && outcome.streamCount == 0 && outcome.epg is EpgUpdate.Updated) {
                null
            } else {
                stringResource(R.string.source_result_summary, outcome.channelCount, outcome.streamCount)
            }
            val warningsLine = if (outcome.warnings.isNotEmpty()) {
                stringResource(R.string.source_result_warnings, outcome.warnings.size)
            } else {
                null
            }
            lines = listOfNotNull(summary, epgLine, warningsLine)
        }

        ImportOutcome.NotModified -> {
            title = stringResource(R.string.source_not_modified)
            lines = emptyList()
        }

        is ImportOutcome.Failed -> {
            title = stringResource(R.string.source_result_failed)
            lines = listOf(importFailureText(outcome.failure))
        }
    }
    val warnings = (outcome as? ImportOutcome.Success)?.warnings.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = named.sourceName,
                    style = MaterialTheme.typography.labelMedium,
                    color = OpenLiveColors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                lines.forEach { line ->
                    Text(text = line, style = MaterialTheme.typography.bodyMedium)
                }
                if (warnings.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        warnings.forEach { warning ->
                            Text(
                                text = "• $warning",
                                style = MaterialTheme.typography.labelSmall,
                                color = OpenLiveColors.textSecondary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.source_result_ok))
            }
        },
    )
}

@Composable
private fun epgUpdateText(update: EpgUpdate): String = when (update) {
    is EpgUpdate.Updated -> stringResource(R.string.source_result_epg_updated, update.programCount)
    EpgUpdate.Empty -> stringResource(R.string.source_result_epg_empty)
    EpgUpdate.NotModified -> stringResource(R.string.source_result_epg_not_modified)
    is EpgUpdate.Failed -> stringResource(R.string.source_result_epg_failed, fetchFailureText(update.failure))
}

@Composable
private fun importFailureText(failure: ImportFailure): String = when (failure) {
    is ImportFailure.Fetch -> fetchFailureText(failure.failure)
    ImportFailure.EmptyEpg -> stringResource(R.string.source_failure_empty_epg)
    is ImportFailure.EmptyPlaylist -> {
        val warning = failure.firstWarning
        if (warning.isNullOrBlank()) {
            stringResource(R.string.source_failure_empty_playlist)
        } else {
            stringResource(R.string.source_failure_empty_playlist_hint, warning)
        }
    }

    is ImportFailure.Unexpected -> {
        val detail = failure.detail
        if (detail.isNullOrBlank()) {
            stringResource(R.string.source_failure_unexpected_generic)
        } else {
            stringResource(R.string.source_failure_unexpected, detail)
        }
    }
}

@Composable
private fun fetchFailureText(failure: FetchFailure): String = when (failure) {
    is FetchFailure.Http -> stringResource(R.string.fetch_failure_http, failure.code)
    FetchFailure.Timeout -> stringResource(R.string.fetch_failure_timeout)
    FetchFailure.Network -> stringResource(R.string.fetch_failure_network)
    FetchFailure.TooManyRedirects -> stringResource(R.string.fetch_failure_too_many_redirects)
    FetchFailure.InvalidRedirect -> stringResource(R.string.fetch_failure_invalid_redirect)
    FetchFailure.ResponseTooLarge -> stringResource(R.string.fetch_failure_response_too_large)
    FetchFailure.DecompressedTooLarge -> stringResource(R.string.fetch_failure_decompressed_too_large)
    FetchFailure.LocalFileUnavailable -> stringResource(R.string.fetch_failure_local_unavailable)
    is FetchFailure.Unexpected -> {
        val detail = failure.detail
        if (detail.isNullOrBlank()) {
            stringResource(R.string.fetch_failure_unexpected_generic)
        } else {
            stringResource(R.string.fetch_failure_unexpected, detail)
        }
    }
}

@Composable
private fun sourceFailureShortText(code: String?): String = when {
    code == null -> stringResource(R.string.source_failure_unexpected_generic)
    code.startsWith("http_") -> stringResource(
        R.string.fetch_failure_http,
        code.removePrefix("http_").toIntOrNull() ?: 0,
    )

    code == "timeout" -> stringResource(R.string.fetch_failure_timeout)
    code == "network" -> stringResource(R.string.fetch_failure_network)
    code == "redirects" -> stringResource(R.string.fetch_failure_too_many_redirects)
    code == "invalid_redirect" -> stringResource(R.string.fetch_failure_invalid_redirect)
    code == "too_large" -> stringResource(R.string.fetch_failure_response_too_large)
    code == "decompressed_too_large" -> stringResource(R.string.fetch_failure_decompressed_too_large)
    code == "local_unavailable" -> stringResource(R.string.fetch_failure_local_unavailable)
    code == "empty_playlist" -> stringResource(R.string.source_failure_empty_playlist)
    code == "empty_epg" -> stringResource(R.string.source_failure_empty_epg)
    else -> stringResource(R.string.source_failure_unexpected_generic)
}

@Composable
private fun kindLabel(kind: SourceKind): String = when (kind) {
    SourceKind.AUTO -> stringResource(R.string.kind_auto)
    SourceKind.M3U -> stringResource(R.string.kind_m3u)
    SourceKind.TXT -> stringResource(R.string.kind_txt)
    SourceKind.XMLTV_EPG -> stringResource(R.string.kind_xmltv)
}

private fun formatDateTime(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))