package com.kotlin_livez.app.player

import android.content.Context
import android.graphics.Bitmap
import com.kotlin_livez.app.modules.live_room.PlaybackRetryPolicy
import dev.jdtech.mpv.MPVLib
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * 播放器结构化错误事件：随事件携带 [isOpenFailure]，避免跨 JNI/主线程读取共享可变布尔位产生竞态。
 */
data class PlayerErrorEvent(
    val message: String,
    val isOpenFailure: Boolean = false,
)

/**
 * 播放器状态（对应 media_kit `Player.state` 的核心字段）。
 */
data class PlayerState(
    val playing: Boolean = false,
    val completed: Boolean = false,
    val durationMs: Long = 0,
    val width: Int? = null,
    val height: Int? = null,
    /** mpv `video-params/aspect`：显示宽高比（DAR，已含变形源像素比折算），未知/未取到为 0 或 null */
    val aspect: Double? = null,
    val volume: Double = 100.0,
    val rate: Double = 1.0,
    val mediaTitle: String? = null,
    val speed: Double = 1.0,
    val pausedForCache: Boolean = false,
)

/**
 * libmpv 播放内核封装 —— 对应 Dart `PlayerMixin.player`（media_kit Player(media_kit) on mpv）。
 * 底层为 Jellyfin 维护的 `dev.jdtech.mpv.MPVLib`（与 mpv-android 同构 JNI API，全局单实例）。
 * 事件在 JNI 线程回调，经 [MutableStateFlow]/[MutableSharedFlow] 桥接到主协程流。
 */
class PlayerEngine private constructor() {

    companion object {
        val instance = PlayerEngine()
        private const val TAG = "PlayerEngine"
    }

    @Volatile
    private var created = false

    /**
     * MPVLib 0.4.x 是进程级静态单例，而 Compose 转场可能让旧、新页面短暂共存。
     * 会话号保证迟到的旧页面回调不能释放或改绑新页面正在使用的播放器。
     * 读写锁保护原生上下文生命周期：initialize/releaseSession 持写锁，常规 JNI 属性/命令持读锁，
     * 防止并发 releaseSession 执行 MPVLib.destroy() 与在途 JNI 调用产生原生 UAF/SIGSEGV。
     */
    private val lifecycleLock = ReentrantReadWriteLock()
    private var nextSessionId = 0L
    private var activeSessionId: Long? = null
    @Volatile
    private var surfaceAttached = false

    /** 初始化时实际使用的 vo（clamp 后）；attachSurface 恢复用（见 attachSurface 根因说明）。 */
    private var voOption: String? = null

    /**
     * 引擎就绪守卫：未初始化（尚未 create）或已销毁（destroy 后 created=false）时
     * 拒绝所有 set_property/command 调用。
     *
     * 根因说明（真机闪退：反复进出直播间偶现 "set_property called but mpv is not initialized"
     * 后 native 崩溃）：异步加载链路可能在页面释放会话后才执行到 JNI 调用点。此守卫把
     * 该场景从 native 崩溃降级为 Log.w 安全返回（UI 层最多表现为无声画，不闪退）。
     */
    private fun ensureReady(op: String): Boolean {
        if (!created) {
            com.kotlin_livez.app.app.Log.w("播放器未初始化，忽略 $op 调用（已销毁或尚未 initialize）")
            return false
        }
        return true
    }

    /** 初始化失败原因（native/Java 异常时设置；UI 层据此提示而不是崩溃）。 */
    private val _initError = MutableStateFlow<String?>(null)
    val initError: StateFlow<String?> = _initError

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state

    /**
     * 播放位置（毫秒）——**刻意不放进 [PlayerState]**（task 10-17-ui-power-and-recomposition-governance）：
     * mpv 的 `time-pos` 回调每秒触发 30–60 次，原先每次都 `_state.value = _state.value.copy(...)`，
     * 使订阅 `state` 的整个直播间页面每秒重组 30–60 次（而页面本身并不显示进度条）。
     * 改为普通 `@Volatile` 属性后，高频回调不再触碰 StateFlow；消费方（播放停滞看门狗、
     * 前后台恢复判定）直接读属性，跨线程可见性由 `@Volatile` 保证。
     */
    @Volatile
    var positionMs: Long = 0L
        private set

    /**
     * 缓存前探量（毫秒）：`demuxer-cache-time`（**缓存末端的时间戳**，与 position 同一时间轴）
     * 减去当前播放位置，即「缓存内仍可播的时长」，供播放停滞看门狗判断「缓冲是否已耗尽」。
     *
     * 注意 mpv 的 `demuxer-cache-time` 本身是时间戳而非剩余量（media_kit 的
     * `PlayerState.buffer` 同为时间戳，Dart 看门狗用 `buffer - position` 求前探量），
     * 因此不能把它直接与阈值比较——播放 10 分钟后该值约为 600000ms，比较必然为假。
     *
     * 该属性不再注册为高频 mpv 属性观察（每秒 30–60 次跨 JNI 回调），改由
     * [pollPlaybackMetrics] 在看门狗 tick / 前后台切换点按需刷新。
     * 0 既表示缓存已耗尽（前探量为 0/负），也表示 mpv 尚未上报该属性
     * （属性不可用时按 0 处理），看门狗判据统一按 `<= 1000L` 处理。
     */
    @Volatile
    var bufferMs: Long = 0L
        private set

