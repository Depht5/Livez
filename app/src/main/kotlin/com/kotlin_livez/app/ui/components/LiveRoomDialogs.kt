package com.kotlin_livez.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kotlin_livez.app.di.ServiceContainer
import com.kotlin_livez.app.modules.live_room.LiveRoomController
import com.kotlin_livez.app.player.PlayerEngine
import com.kotlin_livez.app.ui.theme.AppUiStyle
import com.kotlin_livez.app.ui.theme.CustomIcons
import com.kotlin_livez.app.ui.theme.LocalAppDarkTheme
import com.kotlin_livez.app.ui.theme.LocalUiStyle
import com.kotlin_livez.core.model.LiveMessage
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.SliderDefaults as MiuixSliderDefaults
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.miuixShape
import com.kotlin_livez.core.model.LiveMessageType
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** ⋮ 菜单动作（对齐旧 LiveRoomSheets.showMenuSheet 的 items 顺序与文案）。 */
enum class RoomMenuAction(val label: String) {
    Quality("清晰度"),
    Line("播放线路"),
    DanmuSettings("弹幕设置"),
    LiveSettings("直播设置"),
    DanmuShield("弹幕屏蔽"),
    PlayInfo("播放信息"),
    CopyLink("复制链接"),
    CopyPlayUrl("复制播放直链"),
    Share("分享"),
    Refresh("刷新直播间"),
}

/**
 * 全屏 ⋮ 菜单（task 08-31-live-room-menu-brightness-fix：去掉清晰度/播放线路/弹幕设置——
 * 全屏控制层底栏已有这三个入口，菜单不再重复；「弹幕屏蔽」下方新增「播放信息」）。
 */
val ROOM_MENU_ITEMS_FULLSCREEN = listOf(
    RoomMenuAction.LiveSettings,
    RoomMenuAction.DanmuShield,
    RoomMenuAction.PlayInfo,
    RoomMenuAction.CopyLink,
    RoomMenuAction.CopyPlayUrl,
    RoomMenuAction.Share,
    RoomMenuAction.Refresh,
)

/**
 * 非全屏 ⋮ 菜单（同一任务：去掉刷新直播间/清晰度/弹幕设置——竖屏底栏刷新按钮与
 * 控制层清晰度/弹幕设置入口已覆盖，菜单不再重复；播放线路竖屏无入口，保留；
 * 「弹幕屏蔽」下方新增「播放信息」）。
 */
val ROOM_MENU_ITEMS_PORTRAIT = listOf(
    RoomMenuAction.Line,
    RoomMenuAction.LiveSettings,
    RoomMenuAction.DanmuShield,
    RoomMenuAction.PlayInfo,
    RoomMenuAction.CopyLink,
    RoomMenuAction.CopyPlayUrl,
    RoomMenuAction.Share,
)

/**
 * 直播间弹层集合（Compose 版）—— 替换旧 View 体系 `ui/LiveRoomSheets.kt`，
 * 对应 Flutter `showQualitySheet`/`showPlayUrlsSheet`/`showDanmuSettingsSheet`/
 * `showLiveSettingsSheet`/`showDebugInfo` 的 Android 实现（弹幕屏蔽已迁至独立页 `DanmuShieldScreen`）。
 *
 * **文件位置说明**：弹层与聊天消息底部操作菜单独立成文件避免 LiveRoomScreen.kt 膨胀；
 * 沿用「弹层只发动作与持久化，不做控制器逻辑」惯例（dialogs stay in the View layer）。
 */

/** 弹层种类（LiveRoomScreen 用单个状态驱动显示哪个弹层；弹幕屏蔽已迁至独立页面 DanmuShieldScreen）。 */
enum class RoomSheet { None, Menu, Quality, Line, DanmuSettings, LiveSettings, PlayInfo }

/* ---------- ⋮ 菜单 ---------- */

/**
 * `⋮` 菜单：条目点击经 [onAction] 上抛（action 对应列表项），动作由宿主分发。
 * 菜单项列表由宿主按全屏/非全屏传入（[ROOM_MENU_ITEMS_FULLSCREEN] / [ROOM_MENU_ITEMS_PORTRAIT]）。
 */
