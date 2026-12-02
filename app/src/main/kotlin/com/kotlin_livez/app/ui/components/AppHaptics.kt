package com.kotlin_livez.app.ui.components

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * 空实现 [HapticFeedback]：用于屏蔽第三方组件（如 Miuix `Switch`/`SuperSwitch`）内置的
 * Compose 语义触感，改由 [AppHaptics] 统一通过硬件原语输出，确保 Miuix 与 Material 3
 * 两套界面风格的开关/滑条震动反馈手感完全一致且不发生双震。
 */
internal val NoOpHapticFeedback: HapticFeedback = object : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

/**
 * 线性马达触感反馈工具（task 12-02-live-room-settings-layout-haptics，方案 A）。
 *
 * 优先调用 Android 标准硬件原语 `VibrationEffect.Composition`（API 30+，直接驱动 X 轴线性马达
 * 毫秒级瞬态脉冲，呈现清脆干脆的「哒哒」手感，避免部分 ROM 将 `CLOCK_TICK`/`TOGGLE_ON` 等
 * 语义常量回退成偏长带拖尾的「嗡嗡」波形），并附带 `VibrationAttributes.USAGE_TOUCH`（API 33+）
 * 及系统触感总开关检查，确保跟随系统触感开关与强度缩放；低版本或不支持原语的设备按
 * `EFFECT_CLICK`/`EFFECT_TICK` → `View.performHapticFeedback` 逐级兜底。
 */
private object AppHaptics {

    class Capabilities(
        val vibrator: Vibrator?,
        val clickEffect: VibrationEffect?,
        val navTabEffect: VibrationEffect?,
        val toggleOnEffect: VibrationEffect?,
        val toggleOffEffect: VibrationEffect?,
        val sliderTickEffect: VibrationEffect?,
    )

    /** 滑条最小触感间隔（ms）：防高频整数滑条（如 10..100%）连发重叠糊成「嗡嗡」声。 */
    private const val SLIDER_MIN_INTERVAL_MS = 35L

    @Volatile
    private var cached: Capabilities? = null

    @Volatile
    private var lastSliderHapticElapsedMs: Long = 0L

