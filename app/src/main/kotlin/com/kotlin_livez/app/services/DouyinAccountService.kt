package com.kotlin_livez.app.services

import com.kotlin_livez.app.app.Constant
import com.kotlin_livez.app.app.Sites
import com.kotlin_livez.core.site.DouyinSite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 抖音账号服务 —— 对应 Dart `DouyinAccountService`
 * （lib/services/douyin_account_service.dart）。
 */
class DouyinAccountService(
    private val localStorage: LocalStorageService,
) {
    @Volatile
    var cookie: String = ""
        private set

    private val _hasCookie = MutableStateFlow(false)
    val hasCookie: StateFlow<Boolean> = _hasCookie

    /** 对应 Dart onInit。 */
    fun init() {
        cookie = localStorage.getValue(LocalStorageService.kDouyinCookie, "")
        _hasCookie.value = cookie.isNotEmpty()
        setSite()
    }

    fun setSite() {
        // 站点实例唯一源 = app 层 Sites（对齐 Dart `Sites.allSites[...].liveSite`）：
        // 播放/搜索路径读的正是这一份实例，写别处会导致 Cookie 静默不生效。
        val site = Sites.allSites[Constant.kDouyin]?.liveSite as? DouyinSite ?: return
        site.cookie = cookie
    }

    fun setCookie(cookie: String) {
        this.cookie = cookie
        // LocalStorageService 内部按单写通道顺序异步落盘，避免并发写入竞态
        localStorage.setValue(LocalStorageService.kDouyinCookie, cookie)
        _hasCookie.value = cookie.isNotEmpty()
        setSite()
    }

    fun clearCookie() {
        cookie = ""
        localStorage.setValue(LocalStorageService.kDouyinCookie, "")
        _hasCookie.value = false
        setSite()
    }
}