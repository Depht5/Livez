package com.kotlin_livez.core.danmaku

import com.kotlin_livez.core.common.CoreLog
import com.kotlin_livez.core.common.at
import com.kotlin_livez.core.common.bool
import com.kotlin_livez.core.common.intv
import com.kotlin_livez.core.common.str
import com.kotlin_livez.core.common.WebSocketUtil
import com.kotlin_livez.core.model.LiveMessage
import com.kotlin_livez.core.model.LiveMessageColor
import com.kotlin_livez.core.model.LiveMessageSpan
import com.kotlin_livez.core.model.LiveMessageType
import com.kotlin_livez.core.model.LiveSuperChatMessage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.brotli.dec.BrotliInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.Inflater

/**
 * B站弹幕连接参数。
 * 对应 Dart `BiliBiliDanmakuArgs`（lib/src/danmaku/bilibili_danmaku.dart）。
 */
data class BiliBiliDanmakuArgs(
    val roomId: Int,
    val token: String,
    val serverHost: String,
    val buvid: String,
    val uid: Long,
    val cookie: String,
)

/**
 * B站弹幕实现。
 * 对应 Dart `BiliBiliDanmaku`：二进制帧协议、操作码、zlib（protover=2）/brotli（protover=3）解压、
 * 心跳、进房、弹幕/SC/在线人数解析、表情 span 提取。
 */
class BiliBiliDanmaku : LiveDanmaku() {

    override var heartbeatTime: Int = 60 * 1000

    private var webSocketUtil: WebSocketUtil? = null
    private lateinit var args: BiliBiliDanmakuArgs

    internal companion object {
        /** 解压后多条 JSON 之间的控制字符分隔符；每包复用，避免高频重新编译正则。 */
        val SPLIT_REGEX = Regex("[\\u0000-\\u001f]+")

        /** 单帧弹幕解压体积上限（4 MiB，对齐 HuyaDanmaku，防畸形压缩包 OOM）。 */
        const val MAX_DECOMPRESSED_BYTES = 4 * 1024 * 1024

        /** 安全 zlib 解压：带上限限制、截断流防死循环、`finally` 释放原生 Inflater 内存。 */
        internal fun zlibDecode(body: ByteArray, maxBytes: Int = MAX_DECOMPRESSED_BYTES): ByteArray {
            val inflater = Inflater()
            try {
                inflater.setInput(body)
                val output = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (!inflater.finished()) {
                    val count = inflater.inflate(buf)
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        total += count
                        if (total > maxBytes) {
                            throw IllegalStateException("B站弹幕 zlib 解压体积超限（>$maxBytes）")
                        }
                        output.write(buf, 0, count)
                    }
                }
                return output.toByteArray()
            } finally {
                inflater.end()
            }
        }

