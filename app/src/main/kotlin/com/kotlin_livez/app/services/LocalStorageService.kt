package com.kotlin_livez.app.services

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kotlin_livez.app.app.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * 本地键值存储服务 —— 对应 Dart `LocalStorageService`（lib/services/local_storage_service.dart）。
 * Dart 侧用 Hive 三个 box（LocalStorage / DanmuShield / DanmuShieldPreset），此处以三个
 * DataStore preferences 文件镜像；全部 key 常量冻结保留。
 *
 * 注意：DataStore 的 key 带类型（int/long/boolean/float/string），getValue 按默认值类型路由，
 * 与 Dart Hive 的动态类型语义对齐。
 */
class LocalStorageService(private val appContext: Context) {

    /* ---------- 冻结 key 常量（与 Dart 完全一致） ---------- */
    companion object {
        const val kFirstRun = "FirstRun"
        const val kPlayerScaleMode = "ScaleMode"
        const val kSiteSort = "SiteSort"
        const val kHomeSort = "HomeSort"
        const val kLiveRoomTabSort = "LiveRoomTabSort"
        const val kLiveRoomQuickAccessSort = "LiveRoomQuickAccessSort"
        const val kLiveRoomQuickAccessEnabled = "LiveRoomQuickAccessEnabled"
        const val kLiveRoomShortcutFullScreen = "LiveRoomShortcutFullScreen"
        const val kLiveRoomShortcutDanmaku = "LiveRoomShortcutDanmaku"
        const val kLiveRoomShortcutMute = "LiveRoomShortcutMute"
        const val kLiveRoomShortcutRefresh = "LiveRoomShortcutRefresh"
        const val kLiveRoomShortcutToggleChat = "LiveRoomShortcutToggleChat"
        const val kLiveRoomShortcutVolumeUp = "LiveRoomShortcutVolumeUp"
        const val kLiveRoomShortcutVolumeDown = "LiveRoomShortcutVolumeDown"
        const val kLastSearchSiteId = "LastSearchSiteId"
        const val kFollowGroupMode = "FollowGroupMode"
        const val kFollowSelectedGroupId = "FollowSelectedGroupId"
        const val kFollowDisplayStyle = "FollowDisplayStyle"
        const val kFollowOnlyLive = "FollowOnlyLive"
        const val kFollowRefreshOnEnter = "FollowRefreshOnEnter"
        const val kFollowShowLiveCover = "FollowShowLiveCover"
        const val kRememberWindowPlacement = "RememberWindowPlacement"
        const val kDesktopWindowBounds = "DesktopWindowBounds"
        const val kDesktopWindowMaximized = "DesktopWindowMaximized"
        const val kMultiRoomGap = "MultiRoomGap"
        const val kMultiRoomCollapseChat = "MultiRoomCollapseChat"
        const val kThemeMode = "ThemeMode"
        const val kAmoledBlack = "AmoledBlack"
        const val kUiStyle = "UiStyle"
        const val kFloatingBottomBar = "FloatingBottomBar"
        // 旧版「底栏毛玻璃」键：仅用于一次性升级迁移到 kGlassEffectMode，不再对应设置项
        const val kBottomBarBlur = "BottomBarBlur"
        const val kGlassEffectMode = "GlassEffectMode"
        const val kDebugModeKey = "DebugMode"
        const val kDanmuSize = "DanmuSize"
        const val kDanmuSpeed = "DanmuSpeed"
        const val kDanmuArea = "DanmuArea"
        const val kDanmuLineCount = "DanmuLineCount"
        const val kDanmuDelay = "DanmuDelay"
        const val kDanmuBubble = "DanmuBubble"
        const val kDanmuOpacity = "DanmuOpacity"
        const val kDanmuStrokeWidth = "DanmuStrokeWidth"
        const val kDanmuHideScroll = "DanmuHideScroll"
        const val kDanmuHideBottom = "DanmuHideBottom"
        const val kDanmuHideTop = "DanmuHideTop"
        const val kDanmuTopMargin = "DanmuTopMargin"
        const val kDanmuBottomMargin = "DanmuBottomMargin"
        const val kDanmuEnable = "DanmuEnable"
        const val kDanmuRenderEmoji = "DanmuRenderEmoji"
        const val kDanmuShieldEnable = "DanmuShieldEnable"
        const val kDanmuKeywordShieldEnable = "DanmuKeywordShieldEnable"
        const val kDanmuUserShieldEnable = "DanmuUserShieldEnable"
        const val kDanmuFontWeight = "DanmuFontWeight"
        const val kIosOriginalQualityPowerSaving = "IosOriginalQualityPowerSaving"
        const val kChatTextSize = "ChatTextSize"
        const val kChatTextGap = "ChatTextGap"
        const val kChatBubbleStyle = "ChatBubbleStyle"
        const val kQualityLevel = "QualityLevel"
        const val kQualityLevelCellular = "QualityLevelCellular"
        const val kAutoExitEnable = "AutoExitEnable"
        const val kAutoExitDuration = "AutoExitDuration"
        const val kRoomAutoExitDuration = "RoomAutoExitDuration"
        // 旧版「兼容模式」键：仅用于一次性迁移读取（迁移到 mpv 档位后置 false），不再对应设置项
        const val kPlayerCompatMode = "PlayerCompatMode"
        const val kPlayerAutoPause = "PlayerAutoPause"
        const val kAllowBackgroundPlayback = "AllowBackgroundPlayback"
        const val kPlayerBufferSize = "PlayerBufferSize"
        const val kPlayerForceHttps = "PlayerForceHttps"
        const val kPlayerGestureControlEnable = "PlayerGestureControlEnable"
        const val kAutoSwitchNextOnLiveEnd = "AutoSwitchNextOnLiveEnd"
        const val kAutoSwitchNextOnPlaybackFailure = "AutoSwitchNextOnPlaybackFailure"
        const val kAutoFullScreen = "AutoFullScreen"
        const val kAutoPipOnExit = "AutoPipOnExit"
        const val kPlayerShowSuperChat = "PlayerShowSuperChat"
        const val kLiveEventFlowEnable = "LiveEventFlowEnable"
        const val kLiveEventFlowLimit = "LiveEventFlowLimit"
        const val kLiveEventFlowOverlayEnable = "LiveEventFlowOverlayEnable"
        const val kLiveEventFlowWindowSeconds = "LiveEventFlowWindowSeconds"
        const val kLiveEventFlowDisplaySeconds = "LiveEventFlowDisplaySeconds"
        const val kLiveEventFlowMinCount = "LiveEventFlowMinCount"
        const val kPlayerVolume = "PlayerVolume"
        const val kPIPHideDanmu = "PIPHideDanmu"
        const val kPIPHideDanmuDefaultMigrated = "PIPHideDanmuDefaultMigrated"
        const val kSuperChatSortDesc = "SuperChatSortDesc"
        const val kDanmuDedupeEnable = "DanmuDedupeEnable"
        const val kDanmuDedupeMode = "DanmuDedupeMode"
        const val kDanmuDedupeWindow = "DanmuDedupeWindow"
        const val kDanmuDedupeStep = "DanmuDedupeStep"
        const val kBilibiliCookie = "BilibiliCookie"
        const val kDouyinCookie = "DouyinCookie"
        // 斗鱼登录 Cookie（键名与 Dart LocalStorageService.kDouyuCookie 一致，保证备份/同步兼容）
        const val kDouyuCookie = "DouyuCookie"
        // 斗鱼本机设备号（32 位小写 hex，对应 DouyuSite 的签名 did 与 dy_did/acf_did）。
        // 本机专属：备份/WebDAV 同步导出时剔除，导入时保留本机现有值（防止多设备共用同一 did）。
        const val kDouyuDeviceId = "DouyuDeviceId"
        // 斗鱼扫码登录得到的续期凭据（Passport LTP0 + dy_did）：播放 Cookie 约 7 天过期后
        // 由 safeAuth 自动换取新 Cookie。键名与 Dart 一致（备份/同步兼容）；
        // 属于账号凭据、跟账号走，**不**列入 deviceLocalSettings（见面板/备份过滤逻辑）。
        const val kDouyuLtp0 = "DouyuLtp0"
        const val kDouyuPassportDid = "DouyuPassportDid"
        const val kStyleColor = "kStyleColor"
        const val kIsDynamic = "kIsDynamic"
        const val kBilibiliLoginTip = "BilibiliLoginTip"
        const val kAudioOutputDriver = "AudioOutputDriver"
        const val kMpvProfile = "MpvProfile"
        const val kMpvAdvancedOptions = "MpvAdvancedOptions"
        const val kImportedMpvConfPath = "ImportedMpvConfPath"
        const val kAutoUpdateFollowEnable = "AutoUpdateFollowEnable"
        const val kUpdateFollowDuration = "AutoUpdateFollowDuration"
        const val kUpdateFollowThreadCount = "UpdateFollowThreadCount"
        const val kFollowPageSize = "FollowPageSize"
        const val kFollowRefreshTaskState = "FollowRefreshTaskState"
        const val kFollowRefreshTaskTargets = "FollowRefreshTaskTargets"
        const val kUserRemarks = "UserRemarks"
        const val kLastLiveRoom = "LastLiveRoom"
        const val kLastLiveRoomResumePending = "LastLiveRoomResumePending"
        const val kWebDAVUri = "WebDAVUri"
        const val kWebDAVUser = "WebDAVUser"
        const val kWebDAVPassword = "kWebDAVPassword"
        const val kWebDAVLastUploadTime = "kWebDAVLastUploadTime"
        const val kWebDAVLastRecoverTime = "kWebDAVLastRecoverTime"
        const val kLiveSubtitleEnable = "LiveSubtitleEnable"
        const val kLiveSubtitleModelPath = "LiveSubtitleModelPath"
        const val kLiveSubtitleLanguage = "LiveSubtitleLanguage"
        const val kLiveSubtitleFontSize = "LiveSubtitleFontSize"
        const val kLiveSubtitlePosition = "LiveSubtitlePosition"
        const val kLiveSubtitleOffsetX = "LiveSubtitleOffsetX"
        const val kLiveSubtitleOffsetY = "LiveSubtitleOffsetY"
        const val kLiveSubtitleColor = "LiveSubtitleColor"
        const val kLiveSubtitleFontWeight = "LiveSubtitleFontWeight"
        const val kLiveSubtitleBackgroundEnable = "LiveSubtitleBackgroundEnable"
        const val kLiveSubtitlePositionLocked = "LiveSubtitlePositionLocked"
        const val kLiveSubtitleStartupGuard = "LiveSubtitleStartupGuard"
        // 应用内更新（task 10-21-settings-about-update-check）：渠道、启动自检开关，
        // 以及「本机版本对应的仓库发布日期」缓存（带版本名，升级后自动失效）
        const val kUpdateChannel = "UpdateChannel"
        const val kUpdateAutoCheck = "UpdateAutoCheck"
        const val kUpdateReleaseDate = "UpdateReleaseDate"
        const val kUpdateReleaseDateVersion = "UpdateReleaseDateVersion"
    }

