package com.kotlin_livez.app.modules.sync.local_sync

import com.kotlin_livez.app.models.SyncClientInfoModel
import com.kotlin_livez.app.requests.HttpClient
import com.kotlin_livez.app.services.SyncClient
import com.kotlin_livez.app.services.SyncService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * 局域网同步请求客户端 —— 对应 Dart `SyncClientRequest`
 * （lib/requests/sync_client_request.dart, 180 行）。
 * 基于 OkHttp 手写 HTTP 客户端（Dart 端为 HttpClient.instance 封装）。
 */
class SyncClientRequest {

    private val httpClient: OkHttpClient = HttpClient.INSTANCE.okHttpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    private fun baseUrl(client: SyncClient) = "http://${client.address}:${client.port}"

    private fun Request.Builder.withSyncToken(client: SyncClient): Request.Builder = apply {
        if (client.token.isNotBlank()) {
            header(SyncService.HEADER_SYNC_TOKEN, client.token.trim())
        }
    }

    /** GET /info（携带 X-Sync-Token 配对码校验身份）。 */
    suspend fun getClientInfo(client: SyncClient): SyncClientInfoModel = withContext(Dispatchers.IO) {
        val url = "${baseUrl(client)}/info" +
            "?fromId=${SyncService.deviceId}" +
            "&fromName=${java.net.URLEncoder.encode(SyncService.getDeviceName(), "UTF-8")}" +
            "&fromType=android"
        com.kotlin_livez.app.app.Log.d("HTTP 连接 → $url")
        val request = Request.Builder().url(url).withSyncToken(client).get().build()
        httpClient.newCall(request).execute().use { resp ->
            val body = readBoundedBody(resp)
            if (resp.code == 401) {
                throw IllegalStateException("配对码错误或已失效，请核对对方设备上的配对码")
            }
            if (!resp.isSuccessful) {
                com.kotlin_livez.app.app.Log.e("HTTP 连接失败 ← $url HTTP ${resp.code}")
                throw IllegalStateException("连接失败（HTTP ${resp.code}）")
            }
            if (body.isEmpty()) throw IllegalStateException("空响应")
            com.kotlin_livez.app.app.Log.d("HTTP 连接成功 ← $body")
            SyncClientInfoModel.fromJson(json.parseToJsonElement(body))
        }
    }

    /** POST /sync/follow（对应 Dart syncFollow）。 */
    suspend fun syncFollow(
        client: SyncClient,
        body: String,
        overlay: Boolean = false,
        extraQueryParameters: Map<String, String> = emptyMap(),
    ): Boolean = postJson(
        client, "follow", body,
        queryParameters = mapOf("overlay" to if (overlay) "1" else "0") + extraQueryParameters,
    )

    /** POST /sync/tag（对应 Dart syncTag）。 */
    suspend fun syncTag(
        client: SyncClient,
        body: String,
        overlay: Boolean = false,
        extraQueryParameters: Map<String, String> = emptyMap(),
    ): Boolean = postJson(
        client, "tag", body,
        queryParameters = mapOf("overlay" to if (overlay) "1" else "0") + extraQueryParameters,
    )

    /** POST /sync/history（对应 Dart syncHistory）。 */
    suspend fun syncHistory(
        client: SyncClient,
        body: String,
        overlay: Boolean = false,
        extraQueryParameters: Map<String, String> = emptyMap(),
    ): Boolean = postJson(
        client, "history", body,
        queryParameters = mapOf("overlay" to if (overlay) "1" else "0") + extraQueryParameters,
    )

    /** POST /sync/blocked_word（对应 Dart syncBlockedWord）。 */
    suspend fun syncBlockedWord(
        client: SyncClient,
        body: String,
        overlay: Boolean = false,
        extraQueryParameters: Map<String, String> = emptyMap(),
    ): Boolean = postJson(
        client, "blocked_word", body,
        queryParameters = mapOf("overlay" to if (overlay) "1" else "0") + extraQueryParameters,
    )

    /** POST /sync/profile（对应 Dart syncProfile）。 */
    suspend fun syncProfile(
        client: SyncClient,
        body: String,
        overlay: Boolean = false,
    ): Boolean = postJson(
        client, "profile", body,
        queryParameters = mapOf("overlay" to if (overlay) "1" else "0"),
    )

    /** POST /sync/settings（task 10-25-lan-sync-batch-ui，Livez 私有）：仅设置 payload。 */
    suspend fun syncSettings(
        client: SyncClient,
        body: String,
        overlay: Boolean = false,
    ): Boolean = postJson(
        client, "settings", body,
        queryParameters = mapOf("overlay" to if (overlay) "1" else "0"),
    )

    /** POST /sync/account/bilibili（对应 Dart syncBiliAccount）。 */
    suspend fun syncBiliAccount(client: SyncClient, cookie: String): Boolean =
        postJson(client, "account/bilibili", buildJsonObject { put("cookie", cookie) }.toString())

    /** POST /sync/account/douyin（对应 Dart syncDouyinAccount）。 */
    suspend fun syncDouyinAccount(client: SyncClient, cookie: String): Boolean =
        postJson(client, "account/douyin", buildJsonObject { put("cookie", cookie) }.toString())

