package com.kotlin_livez.app.ui.components

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kotlin_livez.app.ui.theme.AppGlassEffect
import com.kotlin_livez.app.ui.theme.AppUiStyle
import com.kotlin_livez.app.ui.theme.LocalAppDarkTheme
import com.kotlin_livez.app.ui.theme.LocalGlassEffect
import com.kotlin_livez.app.ui.theme.LocalUiStyle
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 统一玻璃材质抽象层（设计系统无关，供 Miuix 与未来 Material 3 共享）。
 *
 * 底层按档位按需分配，零冗余离屏层：
 * - [AppGlassEffect.Off]：不分配 `HazeState` 与 `LayerBackdrop`，零开销；
 * - [AppGlassEffect.Frosted]：仅分配 Haze 实时磨砂模糊管线；
 * - [AppGlassEffect.Liquid]：仅分配 `io.github.kyant0:backdrop` 液态玻璃管线
 *   （`vibrancy` + 轻模糊 + 边缘透镜折射 `lens` + 色散 + 镜面高光；API 31–32 自动降级为模糊 + 高光）。
 */

/** 玻璃承载面的视觉角色：不同形态对应独立的模糊半径、折射厚度、高光与阴影定标。 */
enum class AppGlassRole {
    /** 悬浮底栏（高约 64dp 的大胶囊，保留明显边缘折射与柔和投影）。 */
    FloatingBar,

    /** 一级页贴顶 Tab / 标题栏（全宽矩形条，偏清晰模糊 + 边缘克制折射，不画底部分隔线、不投下阴影）。 */
    TopBar,

    /** 子页面贴顶栏底缘渐隐层（毛玻璃档位使用 Haze 原生渐进模糊由顶向下平滑消融至完全透明）。 */
    TopBarFade,

    /** 轻量悬浮胶囊（如直播间「回到底部」，紧凑圆润胶囊 + 通透折射高光）。 */
    FloatingPill,

    /** 液态玻璃悬浮圆形按钮（如子页面顶栏返回按钮，正圆通透折射 + 镜面高光 + 轻柔投影）。 */
    FloatingCircleButton,
}

/** 玻璃背景采集与渲染状态句柄：屏蔽 Haze 与 Kyant0 Backdrop 差异。 */
@Stable
class AppGlassBackdropState(
    val effect: AppGlassEffect,
    val hazeState: HazeState?,
    val liquidBackdrop: LayerBackdrop?,
) {
    val isActive: Boolean get() = effect != AppGlassEffect.Off
}

/**
 * 由外层壳层（如 MainShell 悬浮底栏）下发的共享玻璃背景句柄：
 * 内层一级页（首页/关注/分类）检测到非空且档位一致时，直接把该句柄挂到自己的滚动体上，
 * 与外层悬浮底栏共用同一份离屏采集源（避免双层全屏 appGlassSource 重复录制）。
 */
val LocalSharedGlassBackdropState = compositionLocalOf<AppGlassBackdropState?> { null }

/** 子页面顶栏毛玻璃渐进衰减常量：避免重组期重复构造 Brush 与 HazeProgressive 实例。 */
private val TopBarFadeProgressive = HazeProgressive.Brush(
    Brush.verticalGradient(
        0.0f to Color.Black,
        0.62f to Color.Black,
        0.84f to Color.Black.copy(alpha = 0.52f),
        0.94f to Color.Black.copy(alpha = 0.18f),
        1.0f to Color.Transparent,
    ),
)

/**
 * 解析当前环境实际生效的玻璃档位：
 * - Android 12 以下不支持 RenderEffect，统一回落 [AppGlassEffect.Off]；
 * - Miuix 与 Material 3 双界面风格均按同一生效范围启用当前选定档位。
 */
@Composable
fun resolveActiveGlassEffect(): AppGlassEffect {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return AppGlassEffect.Off
    return LocalGlassEffect.current
}

/**
 * 记忆并按需创建当前容器的玻璃采集句柄：
 * - [backgroundColor] 写入 `LayerBackdrop` 的底层填充，防止列表 overscroll 或透明间隙采样出黑边；
 * - 经 `rememberUpdatedState` 持有颜色引用，深浅色/纯黑切换时不重建 `LayerBackdrop`。
 */
@Composable
fun rememberAppGlassBackdropState(
    backgroundColor: Color,
    effect: AppGlassEffect = resolveActiveGlassEffect(),
): AppGlassBackdropState {
    val latestBackgroundColor by rememberUpdatedState(backgroundColor)
    val hazeState = if (effect == AppGlassEffect.Frosted) rememberHazeState() else null
    val liquidBackdrop = if (effect == AppGlassEffect.Liquid) {
        val onDraw: ContentDrawScope.() -> Unit = remember {
            {
                drawRect(latestBackgroundColor)
                drawContent()
            }
        }
        rememberLayerBackdrop(onDraw = onDraw)
    } else {
        null
    }
    return remember(effect, hazeState, liquidBackdrop) {
        AppGlassBackdropState(
            effect = effect,
            hazeState = hazeState,
            liquidBackdrop = liquidBackdrop,
        )
    }
}

