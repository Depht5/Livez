package com.kotlin_livez.app.ui.nav

import android.net.Uri
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.shadow.Shadow as ComposeDropShadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kotlin_livez.app.app.EventBus
import com.kotlin_livez.app.app.Sites
import com.kotlin_livez.app.di.ServiceContainer
import com.kotlin_livez.app.modules.category.CategoryController
import com.kotlin_livez.app.modules.follow_user.FollowUserController
import com.kotlin_livez.app.modules.home.HomeController
import com.kotlin_livez.app.services.SyncService
import com.kotlin_livez.app.ui.Router
import com.kotlin_livez.app.ui.components.AppGlassBackdropState
import com.kotlin_livez.app.ui.components.AppGlassRole
import com.kotlin_livez.app.ui.components.LocalSharedGlassBackdropState
import com.kotlin_livez.app.ui.components.appGlassSource
import com.kotlin_livez.app.ui.components.appGlassSurface
import com.kotlin_livez.app.ui.components.performNavTabHaptic
import com.kotlin_livez.app.ui.components.rememberAppGlassBackdropState
import com.kotlin_livez.app.ui.components.resolveActiveGlassEffect
import com.kotlin_livez.app.ui.useWideLayout
import com.kotlin_livez.app.ui.screens.AccountScreen
import com.kotlin_livez.app.ui.screens.AboutScreen
import com.kotlin_livez.app.ui.screens.CategoryDetailScreen
import com.kotlin_livez.app.ui.screens.CategoryScreen
import com.kotlin_livez.app.ui.screens.DanmuShieldScreen
import com.kotlin_livez.app.ui.screens.DouyuQRLoginScreen
import com.kotlin_livez.app.ui.screens.FollowScreen
import com.kotlin_livez.app.ui.screens.HomeScreen
import com.kotlin_livez.app.ui.screens.HistoryScreen
import com.kotlin_livez.app.ui.screens.LiveRoomScreen
import com.kotlin_livez.app.ui.screens.LocalSyncScreen
import com.kotlin_livez.app.ui.screens.MineScreen
import com.kotlin_livez.app.ui.screens.ParseScreen
import com.kotlin_livez.app.ui.screens.QRLoginScreen
import com.kotlin_livez.app.ui.screens.SearchScreen
import com.kotlin_livez.app.ui.screens.SettingsScreen
import com.kotlin_livez.app.ui.screens.SyncDeviceScreen
import com.kotlin_livez.app.ui.theme.AppGlassEffect
import com.kotlin_livez.app.ui.theme.AppUiStyle
import com.kotlin_livez.app.ui.theme.CustomIcons
import com.kotlin_livez.app.ui.theme.LocalAppDarkTheme
import com.kotlin_livez.app.ui.theme.LocalUiStyle
import com.kotlin_livez.app.ui.screens.WebLoginScreen
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.miuixCapsuleShape

