package com.kotlin_livez.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kotlin_livez.app.ui.theme.AppGlassEffect
import com.kotlin_livez.app.ui.theme.AppUiStyle
import com.kotlin_livez.app.ui.theme.CustomIcons
import com.kotlin_livez.app.ui.theme.LocalAppDarkTheme
import com.kotlin_livez.app.ui.theme.LocalUiStyle
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator as MiuixInfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.PullToRefresh as MiuixPullToRefresh
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.miuixCapsuleShape
import top.yukonga.miuix.kmp.theme.miuixShape

/**
 * 双界面风格通用自适应原语（Miuix / Material 3 随 [LocalUiStyle] 热切换）。
 *
 * 业务页面保持单份实现，通过本文件中的顶栏、按钮、输入框、下拉刷新、加载指示器与圆角形状
 * 自动随界面风格切换原生交互与视觉规范，避免页面级分支膨胀。
 */

/** 中文下拉刷新提示文案（替代 Miuix 默认英文文案）。 */
private val MiuixRefreshTexts = listOf(
    "下拉刷新",
    "释放刷新",
    "正在刷新...",
    "刷新完成",
)

/** 自适应圆角形状：Miuix 走 G2 连续曲率平滑圆角，Material 3 走标准圆角。 */
@Composable
fun adaptiveShape(radius: Dp): Shape = if (LocalUiStyle.current == AppUiStyle.Miuix) {
    miuixShape(radius)
} else {
    RoundedCornerShape(radius)
}

/** 自适应胶囊形状：Miuix 走 G2 连续曲率胶囊，Material 3 走标准 [CircleShape]。 */
@Composable
fun adaptiveCapsuleShape(): Shape = if (LocalUiStyle.current == AppUiStyle.Miuix) {
    miuixCapsuleShape()
} else {
    CircleShape
}

/**
 * 顶部毛玻璃覆盖栏对下方滚动内容的顶部避让高度：
 * 仅在 Miuix 风格且启用实时顶部毛玻璃（Android 12+）时由顶部栏容器下发实测栏高（含状态栏 inset），
 * Material 3 或非毛玻璃页面保持默认 `0.dp`。
 */
val LocalTopBarOverlayPadding = compositionLocalOf { 0.dp }

/** 当前环境是否启用顶部栏玻璃覆盖层（随「玻璃效果」设置联动，Android 12+ 且当前风格支持时开启）。 */
@Composable
fun isMiuixTopBarBlurEnabled(): Boolean =
    resolveActiveGlassEffect() != AppGlassEffect.Off

/** 子页面顶栏底缘向下延展的渐变羽化尾翼高度（不拦截点击，也不计入列表顶部避让高度）。 */
private val SubPageTopBarGradientTail = 22.dp

/**
 * 二级页通用脚手架（顶栏 + 内容区）：
 * - Miuix 与 Material 3 双风格在 [enableTopBarBlur] 为真时统一采用叠层布局：内容区全屏铺底，
 *   [AppTopBar] 悬浮叠在顶部并由底层 [SubPageTopBarBackdrop] 提供向底缘平滑消融的渐变过渡：
 *   - 玻璃关闭：纯竖向主题色渐变过渡，零离屏开销；
 *   - 毛玻璃：Haze 原生渐进模糊 + 柔和竖向渐变过渡（Android 12+）；
 *   - 液态玻璃：柔和竖向渐变过渡 + 返回按钮改为液态玻璃悬浮圆形按钮（Android 12+）；
 * - 显式禁用 [enableTopBarBlur] 时保持既有垂直 `Column` 堆叠布局。
 */