    private val _errorEvents = MutableSharedFlow<PlayerErrorEvent>(extraBufferCapacity = 16)
    val errorEvents: SharedFlow<PlayerErrorEvent> = _errorEvents

    /**
     * 当前 loadfile 是否仍在等待出画：`open()` 置 true，`stop()` / 释放会话置 false。
     * 与 [mediaLoaded] 一起用于区分"开流失败"和"出画后断流/正常结束"
     * （task 10-27-bili-playback-open-failure-recovery）。
     */
    @Volatile
    private var expectMedia: Boolean = false

    /**
     * 本次 loadfile 是否已经 file-loaded（START_FILE 清 false，FILE_LOADED 置 true）。
     * 控制器靠它判断"从未出画"——这种 END_FILE 只可能是开流失败（HTTP 400/404 等）。
     */
    @Volatile
    var mediaLoaded: Boolean = false
        private set

    /**
     * 本次 loadfile 是否已经收到 START_FILE（[open] 置 false，START_FILE 置 true）。
     *
     * 刷新/切线时 mpv 会先给**旧文件**发 END_FILE、再给新文件发 START_FILE（真机日志
     * 2026-11-11 00:40:13：`end-file` 在前 `start-file` 在后）。若只看 `expectMedia &&
     * !mediaLoaded`，[open] 已把 mediaLoaded 清 false，旧文件的 END_FILE 会被误判成
     * "新流开流失败" → 控制器换线/重签 → 每次重开又打断上一个文件 → 级联到「播放失败」，
     * 抖音正常房间刷新后永久卡在加载失败。用本标记保证：只有新文件自己已经开跑
     * （START_FILE 之后）的 END_FILE 才可能是开流失败。
     */
    @Volatile
    private var loadStarted: Boolean = false

    /**
     * 最近一次 END_FILE 是否被判定为开流失败。
     * 控制器在 [mediaError] 里据此优先"换下一条线路"而不是重签同一条线路。
     */
    @Volatile
    var lastOpenFailed: Boolean = false
        private set

    private val _playingEvents = MutableSharedFlow<Boolean>(extraBufferCapacity = 16)
    val playingEvents: SharedFlow<Boolean> = _playingEvents

    private val _completedEvents = MutableSharedFlow<Boolean>(extraBufferCapacity = 16)
    val completedEvents: SharedFlow<Boolean> = _completedEvents

    /**
     * 本次 loadfile 真正出画（FILE_LOADED）时发射一次。
     *
     * 供控制器做"连续失败"记账：重试计数只能在**真的恢复了**之后归零，不能在 open() 返回后
     * 就归零 —— 否则开流失败的重试链会永远停在"第1次刷新"且无法收敛
     * （task 10-30-douyu-playback-header-leak）。
     */
    private val _loadedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    val loadedEvents: SharedFlow<Unit> = _loadedEvents

    private val _widthEvents = MutableSharedFlow<Int>(extraBufferCapacity = 16)
    val widthEvents: SharedFlow<Int> = _widthEvents

    private val _heightEvents = MutableSharedFlow<Int>(extraBufferCapacity = 16)
    val heightEvents: SharedFlow<Int> = _heightEvents

    private val _videoParamsEvents = MutableSharedFlow<Map<String, Any?>>(extraBufferCapacity = 16)
    val videoParamsEvents: SharedFlow<Map<String, Any?>> = _videoParamsEvents

