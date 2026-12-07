package com.kotlin_livez.app.ui.components

import com.kotlin_livez.core.danmaku.DouyinEmojiAssets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NormalizeUrlTest {

    @Test
    fun `asset URI with flutter assets prefix maps to android_asset`() {
        assertEquals(
            "file:///android_asset/images/douyin_emoji/1f642.png",
            normalizeUrl("asset://assets/images/douyin_emoji/1f642.png"),
        )
    }

    @Test
    fun `asset URI without flutter assets prefix maps to android_asset`() {
        assertEquals(
            "file:///android_asset/images/douyin_emoji/1f642.png",
            normalizeUrl("asset://images/douyin_emoji/1f642.png"),
        )
    }

    @Test
    fun `empty or malformed asset URI returns empty string`() {
        assertEquals("", normalizeUrl(""))
        assertEquals("", normalizeUrl("   "))
        assertEquals("", normalizeUrl("asset://"))
        assertEquals("", normalizeUrl("asset://assets/"))
    }

    @Test
    fun `protocol relative and https URLs normalize as expected`() {
        assertEquals(
            "https://p3-webcast.douyinpic.com/img/a.png",
            normalizeUrl("  //p3-webcast.douyinpic.com/img/a.png  "),
        )
        assertEquals(
            "https://p3-webcast.douyinpic.com/img/a.png",
            normalizeUrl("https://p3-webcast.douyinpic.com/img/a.png"),
        )
    }

    @Test
    fun `sample Douyin built-in emojis resolve to packaged android assets`() {
        val sampleTokens = listOf("[微笑]", "[666]", "[捂脸]", "[V5]", "[OK]")
        val assetsRoot = File("src/main/assets")
        assertTrue("app/src/main/assets 目录应存在", assetsRoot.isDirectory)
        for (token in sampleTokens) {
            val raw = DouyinEmojiAssets.assetFor(token)
            assertTrue("应存在表情映射：$token", raw != null)
            val normalized = normalizeUrl(raw!!)
            assertTrue(
                "表情应归一化为 android_asset：$normalized",
                normalized.startsWith("file:///android_asset/"),
            )
            val relPath = normalized.removePrefix("file:///android_asset/")
            val file = File(assetsRoot, relPath)
            assertTrue("本地表情资源文件缺失：${file.path}", file.isFile && file.length() > 0L)
        }
    }
}
