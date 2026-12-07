package com.kotlin_livez.core.common

import com.kotlin_livez.core.danmaku.BiliBiliDanmaku
import com.kotlin_livez.core.danmaku.DouyinDanmaku
import com.kotlin_livez.core.danmaku.DouyuDanmaku
import com.kotlin_livez.core.danmaku.proto.ChatMessage
import com.kotlin_livez.core.danmaku.proto.TextPieceImage
import com.kotlin_livez.core.model.tars.TarsDecodeException
import com.kotlin_livez.core.model.tars.TarsStructType
import com.kotlin_livez.core.scripts.DouyuSign
import com.kotlin_livez.core.site.BiliBiliSite
import com.kotlin_livez.core.site.DouyinSite
import com.kotlin_livez.core.site.DouyuSite
import com.kotlin_livez.core.site.HuyaSite
import kotlinx.coroutines.runBlocking
import org.mozilla.javascript.Context
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater
import java.util.zip.GZIPOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Batch 1 Core 层安全、协议与站点解析回归单测。
 */
class Batch1CoreSecurityAndProtocolTest {

    /* ---------- S-01 + P-02：Rhino 沙箱、熔断与防注入 ---------- */

    @Test
    fun rhinoSandbox_blocksJavaClassAndPackagesAccess() {
        val cx = RhinoJsCompat.enterContext()
        try {
            val scope = RhinoJsCompat.createSandboxedScope(cx)
            val packagesType = Context.toString(
                cx.evaluateString(scope, "typeof Packages", "<t1>", 1, null),
            )
            val javaType = Context.toString(
                cx.evaluateString(scope, "typeof java", "<t2>", 1, null),
            )
            assertEquals("undefined", packagesType)
            assertEquals("undefined", javaType)
        } finally {
            Context.exit()
        }
    }

    @Test
    fun rhinoSandbox_abortsInfiniteLoopEvenInsideJsTryCatch() {
        val cx = RhinoJsCompat.enterContext(timeoutMs = 500L, maxInstructions = 50_000L)
        try {
            val scope = RhinoJsCompat.createSandboxedScope(cx)
            assertFailsWith<RhinoJsCompat.RhinoExecutionLimitException> {
                cx.evaluateString(
                    scope,
                    "try { while (true) {} } catch (e) { while (true) {} }",
                    "<loop>",
                    1,
                    null,
                )
            }
        } finally {
            Context.exit()
        }
    }

    @Test
    fun douyuSign_handlesMaliciousInfiniteLoopWithoutHanging() {
        val evilJs = "function ub98484234(r, d, t) { while (true) {} }"
        val result = DouyuSign.getSign(evilJs, "12345", "abcdef")
        assertEquals("", result)
    }

    @Test
    fun douyuSign_preventsJsInjectionViaArguments() {
        val script = "var pwned = false; function ub98484234(r, d, t) { return pwned ? 'INJECTED' : (r + '|' + d); }"
        val maliciousRid = "123'+(pwned=true)+'"
        val signed = DouyuSign.getSign(script, maliciousRid, "did'+(pwned=true)+'")
        assertEquals("$maliciousRid|did'+(pwned=true)+'", signed)
        assertFalse(signed.contains("INJECTED"))
    }

    @Test
    fun douyinSign_preventsJsInjectionViaUserAgent() = runBlocking {
        val uri = "https://live.douyin.com/webcast/room/web/enter/?aid=6383&live_id=1"
        val evilUa = "Mozilla/5.0'); throw new Error('INJECTED'); ('"
        val signed = DouyinSign.getAbogusUrlWithMsToken(uri, evilUa)
        assertTrue(signed.contains("a_bogus="), "特殊字符 UA 不应触发 JS 注入或语法错误: $signed")
    }

    /* ---------- B-01 + S-09：ProtoBuffers wireType 5 float / 溢出 / 递归深度 ---------- */

    @Test
    fun protoReader_readFloatMatchesWireType5AndTextPieceImage() {
        val out = ByteArrayOutputStream()
        // tag: field 2 (scalingRate), wireType 5 (32-bit fixed) -> (2 << 3) | 5 = 21
        out.write((2 shl 3) or 5)
        val floatBytes = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(1.75f).array()
        out.write(floatBytes)

        val piece = TextPieceImage.from(ProtoReader(out.toByteArray()))
        assertEquals(1.75f, piece.scalingRate)
    }

    @Test
    fun protoReader_rejectsIntOverflowLength() {
        val writer = ProtoWriter()
        writer.writeTag(1, 2)
        // 64 位长度 0x1_0000_0001L：低 32 位为 1，旧实现 .toInt() 会截断误放行
        writer.writeVarint(0x1_0000_0001L)
        writer.writeInt32(2, 0)
        val reader = ProtoReader(writer.toByteArray())
        reader.readTag()
        assertFailsWith<ProtoParseException> {
            reader.readBytes()
        }
    }