/**
 * 应用导航宿主 —— 对应 Dart `lib/routes/pages.dart` 的路由表。
 * 单 Activity 架构：所有页面为 NavHost 内的 composable 路由；
 * 已注册 main、category/{siteId}（分类详情）、settings（设置）、history（观看历史）、
 * search（搜索）、account（账号管理）、weblogin/{siteId}（网页登录）、qrlogin（B 站扫码）、
 * follow（关注用户）、livertoom/{siteId}/{roomId}（直播间，Batch 7a）。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AppNavHost(navController: NavHostController, modifier: Modifier = Modifier) {
    // 壳层状态提升到 NavHost 层：路由切换只销毁目的地内容，本组合始终存活——
    // 进入分类详情等路由再返回时，三 Tab 的控制器数据与滚动状态原样保留
    //（对齐原版 Activity 栈行为：MainActivity 常驻栈底不重建）。
    val shell = remember { ShellState() }
    DisposableEffect(Unit) {
        onDispose { shell.dispose() }
    }

    // 搜索会话随 `search` 路由出栈清空（task 10-19-search-exit-reset-bottom-bar-inset，B 方案）：
    // 压栈进直播间时 search 仍在返回栈中 ⇒ 不清空；只有 search 真正离栈才重置。
    // 不能用组合销毁（onDispose）判定：NavHost 只组合栈顶目的地（ui-compose.md 条目 4），
    // 压栈进直播间同样会销毁 SearchScreen 的组合——那会把「进直播间再返回」的会话一并清掉。
    LaunchedEffect(navController) {
        var searchInStack = false
        navController.currentBackStack.collect { entries ->
            val present = entries.any { it.destination.route == "search" }
            if (searchInStack && !present) {
                ServiceContainer.resetAppSearchController()
            }
            searchInStack = present
        }
    }

    // 局域网同步服务随 `localsync` 路由启停（task 10-25-lan-sync-polish 用户决策：退出同步页即关服务）。
    // 挂返回栈而非组合：进设备页（syncdevice）会销毁 LocalSyncScreen 组合但 localsync 仍在栈内——
    // 那时关服务会让对端推送失败；只有整个同步流程离栈才停（判据与 search 会话一致）。
    // 启动入口在 LocalSyncScreen（remember 内先启动再建控制器，避免首包 hello 早于服务就绪）。
    LaunchedEffect(navController) {
        var syncInStack = false
        navController.currentBackStack.collect { entries ->
            val present = entries.any { it.destination.route == "localsync" }
            if (syncInStack && !present) {
                SyncService.stop()
            }
            syncInStack = present
        }
    }

    // 组合销毁兜底（task 10-25-lan-sync-polish 第三轮）：用户直接关闭应用（Activity finish）时
    // 上面栈监视的协程随组合取消、不会走到 stop——这里补停服务，同时向已连接对端发 UDP bye
    DisposableEffect(Unit) {
        onDispose { SyncService.stop() }
    }

    // 一镜到底共享元素（task 09-12-shared-element-transition）：SharedTransitionLayout
    // 包裹 NavHost，卡片封面 ↔ 直播间视频容器经 LocalSharedTransitionScope 配对；
    // 各路由经 LocalNavAnimatedVisibilityScope 下发 AnimatedContentScope（见各 composable）。
    SharedTransitionLayout {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            NavHostContent(navController, shell, modifier)
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SharedTransitionScope.NavHostContent(
    navController: NavHostController,
    shell: ShellState,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = "main",
        // 必须显式填满：否则 NavHost 包内容测量，竖屏壳层高度塌缩为底栏高度
        //（实测症状：内容区高度 0、底栏被垂直居中）
        modifier = modifier.fillMaxSize(),
        // 全局页面转场（task 08-29-nav-anim-danmu-panel，用户反馈：所有页面统一为
        // 进入直播间的右侧滑入动画）：
        // - enter：新页面从屏幕右缘滑入（initialOffsetX = it，100% 宽度偏移起步）；
        // - popExit：顶层页面向屏幕右缘滑出，与 enter 镜像；
        // - exit / popEnter：原地淡出/淡入——「main」壳层等下层页面保持不横移，
        //   只有新页面层在滑动；「main」作为被覆盖方仅参与 fade（出入场观感不变）；
        // - 时长统一 tween(280)（250–300 区间取中，沿用原直播间转场取值）：固定时长比
        //   默认 spring 更可控，且与 leaveRoom() 的「先 GONE 等两帧再出栈」兼容——
        //   Surface 图层先消失、滑出动画随后播放，视频不会残留在滑动画面上。
        enterTransition = {
            slideInHorizontally(animationSpec = tween(280)) { fullX -> fullX }
        },
        exitTransition = {
            fadeOut(animationSpec = tween(280))
        },
        popEnterTransition = {
            fadeIn(animationSpec = tween(280))
        },
        popExitTransition = {
            slideOutHorizontally(animationSpec = tween(280)) { fullX -> fullX }
        },
    ) {
        // 三 Tab 壳（首页/分类/我的为内部状态切换，非独立路由）
        // 参与一镜到底的路由将 AnimatedContentScope 下发给页面（卡片封面共享元素用）。
        composable("main") {
            CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                MainShell(shell)
            }
        }

        // 分类详情：siteId 走 path 参数；categoryId/categoryName 为可选 query 参数
        //（导航时经 Uri.encode 编码，NavController 解析后自动解码）
        composable(
            route = "category/{siteId}?categoryId={categoryId}&categoryName={categoryName}",
            arguments = listOf(
                navArgument("siteId") { type = NavType.StringType },
                navArgument("categoryId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("categoryName") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                CategoryDetailScreen(
                    siteId = entry.arguments?.getString("siteId").orEmpty(),
                    categoryId = entry.arguments?.getString("categoryId").orEmpty(),
                    categoryName = entry.arguments?.getString("categoryName").orEmpty(),
                    onBack = { navController.popBackStack() },
                )
            }
        }

        // 设置（Batch 4）：条目绑定 AppSettingsController，无路由参数
        composable("settings") { SettingsScreen() }

        // 弹幕屏蔽管理：收敛屏蔽开关、关键词屏蔽与按平台分组的用户屏蔽
        composable("danmu_shield") {
            DanmuShieldScreen(onBack = { navController.popBackStack() })
        }

        // 关于（task 10-21-settings-about-update-check）：版本信息 + 更新渠道 + 检查更新
        composable("about") { AboutScreen() }

        // 观看历史（Batch 4）：控制器在 Screen 内 remember 创建、出栈销毁
        composable("history") { HistoryScreen() }

        // 链接解析：单输入框 + 跳转/直链两个动作，无路由参数
        composable("parse") { ParseScreen() }

        // 搜索（Batch 5）：会话由 `ServiceContainer` 持有，仅在 `search` 位于返回栈时保留；
        // 出栈后由上层 `LaunchedEffect` 清空（B 方案，task 10-19-search-exit-reset-bottom-bar-inset）
        composable("search") {
            CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                SearchScreen()
            }
        }

        // 账号管理（Batch 5）：对话框/登录入口在 Screen 内，无路由参数
        composable("account") { AccountScreen() }

        // 网页登录（Batch 5）：siteId 走 path 参数（导航时经 Uri.encode 编码，
        // NavController 解析后自动解码），按值选择 B 站/抖音登录控制器
        composable(
            route = "weblogin/{siteId}",
            arguments = listOf(
                navArgument("siteId") { type = NavType.StringType },
            ),
        ) { entry ->
            WebLoginScreen(
                siteId = entry.arguments?.getString("siteId").orEmpty(),
                onBack = { navController.popBackStack() },
            )
        }

        // B 站扫码登录（Batch 5）：generate + 3s 轮询在控制器内，无路由参数
        composable("qrlogin") {
            QRLoginScreen(onBack = { navController.popBackStack() })
        }

        // 斗鱼扫码登录（task 10-24）：二维码由 zxing 本地渲染成图（不打开 WebView），
        // generate + 3s 轮询在控制器内，登录成功后控制器回调出栈
        composable("douyuqrlogin") {
            DouyuQRLoginScreen(onBack = { navController.popBackStack() })
        }

        // 局域网同步（task 10-24-lan-sync-ui）：地址输入 / 扫一扫 / 已发现设备；
        // 控制器在 Screen 内 remember 创建（UDP 广播发现由常驻 SyncService 承担）
        composable("localsync") {
            LocalSyncScreen(onBack = { navController.popBackStack() })
        }

        // 同步设备页（task 10-24-lan-sync-ui）：address/token 走路由参数；进页携带配对码重取 GET /info
        composable(
            route = "syncdevice/{address}/{port}?token={token}",
            arguments = listOf(
                navArgument("address") { type = NavType.StringType },
                navArgument("port") { type = NavType.IntType },
                navArgument("token") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = ""
                },
            ),
        ) { entry ->
            SyncDeviceScreen(
                address = entry.arguments?.getString("address").orEmpty(),
                port = entry.arguments?.getInt("port") ?: SyncService.httpPort,
                token = entry.arguments?.getString("token").orEmpty(),
                onBack = { navController.popBackStack() },
            )
        }

        // 关注用户（Batch 6）：控制器在 Screen 内 remember 创建、出栈销毁；
        // 底栏重按关注 Tab 的刷新由 FollowUserController 内部订阅处理，无需路由层介入
        composable("follow") { FollowScreen() }

        // 直播间（Batch 7a）：siteId/roomId 走 path 参数（导航时经 Uri.encode 编码，
        // NavController 解析后自动解码）；控制器在 Screen 内 remember 创建 + DisposableEffect
        // 销毁（等价原 LiveRoomActivity onDestroy：controller.dispose() + videoView.destroy()）
        //
        // 转场动画：原直播间专用右滑转场已提升为 NavHost 全局默认（见上方 NavHost 参数，
        // task 08-29-nav-anim-danmu-panel）。一镜到底（task 09-12-shared-element-transition）：
        // 本路由 enter/popExit 覆盖为 fade——共享元素封面飞行为主视觉，右滑与其叠加会打架。
        composable(
            route = "livertoom/{siteId}/{roomId}",
            arguments = listOf(
                navArgument("siteId") { type = NavType.StringType },
                navArgument("roomId") { type = NavType.StringType },
            ),
            enterTransition = { fadeIn(animationSpec = tween(280)) },
            popExitTransition = { fadeOut(animationSpec = tween(280)) },
        ) { entry ->
            CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                LiveRoomScreen(
                    siteId = entry.arguments?.getString("siteId").orEmpty(),
                    roomId = entry.arguments?.getString("roomId").orEmpty(),
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}

/**
 * 三 Tab 壳层状态持有者 —— 对齐现版 MainActivity 的字段生命周期：
 * homeView/categoryView 字段（控制器）随壳层存活，
 * 跨底栏 Tab 切换与路由导航（如进分类详情再返回）均不重建、不丢数据。
 * 进程重建后整体重建并重新首屏加载（与原版「Activity 重建即全量重建」一致）。
 */
