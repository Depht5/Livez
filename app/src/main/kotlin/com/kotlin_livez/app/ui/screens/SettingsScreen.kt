package com.kotlin_livez.app.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kotlin_livez.app.app.controller.AppSettingsController
import com.kotlin_livez.app.di.ServiceContainer
import com.kotlin_livez.app.modules.settings.other.OtherSettingsController
import com.kotlin_livez.app.services.MpvOptionsService
import com.kotlin_livez.app.ui.Router
import com.kotlin_livez.app.ui.components.AppPageScaffold
import com.kotlin_livez.app.ui.components.AppSingleChoiceDialog
import com.kotlin_livez.app.ui.components.SettingClickRow
import com.kotlin_livez.app.ui.components.SettingGroupCard
import com.kotlin_livez.app.ui.components.SettingSectionTitle
import com.kotlin_livez.app.ui.components.SettingSwitchRow

/**
 * 设置页（Compose 版）—— 对应 Dart `settings_page.dart`（核心播放/弹幕/画质项），
 * 替换现版 View 体系 `ui/SettingsActivity.kt`，注册为 "settings" 路由。
 *
 * 结构镜像：surfaceContainerLow 底（对应原 #F5F5F5）+ 可滚动列 + 四个分组（播放/弹幕/画质/其他），
 * 行组件复用 ui/components/SettingRows.kt（Compose 版）。
 * 全部条目直接绑定 [AppSettingsController] 的 StateFlow 与 setter；
 * 声明式订阅自动刷新行副标题，替代旧版「改档位后整页重建」的简化实现。
 * 完整设置分项（屏蔽词、快捷访问、站点排序等）后续逐步接入（对齐现版范围）。
 */