    private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore("LocalStorage")
    private val Context.shieldStore: DataStore<Preferences> by preferencesDataStore("DanmuShield")
    private val Context.shieldPresetStore: DataStore<Preferences> by preferencesDataStore("DanmuShieldPreset")

    /**
     * 带内存快照缓存 + 串行合并异步落盘的 DataStore 包装：
     * - 读操作直接命中内存 `@Volatile` Preferences（$O(1)$，零主线程 `runBlocking` 磁盘阻塞）；
     * - 写操作同步更新内存快照保证立即可见，并通过 CONFLATED 通道在单线程 IO 队列合并落盘，
     *   消除滑条拖动、关注刷新与批量屏蔽导入导致的数百次主线程 fsync 风暴。
     */
    private class CachedPreferencesStore(
        private val name: String,
        private val store: DataStore<Preferences>,
    ) {
        private val lock = Any()
        @Volatile
        private var cache: Preferences? = null
        private val persistSignal = Channel<Unit>(Channel.CONFLATED)
        private val writeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

        init {
            writeScope.launch {
                for (signal in persistSignal) {
                    val target = synchronized(lock) { cache } ?: continue
                    runCatching {
                        store.updateData { target }
                    }.onFailure { e ->
                        Log.e("LocalStorageService[$name] 异步落盘失败: $e")
                    }
                }
            }
        }

        fun snapshot(): Preferences {
            cache?.let { return it }
            return synchronized(lock) {
                cache?.let { return it }
                val loaded = runBlocking(Dispatchers.IO) { store.data.first() }
                cache = loaded
                loaded
            }
        }

        fun mutate(transform: (MutablePreferences) -> Unit) {
            synchronized(lock) {
                val base = cache ?: runBlocking(Dispatchers.IO) { store.data.first() }
                val mutable = base.toMutablePreferences()
                transform(mutable)
                cache = mutable.toPreferences()
            }
            persistSignal.trySend(Unit)
        }
    }