/**
 * 标记被玻璃面覆盖的底层内容为背景采集源：
 * - `Frosted` → `hazeSource`；
 * - `Liquid` → `layerBackdrop`；
 * - `Off` → no-op。
 */
fun Modifier.appGlassSource(state: AppGlassBackdropState): Modifier = when (state.effect) {
    AppGlassEffect.Frosted -> state.hazeState?.let { hazeSource(state = it) } ?: this
    AppGlassEffect.Liquid -> state.liquidBackdrop?.let { layerBackdrop(it) } ?: this
    AppGlassEffect.Off -> this
}

/**
 * 为前景表面施加毛玻璃或液态玻璃材质：
 * - 调用方在 `Liquid` 模式下应把本修饰符挂在外层容器（不要被外层 `Surface.clip` 包住），
 *   以免 `drawBackdrop` 自带的投影与外延高光被提前裁剪；
 * - `TopBar` 角色自动转换为 `RoundedCornerShape(0.dp)`（规避 `backdrop` 的 `lens` 不支持
 *   `RectangleShape` 抛 `UnsupportedSDFException` 的源码约束）。
 *
 * @param state 由父级容器通过 [rememberAppGlassBackdropState] 创建并绑定到背景源的句柄
 * @param role 表面角色，决定模糊半径、折射强度、色散、高光与阴影策略
 * @param shape 目标几何形状（支持 `miuixCapsuleShape`、`miuixShape`、`RoundedCornerShape`、`CircleShape`）
 * @param baseColor 可选的基础底色（用于计算半透明 tint，默认按主题与角色自动取色）
 */
