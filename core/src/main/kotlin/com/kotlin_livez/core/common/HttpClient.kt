package com.kotlin_livez.core.common

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/**
 * HTTP 客户端（OkHttp 封装）。
 * 对应 Dart `HttpClient`（lib/src/common/http_client.dart）——单例，getText/getBytes/getJson/
 * postJson/head 语义一一对应。JSON 以 `JsonElement` 返回（对应 Dart 的 dynamic JSON），
 * 站点可用 `jsonObject[...]` 导航。
 */
object HttpClient {

    val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .addInterceptor(HttpLogInterceptor())
            .build()
    }

    private fun buildUrl(url: String, query: Map<String, Any?>?): okhttp3.HttpUrl {
        val builder = url.toHttpUrl().newBuilder()
        query?.forEach { (k, v) ->
            if (v != null) builder.addQueryParameter(k, v.toString())
        }
        return builder.build()
    }

    private fun buildRequest(
        url: String,
        query: Map<String, Any?>?,
        header: Map<String, Any?>?,
    ): Request.Builder {
        val rb = Request.Builder().url(buildUrl(url, query))
        header?.forEach { (k, v) -> if (v != null) rb.header(k, v.toString()) }
        return rb
    }

    private fun throwIfBad(response: Response) {
        if (response.isSuccessful) return
        throw CoreError(response.message, statusCode = response.code)
    }

    /**
     * 协程可取消的 OkHttp 请求执行：协程取消时立即 `call.cancel()` 中断底层 socket，
     * 且在回调竞态时保证关闭 `Response`，防止连接泄漏与切房/刷新残留请求。
     */
    private suspend fun <T> executeCancellable(
        request: Request,
        handle: (Response) -> T,
    ): T = withContext(Dispatchers.IO) {
        val call = client.newCall(request)
        val response = suspendCancellableCoroutine<Response> { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (cont.isActive) {
                            cont.resume(response) { _, _, _ -> response.close() }
                        } else {
                            response.close()
                        }
                    }
                },
            )
        }
        response.use(handle)
    }

    /** Get 请求，返回文本串。 */
    suspend fun getText(
        url: String,
        query: Map<String, Any?>? = null,
        header: Map<String, Any?>? = null,
    ): String {
        return try {
            val req = buildRequest(url, query, header).get().build()
            executeCancellable(req) { res ->
                throwIfBad(res)
                res.body?.string() ?: ""
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: CoreError) {
            throw e
        } catch (e: Exception) {
            throw CoreError("发送GET请求失败")
        }
    }

    /** Get 请求，返回原始二进制（用于 protobuf / 压缩包等）。 */
    suspend fun getBytes(
        url: String,
        query: Map<String, Any?>? = null,
        header: Map<String, Any?>? = null,
    ): ByteArray {
        return try {
            val req = buildRequest(url, query, header).get().build()
            executeCancellable(req) { res ->
                throwIfBad(res)
                res.body?.bytes() ?: ByteArray(0)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: CoreError) {
            throw e
        } catch (e: Exception) {
            throw CoreError("发送GET二进制请求失败")
        }
    }

    /** Get 请求，返回 JSON。 */
    suspend fun getJson(
        url: String,
        query: Map<String, Any?>? = null,
        header: Map<String, Any?>? = null,
    ): JsonElement? {
        return try {
            val req = buildRequest(url, query, header).get().build()
            executeCancellable(req) { res ->
                throwIfBad(res)
                val text = res.body?.string() ?: return@executeCancellable null
                parseJson(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: CoreError) {
            throw e
        } catch (e: Exception) {
            throw CoreError("发送GET请求失败")
        }
    }

    /** Post 请求，返回 JSON。 */
    suspend fun postJson(
        url: String,
        query: Map<String, Any?>? = null,
        data: Any? = null,
        header: Map<String, Any?>? = null,
        formUrlEncoded: Boolean = false,
    ): JsonElement? {
        return try {
            val body: RequestBody? = when {
                data == null -> null
                formUrlEncoded -> when (data) {
                    is Map<*, *> -> FormBody.Builder().apply {
                        data.forEach { (k, v) ->
                            if (k != null) add(k.toString(), v?.toString().orEmpty())
                        }
                    }.build()
                    else -> data.toString().toRequestBody("application/x-www-form-urlencoded".toMediaType())
                }
                else -> data.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            }
            val reqBuilder = buildRequest(url, query, header)
            if (body != null) reqBuilder.post(body) else reqBuilder.post(ByteArray(0).toRequestBody())
            val req = reqBuilder.build()
            executeCancellable(req) { res ->
                throwIfBad(res)
                val text = res.body?.string() ?: return@executeCancellable null
                parseJson(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: CoreError) {
            throw e
        } catch (e: Exception) {
            throw CoreError("发送POST请求失败")
        }
    }

    /** Head 请求，返回 Response（即使非 2xx 也返回，对应 Dart head 的行为）。 */
    suspend fun head(
        url: String,
        query: Map<String, Any?>? = null,
        header: Map<String, Any?>? = null,
    ): Response? {
        return try {
            val req = buildRequest(url, query, header).head().build()
            executeCancellable(req) { it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw CoreError("发送HEAD请求失败")
        }
    }

    private fun parseJson(text: String): JsonElement? =
        try {
            json.parseToJsonElement(text)
        } catch (_: Exception) {
            null
        }
}

/** 请求日志拦截器，镜像 Dart `CustomInterceptor` 的脱敏输出。 */
class HttpLogInterceptor : okhttp3.Interceptor {
    override fun intercept(chain: okhttp3.Interceptor.Chain): Response {
        val request = chain.request()
        val start = System.currentTimeMillis()
        if (CoreLog.requestLogType == RequestLogType.all) {
            CoreLog.i(
                "[HTTP Request] [${request.method}]\nRequest URL：${HttpLogSanitizer.redactUri(request.url.toString())}" +
                    "\nRequest Headers：${HttpLogSanitizer.redact(request.headers.toMultimap())}"
            )
        } else if (CoreLog.requestLogType == RequestLogType.short) {
            CoreLog.i("[HTTP Request] [${request.method}] ${HttpLogSanitizer.redactUri(request.url.toString())}")
        }
        val response = chain.proceed(request)
        val time = System.currentTimeMillis() - start
        if (CoreLog.requestLogType == RequestLogType.all) {
            CoreLog.i(
                "[HTTP Response] [time:${time}ms] [${response.code}] ${HttpLogSanitizer.redactUri(request.url.toString())}"
            )
        } else if (CoreLog.requestLogType == RequestLogType.short) {
            CoreLog.i("[HTTP Response] [time:${time}ms] [${response.code}] ${HttpLogSanitizer.redactUri(request.url.toString())}")
        }
        return response
    }
}