    private val settingsCache by lazy { CachedPreferencesStore("LocalStorage", appContext.settingsStore) }
    private val shieldCache by lazy { CachedPreferencesStore("DanmuShield", appContext.shieldStore) }
    private val shieldPresetCache by lazy { CachedPreferencesStore("DanmuShieldPreset", appContext.shieldPresetStore) }

    /** 对应 Dart getValue<T>（Hive 同步 get）：按默认值类型路由内存快照。 */
    @Suppress("UNCHECKED_CAST")
    fun <T> getValue(key: String, defaultValue: T): T {
        return try {
            val prefs = settingsCache.snapshot()
            when (defaultValue) {
                is Int -> (prefs[intPreferencesKey(key)] ?: defaultValue) as T
                is Long -> (prefs[longPreferencesKey(key)] ?: defaultValue) as T
                is Boolean -> (prefs[booleanPreferencesKey(key)] ?: defaultValue) as T
                is Float -> (prefs[floatPreferencesKey(key)] ?: defaultValue) as T
                is String -> (prefs[stringPreferencesKey(key)] ?: defaultValue) as T
                else -> defaultValue
            }
        } catch (e: Exception) {
            defaultValue
        }
    }

    /** 对应 Dart setValue<T>（Hive put）：按值类型更新内存快照并异步落盘。 */
    fun setValue(key: String, value: Any) {
        settingsCache.mutate { prefs ->
            when (value) {
                is Int -> prefs[intPreferencesKey(key)] = value
                is Long -> prefs[longPreferencesKey(key)] = value
                is Boolean -> prefs[booleanPreferencesKey(key)] = value
                is Float -> prefs[floatPreferencesKey(key)] = value
                is String -> prefs[stringPreferencesKey(key)] = value
                else -> Unit
            }
        }
    }