    @Test
    fun protoReader_guardsNestedGroupRecursionDepth() {
        // 连续 80 层 start-group (field 1, wireType 3)
        val nestedGroups = ByteArray(80) { ((1 shl 3) or 3).toByte() }
        val reader = ProtoReader(nestedGroups)
        val tag = reader.readTag()
        assertFailsWith<ProtoParseException> {
            reader.skipField(tag.wireType)
        }
    }

    @Test
    fun chatMessage_skipsUnusedSubMessagesWhileKeepingNickAndContent() {
        val fakeUser = ProtoWriter().apply { writeString(3, "测试观众") }.toByteArray()
        val fakeUnused = ProtoWriter().apply { writeString(1, "unused_heavy_payload") }.toByteArray()
        val payload = ProtoWriter().apply {
            writeBytes(1, fakeUnused) // common（跳过）
            writeBytes(2, fakeUser)   // user
            writeString(3, "弹幕内容") // content
            writeBytes(5, fakeUnused) // backgroundImage（跳过）
            writeBytes(7, fakeUnused) // backgroundImageV2（跳过）
            writeBytes(9, fakeUnused) // giftImage（跳过）
        }.toByteArray()

        val msg = ChatMessage.fromBytes(payload)
        assertEquals("测试观众", msg.nickName)
        assertEquals("弹幕内容", msg.content)
        assertNull(msg.common)
        assertNull(msg.backgroundImage)
        assertNull(msg.backgroundImageV2)
        assertNull(msg.giftImage)
    }

    /* ---------- S-05 + S-09 + B-06：弹幕解压防死循环/防炸弹、pushServer 白名单、斗鱼 STT/边界 ---------- */

    @Test
    fun bilibiliZlibDecode_handlesValidTruncatedAndOversized() {
        val raw = "hello bilibili danmaku ".repeat(20).toByteArray(Charsets.UTF_8)
        val compressed = deflate(raw)
        assertEquals(raw.decodeToString(), BiliBiliDanmaku.zlibDecode(compressed).decodeToString())

        // 截断流：必须安全结束而不死循环
        val truncated = compressed.copyOf(compressed.size / 2)
        val partial = BiliBiliDanmaku.zlibDecode(truncated)
        assertTrue(partial.size <= raw.size)

        // 超限解压：必须抛出异常防 OOM
        val large = deflate(ByteArray(4096) { 'A'.code.toByte() })
        assertFailsWith<IllegalStateException> {
            BiliBiliDanmaku.zlibDecode(large, maxBytes = 512)
        }
    }

    @Test
    fun douyinGzipDecode_rejectsOversizedPayload() {
        val raw = ByteArray(4096) { 'B'.code.toByte() }
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(raw) }
        val gz = baos.toByteArray()

