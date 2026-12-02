package com.kotlin_livez.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kotlin_livez.app.ui.theme.AppUiStyle
import com.kotlin_livez.app.ui.theme.CustomIcons
import com.kotlin_livez.app.ui.theme.LocalUiStyle
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator as MiuixInfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.PullToRefresh as MiuixPullToRefresh
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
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
 * 二级页通用顶栏（内置顶部状态栏 inset，调用方页面外层勿重复叠 `.statusBarsPadding()`）：
 * - Miuix：使用 [SmallTopAppBar]（居中标题 + Miuix 图标按钮）；
 * - Material 3：保持既有左对齐 56dp 顶栏规格（48dp 返回区 + 20sp Medium 标题 + 右侧操作槽）。
 */
@Composable
fun AppTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        SmallTopAppBar(
            title = title,
            modifier = modifier,
            color = MiuixTheme.colorScheme.surface,
            titleColor = MiuixTheme.colorScheme.onSurface,
            defaultWindowInsetsPadding = false,
            navigationIcon = {
                if (onBack != null) {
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
            },
            actions = {
                Row(
                    modifier = Modifier.padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            },
        )
        return
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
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
        Text(
            text = title,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = if (onBack == null) 16.dp else 0.dp, end = 8.dp),
        )
        actions()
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
        MiuixButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            colors = MiuixButtonDefaults.buttonColorsPrimary(),
            insideMargin = contentPadding ?: PaddingValues(horizontal = 16.dp, vertical = 11.dp),
            content = content,
        )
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
        MiuixButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            colors = MiuixButtonDefaults.buttonColors(),
            insideMargin = contentPadding ?: PaddingValues(horizontal = 16.dp, vertical = 11.dp),
            content = content,
        )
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
 * - Material 3：使用 [PullToRefreshBox] + [PullToRefreshDefaults.Indicator]。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPullToRefresh(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorColor: Color = MaterialTheme.colorScheme.secondary,
    content: @Composable () -> Unit,
) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        MiuixPullToRefresh(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = modifier,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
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
                modifier = Modifier.align(Alignment.TopCenter),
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
