package com.kotlin_livez.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kotlin_livez.app.app.Sites
import com.kotlin_livez.app.app.controller.AppSettingsController
import com.kotlin_livez.app.di.ServiceContainer
import com.kotlin_livez.app.ui.Router
import com.kotlin_livez.app.ui.components.SettingGroupCard
import com.kotlin_livez.app.ui.components.SettingSectionTitle
import com.kotlin_livez.app.ui.components.SettingSwitchRow
import com.kotlin_livez.app.ui.components.performSettingClickHaptic
import com.kotlin_livez.app.ui.theme.CustomIcons

/**
 * 弹幕屏蔽管理页（Compose 版）—— 对应 Dart `danmu_shield_page.dart`，注册为 "danmu_shield" 路由。
 *
 * 收敛原设置页的三个屏蔽开关（弹幕屏蔽/关键词屏蔽/用户屏蔽）与原直播间弹层 `DanmuShieldSheet`
 * 的屏蔽词增删能力，同时提供按平台分组的用户屏蔽管理；全部状态直接订阅 [AppSettingsController]
 * 的 StateFlow 并即时持久化，供设置页与直播间共同跳转使用。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DanmuShieldScreen(
    onBack: () -> Unit = { Router.back() },
    initialUserSiteId: String = AppSettingsController.kGlobalUserShieldSiteId,
    modifier: Modifier = Modifier,
) {
    val settings = ServiceContainer.appSettings
    val view = LocalView.current
    val danmuShieldEnable by settings.danmuShieldEnable.collectAsStateWithLifecycle()
    val danmuKeywordShieldEnable by settings.danmuKeywordShieldEnable.collectAsStateWithLifecycle()
    val danmuUserShieldEnable by settings.danmuUserShieldEnable.collectAsStateWithLifecycle()
    val shieldList by settings.shieldList.collectAsStateWithLifecycle()
    val userShieldGroups by settings.userShieldGroups.collectAsStateWithLifecycle()

    var keywordInput by remember { mutableStateOf("") }
    var userInput by remember { mutableStateOf("") }
    var selectedSiteId by rememberSaveable(initialUserSiteId) {
        mutableStateOf(
            if (initialUserSiteId == AppSettingsController.kGlobalUserShieldSiteId ||
                Sites.allSites.containsKey(initialUserSiteId)
            ) {
                initialUserSiteId
            } else {
                AppSettingsController.kGlobalUserShieldSiteId
            },
        )
    }
    var showClearKeywordsDialog by remember { mutableStateOf(false) }
    var showClearUsersDialog by remember { mutableStateOf(false) }

    val userShieldSiteIds = remember {
        listOf(AppSettingsController.kGlobalUserShieldSiteId) + Sites.allSites.keys
    }
    val currentSiteLabel = settings.resolveShieldSiteLabel(selectedSiteId)
    val currentGroupUsers = userShieldGroups[selectedSiteId].orEmpty()
    val globalUsers = userShieldGroups[AppSettingsController.kGlobalUserShieldSiteId].orEmpty()
    val effectiveUserCount = if (selectedSiteId == AppSettingsController.kGlobalUserShieldSiteId) {
        currentGroupUsers.size
    } else {
        (currentGroupUsers + globalUsers).toSet().size
    }

    fun addKeyword() {
        val word = keywordInput.trim()
        if (word.isEmpty()) {
            Router.toast("请输入关键词")
        } else {
            settings.addShieldList(word)
            keywordInput = ""
        }
    }

    fun addUser() {
        val userName = userInput.trim()
        if (userName.isEmpty()) {
            Router.toast("请输入用户名")
        } else {
            settings.addUserShieldList(userName, siteId = selectedSiteId)
            userInput = ""
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            // 拦截全部触摸穿透：当本页作为直播间上层全屏覆盖页展示时，底层播放器保持存活，
            // 此处阻断点击/滑动手势落到下层播放控制或手势区（不影响页内子控件交互与滚动）。
            .pointerInput(Unit) {}
            .statusBarsPadding(),
    ) {
        // M3 顶栏：返回 + 标题（与设置页/关于页同规格）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = CustomIcons.Back,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = "弹幕屏蔽管理",
                fontSize = 20.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        // 滚动内容区：合并底部导航栏与软键盘 inset，避免弹出输入法时底部叠加双倍留白
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(bottom = 16.dp),
        ) {
            // ===== 屏蔽开关 =====
            SettingSectionTitle("屏蔽开关")
            SettingGroupCard {
                SettingSwitchRow(
                    title = "弹幕屏蔽",
                    subtitle = "启用屏蔽过滤",
                    checked = danmuShieldEnable,
                    onChange = { settings.setDanmuShieldEnable(it) },
                )
                SettingSwitchRow(
                    title = "关键词屏蔽",
                    subtitle = "",
                    checked = danmuKeywordShieldEnable,
                    onChange = { settings.setDanmuKeywordShieldEnable(it) },
                )
                SettingSwitchRow(
                    title = "用户屏蔽",
                    subtitle = "",
                    checked = danmuUserShieldEnable,
                    onChange = { settings.setDanmuUserShieldEnable(it) },
                )
            }

            // ===== 关键词屏蔽 =====
            SectionHeaderWithAction(
                title = "关键词屏蔽",
                actionLabel = "清空",
                onAction = {
                    if (shieldList.isEmpty()) {
                        Router.toast("当前没有可清空的屏蔽关键词")
                    } else {
                        showClearKeywordsDialog = true
                    }
                },
            )
            SettingGroupCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = keywordInput,
                            onValueChange = { keywordInput = it },
                            placeholder = { Text(text = "输入要屏蔽的关键词", fontSize = 14.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { addKeyword() }),
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            onClick = {
                                view.performSettingClickHaptic()
                                addKeyword()
                            },
                            modifier = Modifier.padding(start = 8.dp),
                        ) {
                            Text(text = "添加", fontSize = 14.sp)
                        }
                    }

                    Text(
                        text = "已屏蔽关键词 ${shieldList.size} 个",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    if (shieldList.isEmpty()) {
                        Text(
                            text = "暂无屏蔽关键词",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    } else {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (word in shieldList) {
                                InputChip(
                                    selected = true,
                                    onClick = {
                                        view.performSettingClickHaptic()
                                        settings.removeShieldList(word)
                                    },
                                    label = { Text(text = word, fontSize = 13.sp) },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = CustomIcons.Close,
                                            contentDescription = "删除关键词",
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // ===== 用户屏蔽 =====
            SectionHeaderWithAction(
                title = "用户屏蔽",
                actionLabel = "清空",
                onAction = {
                    if (currentGroupUsers.isEmpty()) {
                        Router.toast("当前分组没有可清空的屏蔽用户")
                    } else {
                        showClearUsersDialog = true
                    }
                },
            )
            SettingGroupCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    // 平台分组选择：全平台 + 各支持站点
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (siteId in userShieldSiteIds) {
                            FilterChip(
                                selected = selectedSiteId == siteId,
                                onClick = {
                                    view.performSettingClickHaptic()
                                    selectedSiteId = siteId
                                },
                                label = {
                                    Text(
                                        text = settings.resolveShieldSiteLabel(siteId),
                                        fontSize = 13.sp,
                                    )
                                },
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = userInput,
                            onValueChange = { userInput = it },
                            placeholder = { Text(text = "输入要屏蔽的用户名", fontSize = 14.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { addUser() }),
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            onClick = {
                                view.performSettingClickHaptic()
                                addUser()
                            },
                            modifier = Modifier.padding(start = 8.dp),
                        ) {
                            Text(text = "添加", fontSize = 14.sp)
                        }
                    }

                    Text(
                        text = "「全平台」对所有平台生效，其余分组仅对对应平台生效",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )

                    val userCountText = if (selectedSiteId == AppSettingsController.kGlobalUserShieldSiteId) {
                        "当前分组已屏蔽 ${currentGroupUsers.size} 个用户"
                    } else {
                        "当前分组已屏蔽 ${currentGroupUsers.size} 个用户（含全平台共 $effectiveUserCount 个）"
                    }
                    Text(
                        text = userCountText,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp),
                    )

                    if (currentGroupUsers.isEmpty()) {
                        Text(
                            text = "当前分组暂无屏蔽用户",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    } else {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (user in currentGroupUsers) {
                                InputChip(
                                    selected = true,
                                    onClick = {
                                        view.performSettingClickHaptic()
                                        settings.removeUserShieldList(user, siteId = selectedSiteId)
                                    },
                                    label = { Text(text = user, fontSize = 13.sp) },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = CustomIcons.Close,
                                            contentDescription = "删除屏蔽用户",
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearKeywordsDialog) {
        AlertDialog(
            onDismissRequest = { showClearKeywordsDialog = false },
            title = { Text("清空关键词") },
            text = { Text("确定要清空全部屏蔽关键词吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearKeywordsDialog = false
                        settings.clearKeywordShieldList()
                        Router.toast("已清空屏蔽关键词")
                    },
                ) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearKeywordsDialog = false }) { Text("取消") }
            },
        )
    }

    if (showClearUsersDialog) {
        AlertDialog(
            onDismissRequest = { showClearUsersDialog = false },
            title = { Text("清空屏蔽用户") },
            text = { Text("确定要清空「$currentSiteLabel」分组的屏蔽用户吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearUsersDialog = false
                        settings.clearUserShieldList(siteId = selectedSiteId)
                        Router.toast("已清空「$currentSiteLabel」分组")
                    },
                ) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearUsersDialog = false }) { Text("取消") }
            },
        )
    }
}

/** 分组标题 + 右侧轻量操作按钮（与 [SettingSectionTitle] 左缩进与配色对齐）。 */
@Composable
private fun SectionHeaderWithAction(
    title: String,
    actionLabel: String?,
    onAction: () -> Unit,
) {
    val view = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 28.dp, top = 14.dp, end = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null) {
            Text(
                text = actionLabel,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable {
                        view.performSettingClickHaptic()
                        onAction()
                    }
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}