private class ShellState {
    /** 首页/分类/关注控制器（等价现版 homeView/categoryView 字段复用语义）。 */
    val homeController = HomeController()
    val categoryController = CategoryController()

    /** 关注用户控制器（task follow-tab-and-room-follow：关注为底栏 Tab，随壳层存活）。 */
    val followController = FollowUserController(
        appSettings = ServiceContainer.appSettings,
        followService = ServiceContainer.followService,
        dbService = ServiceContainer.dbService,
        currentRoom = ServiceContainer.currentRoom,
    )

    /** 分类页各站点网格滚动状态（键 = 站点 id）：随壳层存活，跨 Tab 切换/路由导航不丢位置。 */
    val categoryGridStates: Map<String, LazyGridState> =
        Sites.supportSites.associate { it.id to LazyGridState() }

    /** 首页各站点网格滚动状态（键 = 站点 id）：语义同上，与分类页保持同一壳层持有范式。 */
    val homeGridStates: Map<String, LazyGridState> =
        Sites.supportSites.associate { it.id to LazyGridState() }

    /** 离开组合（Activity 销毁）时释放各页面控制器资源（对齐原 MainActivity.onDestroy 语义）。 */
    fun dispose() {
        homeController.dispose()
        categoryController.dispose()
        followController.dispose()
    }
}

