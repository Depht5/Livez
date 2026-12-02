package com.kotlin_livez.app.player

import com.kotlin_livez.app.ui.components.ROOM_MENU_ITEMS_FULLSCREEN
import com.kotlin_livez.app.ui.components.ROOM_MENU_ITEMS_PORTRAIT
import com.kotlin_livez.app.ui.components.RoomMenuAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 播放信息诊断快照格式化与直播间菜单顺序单测（task 12-02-chat-longpress-sheet-and-play-info）。
 */
class PlaybackInfoSnapshotTest {

    @Test
    fun emptySnapshot_formatsFallbackLabelsSafely() {
        val entries = PlaybackInfoSnapshot.EMPTY.toDisplayEntries().toMap()
        assertEquals("无（尚未开始播放）", entries["硬件解码"])
        assertEquals("未知", entries["视频编码"])
        assertEquals("未知", entries["视频分辨率"])
        assertEquals("未知", entries["视频帧率"])
        assertEquals("未知", entries["视频码率"])
        assertEquals("未知", entries["音频编码"])
        assertEquals("未知", entries["音频参数"])
        assertEquals("未知", entries["缓冲时长"])
        assertEquals("--", entries["下载速率"])
        assertEquals("0 帧", entries["丢帧统计"])
    }

    @Test
    fun activeSnapshot_formatsFullDiagnosticsAndUnits() {
        val snapshot = PlaybackInfoSnapshot(
            mediaLoaded = true,
            hwdecCurrent = "mediacodec",
            videoOutput = "mediacodec_embed",
            videoCodec = "h264",
            width = 1920,
            height = 1080,
            pixelFormat = "mediacodec",
            fps = 59.94,
            videoBitrateBps = 5_820_000.0,
            audioCodec = "aac",
            audioSampleRate = 48000,
            audioChannels = 2,
            audioBitrateBps = 128_000.0,
            cacheDurationSec = 2.35,
            cacheSpeedBytesPerSec = 1_572_864.0,
            droppedFrames = 3,
        )
        val entryList = snapshot.toDisplayEntries(
            playUrl = "https://example.com/live.flv",
        )
        val keys = entryList.map { it.first }
        assertEquals(
            listOf("视频分辨率", "视频帧率", "视频码率", "缓冲时长", "下载速率", "丢帧统计"),
            keys.take(6),
        )
        val entries = entryList.toMap()

        assertTrue("不应包含清晰度/线路条目", "清晰度 / 线路" !in entries)
        assertEquals("mediacodec", entries["硬件解码"])
        assertEquals("mediacodec_embed", entries["视频输出"])
        assertEquals("h264", entries["视频编码"])
        assertEquals("1920 × 1080（mediacodec）", entries["视频分辨率"])
        assertEquals("59.9 fps", entries["视频帧率"])
        assertEquals("5.82 Mbps", entries["视频码率"])
        assertEquals("aac", entries["音频编码"])
        assertEquals("48000 Hz · 2 声道 · 128 kbps", entries["音频参数"])
        assertEquals("2.4 秒", entries["缓冲时长"])
        assertEquals("1.50 MB/s", entries["下载速率"])
        assertEquals("3 帧", entries["丢帧统计"])
        assertEquals("https://example.com/live.flv", entries["播放地址"])
    }

    @Test
    fun loadedSoftwareDecode_showsSoftwareDecodeLabel() {
        val snapshot = PlaybackInfoSnapshot(mediaLoaded = true, hwdecCurrent = "no")
        val entries = snapshot.toDisplayEntries().toMap()
        assertEquals("软件解码", entries["硬件解码"])
    }

    @Test
    fun roomMenu_placesPlayInfoDirectlyBelowDanmuShield() {
        for (items in listOf(ROOM_MENU_ITEMS_PORTRAIT, ROOM_MENU_ITEMS_FULLSCREEN)) {
            val shieldIdx = items.indexOf(RoomMenuAction.DanmuShield)
            val playInfoIdx = items.indexOf(RoomMenuAction.PlayInfo)
            assertTrue("菜单必须包含弹幕屏蔽", shieldIdx >= 0)
            assertEquals("播放信息必须位于弹幕屏蔽正下方", shieldIdx + 1, playInfoIdx)
        }
    }
}