@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val settings = ServiceContainer.appSettings
    // ===== 设置项状态订阅（字段名与 setter 均取自 AppSettingsController 源码）=====
    val mpvProfile by settings.mpvProfile.collectAsStateWithLifecycle()
    val audioOutputDriver by settings.audioOutputDriver.collectAsStateWithLifecycle()
    val allowBackgroundPlayback by settings.allowBackgroundPlayback.collectAsStateWithLifecycle()
    val autoFullScreen by settings.autoFullScreen.collectAsStateWithLifecycle()
    val playerGestureControlEnable by settings.playerGestureControlEnable.collectAsStateWithLifecycle()
    val danmuEnable by settings.danmuEnable.collectAsStateWithLifecycle()
    val danmuRenderEmoji by settings.danmuRenderEmoji.collectAsStateWithLifecycle()
    val shieldList by settings.shieldList.collectAsStateWithLifecycle()
    val userShieldList by settings.userShieldList.collectAsStateWithLifecycle()
    val qualityLevel by settings.qualityLevel.collectAsStateWithLifecycle()
    // 弹幕气泡开关（其他分组；task 08-29-chat-pin-bubble-follow-grid）
    val danmuBubble by settings.danmuBubble.collectAsStateWithLifecycle()
    // 动态取色开关（外观分组；API < 31 无 Monet，禁用并提示）
    val isDynamic by settings.isDynamic.collectAsStateWithLifecycle()
    // 深色模式三态（0 跟随系统/1 浅色/2 深色）+ 纯黑主题 + 界面风格 + 悬浮底栏/玻璃效果
    val themeMode by settings.themeMode.collectAsStateWithLifecycle()
    val amoledBlack by settings.amoledBlack.collectAsStateWithLifecycle()
    val uiStyle by settings.uiStyle.collectAsStateWithLifecycle()
    val floatingBottomBar by settings.floatingBottomBar.collectAsStateWithLifecycle()
    val glassEffectMode by settings.glassEffectMode.collectAsStateWithLifecycle()

    // 单选对话框显隐
    var showUiStyleDialog by remember { mutableStateOf(false) }
    var showGlassEffectDialog by remember { mutableStateOf(false) }
    var showThemeModeDialog by remember { mutableStateOf(false) }
    var showMpvProfileDialog by remember { mutableStateOf(false) }
    var showQualityLevelDialog by remember { mutableStateOf(false) }

    // 音频输出驱动对话框（唯一保留的驱动编辑项；vo/hwdec 已由 mpv 档位决定）
    var showAudioOutputDriverDialog by remember { mutableStateOf(false) }

    AppPageScaffold(
        title = "设置",
        onBack = { Router.back() },
        modifier = modifier,
    ) { topBarPadding ->
        // 滚动区（Miuix 顶部栏毛玻璃时内容滚入顶栏下方，padding 挂在 verticalScroll 之后）；
        // 底部导航栏避让 + 收尾边距，避免最后一张卡片贴到屏幕底缘被误读为"滑不到底"
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(top = topBarPadding, bottom = 16.dp),
        ) {
        SettingSectionTitle("外观")
        SettingGroupCard {
            SettingClickRow(
                title = "界面风格",
                subtitle = uiStyleLabel(uiStyle),
                onClick = { showUiStyleDialog = true },
            )
            // 深色模式（task 08-29-dark-mode）：三态单选，选中即生效（MainActivity 统一
            // 解析并驱动主题与系统栏）；副标题显示当前模式
            SettingClickRow(
                title = "深色模式",
                subtitle = themeModeLabel(themeMode),
                onClick = { showThemeModeDialog = true },
            )
            // 纯黑主题（OLED）：仅深色实际生效时覆盖页面级背景为纯黑（底栏保持深灰，
            // 用户核定）；浅色下无视觉效果，副标题说明作用域
            SettingSwitchRow(
                title = "纯黑主题",
                subtitle = "深色模式下背景改为纯黑，适配 OLED 屏幕",
                checked = amoledBlack,
                onChange = { settings.setAmoledBlack(it) },
            )
            SettingSwitchRow(
                title = "动态取色",
                subtitle = if (Build.VERSION.SDK_INT >= 31) {
                    "跟随系统壁纸提取主题色；关闭使用默认色板"
                } else {
                    "动态取色仅 Android 12+ 支持，当前系统使用默认色板"
                },
                checked = isDynamic,
                // Android 12 以下无 Monet API，开关禁用（主副标题灰显）
                enabled = Build.VERSION.SDK_INT >= 31,
                onChange = { settings.setIsDynamic(it) },
            )
            SettingSwitchRow(
                title = "悬浮底栏",
                subtitle = "竖屏底部导航栏改为悬浮胶囊样式",
                checked = floatingBottomBar,
                onChange = { settings.setFloatingBottomBar(it) },
            )
            val glassSupported = Build.VERSION.SDK_INT >= 31
            val isMiuix = uiStyle == AppSettingsController.kUiStyleMiuix
            val glassEnabled = glassSupported && isMiuix
            SettingClickRow(
                title = "玻璃效果",
                subtitle = when {
                    !glassSupported -> "玻璃效果仅 Android 12+ 支持"
                    !isMiuix -> "仅 Miuix 界面风格下可用"
                    else -> glassEffectLabel(glassEffectMode)
                },
                enabled = glassEnabled,
                onClick = { showGlassEffectDialog = true },
            )
        }

        // ===== 播放 =====
        SettingSectionTitle("播放")
        SettingGroupCard {
            SettingClickRow(
                title = "mpv 档位",
                subtitle = MpvOptionsService.profileSubtitle(mpvProfile),
                onClick = { showMpvProfileDialog = true },
            )

            SettingClickRow(
                title = "音频输出驱动",
                subtitle = audioOutputDriver.ifEmpty { "默认（audiotrack,opensles）" },
                onClick = { showAudioOutputDriverDialog = true },
            )

            SettingSwitchRow(
                title = "后台播放",
                subtitle = "退出直播间后继续播放",
                checked = allowBackgroundPlayback,
                onChange = { settings.setAllowBackgroundPlayback(it) },
            )

            SettingSwitchRow(
                title = "自动横屏",
                subtitle = "进入直播间自动横屏",
                checked = autoFullScreen,
                onChange = { settings.setAutoFullScreen(it) },
            )

            SettingSwitchRow(
                title = "手势控制",
                subtitle = "单击显示控制栏 / 双击全屏 / 左右滑动调音量亮度",
                checked = playerGestureControlEnable,
                onChange = { settings.setPlayerGestureControlEnable(it) },
            )
        }

        // ===== 弹幕 =====
        SettingSectionTitle("弹幕")
        SettingGroupCard {
            SettingSwitchRow(
                title = "启用弹幕",
                subtitle = "",
                checked = danmuEnable,
                onChange = { settings.setDanmuEnable(it) },
            )

            SettingSwitchRow(
                title = "渲染表情",
                subtitle = "弹幕中的表情图片",
                checked = danmuRenderEmoji,
                onChange = { settings.setDanmuRenderEmoji(it) },
            )

            SettingClickRow(
                title = "弹幕屏蔽管理",
                subtitle = "关键词 ${shieldList.size} 个，用户 ${userShieldList.size} 个",
                onClick = { Router.navigate("danmu_shield") },
            )
        }

        // ===== 画质 =====
        SettingSectionTitle("画质")
        SettingGroupCard {
            SettingClickRow(
                title = "清晰度档位",
                subtitle = qualityLevelLabel(qualityLevel),
                onClick = { showQualityLevelDialog = true },
            )
        }

        // ===== 其他 =====
        SettingSectionTitle("其他")
        SettingGroupCard {
            SettingSwitchRow(
                title = "弹幕气泡",
                subtitle = "为聊天框中的弹幕添加气泡",
                checked = danmuBubble,
                onChange = { settings.setDanmuBubble(it) },
            )
        }
        }
    }

    AppSingleChoiceDialog(
        show = showUiStyleDialog,
        title = "界面风格",
        labels = listOf("Miuix", "Material 3"),
        values = listOf(
            AppSettingsController.kUiStyleMiuix,
            AppSettingsController.kUiStyleMaterial3,
        ),
        descriptions = listOf(
            "HyperOS 视觉语言，连续曲率圆角与弹性交互",
            "Material 3 经典基线界面风格",
        ),
        selectedValue = uiStyle,
        onSelect = { value ->
            settings.setUiStyle(value)
            showUiStyleDialog = false
        },
        onDismiss = { showUiStyleDialog = false },
    )

    AppSingleChoiceDialog(
        show = showGlassEffectDialog,
        title = "玻璃效果",
        labels = listOf("关闭", "毛玻璃", "液态玻璃"),
        values = listOf(
            AppSettingsController.kGlassEffectOff,
            AppSettingsController.kGlassEffectFrosted,
            AppSettingsController.kGlassEffectLiquid,
        ),
        descriptions = listOf(
            "使用纯色容器，关闭实时模糊与液态玻璃",
            "使用实时高斯模糊呈现磨砂玻璃质感",
            "实时模糊叠加边缘透镜折射与镜面高光（折射需 Android 13+）",
        ),
        selectedValue = glassEffectMode,
        onSelect = { value ->
            settings.setGlassEffectMode(value)
            showGlassEffectDialog = false
        },
        onDismiss = { showGlassEffectDialog = false },
    )

    AppSingleChoiceDialog(
        show = showAudioOutputDriverDialog,
        title = "音频输出驱动",
        labels = OtherSettingsController.audioOutputDrivers.values.toList(),
        values = OtherSettingsController.audioOutputDrivers.keys.toList(),
        selectedValue = audioOutputDriver,
        onSelect = { value ->
            settings.setAudioOutputDriver(value)
            showAudioOutputDriverDialog = false
        },
        onDismiss = { showAudioOutputDriverDialog = false },
    )

    AppSingleChoiceDialog(
        show = showThemeModeDialog,
        title = "深色模式",
        labels = listOf("跟随系统", "浅色模式", "深色模式"),
        values = listOf("0", "1", "2"),
        selectedValue = themeMode.toString(),
        onSelect = { value ->
            settings.setTheme(value.toInt())
            showThemeModeDialog = false
        },
        onDismiss = { showThemeModeDialog = false },
    )

    AppSingleChoiceDialog(
        show = showMpvProfileDialog,
        title = "mpv 档位",
        labels = MpvOptionsService.profileLabels.values.toList(),
        values = MpvOptionsService.profileLabels.keys.toList(),
        descriptions = MpvOptionsService.profileDescriptions.values.toList(),
        selectedValue = mpvProfile,
        onSelect = { value ->
            settings.setMpvProfile(value)
            showMpvProfileDialog = false
        },
        onDismiss = { showMpvProfileDialog = false },
    )

    AppSingleChoiceDialog(
        show = showQualityLevelDialog,
        title = "清晰度档位",
        labels = listOf("最低", "中间", "最高"),
        values = listOf("0", "1", "2"),
        selectedValue = qualityLevel.toString(),
        onSelect = { value ->
            settings.setQualityLevel(value.toInt())
            showQualityLevelDialog = false
        },
        onDismiss = { showQualityLevelDialog = false },
    )
}

/** 界面风格副标题文案。 */
private fun uiStyleLabel(style: String): String = when (style) {
    AppSettingsController.kUiStyleMaterial3 -> "Material 3"
    else -> "Miuix（HyperOS 风格）"
}

/** 玻璃效果副标题文案。 */
private fun glassEffectLabel(mode: String): String = when (mode) {
    AppSettingsController.kGlassEffectOff -> "关闭"
    AppSettingsController.kGlassEffectLiquid -> if (Build.VERSION.SDK_INT >= 33) {
        "液态玻璃"
    } else {
        "液态玻璃（当前系统仅模糊与高光）"
    }
    else -> "毛玻璃"
}

/** 清晰度档位副标题文案（对齐旧版 qualityLevelLabel：0 最低 / 2 最高 / 其余中间）。 */
private fun qualityLevelLabel(level: Int): String = when (level) {
    0 -> "最低"
    2 -> "最高"
    else -> "中间"
}

/** 深色模式副标题文案（0 跟随系统 / 1 浅色 / 2 深色，对齐 Dart themeMode）。 */
private fun themeModeLabel(mode: Int): String = when (mode) {
    1 -> "浅色模式"
    2 -> "深色模式"
    else -> "跟随系统"
}