    private val observer = object : MPVLib.EventObserver {
        override fun eventProperty(property: String) {
            // 无值回调（如 track-list 变化）忽略。time-pos / demuxer-cache-time 已不再观察，
            // 进度与缓存时间改由 pollPlaybackMetrics() 按需拉取。
        }

        override fun eventProperty(property: String, value: Long) {
            when (property) {
                "video-params/w" -> {
                    _state.update { it.copy(width = value.toInt()) }
                    _widthEvents.tryEmit(value.toInt())
                    emitVideoParams()
                }
                "video-params/h" -> {
                    _state.update { it.copy(height = value.toInt()) }
                    _heightEvents.tryEmit(value.toInt())
                    emitVideoParams()
                }
                "duration" -> _state.update { it.copy(durationMs = value * 1000) }
            }
        }

        override fun eventProperty(property: String, value: Boolean) {
            when (property) {
                "pause" -> {
                    _state.update { it.copy(playing = !value) }
                    _playingEvents.tryEmit(!value)
                }
                "paused-for-cache" -> {
                    var currentPlaying = false
                    _state.update { state ->
                        currentPlaying = state.playing
                        state.copy(pausedForCache = value)
                    }
                    _playingEvents.tryEmit(currentPlaying && !value)
                }
                "eof-reached" -> {
                    // 仅真 EOF 视为播放结束（对应 media_kit 以 eof-reached 判定 completed）。
                    // 根因说明（task 09-12-refresh-crash 无限刷新）：mpv loadfile 替换旧文件
                    // 也会触发 END_FILE（reason=stop），而 MPVLib JNI 的事件回调不携带 reason
                    // 载荷；若在 END_FILE 事件里一律按 completed 处理，刷新会被误判为"播放
                    // 结束" → mediaEnd 无限重试重拉流。eof-reached 属性只在真 EOF 翻 true，
                    // 替换/停止/错误型 END_FILE 不再误判。
                    if (value) {
                        _state.update { it.copy(completed = true, playing = false) }
                        _completedEvents.tryEmit(true)
                    }
                }
            }
        }

        override fun eventProperty(property: String, value: String) {
            when (property) {
                "media-title" -> _state.update { it.copy(mediaTitle = value) }
                "speed" -> _state.update { it.copy(speed = value.toDoubleOrNull() ?: 1.0) }
            }
        }

        override fun eventProperty(property: String, value: Double) {
            when (property) {
                "duration" -> {
                    val ms = (value * 1000).toLong()
                    _state.update { it.copy(durationMs = ms) }
                }
                "video-params/aspect" -> {
                    _state.update { it.copy(aspect = value) }
                    emitVideoParams()
                }
            }
        }

        override fun event(eventId: Int) {
            when (eventId) {
                MPVLib.MPV_EVENT_SHUTDOWN ->
                    com.kotlin_livez.app.app.Log.w("[mpv-event] shutdown")
                MPVLib.MPV_EVENT_END_FILE -> {
                    // 开流失败判定（task 10-27）：END_FILE 不区分 EOF/替换/停止/错误，
                    // 但"还没出过画就结束"只可能是开流失败（CDN 返回 HTTP 400/404 等）。
                    // 这种情况下 mpv 既不给 eof-reached（不会走 mediaEnd），失败文案也
                    // 可能只是 WARN 日志（不命中错误特征词）——控制器会完全收不到事件，
                    // 表现为黑屏不播、必须手动刷新。这里补一条结构化错误事件。
                    if (PlaybackRetryPolicy.shouldReportOpenFailure(expectMedia, loadStarted, mediaLoaded)) {
                        expectMedia = false
                        lastOpenFailed = true
                        com.kotlin_livez.app.app.Log.w("[mpv-event] end-file（开流失败）")
                        _errorEvents.tryEmit(PlayerErrorEvent("打开失败", isOpenFailure = true))
                    } else {
                        com.kotlin_livez.app.app.Log.i("[mpv-event] end-file")
                    }
                }
                MPVLib.MPV_EVENT_START_FILE -> {
                    // 新文件开始打开：出画标记复位（开流失败判定依赖它，见 expectMedia 注释）
                    loadStarted = true
                    mediaLoaded = false
                    // playing 同步（task player-ui-polish：刷新/重开流后按钮与播放状态一致）：
                    // 旧实现只复位 completed，playing 依赖 mpv pause 属性事件——刷新时 stop()
                    // 触发 END_FILE 已把 playing 置 false，新流 start-file 后若无 pause 属性
                    // 变化事件，按钮会停在「暂停态」而实际在播放。新文件开始即视为播放中，
                    // 后续 pause 事件仍可纠正。
                    // 注意：不在此复位 width/height/aspect（task 09-12-refresh-crash）——
                    // 置 null 会让全屏 letterbox 布局瞬间回退铺满再缩回（右侧黑条闪失）；
                    // 同会话 loadfile 保留上一画尺寸，新流 video-params 变化时自然覆盖，
                    // 会话级复位由 releaseSession 的整体 state 重置承担。
                    _state.update { it.copy(completed = false, playing = true) }
                    _completedEvents.tryEmit(false)
                    com.kotlin_livez.app.app.Log.i("[mpv-event] start-file")
                }
                MPVLib.MPV_EVENT_FILE_LOADED -> {
                    // 出画成功：后续 END_FILE（断流/替换/EOF）不再算开流失败
                    mediaLoaded = true
                    com.kotlin_livez.app.app.Log.i("[mpv-event] file-loaded")
                    // 通知控制器"这次重试真的恢复了"（重试计数只能在此归零）
                    _loadedEvents.tryEmit(Unit)
                }
                MPVLib.MPV_EVENT_VIDEO_RECONFIG ->
                    com.kotlin_livez.app.app.Log.i("[mpv-event] video-reconfig")
            }
        }
    }

    private val logObserver = object : MPVLib.LogObserver {
        override fun logMessage(prefix: String, level: Int, text: String) {
            // 无订阅者的 _logEvents 已移除（原实现每条 native 日志都拼接 "$prefix: $text"
            // 并 tryEmit，纯属浪费）；warn/error/fatal 直接进应用日志。
            val message = text.trim()
            if (message.isEmpty()) return
            // mpv 级别 WARN 及以下（warn/error/fatal）进应用日志
            if (level <= MPVLib.MPV_LOG_LEVEL_WARN) {
                com.kotlin_livez.app.app.Log.w("[mpv][$prefix][$level] $message")
            }
            // 打开失败特征词只在 ERROR 及更严重级别扫描，避免逐条 native 日志做 4 次
            // ignoreCase 子串匹配（视频输出高频日志里这是可观的额外开销）。
            if (level <= MPVLib.MPV_LOG_LEVEL_ERROR && (
                    message.contains("surface", ignoreCase = true) ||
                        message.contains("mediacodec", ignoreCase = true) ||
                        message.contains("Opening failed", ignoreCase = true) ||
                        message.contains("Video: no video", ignoreCase = true)
                    )
            ) {
                android.util.Log.d(TAG, "[mpv][$prefix][$level] $message")
            }
        }
    }