    /**
     * POST /sync/account/douyu（对应 Dart syncDouyuAccount）。
     * 续期凭据（ltp0/dyDid）为可选字段，仅在非空时携带；旧接收端只读 cookie 字段，协议向后兼容。
     */
    suspend fun syncDouyuAccount(
        client: SyncClient,
        cookie: String,
        ltp0: String = "",
        dyDid: String = "",
    ): Boolean = postJson(
        client, "account/douyu",
        buildJsonObject {
            put("cookie", cookie)
            if (ltp0.isNotEmpty()) put("ltp0", ltp0)
            if (dyDid.isNotEmpty()) put("dyDid", dyDid)
        }.toString(),
    )

    /** GET /bye：退出设备页时显式断开（fire-and-forget，失败忽略；对端移除连接提示卡）。 */
    suspend fun bye(client: SyncClient): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${baseUrl(client)}/bye"
            com.kotlin_livez.app.app.Log.d("HTTP 断开 → $url")
            val request = Request.Builder().url(url).withSyncToken(client).get().build()
            httpClient.newCall(request).execute().use { resp ->
                com.kotlin_livez.app.app.Log.d("HTTP 断开 ← HTTP ${resp.code}")
            }
        }
        true
    }

    /**
     * GET /sync/{path} 拉取（task 10-25-lan-sync-batch-ui）：返回与推送 body 同构的原始
     * payload。账号端点响应含 Cookie，日志不打印 body。
     */
    suspend fun pullData(client: SyncClient, path: String): String = withContext(Dispatchers.IO) {
        val url = "${baseUrl(client)}/sync/$path"
        com.kotlin_livez.app.app.Log.d("HTTP 拉取 → $url")
        val request = Request.Builder().url(url).withSyncToken(client).get().build()
        httpClient.newCall(request).execute().use { resp ->
            val body = readBoundedBody(resp)
            if (resp.code == 401) {
                throw IllegalStateException("配对码错误或已失效，请重新连接")
            }
            if (!resp.isSuccessful) {
                com.kotlin_livez.app.app.Log.e("HTTP 拉取失败 ← $url HTTP ${resp.code}")
                throw IllegalStateException(
                    if (resp.code == 404 || resp.code == 405) "对端不支持拉取数据" else "拉取失败（${resp.code}）",
                )
            }
            // 旧版 Livez 导出端点未实现时返回 HTTP 200 + {status:false}
            val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            val statusFalse = parsed?.get("status")
                ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content == "false" } == true
            if (statusFalse) {
                com.kotlin_livez.app.app.Log.e("HTTP 拉取被拒 ← $url body=$body")
                throw IllegalStateException("对端不支持拉取数据")
            }
            com.kotlin_livez.app.app.Log.d("HTTP 拉取成功 ← $url bytes=${body.length}")
            body
        }
    }

    private suspend fun postJson(
        client: SyncClient,
        path: String,
        data: String,
        queryParameters: Map<String, String> = emptyMap(),
    ): Boolean = withContext(Dispatchers.IO) {
        val query = if (queryParameters.isEmpty()) "" else "?" + queryParameters.entries.joinToString("&") { (k, v) ->
            "$k=${java.net.URLEncoder.encode(v, "UTF-8")}"
        }
        val url = "${baseUrl(client)}/sync/$path$query"
        // 诊断日志：发送侧每次推送的完整 URL（body 不打印——账号端点含 Cookie 凭据）
        com.kotlin_livez.app.app.Log.d("HTTP 推送 → $url")
        val body = data.toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(url).withSyncToken(client).post(body).build()
        httpClient.newCall(request).execute().use { resp ->
            val respBody = readBoundedBody(resp)
            if (resp.code == 401) {
                throw IllegalStateException("配对码错误或已失效，请重新连接")
            }
            val parsed = runCatching { json.parseToJsonElement(respBody).jsonObject }.getOrNull()
            val status = parsed?.get("status")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content == "true" } ?: resp.isSuccessful
            com.kotlin_livez.app.app.Log.d(
                "HTTP 推送 ← $url HTTP ${resp.code} status=$status${if (!status) " body=$respBody" else ""}",
            )
            if (!status) {
                val message = parsed?.get("message")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } ?: "同步失败（${resp.code}）"
                throw IllegalStateException(message)
            }
            true
        }
    }

    private fun readBoundedBody(resp: okhttp3.Response, maxBytes: Long = SyncService.MAX_SYNC_BODY_BYTES): String {
        val body = resp.body ?: return ""
        val declared = body.contentLength()
        if (declared > maxBytes) {
            throw IllegalStateException("对端响应体积超过 16 MB 上限")
        }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0L
        body.byteStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) {
                    throw IllegalStateException("对端响应体积超过 16 MB 上限")
                }
                out.write(buf, 0, n)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }
}

/** OkHttp 响应 JSON（对端均按 {"status": bool, "message": ...} 返回）。 */
@Suppress("unused")
private fun JsonObject.statusOk(): Boolean =
    (this["status"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"