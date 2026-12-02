package com.kotlin_livez.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kotlin_livez.app.ui.theme.AppUiStyle
import com.kotlin_livez.app.ui.theme.LocalUiStyle
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.extra.WindowBottomSheet
import top.yukonga.miuix.kmp.extra.WindowDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.miuixShape

/**
 * 双界面风格自适应弹层（Miuix / Material 3 随 [LocalUiStyle] 热切换）。
 *
 * 注意：Miuix 的 [WindowDialog] / [WindowBottomSheet] 通过常驻组合 + `show` 布尔驱动进出场弹性动画，
 * 因此以下组件均接收 `show: Boolean`；调用方直接挂载并传 `show = ...` 即可同时获得
 * Miuix 完整退场动效与 M3 按需组合（M3 分支在 `!show` 时立即返回）。
 */

/** 单选对话框（设置页三态/档位/界面风格等通用）。 */
@Composable
fun AppSingleChoiceDialog(
    show: Boolean,
    title: String,
    labels: List<String>,
    values: List<String>,
    selectedValue: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    descriptions: List<String>? = null,
) {
    val view = LocalView.current
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        WindowDialog(
            show = show,
            title = title,
            onDismissRequest = onDismiss,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                labels.forEachIndexed { index, label ->
                    val value = values[index]
                    val selected = value == selectedValue
                    val desc = descriptions?.getOrNull(index)
                    val rowBg = if (selected) {
                        MiuixTheme.colorScheme.tertiaryContainer
                    } else {
                        Color.Transparent
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(miuixShape(12.dp))
                            .background(rowBg)
                            .clickable {
                                view.performSettingClickHaptic()
                                onSelect(value)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) {
                                    MiuixTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MiuixTheme.colorScheme.onSurface
                                },
                            )
                            if (!desc.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = desc,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = if (selected) {
                                        MiuixTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                    } else {
                                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    },
                                )
                            }
                        }
                        if (selected) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "✓",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            MiuixTextButton(
                text = "取消",
                onClick = {
                    view.performSettingClickHaptic()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        return
    }

    if (!show) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                labels.forEachIndexed { index, label ->
                    val value = values[index]
                    val selected = value == selectedValue
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                } else {
                                    Color.Transparent
                                },
                            )
                            .clickable {
                                view.performSettingClickHaptic()
                                onSelect(value)
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Spacer(modifier = Modifier.width(12.dp))
                        val desc = descriptions?.getOrNull(index)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (!desc.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = desc,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {},
    )
}

/** 信息展示对话框（单关闭按钮，如直播间「播放信息」弹窗）。 */
@Composable
fun AppInfoDialog(
    show: Boolean,
    title: String,
    onDismiss: () -> Unit,
    dismissText: String = "关闭",
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        WindowDialog(
            show = show,
            title = title,
            onDismissRequest = onDismiss,
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
            Spacer(modifier = Modifier.height(14.dp))
            MiuixTextButton(
                text = dismissText,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
        return
    }

    if (!show) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = { Column(modifier = Modifier.fillMaxWidth(), content = content) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = dismissText)
            }
        },
    )
}

/** 双按钮确认对话框（取消 + 确认）。 */
@Composable
fun AppConfirmDialog(
    show: Boolean,
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissText: String = "取消",
    confirmEnabled: Boolean = true,
) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        WindowDialog(
            show = show,
            title = title,
            summary = message,
            onDismissRequest = onDismiss,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MiuixTextButton(
                    text = dismissText,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                MiuixTextButton(
                    text = confirmText,
                    onClick = onConfirm,
                    enabled = confirmEnabled,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
        return
    }

    if (!show) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = { Text(text = message) },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = confirmEnabled) { Text(text = confirmText) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = dismissText) }
        },
    )
}

/**
 * 自定义正文对话框（支持可选主/次按钮、按钮启用态与自定义正文槽）：
 * 适用于更新详情、Cookie 输入、同步进度、直播间菜单等富内容弹窗。
 */
@Composable
fun AppActionDialog(
    show: Boolean,
    title: String,
    onDismiss: () -> Unit,
    confirmText: String? = null,
    onConfirm: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    dismissText: String? = null,
    onDismissAction: (() -> Unit)? = null,
    dismissOnOutside: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hasConfirm = !confirmText.isNullOrEmpty() && onConfirm != null
    val hasDismiss = !dismissText.isNullOrEmpty()
    val dismissClick = onDismissAction ?: onDismiss

    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        WindowDialog(
            show = show,
            title = title,
            onDismissRequest = if (dismissOnOutside) onDismiss else null,
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
            if (hasConfirm || hasDismiss) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (hasDismiss) {
                        MiuixTextButton(
                            text = dismissText,
                            onClick = dismissClick,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (hasConfirm) {
                        MiuixTextButton(
                            text = confirmText,
                            onClick = onConfirm,
                            enabled = confirmEnabled,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            }
        }
        return
    }

    if (!show) return
    AlertDialog(
        onDismissRequest = if (dismissOnOutside) onDismiss else ({}),
        title = { Text(text = title) },
        text = { Column(modifier = Modifier.fillMaxWidth(), content = content) },
        confirmButton = {
            if (hasConfirm) {
                TextButton(onClick = onConfirm, enabled = confirmEnabled) {
                    Text(text = confirmText)
                }
            }
        },
        dismissButton = {
            if (hasDismiss) {
                TextButton(onClick = dismissClick) {
                    Text(text = dismissText)
                }
            }
        },
    )
}

/** 可拉动底部弹窗（如聊天区消息长按操作菜单）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppModalBottomSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalUiStyle.current == AppUiStyle.Miuix) {
        WindowBottomSheet(
            show = show,
            title = title,
            onDismissRequest = onDismiss,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                content = content,
            )
        }
        return
    }

    if (!show) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            content = content,
        )
    }
}
