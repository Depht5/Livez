package com.kotlin_livez.app.services

import com.kotlin_livez.app.modules.sync.remote_sync.webdav.decodeBackupZipEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Batch 2 安全与存储回归单测：
 * - 设置导出凭据过滤（WebDAV / 各平台 Cookie / 斗鱼设备号与续期凭据）；
 * - WebDAV ZIP 备份解压防护（条目上限、体积上限、路径穿越）；
 * - 应用更新 URL HTTPS 强制与 APK 签名 fail-closed 校验；
 * - 弹幕屏蔽词批量导入去重与覆盖/合并策略。
 */
class Batch2SecurityAndStorageTest {

    @Test
    fun `设置导出自动剥离全部凭据与敏感键并保留普通设置`() {
        val raw = linkedMapOf<String, Any>(
            LocalStorageService.kWebDAVUri to "https://dav.example.com",
            LocalStorageService.kWebDAVUser to "alice",
            LocalStorageService.kWebDAVPassword to "secret",
            LocalStorageService.kBilibiliCookie to "SESSDATA=abc",
            LocalStorageService.kDouyinCookie to "sid_guard=xyz",
            LocalStorageService.kDouyuCookie to "acf_auth=123",
            LocalStorageService.kDouyuLtp0 to "ltp0_token",
            LocalStorageService.kDouyuPassportDid to "passport_did",
            LocalStorageService.kDouyuDeviceId to "device_hex",
            LocalStorageService.kThemeMode to 2,
            LocalStorageService.kDanmuSize to 18.0f,
        )

        val filtered = ProfileBackupService.filterExportableSettings(raw)

        assertEquals(2, filtered.size)
        assertEquals(2, filtered[LocalStorageService.kThemeMode])
        assertEquals(18.0f, filtered[LocalStorageService.kDanmuSize])
        assertFalse(filtered.containsKey(LocalStorageService.kWebDAVPassword))
        assertFalse(filtered.containsKey(LocalStorageService.kBilibiliCookie))
        assertFalse(filtered.containsKey(LocalStorageService.kDouyinCookie))
        assertFalse(filtered.containsKey(LocalStorageService.kDouyuCookie))
        assertFalse(filtered.containsKey(LocalStorageService.kDouyuLtp0))
        assertFalse(filtered.containsKey(LocalStorageService.kDouyuPassportDid))
        assertFalse(filtered.containsKey(LocalStorageService.kDouyuDeviceId))
    }

    @Test
    fun `备份 ZIP 正常解压返回条目内容`() {
        val bytes = buildZip(
            "SimpleLive_Profile.json" to """{"version":1}""".toByteArray(),
            "SimpleLive_Settings.json" to """{}""".toByteArray(),
        )
        val entries = decodeBackupZipEntries(bytes)
        assertEquals(2, entries.size)
        assertEquals("""{"version":1}""", entries["SimpleLive_Profile.json"]?.decodeToString())
    }

    @Test
    fun `备份 ZIP 拒绝路径穿越条目`() {
        val traversalZip = buildZip("../evil.json" to "bad".toByteArray())
        assertThrowsIllegalArgument { decodeBackupZipEntries(traversalZip) }

        val absoluteZip = buildZip("/etc/passwd" to "bad".toByteArray())
        assertThrowsIllegalArgument { decodeBackupZipEntries(absoluteZip) }
    }

    @Test
    fun `备份 ZIP 拒绝超条目上限与解压体积超限`() {
        val manyEntries = (1..5).map { idx -> "file_$idx.json" to "ok".toByteArray() }.toTypedArray()
        assertThrowsIllegalArgument {
            decodeBackupZipEntries(buildZip(*manyEntries), maxEntries = 3)
        }

        val largeZip = buildZip("big.json" to ByteArray(2048) { 'a'.code.toByte() })
        assertThrowsIllegalArgument {
            decodeBackupZipEntries(largeZip, maxEntryBytes = 512L, maxTotalBytes = 1024L)
        }
    }

    @Test
    fun `更新链接仅允许 HTTPS 且签名校验 fail-closed`() {
        assertTrue(isSafeUpdateUrl("https://github.com/org/repo/releases/download/v1/app.apk"))
        assertTrue(isSafeUpdateUrl("  HTTPS://example.com/a.apk  "))
        assertFalse(isSafeUpdateUrl("http://example.com/app.apk"))
        assertFalse(isSafeUpdateUrl("file:///sdcard/app.apk"))
        assertFalse(isSafeUpdateUrl("https://"))
        assertFalse(isSafeUpdateUrl(""))
        assertFalse(isSafeUpdateUrl(null))

        assertTrue(isApkSignatureMatching("SHA256_OK", "SHA256_OK"))
        assertFalse(isApkSignatureMatching("SHA256_A", "SHA256_B"))
        assertFalse(isApkSignatureMatching(null, "SHA256_OK"))
        assertFalse(isApkSignatureMatching("SHA256_OK", null))
        assertFalse(isApkSignatureMatching(null, null))
        assertFalse(isApkSignatureMatching("", ""))
    }

    @Test
    fun `屏蔽词批量导入过滤空白并正确处理覆盖与合并去重`() {
        val raw = listOf("  广告 ", "", "   ", "刷屏", "广告", "剧透")
        // 覆盖模式：existing 为空集合，仅输入内部去重
        assertEquals(
            listOf("广告", "刷屏", "剧透"),
            BulkDataImportService.filterShieldImportValues(raw, emptySet()),
        )
        // 合并模式：跳过已有条目
        assertEquals(
            listOf("刷屏", "剧透"),
            BulkDataImportService.filterShieldImportValues(raw, setOf("广告")),
        )
    }

    private fun buildZip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun assertThrowsIllegalArgument(block: () -> Unit) {
        try {
            block()
            fail("预期抛出 IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }
}