@Composable
fun AppPageScaffold(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    enableTopBarBlur: Boolean = true,
    content: @Composable (topBarPadding: Dp) -> Unit,
) {
    if (!enableTopBarBlur) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
        ) {
            AppTopBar(title = title, onBack = onBack, actions = actions)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                CompositionLocalProvider(LocalTopBarOverlayPadding provides 0.dp) {
                    content(0.dp)
                }
            }
        }
        return
    }

    val activeGlass = resolveActiveGlassEffect()
    // 液态玻璃档位下 SubPageTopBarBackdrop 仅绘纯渐变，唯一液态消费者是返回按钮；
    // 当 onBack == null 时无需分配整屏 LayerBackdrop 离屏采集层。
    val effectiveScaffoldGlass = if (activeGlass == AppGlassEffect.Liquid && onBack == null) {
        AppGlassEffect.Off
    } else {
        activeGlass
    }
    val surfaceColor = MaterialTheme.colorScheme.surface
    val glassState = rememberAppGlassBackdropState(
        backgroundColor = surfaceColor,
        effect = effectiveScaffoldGlass,
    )
    val density = LocalDensity.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // SmallTopAppBar 固定内容高 56dp + 状态栏 inset，首帧即精确对齐，再经 onSizeChanged 兜底校准
    var topBarHeightDp by remember(statusBarTop) {
        mutableStateOf(statusBarTop + TopAppBarDefaults.CollapsedHeight)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(surfaceColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(surfaceColor)
                .appGlassSource(glassState),
        ) {
            CompositionLocalProvider(LocalTopBarOverlayPadding provides topBarHeightDp) {
                content(topBarHeightDp)
            }
        }
        SubPageTopBarBackdrop(
            height = topBarHeightDp + SubPageTopBarGradientTail,
            surfaceColor = surfaceColor,
            glassState = glassState,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        AppTopBar(
            title = title,
            onBack = onBack,
            actions = actions,
            glassState = glassState,
            transparentContainer = true,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged { size ->
                    if (size.height > 0) {
                        val measured = with(density) { size.height.toDp() }
                        if (measured != topBarHeightDp) topBarHeightDp = measured
                    }
                },
        )
    }
}

/**
 * 子页面顶栏底缘渐变过渡背景层（不含点击拦截，不参与顶栏高度测量）：
 * - `Off`：纯主题色由顶向下平滑渐隐到透明；
 * - `Frosted`：Haze 原生渐进模糊（`AppGlassRole.TopBarFade`）叠加轻柔主题色竖向渐变；
 * - `Liquid`：通透主题色竖向渐变，底部无硬边，衬托前景液态悬浮圆形返回按钮。
 */