    private val touchVibrationAttributes: VibrationAttributes? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
        } else {
            null
        }
    }

    private val legacyTouchAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    private fun resolveCapabilities(context: Context): Capabilities {
        cached?.let { return it }
        val appContext = context.applicationContext
        val vibrator = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                    ?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()?.takeIf { runCatching { it.hasVibrator() }.getOrDefault(false) }

        val supportsClick = vibrator != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            runCatching {
                vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
            }.getOrDefault(false)

        val supportsTick = vibrator != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            runCatching {
                vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
            }.getOrDefault(false)

        // 真机实证（小米澎湃 OS 4）：PRIMITIVE_CLICK 为干脆的 X 轴瞬态「哒哒」感，
        // 而 PRIMITIVE_TICK 在部分 ROM 上会表现为偏闷带拖尾的「嗡嗡」感；
        // 因此全部交互统一优先使用 PRIMITIVE_CLICK，靠 scale 区分点击/开/关/滑条的轻重层次。
        val clickEffect = buildEffect(
            supportsClick = supportsClick,
            supportsTick = supportsTick,
            clickScale = 0.65f,
            tickFallbackScale = 0.85f,
            predefinedId = VibrationEffect.EFFECT_CLICK,
        )
        val navTabEffect = buildEffect(
            supportsClick = supportsClick,
            supportsTick = supportsTick,
            clickScale = 0.55f,
            tickFallbackScale = 0.75f,
            predefinedId = VibrationEffect.EFFECT_CLICK,
        )
        val toggleOnEffect = buildEffect(
            supportsClick = supportsClick,
            supportsTick = supportsTick,
            clickScale = 0.85f,
            tickFallbackScale = 1.0f,
            predefinedId = VibrationEffect.EFFECT_CLICK,
        )
        val toggleOffEffect = buildEffect(
            supportsClick = supportsClick,
            supportsTick = supportsTick,
            clickScale = 0.55f,
            tickFallbackScale = 0.70f,
            predefinedId = VibrationEffect.EFFECT_CLICK,
        )
        val sliderTickEffect = buildEffect(
            supportsClick = supportsClick,
            supportsTick = supportsTick,
            clickScale = 0.35f,
            tickFallbackScale = 0.45f,
            predefinedId = VibrationEffect.EFFECT_CLICK,
        )

        return Capabilities(
            vibrator = vibrator,
            clickEffect = clickEffect,
            navTabEffect = navTabEffect,
            toggleOnEffect = toggleOnEffect,
            toggleOffEffect = toggleOffEffect,
            sliderTickEffect = sliderTickEffect,
        ).also { cached = it }
    }

    private fun buildEffect(
        supportsClick: Boolean,
        supportsTick: Boolean,
        clickScale: Float,
        tickFallbackScale: Float,
        predefinedId: Int,
    ): VibrationEffect? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val primitive = when {
                supportsClick -> VibrationEffect.Composition.PRIMITIVE_CLICK to clickScale
                supportsTick -> VibrationEffect.Composition.PRIMITIVE_TICK to tickFallbackScale
                else -> null
            }
            if (primitive != null) {
                return VibrationEffect.startComposition()
                    .addPrimitive(primitive.first, primitive.second)
                    .compose()
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return VibrationEffect.createPredefined(predefinedId)
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun isSystemHapticEnabled(context: Context): Boolean = runCatching {
        Settings.System.getInt(
            context.contentResolver,
            Settings.System.HAPTIC_FEEDBACK_ENABLED,
            1,
        ) != 0
    }.getOrDefault(true)

    fun shouldTriggerSliderTick(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastSliderHapticElapsedMs < SLIDER_MIN_INTERVAL_MS) return false
        lastSliderHapticElapsedMs = now
        return true
    }

    fun perform(
        view: View,
        selector: (Capabilities) -> VibrationEffect?,
        fallbackConstant: Int,
    ) {
        val context = view.context
        if (!isSystemHapticEnabled(context)) return
        val caps = resolveCapabilities(context)
        val vibrator = caps.vibrator
        val effect = selector(caps)
        if (vibrator != null && effect != null) {
            val played = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val attrs = touchVibrationAttributes
                    if (attrs != null) {
                        vibrator.vibrate(effect, attrs)
                    } else {
                        vibrator.vibrate(effect)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(effect, legacyTouchAudioAttributes)
                }
                true
            }.getOrDefault(false)
            if (played) return
        }
        view.performHapticFeedback(fallbackConstant)
    }
}

/** 设置项点击震动反馈（单选/跳转/芯片等普通选项，清脆单下「哒」）。 */
fun View.performSettingClickHaptic() {
    AppHaptics.perform(
        view = this,
        selector = { it.clickEffect },
        fallbackConstant = HapticFeedbackConstants.VIRTUAL_KEY,
    )
}

/** 设置开关切换震动反馈（开启略实「哒」 / 关闭略轻「嗒」）。 */
fun View.performSettingToggleHaptic(checked: Boolean) {
    AppHaptics.perform(
        view = this,
        selector = { if (checked) it.toggleOnEffect else it.toggleOffEffect },
        fallbackConstant = HapticFeedbackConstants.VIRTUAL_KEY,
    )
}

/** 设置滑条档位变更震动反馈（低强度干脆「哒」，带最小间隔节流防连续拖动糊成嗡嗡声）。 */
fun View.performSettingSliderHaptic() {
    if (!AppHaptics.shouldTriggerSliderTick()) return
    AppHaptics.perform(
        view = this,
        selector = { it.sliderTickEffect },
        fallbackConstant = HapticFeedbackConstants.VIRTUAL_KEY,
    )
}

/** 底栏 / 平板侧栏 Tab 点击震动反馈（轻脆单下「哒」）。 */
fun View.performNavTabHaptic() {
    AppHaptics.perform(
        view = this,
        selector = { it.navTabEffect },
        fallbackConstant = HapticFeedbackConstants.VIRTUAL_KEY,
    )
}