/**
 * 悬浮底栏对主壳层各 Tab 滚动容器的额外底部避让高度：
 * 仅在竖屏开启「悬浮底栏」时由 [MainShell] 下发「悬浮栏高度 + 底部留白 + 系统导航栏 inset」，
 * 标准底栏、平板横屏侧栏及二级独立页面（搜索 / 分类详情 / 独立关注路由）保持默认 `0.dp`。
 */
val LocalMainBottomOverlayPadding = compositionLocalOf { 0.dp }

private val BottomBarContentHeight = 64.dp
private val FloatingBottomBarMargin = 12.dp

/**
 * 主界面四 Tab 壳 —— 对应 Flutter `home_page.dart` 的底部导航结构
 * （task follow-tab-and-room-follow：加入「关注」Tab；Tab 顺序 首页/关注/分类/我的）。
 * 内容区 + 底栏；四个 Tab 均已迁移为 Compose Screen。
 *
 * @param shell 壳层状态（由 AppNavHost 持有，跨路由导航存活）
 */
@Composable
private fun MainShell(shell: ShellState) {
    // 当前选中 Tab（rememberSaveable：进程重建后恢复选中态；路由往返经
    // NavHost 的 SaveableStateHolder 同样恢复）
    var currentIndex by rememberSaveable { mutableIntStateOf(0) }

    // Tab 状态持有者提升到分支之外（task 10-07-tablet-landscape-layout）：宽/窄两分支
    // 在组合树中的位置不同，若把 holder 放在分支内，横竖屏切换会因分支切换而重建、
    // 各 Tab 的 rememberSaveable（选中站点/分页器位置）随之丢失。放在 MainShell 层
    // 则跨旋转存活，语义对齐 Dart 的 IndexedStack（pages 由控制器持有、旋转不丢）。
    val tabStateHolder = rememberSaveableStateHolder()

    // 悬浮底栏开关（设置 → 外观；仅竖屏底栏生效，横屏侧栏不受影响）
    val floatingBottomBar by ServiceContainer.appSettings.floatingBottomBar
        .collectAsStateWithLifecycle()
    val activeGlass = resolveActiveGlassEffect()

    // 选中/重按的唯一入口（宽/窄两分支共用，避免映射逻辑写两遍）：
    // 对齐 Dart indexed_controller.setIndex —— 仅重复点击当前 Tab 才发射事件，
    // 且发射值为「页面标识」而非底栏槽位（Constant.allHomePages：首页 0 / 关注 1 / 分类 2 / 我的 3），
    // 订阅方按页面标识过滤：HomeController/首页 Screen 收 index==0、
    // FollowUserController 收 index==1（回顶/刷新）、CategoryScreen 收 index==2。
    // 本 fork 底栏为 首页(槽0)/关注(槽1)/分类(槽2)/我的(槽3)——对调后槽位与 Dart 页面标识
    // 恰好一致，直接透传。
    val view = LocalView.current
    val onSelectTab: (Int) -> Unit = { index ->
        view.performNavTabHaptic()
        if (index == currentIndex) {
            EventBus.emit(EventBus.kBottomNavigationBarClicked, index)
        } else {
            currentIndex = index
        }
    }

    if (useWideLayout()) {
        // 大屏（平板横屏，task 10-07-tablet-landscape-layout）：底栏整条不组合，改为左侧
        // NavigationRail 紧凑左上对齐（对齐 Dart indexed_page.dart 横屏分支的
        // NavigationRail + `Visibility(visible: portrait)` 底栏）。
        Row(modifier = Modifier.fillMaxSize()) {
            MainNavigationRail(currentIndex, onSelectTab)
            // 内容区左侧 1px 分隔线（对齐原项目 `Border.left` Colors.grey.withAlpha(50)）
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
            Box(modifier = Modifier.weight(1f)) {
                MainTabContent(currentIndex, shell, tabStateHolder)
            }
        }
    } else {
        // 竖屏统一单层 Box 结构，确保切换「悬浮底栏」开关时 MainTabContent 位于唯一调用点、
        // 不触发 Tab 子树重建：
        // - 悬浮态：内容铺满全屏（底栏悬浮叠在上方），通过 LocalMainBottomOverlayPadding 让各
        //   Tab 列表底部额外留白，滚到底部时末项能完整露出在悬浮栏上方；
        // - 标准态：内容区底部留出标准底栏占位，LocalMainBottomOverlayPadding 保持 0.dp。
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val contentBottomPadding = if (floatingBottomBar) 0.dp else BottomBarContentHeight + bottomInset
        val overlayBottomPadding = if (floatingBottomBar) {
            BottomBarContentHeight + FloatingBottomBarMargin + bottomInset
        } else {
            0.dp
        }
        val bottomBarGlassEffect = if (floatingBottomBar) activeGlass else AppGlassEffect.Off
        val bottomGlassState = rememberAppGlassBackdropState(
            backgroundColor = MaterialTheme.colorScheme.surface,
            effect = bottomBarGlassEffect,
        )
        // 首页(0)/关注(1)/分类(2)在开启玻璃时由内部滚动体挂载共享 appGlassSource，
        // 供本页顶栏与外层悬浮底栏复用，避免双层全屏离屏采集；「我的」(3)无顶栏玻璃，由外层挂源。
        val shareBodyGlassSource = bottomBarGlassEffect != AppGlassEffect.Off && currentIndex in 0..2
        Box(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalMainBottomOverlayPadding provides overlayBottomPadding,
                LocalSharedGlassBackdropState provides if (shareBodyGlassSource) bottomGlassState else null,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (shareBodyGlassSource) Modifier else Modifier.appGlassSource(bottomGlassState))
                        .padding(bottom = contentBottomPadding),
                ) {
                    MainTabContent(currentIndex, shell, tabStateHolder)
                }
            }
            MainBottomBar(
                currentIndex = currentIndex,
                onSelect = onSelectTab,
                floating = floatingBottomBar,
                bottomInset = bottomInset,
                glassState = bottomGlassState,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/**
 * Tab 内容区 —— 宽/窄两分支**共用的唯一实现**（勿在两分支各写一份 `when`，否则必然漂移）。
 *
 * SaveableStateProvider（task 08-29-scroll-restore-follow-refresh）：底栏/侧栏 Tab 切换时
 * 保留各 Tab 的 rememberSaveable 状态。根因（真机实证：切换后首页/分类回落第一站点顶部）：
 * 此前 `when` 分支直接销毁重建、无状态保存——首页/分类的 selectedSiteIndex 与
 * rememberPagerState 均为 rememberSaveable，丢弃后切回即重置。各站点 LazyGridState 由壳层
 * 持有本就存活，恢复站点索引后位置随之恢复。路由导航由 NavHost 自带 SaveableStateProvider
 * 保存（进直播间返回不丢），与本层嵌套互不影响。
 *
 * **不得**在本 provider 内部套常驻 `graphicsLayer` 容器（Phase 2.3 真机回归修正）：
 * 底栏/侧栏切换的 120ms 微淡入曾写成 provider 内唯一的根
 * `Box(Modifier.fillMaxSize().graphicsLayer { alpha = tabAlpha.value })`，真机上点击底栏切换后
 * **上方画面冻结在上一页**（底栏选中态与触摸命中都已切到新页，直到进/出直播间二级路由才恢复）。
 * 根因：`SaveableStateProvider(currentIndex)` 底层由 `ReusableContent(currentIndex)` 驱动，切换 key 时
 * 会**原地复用直接根 `LayoutNode`**；被复用根节点上的硬件加速图层 DisplayList 离屏缓存失步冻结在
 * 旧页最后一帧，而 hit test 仍遍历语义树命中新分支。故恢复为 provider 直接包裹 `when (currentIndex)`
 * （与原版 Dart `IndexedStack` 底栏无过渡直切一致）；要再加重绘过渡，只能放在 provider **之外**。
 */
@Composable
private fun MainTabContent(
    currentIndex: Int,
    shell: ShellState,
    tabStateHolder: SaveableStateHolder,
) {
    tabStateHolder.SaveableStateProvider(currentIndex) {
        when (currentIndex) {
            0 -> HomeScreen(
                controller = shell.homeController,
                gridStates = shell.homeGridStates,
                onOpenLiveRoom = { site, roomId ->
                    // 直播间已迁路由（Batch 7）：Router.openLiveRoom 导航至
                    // livertoom/{siteId}/{roomId}（siteId/roomId 经 URL 编码）
                    Router.openLiveRoom(site, roomId)
                },
            )
            1 -> FollowScreen(controller = shell.followController)
            2 -> CategoryScreen(
                controller = shell.categoryController,
                gridStates = shell.categoryGridStates,
                onOpenCategory = { site, sub ->
                    // 分类详情已迁路由（本批）：path/query 字符串传参，
                    // 特殊字符经 URL 编码（NavController 解析后自动解码）
                    val route = "category/${Uri.encode(site.id)}" +
                        "?categoryId=${Uri.encode(sub.id)}" +
                        "&categoryName=${Uri.encode(sub.name)}"
                    Router.navigate(route)
                },
            )
            else -> MineScreen()
        }
    }
}

/**
 * 左侧导航栏（平板横屏）—— 与底栏保持一致的平滑滑动胶囊与无水波纹点击（保留震动反馈）：
 * 80dp 宽、surfaceContainer 底色、紧凑左上对齐；单一胶囊背景随选中下标纵向平滑滑移。
 */
@Composable
private fun MainNavigationRail(currentIndex: Int, onSelect: (Int) -> Unit) {
    val titles = listOf("首页", "关注", "分类", "我的")
    val icons = listOf(
        CustomIcons.Home,
        CustomIcons.HeartOutline,
        CustomIcons.Category,
        CustomIcons.Mine,
    )
    val itemHeight = 56.dp
    val pillWidth = 56.dp
    val pillHeight = 32.dp
    val density = LocalDensity.current
    val itemHeightPx = with(density) { itemHeight.toPx() }
    val pillHeightPx = with(density) { pillHeight.toPx() }
    val animatedIndex by animateFloatAsState(
        targetValue = currentIndex.toFloat(),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 400f,
        ),
        label = "mainNavigationRailPill",
    )

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxHeight()
            .width(80.dp),
    ) {
        val isMiuix = LocalUiStyle.current == AppUiStyle.Miuix
        val railCapsuleShape = if (isMiuix) miuixCapsuleShape() else CircleShape
        val railPillColor = if (isMiuix) {
            MiuixTheme.colorScheme.tertiaryContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        }
        val isDarkRail = LocalAppDarkTheme.current
        val railSelectedTint = if (isMiuix) {
            MiuixTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurface
        }
        val railUnselectedTint = railSelectedTint.copy(alpha = if (isDarkRail) 0.78f else 0.74f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.systemBars.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
                )
                .padding(top = 8.dp),
        ) {
            if (isMiuix) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(0.5.dp)
                        .background(MiuixTheme.colorScheme.dividerLine),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset {
                        val y = (itemHeightPx * animatedIndex + (itemHeightPx - pillHeightPx) / 2f).roundToInt()
                        IntOffset(0, y)
                    }
                    .size(width = pillWidth, height = pillHeight)
                    .clip(railCapsuleShape)
                    .background(railPillColor),
            )
            Column(modifier = Modifier.fillMaxWidth()) {
                titles.forEachIndexed { index, title ->
                    val selected = currentIndex == index
                    val iconTint by animateColorAsState(
                        targetValue = if (selected) railSelectedTint else railUnselectedTint,
                        animationSpec = tween(durationMillis = 200),
                        label = "mainNavigationRailTint_$index",
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(itemHeight)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelect(index) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icons[index],
                            contentDescription = title,
                            tint = iconTint,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 底部导航栏 —— 图标 + 文字（首页 / 关注 / 分类 / 我的），支持标准贴底与悬浮胶囊两种形态：
 * - 标准态：全宽贴底（64dp 内容区 + 底部系统栏 inset，surfaceContainer 底色）；
 * - 悬浮态：离底 12dp + 系统栏 inset、左右留白 20dp（最大宽 360dp）的圆角胶囊
 *   （`CircleShape`，外圆角 32dp 与内滑动胶囊 24dp 保持 8dp 同心边距；深色/纯黑主题下叠加
 *   高阶容器底色与 1dp 细描边，避免融进暗色或纯黑背景）；
 * 两种形态共用同一临界阻尼弹簧滑动胶囊指示器（lambda `offset` 驱动绘制期重定位，零重组）
 * 与无水波纹点击（保留线性马达触感反馈）。
 */
@Composable
private fun MainBottomBar(
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    floating: Boolean,
    bottomInset: Dp,
    glassState: AppGlassBackdropState,
    modifier: Modifier = Modifier,
) {
    val titles = listOf("首页", "关注", "分类", "我的")
    val icons = listOf(
        CustomIcons.Home,
        CustomIcons.HeartOutline,
        CustomIcons.Category,
        CustomIcons.Mine,
    )
    val isDark = LocalAppDarkTheme.current
    val isMiuix = LocalUiStyle.current == AppUiStyle.Miuix
    val glassActive = floating && glassState.isActive
    val isFrosted = floating && glassState.effect == AppGlassEffect.Frosted
    val isLiquid = floating && glassState.effect == AppGlassEffect.Liquid
    val capsuleShape = if (isMiuix) miuixCapsuleShape() else CircleShape
    val barShape = if (floating) capsuleShape else RectangleShape
    val animatedIndex by animateFloatAsState(
        targetValue = currentIndex.toFloat(),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 400f,
        ),
        label = "mainBottomBarPill",
    )

    val surfaceModifier = if (floating) {
        modifier
            .padding(
                start = 20.dp,
                end = 20.dp,
                bottom = bottomInset + FloatingBottomBarMargin,
            )
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .height(BottomBarContentHeight)
    } else {
        modifier
            .fillMaxWidth()
            .height(BottomBarContentHeight + bottomInset)
    }
    val opaqueContainerColor = when {
        isMiuix && !floating -> MiuixTheme.colorScheme.surfaceContainer
        isMiuix && isDark -> MiuixTheme.colorScheme.surfaceContainerHighest
        isMiuix -> MiuixTheme.colorScheme.surfaceContainer
        !floating -> MaterialTheme.colorScheme.surfaceContainer
        isDark -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    // 悬浮底栏纯色态由 Surface 画描边；毛玻璃态由内层 0.5dp 细描边 + 外层 dropShadow 勾勒；液态玻璃态由光学高光勾勒
    val border = if (floating && !glassActive) {
        val borderColor = when {
            isMiuix -> MiuixTheme.colorScheme.dividerLine.copy(alpha = if (isDark) 0.75f else 0.85f)
            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.6f else 0.5f)
        }
        BorderStroke(
            width = if (isDark) 1.dp else 0.5.dp,
            color = borderColor,
        )
    } else {
        null
    }
    val basePillColor = if (isMiuix) {
        MiuixTheme.colorScheme.tertiaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val pillColor = if (isLiquid) {
        basePillColor.copy(alpha = if (isDark) 0.58f else 0.66f)
    } else {
        basePillColor
    }
    // 加深底栏图标与文字对比度：选中态取全不透明 onSurface，未选中态取较高透明度的 onSurface，
    // 在浅色/深色及毛玻璃/液态玻璃材质下均保持清晰辨识度。
    val selectedTint = if (isMiuix) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val unselectedTint = selectedTint.copy(alpha = if (isDark) 0.78f else 0.74f)

    val barContent: @Composable BoxScope.() -> Unit = {
        // Miuix 标准贴底栏顶部细分隔线（对齐 HyperOS 底部导航栏顶边）
        if (isMiuix && !floating) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(MiuixTheme.colorScheme.dividerLine),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (floating) {
                        Modifier.padding(horizontal = 8.dp)
                    } else {
                        Modifier.padding(bottom = bottomInset)
                    },
                ),
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
            ) {
                val slotCount = titles.size
                val density = LocalDensity.current
                val slotWidth = maxWidth / slotCount
                val pillWidth = if (floating) {
                    slotWidth
                } else {
                    (slotWidth - 12.dp).coerceIn(48.dp, 76.dp)
                }
                val pillHeight = 48.dp
                val slotWidthPx = with(density) { slotWidth.toPx() }
                val pillWidthPx = with(density) { pillWidth.toPx() }

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset {
                            val x = (slotWidthPx * animatedIndex + (slotWidthPx - pillWidthPx) / 2f).roundToInt()
                            IntOffset(x, 0)
                        }
                        .size(width = pillWidth, height = pillHeight)
                        .clip(capsuleShape)
                        .background(pillColor),
                )
                Row(modifier = Modifier.fillMaxSize()) {
                    titles.forEachIndexed { index, title ->
                        val selected = currentIndex == index
                        val contentTint by animateColorAsState(
                            targetValue = if (selected) selectedTint else unselectedTint,
                            animationSpec = tween(durationMillis = 200),
                            label = "mainBottomBarTint_$index",
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onSelect(index) },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = icons[index],
                                    contentDescription = null,
                                    tint = contentTint,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = title,
                                    color = contentTint,
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (glassActive) {
        // 玻璃态直接把 appGlassSurface 挂在外层 Box：
        // - 毛玻璃：外层叠加柔和 dropShadow 投影（不被内部 clip 裁剪）+ Haze 实时模糊，
        //   内层叠加更细的 0.5dp 描边线条勾勒边界；
        // - 液态玻璃：外层不提前 clip，确保 drawBackdrop 的投影与边缘镜面高光完整外延，内层仅裁剪内容。
        val frostedBorderColor = if (isDark) {
            Color.White.copy(alpha = 0.14f)
        } else {
            Color.Black.copy(alpha = 0.08f)
        }
        Box(
            modifier = surfaceModifier
                .then(
                    if (isFrosted) {
                        Modifier.dropShadow(
                            shape = barShape,
                            shadow = ComposeDropShadow(
                                radius = 16.dp,
                                color = Color.Black.copy(alpha = if (isDark) 0.36f else 0.12f),
                                offset = DpOffset(0.dp, 6.dp),
                            ),
                        )
                    } else {
                        Modifier
                    },
                )
                .appGlassSurface(
                    state = glassState,
                    role = AppGlassRole.FloatingBar,
                    shape = barShape,
                    baseColor = opaqueContainerColor,
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(barShape)
                    .then(
                        if (isFrosted) {
                            Modifier.border(
                                width = 0.5.dp,
                                color = frostedBorderColor,
                                shape = barShape,
                            )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                barContent()
            }
        }
    } else {
        Surface(
            color = opaqueContainerColor,
            shape = barShape,
            shadowElevation = if (floating) 8.dp else 0.dp,
            border = border,
            modifier = surfaceModifier,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                barContent()
            }
        }
    }
}