@Composable
private fun SubPageTopBarBackdrop(
    height: Dp,
    surfaceColor: Color,
    glassState: AppGlassBackdropState,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalAppDarkTheme.current
    val gradientBrush = when (glassState.effect) {
        AppGlassEffect.Off -> Brush.verticalGradient(
            0.0f to surfaceColor,
            0.62f to surfaceColor,
            0.82f to surfaceColor.copy(alpha = 0.78f),
            0.93f to surfaceColor.copy(alpha = 0.30f),
            1.0f to Color.Transparent,
        )

        AppGlassEffect.Frosted -> Brush.verticalGradient(
            0.0f to surfaceColor.copy(alpha = if (isDark) 0.42f else 0.48f),
            0.60f to surfaceColor.copy(alpha = if (isDark) 0.30f else 0.36f),
            0.84f to surfaceColor.copy(alpha = if (isDark) 0.12f else 0.15f),
            1.0f to Color.Transparent,
        )

        AppGlassEffect.Liquid -> Brush.verticalGradient(
            0.0f to surfaceColor.copy(alpha = 0.94f),
            0.58f to surfaceColor.copy(alpha = 0.84f),
            0.80f to surfaceColor.copy(alpha = 0.50f),
            0.93f to surfaceColor.copy(alpha = 0.16f),
            1.0f to Color.Transparent,
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .then(
                if (glassState.effect == AppGlassEffect.Frosted) {
                    Modifier.appGlassSurface(
                        state = glassState,
                        role = AppGlassRole.TopBarFade,
                        baseColor = surfaceColor,
                    )
                } else {
                    Modifier
                },
            )
            .background(gradientBrush),
    )
}

/**
 * 二级页通用顶栏（内置顶部状态栏 inset，调用方页面外层勿重复叠 `.statusBarsPadding()`）：
 * - Miuix：使用 [SmallTopAppBar]（居中标题 + Miuix 图标按钮）；
 * - Material 3：保持左对齐 56dp 顶栏规格（48dp 返回区 + 20sp Medium 标题 + 右侧操作槽）；
 * - 双风格在 [transparentContainer] 为真时底色透明以透出外层渐变/毛玻璃背景；液态玻璃档位下
 *   均将返回按钮渲染为不受裁剪的 40dp 液态玻璃悬浮圆形按钮。
 */
@Composable
fun AppTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    glassState: AppGlassBackdropState? = null,
    transparentContainer: Boolean = false,
) {
    val glassActive = glassState != null && glassState.isActive
    val isLiquidBackButton = onBack != null &&
        glassState != null &&
        glassState.effect == AppGlassEffect.Liquid &&
        glassState.liquidBackdrop != null
    val useTransparentBar = transparentContainer || glassActive
    val legacyGlassModifier = if (!transparentContainer && glassActive) {
        Modifier.appGlassSurface(
            state = glassState,
            role = AppGlassRole.TopBar,
        )
    } else {
        Modifier
    }

    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        Box(modifier = modifier.fillMaxWidth()) {
            SmallTopAppBar(
                title = title,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(legacyGlassModifier),
                color = if (useTransparentBar) Color.Transparent else MiuixTheme.colorScheme.surface,
                titleColor = MiuixTheme.colorScheme.onSurface,
                defaultWindowInsetsPadding = false,
                navigationIcon = {
                    if (onBack != null) {
                        if (isLiquidBackButton) {
                            // 占位保留左翼安全宽度，真实悬浮液态圆形按钮叠在外层非裁剪 Box 中以完整呈现投影与高光
                            Spacer(
                                modifier = Modifier
                                    .padding(start = 12.dp)
                                    .size(40.dp),
                            )
                        } else {
                            MiuixIconButton(
                                onClick = onBack,
                                modifier = Modifier.padding(start = 12.dp),
                            ) {
                                Icon(
                                    imageVector = CustomIcons.Back,
                                    contentDescription = "返回",
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }
                },
                actions = {
                    Row(
                        modifier = Modifier.padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions,
                    )
                },
            )
            if (isLiquidBackButton) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .height(TopAppBarDefaults.CollapsedHeight)
                        .padding(start = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LiquidFloatingBackButton(
                        glassState = glassState,
                        iconTint = MiuixTheme.colorScheme.onSurface,
                        onBack = onBack,
                    )
                }
            }
        }
        return
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(legacyGlassModifier)
            .background(if (useTransparentBar) Color.Transparent else MaterialTheme.colorScheme.surface)
            .then(
                if (useTransparentBar) {
                    Modifier.pointerInput(Unit) { detectTapGestures { } }
                } else {
                    Modifier
                },
            )
            .statusBarsPadding()
            .height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            if (isLiquidBackButton) {
                LiquidFloatingBackButton(
                    glassState = glassState,
                    iconTint = MaterialTheme.colorScheme.onSurface,
                    onBack = onBack,
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp),
                )
            } else {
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
            }
        }
        Text(
            text = title,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(
                    start = when {
                        onBack == null -> 16.dp
                        isLiquidBackButton -> 4.dp
                        else -> 0.dp
                    },
                    end = 8.dp,
                ),
        )
        actions()
    }
}

/** 液态玻璃悬浮圆形返回按钮（Miuix 与 Material 3 共享，外层不提前 clip 以完整呈现投影与镜面高光）。 */
@Composable
private fun LiquidFloatingBackButton(
    glassState: AppGlassBackdropState,
    iconTint: Color,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Box(
        modifier = modifier
            .size(40.dp)
            .appGlassSurface(
                state = glassState,
                role = AppGlassRole.FloatingCircleButton,
                shape = CircleShape,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .clickable {
                    view.performSettingClickHaptic()
                    onBack()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = CustomIcons.Back,
                contentDescription = "返回",
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** 轻量图标按钮：Miuix 走 [MiuixIconButton]，M3 走 48dp 圆形水波纹点击区。 */
@Composable
fun AppIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        MiuixIconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
            content = content,
        )
        return
    }
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** 主操作按钮：Miuix 走高亮主色 G2 圆角按钮，M3 走标准填充 [Button]。 */
@Composable
fun AppPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        val colors = MiuixButtonDefaults.buttonColorsPrimary()
        // Miuix Button 的 Surface 只提供 Miuix 自有的 LocalContentColor，
        // 需同步桥接到 Material 3 的 LocalContentColor，否则内部 Material3 Text 会退回黑色前景。
        val contentColor = if (enabled) colors.contentColor else colors.disabledContentColor
        MiuixButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            colors = colors,
            insideMargin = contentPadding ?: PaddingValues(horizontal = 16.dp, vertical = 11.dp),
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                content()
            }
        }
        return
    }
    if (contentPadding != null) {
        Button(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            contentPadding = contentPadding,
            content = content,
        )
    } else {
        Button(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
    }
}