    fun initialize(
        context: Context,
        configDir: String,
        cacheDir: String,
        config: MpvInitConfig,
    ): Long = lifecycleLock.write {
        val sessionId = ++nextSessionId
        val previous = activeSessionId
        activeSessionId = sessionId
        if (previous != null) {
            com.kotlin_livez.app.app.Log.w("播放器会话被接管：old=$previous new=$sessionId")
        }
        if (created) return@write sessionId
        created = true
        _initError.value = null
        try {
            doInitialize(context, configDir, cacheDir, config)
            com.kotlin_livez.app.app.Log.i("播放器初始化完成：session=$sessionId")
        } catch (e: Throwable) {
            // Java 层异常（如 UnsatisfiedLinkError 缺 so）→ 记录而不是让进程闪退
            created = false
            runCatching { MPVLib.removeObserver(observer) }
            runCatching { MPVLib.removeLogObserver(logObserver) }
            val message = "播放器初始化失败：${e.message ?: e.javaClass.simpleName}"
            _initError.value = message
            try {
                _errorEvents.tryEmit(PlayerErrorEvent(message, isOpenFailure = false))
            } catch (_: Exception) {
            }
            com.kotlin_livez.app.app.Log.logPrint(e)
        }
        sessionId
    }

    private fun doInitialize(
        context: Context,
        configDir: String,
        cacheDir: String,
        config: MpvInitConfig,
    ) {
        MPVLib.addObserver(observer)
        MPVLib.addLogObserver(logObserver)

        MPVLib.create(context)
        MPVLib.setOptionString("config", "yes")
        MPVLib.setOptionString("config-dir", configDir)
        MPVLib.setOptionString("gpu-shader-cache-dir", cacheDir)
        MPVLib.setOptionString("icc-cache-dir", cacheDir)

        // 视频输出与硬解（默认 mediacodec_embed / mediacodec；Android 兼容性最佳）
        MPVLib.setOptionString("gpu-context", "android")
        MPVLib.setOptionString("opengl-es", "yes")
        val vo = (config.vo ?: "mediacodec_embed")
            .let { if (it == "gpu-next") "gpu" else it }
        voOption = vo
        MPVLib.setOptionString("vo", vo)
        MPVLib.setOptionString("hwdec", config.hwdec ?: "mediacodec")
        MPVLib.setOptionString("hwdec-codecs", "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1")
        MPVLib.setOptionString("ao", "audiotrack,opensles")
        // 直播流场景禁用 TLS 证书校验：Jellyfin libmpv AAR 内置 mbedtls CA 库不完整，
        // 对部分 CDN（如 B 站 bilivideo.com）证书链验证失败导致流打不开（logs: flags 8 / not trusted）。
        MPVLib.setOptionString("tls-verify", "no")
        MPVLib.setOptionString("input-default-bindings", "no")
        // 移动端限制 demuxer 缓存：前向缓存接入「播放缓冲大小」设置（8..128MB，默认 32MB）；
        // 直播流不可回退，回退缓存无需 64MB，收敛到 4MB。
        val bufferSizeMb = config.bufferSizeMb.coerceIn(8, 128)
        MPVLib.setOptionString("demuxer-max-bytes", "${bufferSizeMb * 1024 * 1024}")
        MPVLib.setOptionString("demuxer-max-back-bytes", "${4 * 1024 * 1024}")
        // 不设 force-seekable（task 08-29-playback-stutter）：直播流本质不可 seek，强制可 seek
        // 会让 mpv 在缓冲恢复时对底层流发起内部 seek（日志 `Stream is not seekable`），缓存状态
        // 整体复位 100%->0% → 停播回填 1-2s + 音频 underrun（偶发卡顿根因）。原为照搬
        // media_kit 默认配置的历史遗留；Kotlin 端无 seek 功能，换线/清晰度均为 loadfile。

        // 静态选项（对应 Dart MpvOptionsService.applyToPlayer；不含 vo/hwdec）
        for ((key, value) in config.options) {
            MPVLib.setOptionString(key, value)
        }

        // 观察关键属性
        observeProperties()

        MPVLib.init()

        MPVLib.setOptionString("force-window", "no")
        // idle=yes（根因说明：真机「退出直播间后立刻重进无画面/无声」）：
        // 原为 idle=once，播放结束（退出直播间时 player.stop()）后 mpv 核心自动进入
        // shutdown 退出流程；在同一页面内切线/重试时，后续 loadfile 会发到已退出的
        // core 并被静默丢弃。idle=yes 使会话在无文件时保持待命，可反复 loadfile。
        MPVLib.setOptionString("idle", "yes")
    }

