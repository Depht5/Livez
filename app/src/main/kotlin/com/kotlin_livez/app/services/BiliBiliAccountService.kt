package com.kotlin_livez.app.services

import com.kotlin_livez.app.app.Constant
import com.kotlin_livez.app.app.Sites
import com.kotlin_livez.app.models.account.BiliBiliUserInfoModel
import com.kotlin_livez.core.common.CoreLog
import com.kotlin_livez.core.common.HttpClient
import com.kotlin_livez.core.common.str
import com.kotlin_livez.core.site.BiliBiliSite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonPrimitive

/**
 * B 站账号服务 —— 对应 Dart `BiliBiliAccountService`
 * （lib/services/bilibili_account_service.dart）。
 * 状态以 StateFlow 镜像 Dart 的 .obs；登录失效提示文案冻结保留。
 */
class BiliBiliAccountService(
    private val localStorage: LocalStorageService,
) {
    private val _logined = MutableStateFlow(false)
    val logined: StateFlow<Boolean> = _logined

    private val _name = MutableStateFlow("未登录")
    val name: StateFlow<String> = _name

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var cookie: String = ""
        private set

    @Volatile
    var uid: Long = 0L
        private set

    /** 启动时从本地读取 Cookie 并加载用户信息（对应 Dart onInit）。 */
    fun init() {
        cookie = localStorage.getValue(LocalStorageService.kBilibiliCookie, "")
        _logined.value = cookie.isNotEmpty()
        // 先将本地 Cookie 注入站点实例，避免启动离线/超时时站点侧缺失 Cookie
        setSite()
        ioScope.launch { loadUserInfo() }
    }

    suspend fun loadUserInfo() {
        val currentCookie = cookie
        if (currentCookie.isEmpty()) return
        try {
            val result = HttpClient.getJson(
                "https://api.bilibili.com/x/member/web/account",
                header = mapOf("Cookie" to currentCookie),
            )
            // 请求返回前 Cookie 若已被并发替换或退出登录，丢弃陈旧结果
            if (cookie != currentCookie) return
            val codeNode = (result as? kotlinx.serialization.json.JsonObject)?.get("code")
            if (codeNode?.jsonPrimitive?.content == "0") {
                val info = BiliBiliUserInfoModel.fromJson(
                    (result as? kotlinx.serialization.json.JsonObject)?.get("data")
                )
                _name.value = info.uname ?: "未登录"
                uid = info.mid ?: 0L
                setSite()
            } else {
                CoreLog.w("[BiliBiliAccount] 哔哩哔哩登录已失效，请重新登录")
                logout()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CoreLog.w("[BiliBiliAccount] 获取哔哩哔哩用户信息失败，可前往账号管理重试：$e")
        }
    }

    fun setSite() {
        val site = findBiliSite() ?: return
        site.userId = uid
        site.cookie = cookie
    }

    fun setCookie(cookie: String) {
        this.cookie = cookie
        if (cookie.isEmpty()) {
            uid = 0L
            _name.value = "未登录"
        }
        // LocalStorageService 内部按单写通道顺序异步落盘，避免并发 ioScope.launch 竞态覆写
        localStorage.setValue(LocalStorageService.kBilibiliCookie, cookie)
        _logined.value = cookie.isNotEmpty()
        // 同步/备份恢复或手动粘贴后立即刷新站点实例，不再等待 loadUserInfo 成功
        setSite()
    }

    fun logout() {
        cookie = ""
        uid = 0L
        _name.value = "未登录"
        setSite()
        localStorage.setValue(LocalStorageService.kBilibiliCookie, "")
        _logined.value = false
    }

    private fun findBiliSite(): BiliBiliSite? =
        Sites.allSites[Constant.kBiliBili]?.liveSite as? BiliBiliSite
}