        /** 安全 brotli 解压：流式分块读取并校验解压上限（防 OOM）。 */
        internal fun brotliDecode(body: ByteArray, maxBytes: Int = MAX_DECOMPRESSED_BYTES): ByteArray =
            BrotliInputStream(ByteArrayInputStream(body)).use { stream ->
                val output = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        throw IllegalStateException("B站弹幕 brotli 解压体积超限（>$maxBytes）")
                    }
                    output.write(buf, 0, read)
                }
                output.toByteArray()
            }
    }

    override suspend fun start(arg: Any?) {
        args = arg as? BiliBiliDanmakuArgs ?: return
        if (args.token.isEmpty()) {
            CoreLog.w("B站弹幕信息缺失，跳过弹幕连接：roomId=${args.roomId}")
            onClose?.invoke("弹幕信息缺失，已跳过弹幕连接")
            return
        }
        webSocketUtil?.close()
        webSocketUtil = WebSocketUtil(
            url = "wss://${args.serverHost}/sub",
            heartBeatTime = heartbeatTime.toLong(),
            headers = if (args.cookie.isEmpty()) null else mapOf("cookie" to args.cookie),
            onByteMessage = { decodeMessage(it) },
            onReady = {
                onReady?.invoke()
                joinRoom(args)
            },
            onHeartBeat = { heartbeat() },
            onReconnect = { onClose?.invoke("与服务器断开连接，正在尝试重连") },
            onClose = { onClose?.invoke("服务器连接失败$it") },
        )
        webSocketUtil?.connect()
    }

    private fun joinRoom(args: BiliBiliDanmakuArgs) {
        val joinData = encodeData(
            buildJsonObject {
                put("uid", args.uid)
                put("roomid", args.roomId)
                put("protover", 3)
                put("buvid", args.buvid)
                put("platform", "web")
                put("type", 2)
                put("key", args.token)
            }.toString(),
            action = 7,
        )
        webSocketUtil?.sendBytes(joinData)
    }

    override fun heartbeat() {
        webSocketUtil?.sendBytes(encodeData("", action = 2))
    }

    override fun stop() {
        onMessage = null
        onClose = null
        onReady = null
        webSocketUtil?.close()
        webSocketUtil = null
    }

    /** 编码一帧：16 字节包头 + 载荷（对应 Dart encodeData）。 */
    private fun encodeData(msg: String, action: Int): ByteArray {
        val data = msg.toByteArray(Charsets.UTF_8)
        val length = data.size + 16
        val buffer = ByteArray(length)
        writeInt(buffer, 0, length, 4)      // 数据包长度
        writeInt(buffer, 4, 16, 2)          // 数据包头部长度，固定 16
        writeInt(buffer, 6, 0, 2)           // 协议版本，0=JSON
        writeInt(buffer, 8, action, 4)      // 操作类型
        writeInt(buffer, 12, 1, 4)          // 头部固定 1
        System.arraycopy(data, 0, buffer, 16, data.size)
        return buffer
    }

    private fun writeInt(buffer: ByteArray, start: Int, value: Int, len: Int) {
        for (i in 0 until len) {
            buffer[start + len - 1 - i] = ((value shr (8 * i)) and 0xFF).toByte()
        }
    }

    private fun decodeMessage(bytes: ByteArray) {
        if (bytes.size < 16) return
        try {
            // 协议版本：0=JSON，1=人气值(Int32)，2=zlib 压缩 Buffer，3=brotli 压缩
            val protocolVersion = readInt(bytes, 6, 2)
            // 操作类型：3=心跳回应(人气值)，5=通知(弹幕/广播)，8=进房回应
            val operation = readInt(bytes, 8, 4)
            var body = bytes.copyOfRange(16, bytes.size)
            if (operation == 3) {
                if (body.size < 4) return
                val online = readInt(body, 0, 4)
                onMessage?.invoke(
                    LiveMessage(
                        type = LiveMessageType.online,
                        data = online,
                        color = LiveMessageColor.white,
                        message = "",
                        userName = "",
                    )
                )
            } else if (operation == 5) {
                body = when (protocolVersion) {
                    2 -> zlibDecode(body)
                    3 -> brotliDecode(body)
                    else -> body
                }
                val text = String(body, Charsets.UTF_8)
                val group = text.split(SPLIT_REGEX)
                for (item in group) {
                    if (item.length > 2 && item.startsWith("{")) {
                        parseMessage(item)
                    }
                }
            }
        } catch (e: Exception) {
            CoreLog.error(e)
        }
    }

    private fun parseMessage(jsonMessage: String) {
        // 一次弹幕包解压后常有几十条 JSON（在线人数/榜单/进场等），只有这两种需要展示。
        // 先做轻量 contains 过滤，跳过绝大多数 Json.parseToJsonElement 树构建。
        if (!jsonMessage.contains("DANMU_MSG") && !jsonMessage.contains("SUPER_CHAT_MESSAGE")) return
        try {
            val obj = Json.parseToJsonElement(jsonMessage).jsonObject
            val cmd = obj["cmd"].str().toString()
            if (cmd.contains("DANMU_MSG")) {
                val info = obj["info"]
                if (info != null && info !is kotlinx.serialization.json.JsonNull) {
                    val arr = info.jsonArray
                    val message = arr.getOrNull(1).str().orEmpty()
                    val color = arr.getOrNull(0)?.jsonArray?.getOrNull(3).intv() ?: 0
                    val userArr = arr.getOrNull(2)
                    if (userArr != null && userArr is kotlinx.serialization.json.JsonArray && userArr.isNotEmpty()) {
                        val username = userArr.getOrNull(1).str().orEmpty()
                        val spans = extractSpans(arr, message)
                        val imageUrls = spans.filter { it.isImage }.map { it.imageUrl!!.trim() }.distinct()
                        val liveMsg = LiveMessage(
                            type = LiveMessageType.chat,
                            userName = username,
                            message = message,
                            color = if (color == 0) LiveMessageColor.white else LiveMessageColor.numberToColor(color),
                            imageUrls = if (imageUrls.isEmpty()) null else imageUrls,
                            spans = if (spans.isEmpty()) null else spans,
                        )
                        onMessage?.invoke(liveMsg)
                    }
                }
            } else if (cmd == "SUPER_CHAT_MESSAGE") {
                val data = obj["data"]?.jsonObject ?: return
                val userInfo = data["user_info"]?.jsonObject
                val sc = LiveSuperChatMessage(
                    backgroundBottomColor = data["background_bottom_color"].str().orEmpty(),
                    backgroundColor = data["background_color"].str().orEmpty(),
                    endTime = Instant.ofEpochSecond(data["end_time"].intv()?.toLong() ?: 0L),
                    face = "${userInfo?.get("face").str().orEmpty()}@200w.jpg",
                    message = data["message"].str().orEmpty(),
                    price = data["price"].intv() ?: 0,
                    startTime = Instant.ofEpochSecond(data["start_time"].intv()?.toLong() ?: 0L),
                    userName = userInfo?.get("uname").str().orEmpty(),
                )
                onMessage?.invoke(
                    LiveMessage(
                        type = LiveMessageType.superChat,
                        userName = "SUPER_CHAT_MESSAGE",
                        message = "SUPER_CHAT_MESSAGE",
                        color = LiveMessageColor.white,
                        data = sc,
                    )
                )
            }
        } catch (e: Exception) {
            CoreLog.error(e)
        }
    }

    private fun extractSpans(info: kotlinx.serialization.json.JsonArray, message: String): List<LiveMessageSpan> {
        val emojiMap = extractEmojiMap(info, message)
        if (emojiMap.isEmpty()) return emptyList()
        val spans = mutableListOf<LiveMessageSpan>()
        val keys = emojiMap.keys.sortedByDescending { it.length }
        var index = 0
        while (index < message.length) {
            var matchedKey: String? = null
            for (key in keys) {
                if (key.isEmpty()) continue
                if (message.startsWith(key, index)) {
                    matchedKey = key
                    break
                }
            }
            if (matchedKey == null) {
                val nextIndex = nextEmojiIndex(message, keys, index + 1)
                spans.add(LiveMessageSpan(text = message.substring(index, nextIndex)))
                index = nextIndex
                continue
            }
            val imageUrl = emojiMap[matchedKey]?.trim().orEmpty()
            if (imageUrl.isNotEmpty()) {
                spans.add(LiveMessageSpan(imageUrl = imageUrl))
            }
            index += matchedKey.length
        }
        return spans
    }

    private fun nextEmojiIndex(message: String, keys: List<String>, start: Int): Int {
        var next = message.length
        for (key in keys) {
            if (key.isEmpty()) continue
            val index = message.indexOf(key, start)
            if (index in 0 until next) next = index
        }
        return next
    }

    private fun extractEmojiMap(info: kotlinx.serialization.json.JsonArray, message: String): Map<String, String> {
        val emojiMap = LinkedHashMap<String, String>()

        fun addEmoji(key: String, url: String?) {
            val emojiKey = key.trim()
            val value = url?.trim().orEmpty()
            if (emojiKey.isEmpty() || value.isEmpty()) return
            emojiMap[emojiKey] = value
        }

        // info[0][13].url —— 整条消息是单个表情
        try {
            val i0 = info.getOrNull(0)?.jsonArray
            val key = message.trim()
            if (i0 != null && i0.size > 13 && key.startsWith("[") && key.endsWith("]")) {
                val url = i0.getOrNull(13)?.jsonObject?.get("url").str()
                addEmoji(key, url)
            }
        } catch (_: Exception) {
        }

        // info[0][15].extra.emots —— 多表情
        try {
            val i0 = info.getOrNull(0)?.jsonArray
            if (i0 != null && i0.size > 15) {
                val extra = i0.getOrNull(15)?.jsonObject?.get("extra").str().orEmpty()
                // extra 是二次编码的 JSON 字符串，解析成本高。普通弹幕既不含 '[' 也无 emots，
                // 两者都不满足时直接跳过，避免为每条纯文本弹幕构建一棵 JSON 树。
                if (extra.isNotEmpty() && message.contains('[') && extra.contains("\"emots\"")) {
                    val extraObj = Json.parseToJsonElement(extra).jsonObject
                    val emots = extraObj["emots"]?.jsonObject
                    if (emots != null) {
                        for ((k, v) in emots) {
                            if (k.isNotEmpty() && !message.contains(k)) continue
                            val url = v.jsonObject["url"].str()
                            addEmoji(k, url)
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        return emojiMap
    }

    private fun readInt(buffer: ByteArray, start: Int, len: Int): Int {
        var result = 0
        for (i in 0 until len) {
            result = (result shl 8) or (buffer[start + i].toInt() and 0xFF)
        }
        return result
    }
}