    /**
     * 注册属性观察。
     *
     * `time-pos` / `demuxer-cache-time` **刻意不注册**（task 10-20-live-playback-power-optimization）：
     * 二者每秒回调 30–60 次，跨 JNI 的逐帧回调只用于看门狗（每 2 秒读一次），
     * 改由 [pollPlaybackMetrics] 按需拉取。
     */
    private fun observeProperties() {
        val props = arrayOf(
            "duration" to MPVLib.MPV_FORMAT_DOUBLE,
            "pause" to MPVLib.MPV_FORMAT_FLAG,
            "paused-for-cache" to MPVLib.MPV_FORMAT_FLAG,
            "eof-reached" to MPVLib.MPV_FORMAT_FLAG,
            "speed" to MPVLib.MPV_FORMAT_STRING,
            "media-title" to MPVLib.MPV_FORMAT_STRING,
            "video-params/w" to MPVLib.MPV_FORMAT_INT64,
            "video-params/h" to MPVLib.MPV_FORMAT_INT64,
            "video-params/aspect" to MPVLib.MPV_FORMAT_DOUBLE,
            "volume" to MPVLib.MPV_FORMAT_DOUBLE,
        )
        for ((name, format) in props) {
            runCatching { MPVLib.observeProperty(name, format) }
        }
    }

    /**
     * 按需轮询播放进度与缓存时间（task 10-20-live-playback-power-optimization）。
     *
     * 原实现把 `time-pos` / `demuxer-cache-time` 注册为 mpv 属性观察，每秒触发 30–60 次
     * 跨 JNI 回调，而唯一消费方（播放停滞看门狗）每 2 秒才读一次。改为由消费方在
     * `tickPlaybackWatchdog()` 及前后台切换点主动调用一次，播放期零高频回调。
     */
    fun pollPlaybackMetrics() = lifecycleLock.read {
        if (!ensureReady("pollPlaybackMetrics")) return@read
        runCatching {
            val pos = MPVLib.getPropertyDouble("time-pos")
            if (pos != null && !pos.isNaN() && pos >= 0.0) {
                positionMs = (pos * 1000.0).toLong()
            }
            // demuxer-cache-time 是缓存末端时间戳，必须减去播放位置才是前探量
            //（见 [bufferMs] 说明）；属性不可用时归 0，看门狗按「缓存已耗尽」处理。
            val cache = MPVLib.getPropertyDouble("demuxer-cache-time")
            bufferMs = if (cache != null && !cache.isNaN() && cache >= 0.0) {
                ((cache * 1000.0).toLong() - positionMs).coerceAtLeast(0L)
            } else {
                0L
            }
        }
    }

    private fun emitVideoParams() {
        val s = _state.value
        if (s.width != null && s.height != null) {
            _videoParamsEvents.tryEmit(
                mapOf("width" to s.width, "height" to s.height),
            )
        }
    }

    fun attachSurface(sessionId: Long, surface: android.view.Surface): Boolean = lifecycleLock.write {
        if (!isActiveSessionLocked(sessionId, "attachSurface")) return@write false
        if (!ensureReady("attachSurface")) return@write false
        if (!surface.isValid) {
            com.kotlin_livez.app.app.Log.w(
                "拒绝绑定无效 Surface：session=$sessionId surface=${System.identityHashCode(surface)}",
            )
            return@write false
        }
        runCatching {
            // MPVLib 的 Surface 绑定不是 swap。若存在旧绑定，先关闭 VO 再解绑，避免
            // MediaCodec 继续持有已经销毁的旧 Surface。随后必须先 attach 新 Surface，
            // 再恢复 VO；原实现的相反顺序会让解码器在重进时仍关联旧 Surface。
            if (surfaceAttached) {
                MPVLib.setPropertyString("vo", "null")
                MPVLib.setOptionString("force-window", "no")
                MPVLib.detachSurface()
                surfaceAttached = false
            }
            MPVLib.attachSurface(surface)
            surfaceAttached = true
            MPVLib.setOptionString("force-window", "yes")
            voOption?.let { MPVLib.setPropertyString("vo", it) }
            com.kotlin_livez.app.app.Log.i(
                "Surface 已绑定：session=$sessionId surface=${System.identityHashCode(surface)}",
            )
            true
        }.onFailure { error ->
            com.kotlin_livez.app.app.Log.e("Surface 绑定失败：session=$sessionId", error)
        }.getOrDefault(false)
    }

    /**
     * 上报 SurfaceView 尺寸（对应 mpv `android-surface-size`）。
     *
     * 根因说明（真机闪退：重进直播间后全屏旋转崩溃）：原实现由 `MpvVideoView.surfaceChanged`
     * 直接裸调 `MPVLib.setPropertyString`——该入口没有 `ensureReady` 守卫。页面会话已经
     * 释放时，旋转触发的 size 变化会对已释放的 mpv 实例发起 JNI 调用，
     * native use-after-free 直接 SIGSEGV。
     * 统一收口到本方法：先过 `ensureReady`（未初始化安全返回），`runCatching` 仅兜 Java 异常。
     */
    fun setSurfaceSize(sessionId: Long, width: Int, height: Int) = lifecycleLock.read {
        if (!isActiveSessionLocked(sessionId, "setSurfaceSize")) return@read
        if (!ensureReady("setSurfaceSize")) return@read
        runCatching { MPVLib.setPropertyString("android-surface-size", "${width}x$height") }
    }