    /** 对应 Dart removeValue<T>：尝试移除各类型 key（只会有一种存在）。 */
    fun removeValue(key: String) {
        settingsCache.mutate { prefs -> removeSettingKeys(prefs, key) }
    }

    /* ---------- DanmuShield box（字符串键值，镜像 Dart shieldBox） ---------- */

    fun getShield(key: String, default: String = ""): String =
        shieldCache.snapshot()[stringPreferencesKey(key)] ?: default

    fun setShield(key: String, value: String) {
        shieldCache.mutate { it[stringPreferencesKey(key)] = value }
    }

    fun removeShield(key: String) {
        shieldCache.mutate { it.remove(stringPreferencesKey(key)) }
    }

    /** 批量写入屏蔽条目（单次快照更新 + 合并落盘）。 */
    fun putAllShield(values: Map<String, String>) {
        if (values.isEmpty()) return
        shieldCache.mutate { prefs ->
            for ((k, v) in values) {
                prefs[stringPreferencesKey(k)] = v
            }
        }
    }

    /** 批量移除屏蔽条目（单次快照更新 + 合并落盘）。 */
    fun removeShieldKeys(keys: Collection<String>) {
        if (keys.isEmpty()) return
        shieldCache.mutate { prefs ->
            for (k in keys) {
                prefs.remove(stringPreferencesKey(k))
            }
        }
    }

    /** 原子替换全部屏蔽条目（先清后写，单次落盘）。 */
    fun replaceAllShield(values: Map<String, String>) {
        shieldCache.mutate { prefs ->
            prefs.clear()
            for ((k, v) in values) {
                prefs[stringPreferencesKey(k)] = v
            }
        }
    }

    /* ---------- DanmuShieldPreset box（字符串键值，镜像 Dart shieldPresetBox） ---------- */

    fun getShieldPreset(key: String, default: String = ""): String =
        shieldPresetCache.snapshot()[stringPreferencesKey(key)] ?: default

    fun setShieldPreset(key: String, value: String) {
        shieldPresetCache.mutate { it[stringPreferencesKey(key)] = value }
    }