        assertEquals(raw.size, DouyinDanmaku.gzipDecode(gz, maxBytes = 8192).size)
        assertFailsWith<IllegalStateException> {
            DouyinDanmaku.gzipDecode(gz, maxBytes = 512)
        }
    }

    @Test
    fun douyinPushServer_enforcesOfficialHostAllowlist() {
        val allowed = DouyinDanmaku.normalizePushServerUrl("webcast5-ws-web-hl.douyin.com")
        assertEquals("wss://webcast5-ws-web-hl.douyin.com/webcast/im/push/v2/", allowed)

        val allowedAmemv = DouyinDanmaku.normalizePushServerUrl("wss://ws.amemv.com/custom")
        assertEquals("wss://ws.amemv.com/custom", allowedAmemv)

        assertEquals(
            DouyinDanmaku.DEFAULT_SERVER_URL,
            DouyinDanmaku.normalizePushServerUrl("wss://evil.example.com/steal"),
        )
        assertEquals(
            DouyinDanmaku.DEFAULT_SERVER_URL,
            DouyinDanmaku.normalizePushServerUrl("wss://attackdouyin.com/steal"),
        )
        assertEquals(
            DouyinDanmaku.DEFAULT_SERVER_URL,
            DouyinDanmaku.normalizePushServerUrl("wss://douyin.com.evil.com/steal"),
        )
    }

    @Test
    fun douyuDanmaku_deserializeBoundaryAndSttDepthGuard() {
        // 缺少末尾 NUL 字节（bodyLength == remaining）：应安全返回 null 而非抛 BufferUnderflowException
        val body = "type@=chatmsg/".toByteArray(Charsets.UTF_8)
        val fullMsgLen = 9 + body.size
        val missingNul = ByteBuffer.allocate(12 + body.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(fullMsgLen)
            putInt(fullMsgLen)
            putShort(690)
            put(0)
            put(0)
            put(body)
        }.array()
        assertNull(DouyuDanmaku.deserializeDouyu(missingNul))

        // 正常带 NUL 字节的帧应成功解码
        val validFrame = missingNul + byteArrayOf(0)
        assertEquals("type@=chatmsg/", DouyuDanmaku.deserializeDouyu(validFrame))

        // 极深递归 STT 不得栈溢出
        val deepStt = "a@=".repeat(120) + "leaf"
        val parsed = DouyuDanmaku.sttToJObject(deepStt)
        assertNotNull(parsed)
    }

    @Test
    fun binaryWriterAndTarsStructType_behaveCorrectly() {
        val writer = BinaryWriter()
        writer.writeInt8(0xAB)
        writer.writeInt(0x1234L, 2)
        writer.writeInt(0x01020304L, 4)
        writer.writeDouble(3.5, 8)
        val reader = BinaryReader(writer.toByteArray())
        assertEquals(0xAB, reader.read())
        assertEquals(0x1234L, reader.readShort())
        assertEquals(0x01020304L, reader.readInt32())
        assertEquals(3.5, reader.readFloat(8))

        assertEquals(TarsStructType.SIMPLE_LIST, TarsStructType.fromIndex(13))
        assertFailsWith<TarsDecodeException> { TarsStructType.fromIndex(99) }
        assertFailsWith<TarsDecodeException> { TarsStructType.fromIndex(-1) }
    }

    /* ---------- S-08 + B-06：日志脱敏与四站点解析边界 ---------- */

    @Test
    fun httpLogSanitizer_redactsPlatformCredentialsAndInvalidUris() {
        val badUri = "https://api.bilibili.com/x/test?SESSDATA=secret_sess&bili_jct=csrf123&bad=[1]"
        val redactedUri = HttpLogSanitizer.redactUri(badUri)
        assertFalse(redactedUri.contains("secret_sess"), "非法 URI 回落脱敏应遮蔽 SESSDATA: $redactedUri")
        assertFalse(redactedUri.contains("csrf123"), "非法 URI 回落脱敏应遮蔽 bili_jct: $redactedUri")

        val text = "acf_auth=myauth; acf_stk=mystk; LTP0=myltp0; x_bogus=myxb"
        val redacted = HttpLogSanitizer.redactText(text)
        assertFalse(redacted.contains("myauth"))
        assertFalse(redacted.contains("mystk"))
        assertFalse(redacted.contains("myltp0"))
        assertFalse(redacted.contains("myxb"))
    }

    @Test
    fun siteParsers_handleEdgeCasesWithoutCrashingOrCorruption() {
        // B站：末尾无分号的 buvid3/buvid4 也能提取
        val (b3, b4) = BiliBiliSite.parseBuvidFromCookie("SESSDATA=x; buvid3=AAA111; buvid4=BBB222")
        assertEquals("AAA111", b3)
        assertEquals("BBB222", b4)

        // 斗鱼：空 rtmp_url/rtmp_live 返回空串，不再拼出 "/"
        val douyu = DouyuSite()
        assertEquals("", douyu.composePlayUrl("", ""))
        assertEquals("", douyu.composePlayUrl("https://cdn.example.com", ""))
        assertEquals(
            "https://cdn.example.com/stream?a=1&b=2",
            douyu.composePlayUrl("https://cdn.example.com", "stream?a=1&amp;b=2"),
        )

        // 虎牙：含 JS function 值（带空格与 `{`）的 HNF_GLOBAL_INIT 可正常抽取并替换
        val html = """<html><script>window.HNF_GLOBAL_INIT = {"roomInfo":{"eLiveStatus":2},"cb":function () { return 1; }};</script></html>"""
        val jsonText = HuyaSite.extractGlobalInitJsonText(html)
        assertNotNull(jsonText)
        assertFalse(jsonText.contains("function"))
        assertTrue(jsonText.contains("\"eLiveStatus\":2"))

        // 虎牙：缺失 wsTime/fs 时 buildAntiCode 不应 NPE，而是优雅回退原串
        val huya = HuyaSite()
        assertEquals("fm=YWJj", huya.buildAntiCode("stream", 12345L, "fm=YWJj"))

        // 抖音：12 位数字随机 ID 不再因 Int 溢出回落成 9 位
        repeat(20) {
            val id = DouyinSite.generateRandomNumericId(12)
            assertEquals(12, id.length, "应恒为 12 位数字: $id")
            assertTrue(id.all { it.isDigit() })
            assertTrue(id[0] != '0')
        }
    }

    private fun deflate(input: ByteArray): ByteArray {
        val deflater = Deflater()
        try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(1024)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) out.write(buf, 0, n)
            }
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }
}