    /** SurfaceView 已销毁；真正释放由当前页面的 [releaseSession] 完成。 */
    fun surfaceDestroyed(sessionId: Long, surface: android.view.Surface) = lifecycleLock.write {
        if (!isActiveSessionLocked(sessionId, "surfaceDestroyed")) return@write
        com.kotlin_livez.app.app.Log.i(
            "Surface 已销毁：session=$sessionId surface=${System.identityHashCode(surface)}",
        )
        // 后台播放关键（task fullscreen-status-follow-style-background-play）：Activity 停止
        // 时 SurfaceView 的 surface 被系统销毁，mediacodec_embed 继续向失效 surface 送帧会让
        // 解码器报错并在 ~10s 后中止整个播放（切后台"声音必停"的根因）。切 vo=null + force-window=no
        // + detachSurface 完整释放原生 ANativeWindow 引用，mpv 以纯音频续播；回到前台后
        // surfaceCreated → attachSurface 重挂新 surface 并恢复 vo。
        if (surfaceAttached && created) {
            runCatching {
                MPVLib.setPropertyString("vo", "null")
                MPVLib.setOptionString("force-window", "no")
                MPVLib.detachSurface()
            }.onFailure { com.kotlin_livez.app.app.Log.e("解绑 Surface 失败", it) }
            surfaceAttached = false
        }
    }

    private fun isActiveSessionLocked(sessionId: Long, op: String): Boolean {
        val active = activeSessionId
        if (active == sessionId) return true
        com.kotlin_livez.app.app.Log.w("忽略过期播放器会话调用：op=$op session=$sessionId active=$active")
        return false
    }

    /** 打开媒体（对应 Dart player.open(Media)。httpHeaders 转 http-header-fields）。 */
    fun open(url: String, httpHeaders: Map<String, String> = emptyMap()) = lifecycleLock.read {
        if (!ensureReady("open")) return@read
        // 新流起点：进度与前探量归零，避免旧流的读数被看门狗当成新流基准
        positionMs = 0L
        bufferMs = 0L
        // 开流失败判定的起点（见 expectMedia/loadStarted/mediaLoaded 注释）
        expectMedia = true
        loadStarted = false
        mediaLoaded = false
        lastOpenFailed = false
        com.kotlin_livez.app.app.Log.i("提交 loadfile：surfaceAttached=$surfaceAttached")
        runCatching {
            MPVLib.setPropertyString("http-header-fields", PlaybackHttpHeaders.encode(httpHeaders))
        }
        MPVLib.setPropertyBoolean("pause", false)
        MPVLib.command(arrayOf("loadfile", url))
    }

    fun play() = lifecycleLock.read {
        if (!ensureReady("play")) return@read
        _state.update { it.copy(playing = true) }
        MPVLib.setPropertyBoolean("pause", false)
    }

    fun pause() = lifecycleLock.read {
        if (!ensureReady("pause")) return@read
        _state.update { it.copy(playing = false) }
        MPVLib.setPropertyBoolean("pause", true)
    }

    fun stop() = lifecycleLock.read {
        if (!ensureReady("stop")) return@read
        // 用户/页面主动停止：不再把随后的 END_FILE 当开流失败（见 expectMedia 注释）
        expectMedia = false
        loadStarted = false
        // 停止即归零：停止后 mpv 不再上报 time-pos，遗留读数会被看门狗误判
        positionMs = 0L
        bufferMs = 0L
        MPVLib.command(arrayOf("stop"))
    }

    fun seek(positionMs: Long) = lifecycleLock.read {
        if (!ensureReady("seek")) return@read
        MPVLib.setPropertyDouble("time-pos", positionMs / 1000.0)
    }

    fun setVolume(volume: Double) = lifecycleLock.read {
        if (!ensureReady("setVolume")) return@read
        val clamped = volume.coerceIn(0.0, 100.0)
        _state.update { it.copy(volume = clamped) }
        MPVLib.setPropertyDouble("volume", clamped)
    }

    fun setRate(rate: Double) = lifecycleLock.read {
        if (!ensureReady("setRate")) return@read
        _state.update { it.copy(rate = rate) }
        MPVLib.setPropertyDouble("speed", rate)
    }

    fun setMuted(muted: Boolean) = lifecycleLock.read {
        if (!ensureReady("setMuted")) return@read
        MPVLib.setPropertyBoolean("mute", muted)
    }

    /** 设置 mpv 原生属性（对应 Dart nativePlayer.setProperty）。 */
    fun setProperty(name: String, value: String) = lifecycleLock.read {
        if (!ensureReady("setProperty/$name")) return@read
        runCatching { MPVLib.setPropertyString(name, value) }
    }

    fun setPropertyBoolean(name: String, value: Boolean) = lifecycleLock.read {
        if (!ensureReady("setPropertyBoolean/$name")) return@read
        runCatching { MPVLib.setPropertyBoolean(name, value) }
    }