    fun removeShieldPreset(key: String) {
        shieldPresetCache.mutate { it.remove(stringPreferencesKey(key)) }
    }

    /** 判断 settings box 是否已存在该 key（对应 Dart settingsBox.containsKey）。 */
    fun containsKey(key: String): Boolean {
        val prefs = settingsCache.snapshot()
        return prefs.contains(intPreferencesKey(key)) ||
            prefs.contains(longPreferencesKey(key)) ||
            prefs.contains(booleanPreferencesKey(key)) ||
            prefs.contains(floatPreferencesKey(key)) ||
            prefs.contains(stringPreferencesKey(key))
    }

    /** 返回 DanmuShield box 全部键值（对应 Dart shieldBox.toMap()）。 */
    fun getAllShield(): Map<String, String> {
        val prefs = shieldCache.snapshot()
        return prefs.asMap().entries.associate { (key, value) -> key.name to value.toString() }
    }

    /** 清空 DanmuShield box（对应 Dart shieldBox.clear()）。 */
    fun clearShield() {
        shieldCache.mutate { it.clear() }
    }

    /** 返回 DanmuShieldPreset box 全部键值（对应 Dart shieldPresetBox.toMap()）。 */
    fun getAllShieldPreset(): Map<String, String> {
        val prefs = shieldPresetCache.snapshot()
        return prefs.asMap().entries.associate { (key, value) -> key.name to value.toString() }
    }

    /** 清空 DanmuShieldPreset box（对应 Dart shieldPresetBox.clear()）。 */
    fun clearShieldPreset() {
        shieldPresetCache.mutate { it.clear() }
    }

    /** 清空全部设置（对应 Dart settingsBox.clear()）。 */
    fun clearAllSettings() {
        settingsCache.mutate { it.clear() }
    }

    /** 返回 settings box 全部键值（对应 Dart settingsBox.toMap()）。 */
    fun getAllSettings(): Map<String, String> {
        val prefs = settingsCache.snapshot()
        return prefs.asMap().entries.associate { (key, value) -> key.name to value.toString() }
    }

    /** 类型化读取全部 settings（保留 Int/Long/Boolean/Float/String 原生类型；导出配置包用）。 */
    fun getAllSettingsTyped(): Map<String, Any> {
        val prefs = settingsCache.snapshot()
        return prefs.asMap().entries.associate { (key, value) -> key.name to value }
    }

    /**
     * 批量写入 settings（对应 Dart settingsBox.putAll）。
     * ⚠ 必须按 value 实际类型路由到对应类型键（同 [setValue]），并先清掉同名其它类型键——
     * [getValue] 按默认值类型路由读取，写错类型键 = 值永远读不到。
     */
    fun putAllSettings(values: Map<String, Any>) {
        if (values.isEmpty()) return
        settingsCache.mutate { prefs ->
            for ((key, value) in values) {
                removeSettingKeys(prefs, key)
                when (value) {
                    is Int -> prefs[intPreferencesKey(key)] = value
                    is Long -> prefs[longPreferencesKey(key)] = value
                    is Boolean -> prefs[booleanPreferencesKey(key)] = value
                    is Float -> prefs[floatPreferencesKey(key)] = value
                    is String -> prefs[stringPreferencesKey(key)] = value
                    else -> Unit
                }
            }
        }
    }

    /** 按 key 删除 settings（对应 Dart settingsBox.deleteAll）——删全部 5 类类型键。 */
    fun deleteAllSettings(keys: List<String>) {
        if (keys.isEmpty()) return
        settingsCache.mutate { prefs ->
            for (key in keys) {
                removeSettingKeys(prefs, key)
            }
        }
    }

    /** 清掉同名 key 的全部类型键（只会有一种存在，全删以防残留遮蔽）。 */
    private fun removeSettingKeys(prefs: MutablePreferences, key: String) {
        prefs.remove(intPreferencesKey(key))
        prefs.remove(longPreferencesKey(key))
        prefs.remove(booleanPreferencesKey(key))
        prefs.remove(floatPreferencesKey(key))
        prefs.remove(stringPreferencesKey(key))
    }

    /** 写入单个屏蔽预设（对应 Dart shieldPresetBox.put）。 */
    fun putShieldPreset(name: String, value: String) {
        shieldPresetCache.mutate { it[stringPreferencesKey(name)] = value }
    }
}