@Composable
fun RoomMenuDialog(
    items: List<RoomMenuAction>,
    onAction: (RoomMenuAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val isMiuix = LocalUiStyle.current == AppUiStyle.Miuix
    val itemShape = adaptiveShape(10.dp)
    AppActionDialog(
        show = true,
        title = "直播间菜单",
        onDismiss = onDismiss,
        dismissText = if (isMiuix) "取消" else null,
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            items.forEach { action ->
                Text(
                    text = action.label,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(itemShape)
                        .clickable {
                            view.performSettingClickHaptic()
                            onAction(action)
                        }
                        .padding(horizontal = if (isMiuix) 8.dp else 0.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/* ---------- 播放信息 ---------- */

/**
 * 播放信息弹窗：按需每秒轮询一次 [PlayerEngine.readPlaybackInfo]，展示当前分辨率/帧率/码率/
 * 缓冲/下载速率/丢帧及编解码、播放地址等实时诊断数据。
 */
@Composable
fun PlayInfoDialog(
    controller: LiveRoomController,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val playUrls by controller.playUrls.collectAsStateWithLifecycle()
    val currentPlayUrl = playUrls.getOrNull(controller.currentLineIndex).orEmpty()

    var snapshot by remember { mutableStateOf(PlayerEngine.instance.readPlaybackInfo()) }
    LaunchedEffect(Unit) {
        while (true) {
            snapshot = PlayerEngine.instance.readPlaybackInfo()
            delay(1000L)
        }
    }

    val entries = remember(snapshot, currentPlayUrl) {
        snapshot.toDisplayEntries(playUrl = currentPlayUrl)
    }

    AppInfoDialog(
        show = true,
        title = "播放信息",
        onDismiss = {
            view.performSettingClickHaptic()
            onDismiss()
        },
        dismissText = "关闭",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            entries.forEach { (label, value) ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = value,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/* ---------- 聊天消息长按底部菜单 ---------- */

/**
 * 聊天区消息长按弹出的可拉动底部菜单：
 * - 常驻挂载，由 [message] 是否非空驱动 `AppModalBottomSheet(show = ...)` 保留 Miuix 弹性进出场动画；
 * - Miuix 风格：使用居中标题「弹幕操作」，复用 WindowBottomSheet 内置左右 24dp 边距，
 *   以 G2 16dp 圆角柔和分层卡片呈现「发送者 + 弹幕正文」预览与三项操作，底部配全宽「取消」按钮；
 * - Material 3 风格：维持既有紧凑双卡片布局。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatMessageActionSheet(
    message: LiveMessage?,
    onShieldContent: (LiveMessage) -> Unit,
    onShieldUser: (LiveMessage) -> Unit,
    onCopyMessage: (LiveMessage) -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val isMiuix = LocalUiStyle.current == AppUiStyle.Miuix
    val isDark = LocalAppDarkTheme.current
    var lastMessage by remember { mutableStateOf<LiveMessage?>(null) }
    androidx.compose.runtime.SideEffect {
        if (message != null) lastMessage = message
    }
    val displayMessage = message ?: lastMessage

    AppModalBottomSheet(
        show = message != null,
        onDismiss = onDismiss,
        title = if (isMiuix) "弹幕操作" else null,
    ) {
        val target = displayMessage ?: return@AppModalBottomSheet
        val userPrefix = if (target.type == LiveMessageType.superChat) {
            "【醒目】${target.userName}"
        } else {
            target.userName
        }

        if (isMiuix) {
            // WindowBottomSheet 自带左右 24dp insideMargin，此处不再叠加水平外边距；
            // 容器色相对弹窗底色 background（浅色白 / 深色 #242424）做清晰分层。
            val cardShape = miuixShape(16.dp)
            val cardBg = if (isDark) {
                MiuixTheme.colorScheme.surfaceContainerHighest
            } else {
                MiuixTheme.colorScheme.surface
            }
            val dividerColor = MiuixTheme.colorScheme.dividerLine

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
            ) {
                // 弹幕预览卡片：发送者与正文上下分层，便于阅读
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(cardBg)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    if (userPrefix.isNotBlank()) {
                        Text(
                            text = userPrefix,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    Text(
                        text = target.message,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 操作分组卡片
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(cardBg),
                ) {
                    ChatMessageActionItem(
                        label = "屏蔽该弹幕内容",
                        isMiuix = true,
                        onClick = {
                            view.performSettingClickHaptic()
                            onShieldContent(target)
                        },
                    )
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = dividerColor,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    ChatMessageActionItem(
                        label = "屏蔽该用户",
                        isMiuix = true,
                        onClick = {
                            view.performSettingClickHaptic()
                            onShieldUser(target)
                        },
                    )
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = dividerColor,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    ChatMessageActionItem(
                        label = "复制弹幕",
                        isMiuix = true,
                        onClick = {
                            view.performSettingClickHaptic()
                            onCopyMessage(target)
                        },
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                MiuixTextButton(
                    text = "取消",
                    onClick = {
                        view.performSettingClickHaptic()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            return@AppModalBottomSheet
        }

        val cardShape = RoundedCornerShape(12.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            val headerText = buildAnnotatedString {
                if (userPrefix.isNotBlank()) {
                    withStyle(
                        SpanStyle(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                        ),
                    ) {
                        append("$userPrefix：")
                    }
                }
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface)) {
                    append(target.message)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    text = headerText,
                    fontSize = 14.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                ChatMessageActionItem(
                    label = "屏蔽该弹幕内容",
                    isMiuix = false,
                    onClick = {
                        view.performSettingClickHaptic()
                        onShieldContent(target)
                    },
                )
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                ChatMessageActionItem(
                    label = "屏蔽该用户",
                    isMiuix = false,
                    onClick = {
                        view.performSettingClickHaptic()
                        onShieldUser(target)
                    },
                )
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                ChatMessageActionItem(
                    label = "复制弹幕",
                    isMiuix = false,
                    onClick = {
                        view.performSettingClickHaptic()
                        onCopyMessage(target)
                    },
                )
            }
        }
    }
}

@Composable
private fun ChatMessageActionItem(
    label: String,
    isMiuix: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        fontSize = 15.sp,
        fontWeight = if (isMiuix) FontWeight.Medium else FontWeight.Normal,
        color = if (isMiuix) MiuixTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
    )
}

/* ---------- 清晰度 / 线路 ---------- */

/**
 * 清晰度选择：单选高亮当前档（等价旧 setSingleChoiceItems）；
 * 空列表由宿主拦截（toast「暂无清晰度信息」后不打开）。
 */
@Composable
fun QualityDialog(
    names: List<String>,
    checkedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val values = remember(names) { names.indices.map { it.toString() } }
    AppSingleChoiceDialog(
        show = true,
        title = "清晰度",
        labels = names,
        values = values,
        selectedValue = checkedIndex.toString(),
        onSelect = { it.toIntOrNull()?.let(onSelect) },
        onDismiss = onDismiss,
    )
}

/**
 * 播放线路选择：标签「线路1..N」（等价旧 showPlayUrlsSheet）；
 * 空列表由宿主拦截（toast「暂无播放线路」后不打开）。
 */
@Composable
fun LineDialog(
    count: Int,
    checkedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val labels = remember(count) { List(count) { "线路${it + 1}" } }
    val values = remember(count) { List(count) { it.toString() } }
    AppSingleChoiceDialog(
        show = true,
        title = "播放线路",
        labels = labels,
        values = values,
        selectedValue = checkedIndex.toString(),
        onSelect = { it.toIntOrNull()?.let(onSelect) },
        onDismiss = onDismiss,
    )
}

/* ---------- 弹幕设置 ---------- */

/** 字体粗细 1–9 档标签（对齐 Dart danmu_settings_page 的 ["极细".."极粗"]）。 */
private val FONT_WEIGHT_LABELS = listOf("极细", "很细", "细", "正常", "小粗", "偏粗", "粗", "很粗", "极粗")

/**
 * 弹幕设置（竖屏底部弹窗）：壳层 + 标题 + 共用行内容，即时持久化。
 * 全屏时由 LiveRoomScreen 改挂 [DanmuSettingsSidePanel]（右侧小窗，对齐原项目
 * showRightDialog），两者共用 [DanmuSettingsRows]。
 */
@Composable
fun DanmuSettingsSheet(
    onDismiss: () -> Unit,
    viewportHeight: Float = 0f,
) {
    val isMiuix = LocalUiStyle.current == AppUiStyle.Miuix
    AppModalBottomSheet(
        show = true,
        onDismiss = onDismiss,
        title = if (isMiuix) "弹幕设置" else null,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(
                    start = if (isMiuix) 4.dp else 20.dp,
                    end = if (isMiuix) 4.dp else 20.dp,
                    bottom = 24.dp,
                ),
        ) {
            if (!isMiuix) SheetTitle(text = "弹幕设置")
            DanmuSettingsRows(viewportHeight)
        }
    }
}

/**
 * 弹幕设置行内容：「弹幕显示」8 项（默认开启/显示表情/显示区域/显示几行/不透明度/字号/粗细/速度），
 * 即时持久化。对齐 Dart `danmu_settings_page.dart` 弹幕显示区块；竖屏底部弹窗与
 * 全屏右侧小窗共用（task 08-29-nav-anim-danmu-panel）。
 * 数值行内联实现而非复用 SettingSliderRow：旧行型需要整数步进 + 单位后缀 +
 * valueLabel（如粗细的 极细..极粗），SettingSliderRow 的 Float API 不适用。
 *
 * 可见性为 `internal`（task 10-17-ui-material3-details-and-redesign）：竖屏底部弹窗、
 * 全屏右侧小窗之外，直播间内联「设置」Tab（`LiveRoomScreen.SettingsTabContent`）
 * 也要复用同一组行，避免第三份实现漂移。
 */
@Composable
internal fun DanmuSettingsRows(
    viewportHeight: Float,
    inCard: Boolean = false,
) {
    val settings = ServiceContainer.appSettings
    val danmuEnable by settings.danmuEnable.collectAsStateWithLifecycle()
    val danmuRenderEmoji by settings.danmuRenderEmoji.collectAsStateWithLifecycle()
    val danmuArea by settings.danmuArea.collectAsStateWithLifecycle()
    val danmuLineCount by settings.danmuLineCount.collectAsStateWithLifecycle()
    val danmuOpacity by settings.danmuOpacity.collectAsStateWithLifecycle()
    val danmuSize by settings.danmuSize.collectAsStateWithLifecycle()
    val danmuFontWeight by settings.danmuFontWeight.collectAsStateWithLifecycle()
    val danmuSpeed by settings.danmuSpeed.collectAsStateWithLifecycle()

    // 弹幕层视口高度（px）：优先取直播间实际弹幕层高度；否则按原项目回退
    // `min(屏宽,屏高)×9/16` clamp(180dp..屏高)（_resolvePreviewViewportHeight）。
    // 字体/行数评估统一 px 口径（与渲染一致）。
    val density = LocalDensity.current.density
    val context = LocalContext.current
    val effectiveViewportH: Float = remember(viewportHeight, density) {
        if (viewportHeight > 0f) {
            viewportHeight
        } else {
            val w = context.resources.displayMetrics.widthPixels.toFloat()
            val h = context.resources.displayMetrics.heightPixels.toFloat()
            val shortest = minOf(w, h)
            (shortest * 9f / 16f).coerceIn(180f * density, h)
        }
    }
    // 当前字体下的可视行数上限（随弹幕层高度/显示区域/字号动态，对齐 estimateDanmuMaxVisibleLineCount）
    val maxVisibleLines by remember(effectiveViewportH, danmuArea, danmuSize, density) {
        derivedStateOf {
            settings.estimateDanmuMaxVisibleLineCount(
                viewportHeight = effectiveViewportH,
                area = danmuArea,
                fontSize = danmuSize * density,
            ).coerceAtLeast(1)
        }
    }
    // 显示区域单选弹层显隐（已改为 4 档滑条，不再需要弹层）
    // 应用显示区域档位并保持「行数自动收紧」（对齐原项目 onChanged 逻辑）
    fun applyDanmuArea(nextArea: Float) {
        val prevArea = danmuArea
        settings.setDanmuArea(nextArea)
        if (kotlin.math.abs(nextArea - prevArea) < 0.01f) return
        val nextMax = settings.estimateDanmuMaxVisibleLineCount(
            viewportHeight = effectiveViewportH,
            area = nextArea,
            fontSize = danmuSize * density,
        )
        if (settings.danmuLineCount.value > nextMax && nextMax >= 1) {
            settings.setDanmuLineCount(nextMax)
        }
    }

    // 默认开启
    if (inCard) {
        SettingSwitchRow(
            title = "默认开启",
            subtitle = "",
            checked = danmuEnable,
            onChange = { settings.setDanmuEnable(it) },
        )
    } else {
        SheetSwitchRow(label = "默认开启", checked = danmuEnable) {
            settings.setDanmuEnable(it)
        }
    }
    // 显示弹幕表情
    if (inCard) {
        SettingSwitchRow(
            title = "显示弹幕表情",
            subtitle = "",
            checked = danmuRenderEmoji,
            onChange = { settings.setDanmuRenderEmoji(it) },
        )
    } else {
        SheetSwitchRow(label = "显示弹幕表情", checked = danmuRenderEmoji) {
            settings.setDanmuRenderEmoji(it)
        }
    }
    // 显示区域（4 档滑条：全屏/3/4屏/半屏/1/4屏，task player-ui-polish；
    // 对齐原项目「显示区域」滑条语义，仅 4 个刻度；改档后保持「行数自动收紧」联动）
    val areaIndex = (DANMU_AREA_OPTIONS.indexOfFirst {
        kotlin.math.abs(it.first - danmuArea) < 0.01f
    } + 1).coerceIn(1, 4)
    SheetSliderRow(
        label = "显示区域",
        value = areaIndex,
        min = 1,
        max = 4,
        steps = 2, // 共 4 档（全屏/3/4屏/半屏/1/4屏）
        valueLabel = { idx -> DANMU_AREA_OPTIONS[(idx - 1).coerceIn(0, 3)].second },
        inCard = inCard,
        onChange = { idx ->
            applyDanmuArea(DANMU_AREA_OPTIONS[(idx - 1).coerceIn(0, 3)].first)
        },
    )
    // 显示几行（0=不显示，对齐 Dart lineCount=0 语义）；
    // 上限随弹幕层高度×显示区域×字号动态（对齐原项目 _buildDanmuLineValueMap），
    // 右侧数值显示「当前/上限」便于观察动态范围。
    SheetSliderRow(
        label = "显示几行",
        value = danmuLineCount.coerceIn(0, maxVisibleLines),
        min = 0,
        max = maxVisibleLines,
        valueLabel = { v -> "$v/$maxVisibleLines" },
        inCard = inCard,
        onChange = { settings.setDanmuLineCount(it) },
    )
    // 不透明度（%）
    SheetSliderRow(
        label = "不透明度",
        value = (danmuOpacity * 100).roundToInt().coerceIn(10, 100),
        min = 10,
        max = 100,
        unit = "%",
        showTickDots = false,
        inCard = inCard,
        onChange = { settings.setDanmuOpacity(it / 100f) },
    )
    // 字体大小：改字号后若当前行数超新上限则自动收紧（对齐原项目）
    SheetSliderRow(
        label = "字体大小",
        value = danmuSize.roundToInt(),
        min = 8,
        max = 72,
        showTickDots = false,
        inCard = inCard,
        onChange = { v ->
            val nextSize = v.toFloat()
            val nextMax = settings.estimateDanmuMaxVisibleLineCount(
                viewportHeight = effectiveViewportH,
                fontSize = nextSize * density,
            )
            if (settings.danmuLineCount.value > nextMax && nextMax >= 1) {
                settings.setDanmuLineCount(nextMax)
            }
            settings.setDanmuSize(nextSize)
        },
    )
    // 字体粗细（1–9，极细..极粗）
    SheetSliderRow(
        label = "字体粗细",
        value = danmuFontWeight,
        min = 1,
        max = 9,
        valueLabel = { v -> FONT_WEIGHT_LABELS.getOrElse(v - 1) { "$v" } },
        inCard = inCard,
        onChange = { settings.setDanmuFontWeight(it) },
    )
    // 滚动速度（秒数，越小越快；对齐 Dart danmuSpeed 语义）
    SheetSliderRow(
        label = "滚动速度",
        value = danmuSpeed.roundToInt(),
        min = 4,
        max = 20,
        unit = "秒",
        inCard = inCard,
        onChange = { settings.setDanmuSpeed(it.toFloat()) },
    )
}

/** 弹幕显示区域 4 档（对齐用户需求：全屏/3/4屏/半屏/1/4屏 → 1.0/0.75/0.5/0.25）。 */
private val DANMU_AREA_OPTIONS = listOf(
    1.00f to "全屏",
    0.75f to "3/4屏",
    0.50f to "半屏",
    0.25f to "1/4屏",
)

/* ---------- 弹幕设置（全屏右侧小窗） ---------- */

/**
 * 全屏右侧小窗公共壳层（task 10-17-ui-material3-details-and-redesign 抽取）——
 * 对齐原项目 `Utils.showRightDialog(title, width=400)`：全高面板贴右缘、透明遮罩
 * 点外部关闭、头部「返回箭头 + 标题」+ 分隔线、内容区可滚动。供弹幕设置
 * （[DanmuSettingsSidePanel]）与直播设置（[LiveSettingsSidePanel]）共用。
 *
 * **抽取前的两处实现逐字等价**（原两份除标题与内容外完全同构）：
 * 遮罩 `fillMaxSize` + `pointerInput { detectTapGestures { onDismiss() } }`；
 * 面板 `align(CenterEnd)` + `fillMaxHeight()` + `width(400.dp)` +
 * `background(surface, RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp))`；
 * 头部 `fillMaxWidth().height(48.dp)` + 48dp 无 ripple 关闭热区（`CustomIcons.Back` 24dp）
 * + 16sp/Medium 标题；分隔线 `HorizontalDivider(1.dp, outlineVariant)`；
 * 内容 Column `fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp)`。
 *
 * 滑入/滑出动画仍由宿主 AnimatedVisibility 承担（200ms，右缘进/出），本组件只负责静态布局。
 *
 * @param content 面板内容（吃内层 Column 的作用域，可纵向排列多组设置行）。
 */
@Composable
private fun FullscreenSidePanel(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // 透明遮罩：点外部关闭 + 挡住下层手势（对齐原项目 maskColor transparent）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        )
        // 面板：全高、宽 400dp（对齐原项目 width=400）、左侧圆角 4dp、surface 底色
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(400.dp)
                .background(
                    MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp),
                ),
        ) {
            // 头部：返回箭头 + 标题（对齐原 ListTile leading arrow_back + title）
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = CustomIcons.Back,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                content = content,
            )
        }
    }
}

/**
 * 全屏弹幕设置右侧小窗 —— 壳层见 [FullscreenSidePanel]；行内容与竖屏底部弹窗
 * 共用 [DanmuSettingsRows]。
 */
@Composable
fun DanmuSettingsSidePanel(
    viewportHeight: Float,
    onDismiss: () -> Unit,
) {
    FullscreenSidePanel(title = "弹幕设置", onDismiss = onDismiss) {
        DanmuSettingsRows(viewportHeight)
    }
}

/* ---------- 直播设置 ---------- */

/**
 * 直播设置行内容（自动退出开关 + 退出分钟数滑条）—— 竖屏底部弹窗与全屏右侧小窗共用
 * （对齐弹幕设置的双形态：DanmuSettingsSheet / DanmuSettingsSidePanel 共用 DanmuSettingsRows）；
 * 直播间内联「设置」Tab（`LiveRoomScreen.SettingsTabContent`）同样复用本组行，
 * 故可见性为 `internal`（task 10-17-ui-material3-details-and-redesign）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiveSettingsRows(
    controller: LiveRoomController,
    inCard: Boolean = false,
) {
    val settings = ServiceContainer.appSettings
    val view = LocalView.current
    val autoExitEnable by controller.autoExitEnable.collectAsStateWithLifecycle()
    val minutes by settings.roomAutoExitDuration.collectAsStateWithLifecycle()
    val currentMinutes = minutes.coerceIn(5, 180)

    // 自动退出开关
    if (inCard) {
        SettingSwitchRow(
            title = "自动退出直播间",
            subtitle = "",
            checked = autoExitEnable,
            onChange = { controller.setAutoExitEnabled(it) },
        )
    } else {
        SheetSwitchRow(label = "自动退出直播间", checked = autoExitEnable) {
            controller.setAutoExitEnabled(it)
        }
    }
    // 退出分钟数（5–180；同时写全局两项 + 房间级时长，对齐旧实现三连调用）
    Column(
        modifier = if (inCard) {
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp)
        } else {
            Modifier.fillMaxWidth().padding(top = 12.dp)
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "退出时长",
                fontSize = if (inCard) 16.sp else 14.sp,
                fontWeight = if (inCard) FontWeight.Medium else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$currentMinutes 分钟",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // 连续量滑条（Miuix 走圆润厚轨滑杆，M3 保持无刻度光条；双风格共用统一线性马达触感）
        if (LocalUiStyle.current == AppUiStyle.Miuix) {
            Spacer(modifier = Modifier.height(6.dp))
            MiuixSlider(
                value = currentMinutes.toFloat(),
                onValueChange = { v ->
                    val m = v.roundToInt().coerceIn(5, 180)
                    if (m != currentMinutes) {
                        view.performSettingSliderHaptic()
                    }
                    settings.setRoomAutoExitDuration(m)
                    settings.setAutoExitDuration(m)
                    controller.setAutoExitMinutes(m)
                },
                valueRange = 5f..180f,
                hapticEffect = MiuixSliderDefaults.SliderHapticEffect.None,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(6.dp))
        } else {
            val sliderState = rememberSliderState(
                value = currentMinutes.toFloat(),
                steps = 0,
                trackRange = 5f..180f,
            )
            LaunchedEffect(currentMinutes) {
                if (sliderState.value.roundToInt() != currentMinutes) {
                    sliderState.value = currentMinutes.toFloat()
                }
            }
            Slider(
                state = sliderState,
                onValueChange = { v ->
                    sliderState.value = v
                    val m = v.roundToInt().coerceIn(5, 180)
                    if (m != currentMinutes) {
                        view.performSettingSliderHaptic()
                    }
                    settings.setRoomAutoExitDuration(m)
                    settings.setAutoExitDuration(m)
                    controller.setAutoExitMinutes(m)
                },
                modifier = Modifier.fillMaxWidth(),
                track = { state ->
                    SliderDefaults.Track(
                        sliderState = state,
                        drawStopIndicator = null,
                        drawTick = { _, _ -> },
                        thumbTrackGapSize = 0.dp,
                    )
                },
            )
        }
    }
}

/** 直播设置（竖屏底部弹窗）：壳层 + 标题 + 共用行内容。全屏时由 LiveRoomScreen 挂 [LiveSettingsSidePanel]。 */
@Composable
fun LiveSettingsSheet(
    controller: LiveRoomController,
    onDismiss: () -> Unit,
) {
    val isMiuix = LocalUiStyle.current == AppUiStyle.Miuix
    AppModalBottomSheet(
        show = true,
        onDismiss = onDismiss,
        title = if (isMiuix) "直播设置" else null,
    ) {
        Column(
            modifier = Modifier.padding(
                start = if (isMiuix) 4.dp else 20.dp,
                end = if (isMiuix) 4.dp else 20.dp,
                bottom = 24.dp,
            ),
        ) {
            if (!isMiuix) SheetTitle(text = "直播设置")
            LiveSettingsRows(controller)
        }
    }
}

/**
 * 全屏直播设置右侧小窗 —— 壳层见 [FullscreenSidePanel]；行内容与竖屏底部弹窗
 * 共用 [LiveSettingsRows]。
 */
@Composable
fun LiveSettingsSidePanel(
    controller: LiveRoomController,
    onDismiss: () -> Unit,
) {
    FullscreenSidePanel(title = "直播设置", onDismiss = onDismiss) {
        LiveSettingsRows(controller)
    }
}

/* ---------- 小部件 ---------- */

/** 弹层标题：16sp 深色（对齐旧 sheetTitle）。 */
@Composable
private fun SheetTitle(text: String) {
    Text(
        text = text,
        fontSize = 16.sp,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

/** 开关行：label 左 + Switch 右（Miuix 走 Miuix Switch，M3 走既有 Switch）。 */
@Composable
private fun SheetSwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val isMiuix = LocalUiStyle.current == AppUiStyle.Miuix
    val view = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = { next ->
                    view.performSettingToggleHaptic(next)
                    onChange(next)
                },
            )
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (isMiuix) {
            CompositionLocalProvider(LocalHapticFeedback provides NoOpHapticFeedback) {
                MiuixSwitch(
                    checked = checked,
                    onCheckedChange = null,
                )
            }
        } else {
            Switch(
                checked = checked,
                onCheckedChange = null,
                // 选中态用主色红系，与全局配色一致（对齐 SettingRows 的处理）
                colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/**
 * 整数滑杆行：label + 右侧数值文本（valueLabel 优先，否则 "$value$unit"）+ 下方滑杆。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetSliderRow(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    unit: String = "",
    valueLabel: ((Int) -> String)? = null,
    steps: Int? = null,
    showTickDots: Boolean = true,
    inCard: Boolean = false,
    onChange: (Int) -> Unit,
) {
    val view = LocalView.current
    val isMiuix = LocalUiStyle.current == AppUiStyle.Miuix
    val display = valueLabel?.invoke(value) ?: "$value$unit"
    Column(
        modifier = if (inCard) {
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 2.dp)
        } else {
            Modifier.fillMaxWidth().padding(top = 10.dp)
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                fontSize = if (inCard) 16.sp else 14.sp,
                fontWeight = if (inCard) FontWeight.Medium else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(text = display, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (isMiuix) {
            Spacer(modifier = Modifier.height(6.dp))
            MiuixSlider(
                value = value.toFloat().coerceIn(min.toFloat(), max.toFloat()),
                onValueChange = { v ->
                    val next = v.roundToInt().coerceIn(min, max)
                    if (next != value) {
                        view.performSettingSliderHaptic()
                    }
                    onChange(next)
                },
                valueRange = min.toFloat()..max.toFloat(),
                steps = if (showTickDots) (steps ?: (max - min - 1)).coerceAtLeast(0) else 0,
                hapticEffect = MiuixSliderDefaults.SliderHapticEffect.None,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(6.dp))
        } else {
            val resolvedSteps = if (showTickDots) (steps ?: (max - min - 1)).coerceAtLeast(0) else 0
            val clampedValue = value.toFloat().coerceIn(min.toFloat(), max.toFloat())
            val sliderState = rememberSliderState(
                value = clampedValue,
                steps = resolvedSteps,
                trackRange = min.toFloat()..max.toFloat(),
            )
            LaunchedEffect(clampedValue) {
                if (sliderState.value.roundToInt() != clampedValue.roundToInt()) {
                    sliderState.value = clampedValue
                }
            }
            Slider(
                state = sliderState,
                onValueChange = { v ->
                    sliderState.value = v
                    val next = v.roundToInt().coerceIn(min, max)
                    if (next != value) {
                        view.performSettingSliderHaptic()
                    }
                    onChange(next)
                },
                modifier = Modifier.fillMaxWidth(),
                track = { state ->
                    if (showTickDots) {
                        SliderDefaults.Track(sliderState = state)
                    } else {
                        SliderDefaults.Track(
                            sliderState = state,
                            drawStopIndicator = null,
                            drawTick = { _, _ -> },
                            thumbTrackGapSize = 0.dp,
                        )
                    }
                },
            )
        }
    }
}