    /** 截图（对应 Dart player.screenshot()，经 mpv screenshot-to-file 落盘后读取）。 */
    fun screenshot(cacheDir: String): Bitmap? = lifecycleLock.read {
        if (!ensureReady("screenshot")) return@read null
        val file = runCatching {
            java.io.File.createTempFile("sl_screenshot_", ".png", java.io.File(cacheDir))
        }.getOrNull() ?: return@read null
        try {
            MPVLib.command(arrayOf("screenshot-to-file", file.absolutePath, "video"))
            if (file.exists() && file.length() > 0L) {
                android.graphics.BitmapFactory.decodeFile(file.absolutePath)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { file.delete() }
        }
    }

    /** 读取属性（未初始化时安全返回 null，见 [ensureReady] 根因说明）。 */
    fun getPropertyString(name: String): String? = lifecycleLock.read {
        if (!ensureReady("getPropertyString/$name")) null
        else runCatching { MPVLib.getPropertyString(name) }.getOrNull()
    }

    fun getPropertyInt(name: String): Int? = lifecycleLock.read {
        if (!ensureReady("getPropertyInt/$name")) null
        else runCatching { MPVLib.getPropertyInt(name) }.getOrNull()
    }

    fun getPropertyDouble(name: String): Double? = lifecycleLock.read {
        if (!ensureReady("getPropertyDouble/$name")) null
        else runCatching { MPVLib.getPropertyDouble(name) }.getOrNull()
    }

    fun getPropertyBoolean(name: String): Boolean? = lifecycleLock.read {
        if (!ensureReady("getPropertyBoolean/$name")) null
        else runCatching { MPVLib.getPropertyBoolean(name) }.getOrNull()
    }

    /**
     * 按需读取当前 mpv 播放诊断快照（供直播间「播放信息」弹窗展示与定时刷新）。
     *
     * 仅在弹窗打开期间按需调用，不注册常驻 mpv 属性观察，关闭弹窗后零 JNI 回调开销；
     * 播放器尚未初始化或已销毁时直接返回空快照，不产生刷屏警告日志。
     */
    fun readPlaybackInfo(): PlaybackInfoSnapshot = lifecycleLock.read {
        if (!created) return@read PlaybackInfoSnapshot.EMPTY
        val currentState = _state.value

        fun readStr(name: String): String? =
            runCatching { MPVLib.getPropertyString(name) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

        fun readDouble(name: String): Double? =
            runCatching { MPVLib.getPropertyDouble(name) }.getOrNull()?.takeIf { !it.isNaN() && it.isFinite() }

        fun readInt(name: String): Int? =
            runCatching { MPVLib.getPropertyInt(name) }.getOrNull()

        val width = readInt("video-params/w")?.takeIf { it > 0 } ?: currentState.width
        val height = readInt("video-params/h")?.takeIf { it > 0 } ?: currentState.height
        val fps = readDouble("estimated-vf-fps")?.takeIf { it > 0.0 }
            ?: readDouble("container-fps")?.takeIf { it > 0.0 }
        val voDrop = readInt("frame-drop-count")
        val decDrop = readInt("decoder-frame-drop-count")
        val droppedFrames = if (voDrop == null && decDrop == null) {
            null
        } else {
            (voDrop ?: 0).coerceAtLeast(0) + (decDrop ?: 0).coerceAtLeast(0)
        }
        val cacheDuration = readDouble("demuxer-cache-duration")?.takeIf { it >= 0.0 }
            ?: bufferMs.takeIf { it > 0L }?.let { it / 1000.0 }

        PlaybackInfoSnapshot(
            mediaLoaded = mediaLoaded,
            hwdecCurrent = readStr("hwdec-current"),
            videoOutput = readStr("current-vo") ?: voOption,
            videoCodec = readStr("video-codec") ?: readStr("video-format"),
            width = width,
            height = height,
            pixelFormat = readStr("video-params/pixelformat"),
            fps = fps,
            videoBitrateBps = readDouble("video-bitrate")?.takeIf { it > 0.0 },
            audioCodec = readStr("audio-codec") ?: readStr("audio-codec-name"),
            audioSampleRate = readInt("audio-params/samplerate")?.takeIf { it > 0 },
            audioChannels = readInt("audio-params/channel-count")?.takeIf { it > 0 },
            audioBitrateBps = readDouble("audio-bitrate")?.takeIf { it > 0.0 },
            cacheDurationSec = cacheDuration,
            cacheSpeedBytesPerSec = readDouble("cache-speed")?.takeIf { it > 0.0 },
            droppedFrames = droppedFrames,
            playbackSpeed = readDouble("speed")?.takeIf { it > 0.0 } ?: currentState.speed,
            volume = readDouble("volume") ?: currentState.volume,
        )
    }

    fun releaseSession(sessionId: Long) = lifecycleLock.write {
        if (activeSessionId != sessionId) {
            com.kotlin_livez.app.app.Log.w(
                "忽略过期播放器会话释放：session=$sessionId active=$activeSessionId",
            )
            return@write
        }
        activeSessionId = null
        if (!created) return@write
        // 在写锁保护下置 false 并销毁原生上下文，彻底杜绝并发 JNI 调用与新会话被误毁。
        created = false
        surfaceAttached = false
        MPVLib.removeObserver(observer)
        MPVLib.removeLogObserver(logObserver)
        runCatching { MPVLib.destroy() }
            .onFailure { com.kotlin_livez.app.app.Log.e("播放器销毁失败：session=$sessionId", it) }
        // 进度/缓存时间随会话复位（与下方 state 整体复位保持同一语义）。
        positionMs = 0L
        bufferMs = 0L
        expectMedia = false
        loadStarted = false
        mediaLoaded = false
        lastOpenFailed = false
        _state.value = PlayerState()
        com.kotlin_livez.app.app.Log.i("播放器会话已释放：session=$sessionId")
    }
}

/** 播放器初始化配置。 */
class MpvInitConfig(
    /** 视频输出驱动（对应 Dart VideoControllerConfiguration.vo） */
    val vo: String?,
    /** 硬解（对应 Dart hwdec） */
    val hwdec: String?,
    /** 静态 mpv 选项（对应 Dart MpvOptionsService.applyToPlayer 结果） */
    val options: Map<String, String>,
    /** demuxer 前向缓存上限（MB），接入 AppSettingsController.playerBufferSize（默认 32，范围 8..128） */
    val bufferSizeMb: Int = 32,
)

/**
 * 直播间「播放信息」弹窗使用的只读诊断快照（纯数据 + 格式化条目生成，便于单元测试）。
 */
data class PlaybackInfoSnapshot(
    val mediaLoaded: Boolean = false,
    val hwdecCurrent: String? = null,
    val videoOutput: String? = null,
    val videoCodec: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val pixelFormat: String? = null,
    val fps: Double? = null,
    val videoBitrateBps: Double? = null,
    val audioCodec: String? = null,
    val audioSampleRate: Int? = null,
    val audioChannels: Int? = null,
    val audioBitrateBps: Double? = null,
    val cacheDurationSec: Double? = null,
    val cacheSpeedBytesPerSec: Double? = null,
    val droppedFrames: Int? = null,
    val playbackSpeed: Double? = null,
    val volume: Double? = null,
) {
    /**
     * 转为「标题 -> 展示值」有序列表，供播放信息弹窗展示。
     * 核心实时指标（分辨率/帧率/码率/缓冲/下载速率/丢帧）置顶，其余编解码与地址信息随后。
     */
    fun toDisplayEntries(
        playUrl: String = "",
    ): List<Pair<String, String>> {
        val entries = mutableListOf<Pair<String, String>>()

        val resolutionText = if (width != null && height != null && width > 0 && height > 0) {
            val fmt = pixelFormat?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
            if (fmt != null) "${width} × ${height}（$fmt）" else "${width} × ${height}"
        } else {
            "未知"
        }
        entries += "视频分辨率" to resolutionText

        val fpsText = fps?.takeIf { it > 0.0 && it.isFinite() }?.let {
            String.format(java.util.Locale.US, "%.1f fps", it)
        } ?: "未知"
        entries += "视频帧率" to fpsText
        entries += "视频码率" to formatBitrate(videoBitrateBps)

        val cacheText = cacheDurationSec?.takeIf { it >= 0.0 && it.isFinite() }?.let {
            String.format(java.util.Locale.US, "%.1f 秒", it)
        } ?: "未知"
        entries += "缓冲时长" to cacheText
        entries += "下载速率" to formatByteRate(cacheSpeedBytesPerSec)
        entries += "丢帧统计" to "${(droppedFrames ?: 0).coerceAtLeast(0)} 帧"

        val hwdecText = when {
            !hwdecCurrent.isNullOrBlank() && !hwdecCurrent.equals("no", ignoreCase = true) -> hwdecCurrent
            mediaLoaded -> "软件解码"
            else -> "无（尚未开始播放）"
        }
        entries += "硬件解码" to hwdecText
        entries += "视频输出" to (videoOutput?.takeIf { it.isNotBlank() } ?: "未知")
        entries += "视频编码" to (videoCodec?.takeIf { it.isNotBlank() } ?: "未知")

        entries += "音频编码" to (audioCodec?.takeIf { it.isNotBlank() } ?: "未知")
        val audioDetails = buildList {
            audioSampleRate?.takeIf { it > 0 }?.let { add("$it Hz") }
            audioChannels?.takeIf { it > 0 }?.let { add("$it 声道") }
            audioBitrateBps?.takeIf { it > 0.0 && it.isFinite() }?.let { add(formatBitrate(it)) }
        }
        entries += "音频参数" to (audioDetails.joinToString(" · ").ifEmpty { "未知" })

        val urlTrimmed = playUrl.trim()
        if (urlTrimmed.isNotEmpty()) {
            entries += "播放地址" to urlTrimmed
        }
        return entries
    }

    companion object {
        val EMPTY = PlaybackInfoSnapshot()

        internal fun formatBitrate(bps: Double?): String {
            if (bps == null || bps <= 0.0 || !bps.isFinite()) return "未知"
            return when {
                bps >= 1_000_000.0 -> String.format(java.util.Locale.US, "%.2f Mbps", bps / 1_000_000.0)
                bps >= 1_000.0 -> String.format(java.util.Locale.US, "%.0f kbps", bps / 1_000.0)
                else -> "${bps.toInt()} bps"
            }
        }

        internal fun formatByteRate(bytesPerSec: Double?): String {
            if (bytesPerSec == null || bytesPerSec <= 0.0 || !bytesPerSec.isFinite()) return "--"
            return when {
                bytesPerSec >= 1024.0 * 1024.0 ->
                    String.format(java.util.Locale.US, "%.2f MB/s", bytesPerSec / (1024.0 * 1024.0))
                bytesPerSec >= 1024.0 ->
                    String.format(java.util.Locale.US, "%.1f KB/s", bytesPerSec / 1024.0)
                else -> "${bytesPerSec.toInt()} B/s"
            }
        }
    }
}
