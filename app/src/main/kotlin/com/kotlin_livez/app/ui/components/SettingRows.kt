package com.kotlin_livez.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kotlin_livez.app.ui.theme.AppUiStyle
import com.kotlin_livez.app.ui.theme.LocalUiStyle
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.SliderDefaults as MiuixSliderDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle as MiuixSmallTitle
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Compose 版通用设置行 —— 双界面风格自适应组件（Miuix / Material 3 随 [LocalUiStyle] 热切换）。
 * - [AppUiStyle.Miuix]：直接委托 Miuix 原生 `SmallTitle` / `Card`（G2 连续曲率圆角）/
 *   `SuperArrow` / `SuperSwitch` / `Slider`，完整还原 HyperOS 间距、排版与阻尼；
 * - [AppUiStyle.Material3]：保留既有 Material 3 卡片与控件规格。
 */

/** 分组标题：Miuix 走 `SmallTitle`，M3 走 13sp Bold primary 色小标题。 */
@Composable
fun SettingSectionTitle(text: String, modifier: Modifier = Modifier) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        MiuixSmallTitle(text = text, modifier = modifier)
        return
    }
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 28.dp, top = 14.dp, end = 16.dp, bottom = 4.dp),
    )
}

/** 可点击行：标题+副标题+右侧箭头；Miuix 走 `SuperArrow`，M3 走既有点击行。 */
@Composable
fun SettingClickRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val view = LocalView.current
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        SuperArrow(
            title = title,
            summary = subtitle.ifEmpty { null },
            enabled = enabled,
            onClick = {
                view.performSettingClickHaptic()
                onClick()
            },
            modifier = modifier,
        )
        return
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) {
                view.performSettingClickHaptic()
                onClick()
            }
            .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingRowTexts(
            title = title,
            subtitle = subtitle,
            modifier = Modifier.weight(1f),
            enabled = enabled,
        )
        Text(text = "›", fontSize = 18.sp, color = MaterialTheme.colorScheme.outline)
    }
}

/**
 * 开关行：标题+副标题+右侧开关。
 * - Miuix 模式下用 [NoOpHapticFeedback] 屏蔽 `SuperSwitch` 内置语义震动，统一走
 *   [performSettingToggleHaptic]，确保与 Material 3 线性马达手感完全一致且无双震；
 * - M3 模式下整行 `toggleable` + 线性马达触感，Switch 自身 `onCheckedChange = null` 防双重回调。
 */
@Composable
fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val view = LocalView.current
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        CompositionLocalProvider(LocalHapticFeedback provides NoOpHapticFeedback) {
            SuperSwitch(
                checked = checked,
                onCheckedChange = { next ->
                    view.performSettingToggleHaptic(next)
                    onChange(next)
                },
                title = title,
                summary = subtitle.ifEmpty { null },
                enabled = enabled,
                modifier = modifier,
            )
        }
        return
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = { next ->
                    view.performSettingToggleHaptic(next)
                    onChange(next)
                },
            )
            .padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingRowTexts(
            title = title,
            subtitle = subtitle,
            modifier = Modifier.weight(1f),
            enabled = enabled,
        )
        Switch(
            checked = checked,
            // 整行已由上方 toggleable 处理点击与语义，此处传 null 防双重回调
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary),
        )
    }
}

/** 数值滑杆行：标题+副标题+下方滑杆；Miuix 走圆润厚轨滑杆，M3 走标准 Slider。 */
@Composable
fun SettingSliderRow(
    title: String,
    subtitle: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
) {
    val view = LocalView.current
    val isMiuix = LocalUiStyle.current == AppUiStyle.Miuix
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingRowTexts(title = title, subtitle = subtitle, modifier = Modifier.weight(1f))
        }
        if (isMiuix) {
            MiuixSlider(
                value = value,
                onValueChange = { next ->
                    if (next != value) {
                        view.performSettingSliderHaptic()
                    }
                    onValueChange(next)
                },
                valueRange = valueRange,
                hapticEffect = MiuixSliderDefaults.SliderHapticEffect.None,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            )
        } else {
            Slider(
                value = value,
                onValueChange = { next ->
                    if (next != value) {
                        view.performSettingSliderHaptic()
                    }
                    onValueChange(next)
                },
                valueRange = valueRange,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
            )
        }
    }
}

/** 标题+副标题垂直文本组（主标题 16sp Medium，副标题 13sp）。 */
@Composable
private fun SettingRowTexts(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val isMiuix = LocalUiStyle.current == AppUiStyle.Miuix
    Column(modifier = modifier) {
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) {
                if (isMiuix) MiuixTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface
            } else {
                if (isMiuix) MiuixTheme.colorScheme.disabledOnSurface else MaterialTheme.colorScheme.outline
            },
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                fontSize = 13.sp,
                color = if (enabled) {
                    if (isMiuix) {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                } else {
                    if (isMiuix) MiuixTheme.colorScheme.disabledOnSurface else MaterialTheme.colorScheme.outline
                },
            )
        }
    }
}

/**
 * 分组卡片容器：
 * - Miuix：使用 `Card`（G2 连续曲率圆角 + `surfaceContainer` 卡片底色）；
 * - Material 3：12dp 圆角 + `surfaceContainerHigh`。
 */
@Composable
fun SettingGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        MiuixCard(
            modifier = modifier
                .padding(horizontal = 12.dp)
                .fillMaxWidth(),
            content = content,
        )
        return
    }
    Column(
        modifier = modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        content = content,
    )
}

/**
 * 带自定义尾部控件的行：标题 + 副标题 + 右侧任意控件（整行不可点击，仅右侧控件响应）。
 */
@Composable
fun SettingActionRow(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit,
) {
    val verticalPadding = if (LocalUiStyle.current == AppUiStyle.Miuix) 12.dp else 8.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = verticalPadding, end = 12.dp, bottom = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingRowTexts(
            title = title,
            subtitle = subtitle,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}