@Composable
fun Modifier.appGlassSurface(
    state: AppGlassBackdropState,
    role: AppGlassRole,
    shape: Shape = RoundedCornerShape(0.dp),
    baseColor: Color? = null,
): Modifier {
    val isDark = LocalAppDarkTheme.current
    val isMiuix = LocalUiStyle.current == AppUiStyle.Miuix
    val resolvedBase = baseColor ?: defaultGlassBaseColor(role = role, isDark = isDark, isMiuix = isMiuix)

    return when (state.effect) {
        AppGlassEffect.Off -> this

        AppGlassEffect.Frosted -> {
            val haze = state.hazeState ?: return this
            val style = remember(role, resolvedBase, isDark) {
                frostedHazeStyle(role = role, baseColor = resolvedBase, isDark = isDark)
            }
            val isTopStrip = role == AppGlassRole.TopBar || role == AppGlassRole.TopBarFade
            val clipped = if (isTopStrip) this else this.clip(shape)
            if (role == AppGlassRole.TopBarFade) {
                clipped.hazeEffect(state = haze, style = style) {
                    // 子页面顶栏毛玻璃渐进衰减：状态栏与标题区保持满强度，底缘延展带平滑消融到 0
                    progressive = TopBarFadeProgressive
                }
            } else {
                clipped.hazeEffect(state = haze, style = style)
            }
        }

        AppGlassEffect.Liquid -> {
            val backdrop = state.liquidBackdrop ?: return this
            if (role == AppGlassRole.TopBarFade) return this
            val safeShape = if (role == AppGlassRole.TopBar || shape === RectangleShape) {
                RoundedCornerShape(0.dp)
            } else {
                shape
            }
            val surfaceTint = liquidSurfaceTint(role = role, baseColor = resolvedBase, isDark = isDark)

            this.drawBackdrop(
                backdrop = backdrop,
                shape = { safeShape },
                effects = {
                    vibrancy()
                    when (role) {
                        AppGlassRole.FloatingBar -> {
                            blur((if (isDark) 8.dp else 6.dp).toPx())
                            lens(
                                refractionHeight = 16.dp.toPx(),
                                refractionAmount = 26.dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        }

                        AppGlassRole.TopBar -> {
                            blur((if (isDark) 12.dp else 10.dp).toPx())
                            lens(
                                refractionHeight = 12.dp.toPx(),
                                refractionAmount = 16.dp.toPx(),
                                depthEffect = false,
                                chromaticAberration = false,
                            )
                        }

                        AppGlassRole.TopBarFade -> Unit

                        AppGlassRole.FloatingPill -> {
                            blur((if (isDark) 5.dp else 4.dp).toPx())
                            lens(
                                refractionHeight = 10.dp.toPx(),
                                refractionAmount = 18.dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        }

                        AppGlassRole.FloatingCircleButton -> {
                            blur((if (isDark) 4.dp else 3.dp).toPx())
                            lens(
                                refractionHeight = 10.dp.toPx(),
                                refractionAmount = 16.dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        }
                    }
                },
                highlight = {
                    when (role) {
                        AppGlassRole.FloatingBar -> Highlight(
                            width = 0.75.dp,
                            blurRadius = 0.8.dp,
                            alpha = if (isDark) 0.42f else 0.72f,
                        )

                        // 贴顶栏不做四边高光（避免状态栏顶边与左右屏缘出现亮边，也不额外画底部分隔线）
                        AppGlassRole.TopBar, AppGlassRole.TopBarFade -> null

                        AppGlassRole.FloatingPill -> Highlight(
                            width = 0.75.dp,
                            blurRadius = 0.75.dp,
                            alpha = if (isDark) 0.48f else 0.78f,
                        )

                        AppGlassRole.FloatingCircleButton -> Highlight(
                            width = 0.75.dp,
                            blurRadius = 0.75.dp,
                            alpha = if (isDark) 0.50f else 0.82f,
                        )
                    }
                },
                shadow = {
                    when (role) {
                        AppGlassRole.FloatingBar -> Shadow(
                            radius = 16.dp,
                            offset = DpOffset(0.dp, 6.dp),
                            color = Color.Black.copy(alpha = if (isDark) 0.38f else 0.12f),
                        )

                        AppGlassRole.TopBar, AppGlassRole.TopBarFade -> null

                        AppGlassRole.FloatingPill -> Shadow(
                            radius = 12.dp,
                            offset = DpOffset(0.dp, 4.dp),
                            color = Color.Black.copy(alpha = if (isDark) 0.36f else 0.14f),
                        )

                        AppGlassRole.FloatingCircleButton -> Shadow(
                            radius = 10.dp,
                            offset = DpOffset(0.dp, 3.dp),
                            color = Color.Black.copy(alpha = if (isDark) 0.34f else 0.14f),
                        )
                    }
                },
                onDrawSurface = {
                    drawRect(surfaceTint)
                },
            )
        }
    }
}

@Composable
private fun defaultGlassBaseColor(
    role: AppGlassRole,
    isDark: Boolean,
    isMiuix: Boolean,
): Color = when {
    isMiuix && (role == AppGlassRole.TopBar || role == AppGlassRole.TopBarFade) -> MiuixTheme.colorScheme.surface
    isMiuix && isDark -> MiuixTheme.colorScheme.surfaceContainerHighest
    isMiuix -> MiuixTheme.colorScheme.surfaceContainer
    role == AppGlassRole.TopBar || role == AppGlassRole.TopBarFade -> MaterialTheme.colorScheme.surface
    isDark -> MaterialTheme.colorScheme.surfaceContainerHigh
    else -> MaterialTheme.colorScheme.surfaceContainerLow
}

private fun frostedHazeStyle(
    role: AppGlassRole,
    baseColor: Color,
    isDark: Boolean,
): HazeStyle = when (role) {
    AppGlassRole.FloatingBar -> HazeStyle(
        backgroundColor = baseColor,
        tint = HazeTint(baseColor.copy(alpha = if (isDark) 0.56f else 0.66f)),
        blurRadius = 24.dp,
        noiseFactor = 0f,
    )

    AppGlassRole.TopBar -> HazeStyle(
        backgroundColor = baseColor,
        tint = HazeTint(baseColor.copy(alpha = if (isDark) 0.62f else 0.72f)),
        blurRadius = 25.dp,
        noiseFactor = 0f,
    )

    AppGlassRole.TopBarFade -> HazeStyle(
        backgroundColor = baseColor,
        tint = HazeTint(baseColor.copy(alpha = if (isDark) 0.56f else 0.66f)),
        blurRadius = 24.dp,
        noiseFactor = 0f,
    )

    AppGlassRole.FloatingPill, AppGlassRole.FloatingCircleButton -> HazeStyle(
        backgroundColor = baseColor,
        tint = HazeTint(baseColor.copy(alpha = if (isDark) 0.62f else 0.72f)),
        blurRadius = 20.dp,
        noiseFactor = 0f,
    )
}

private fun liquidSurfaceTint(
    role: AppGlassRole,
    baseColor: Color,
    isDark: Boolean,
): Color = when (role) {
    AppGlassRole.FloatingBar -> baseColor.copy(alpha = if (isDark) 0.36f else 0.44f)
    AppGlassRole.TopBar, AppGlassRole.TopBarFade -> baseColor.copy(alpha = if (isDark) 0.46f else 0.56f)
    AppGlassRole.FloatingPill -> baseColor.copy(alpha = if (isDark) 0.46f else 0.54f)
    AppGlassRole.FloatingCircleButton -> baseColor.copy(alpha = if (isDark) 0.32f else 0.40f)
}