/** 次级操作按钮：Miuix 走柔和次级底色 G2 按钮，M3 走 [OutlinedButton]。 */
@Composable
fun AppSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        val colors = MiuixButtonDefaults.buttonColors()
        val contentColor = if (enabled) colors.contentColor else colors.disabledContentColor
        MiuixButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            colors = colors,
            insideMargin = contentPadding ?: PaddingValues(horizontal = 16.dp, vertical = 11.dp),
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                content()
            }
        }
        return
    }
    if (contentPadding != null) {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            contentPadding = contentPadding,
            content = content,
        )
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
    }
}

/** 表单输入框：Miuix 走柔和填充 + 聚焦主色描边的 [MiuixTextField]，M3 走 [OutlinedTextField]。 */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        MiuixTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            label = placeholder,
            useLabelAsPlaceholder = true,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            enabled = enabled,
            insideMargin = DpSize(14.dp, 12.dp),
            cornerRadius = 14.dp,
            textStyle = MiuixTheme.textStyles.body1.copy(color = MiuixTheme.colorScheme.onSurface),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            trailingIcon = trailingIcon,
        )
        return
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = { Text(text = placeholder, fontSize = 14.sp) },
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        enabled = enabled,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        trailingIcon = trailingIcon,
    )
}

/**
 * 下拉刷新容器：
 * - Miuix：使用 [MiuixPullToRefresh] + 中文刷新文案（带弹性阻尼与顶部回弹）；
 *   指示器颜色将半透明 `onSurfaceVariantSummary` 预合成到 `surface` 得到不透明色，
 *   消除 Miuix 0.8.8 `drawThresholdIndicator` 四段 `StrokeCap.Round` 交界处的双倍叠色加深痕迹；
 * - Material 3：使用 [PullToRefreshBox] + [PullToRefreshDefaults.Indicator]。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPullToRefresh(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    indicatorColor: Color = MaterialTheme.colorScheme.secondary,
    content: @Composable () -> Unit,
) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        // 关键修复：Miuix 0.8.8 的 onSurfaceVariantSummary 带透明度（浅色 0x99 / 深色 0x80），
        // 而 drawThresholdIndicator 以 2 段 drawArc + 2 段 drawLine（均带 StrokeCap.Round）绘制拉伸椭圆，
        // 半透明色会在四个连接点处因圆帽重叠发生双倍 Alpha 混合导致颜色加深。
        // 预合成到页面 surface 得到 alpha=1f 的等效不透明色后，观感一致且交界处零叠色。
        val resolvedIndicatorColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
            .compositeOver(MiuixTheme.colorScheme.surface)
        MiuixPullToRefresh(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = modifier,
            contentPadding = contentPadding,
            color = resolvedIndicatorColor,
            refreshTexts = MiuixRefreshTexts,
            content = content,
        )
        return
    }
    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
        indicator = {
            PullToRefreshDefaults.Indicator(
                isRefreshing = isRefreshing,
                state = pullState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = contentPadding.calculateTopPadding()),
                color = indicatorColor,
            )
        },
        content = {
            Box(modifier = Modifier.fillMaxSize()) {
                content()
            }
        },
    )
}

/** 不定进度加载指示器：Miuix 走轨道小圆点环 [MiuixInfiniteProgressIndicator]，M3 走 [CircularProgressIndicator]。 */
@Composable
fun AppLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    size: Dp = 28.dp,
) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        MiuixInfiniteProgressIndicator(
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            size = size,
        )
        return
    }
    CircularProgressIndicator(
        color = color,
        modifier = modifier.size(size),
    )
}
