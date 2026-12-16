package com.fengkao.timetable.data.remote

import com.fengkao.timetable.data.local.LaunchSponsorTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset
import java.security.MessageDigest
import java.time.LocalDate

/** 坚果云凭据编译期 XOR 混淆解码与每日匿名标记文件命名测试。 */
class DailyStatsAndObfTest {

    private fun gradleSameObfuscate(raw: String, mask: ByteArray): String {
        val bytes = raw.toByteArray(Charsets.UTF_8)
        val out = ByteArray(bytes.size)
        for (i in bytes.indices) {
            val m = mask[i % mask.size].toInt() and 0xFF
            val salt = (i * 31 + 17) and 0xFF
            out[i] = ((bytes[i].toInt() and 0xFF) xor m xor salt).toByte()
        }
        return out.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    @Test
    fun `decodeObf restores utf8 credentials and handles invalid input safely`() {
        val user = "demo_user@example.com"
        val pass = "aB3!@#xyZ_测试口令"
        val mask = MessageDigest.getInstance("SHA-256")
            .digest("$user:$pass:nigong-obf-v1".toByteArray(Charsets.UTF_8))
            .copyOf(16)
        val maskHex = mask.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

        val obfUser = gradleSameObfuscate(user, mask)
        val obfPass = gradleSameObfuscate(pass, mask)

        assertNotEquals(user, obfUser)
        assertNotEquals(pass, obfPass)
        assertEquals(user, RemoteUrls.decodeObf(obfUser, maskHex))
        assertEquals(pass, RemoteUrls.decodeObf(obfPass, maskHex))

        // 空串 / 奇数长度 / 非法十六进制不应抛异常
        assertEquals("", RemoteUrls.decodeObf("", maskHex))
        assertEquals("", RemoteUrls.decodeObf(obfUser, ""))
        assertEquals("", RemoteUrls.decodeObf("abc", maskHex))
        assertEquals("", RemoteUrls.decodeObf("zzzz", maskHex))
    }

    @Test
    fun `buildDailyMarkerName produces deterministic anonymous marker matching python script regex`() {
        val day = LocalDate.of(2026, 12, 14)
        val regex = Regex("""^\d{4}-\d{2}-\d{2}_[0-9a-f]{12}_v[A-Za-z0-9._-]+\.ok$""")

        val stuA1 = DailyStatsReporter.buildDailyMarkerName(day, "202400010101", "uuid-1", "1.0.19")
        val stuA2 = DailyStatsReporter.buildDailyMarkerName(day, " 202400010101 ", "uuid-2", "1.0.19")
        val stuB = DailyStatsReporter.buildDailyMarkerName(day, "202400010102", "uuid-1", "1.0.19")
        val anon = DailyStatsReporter.buildDailyMarkerName(day, "", "uuid-1", "1.0.19")

        assertTrue(regex.matches(stuA1))
        assertTrue(regex.matches(anon))
        assertEquals(stuA1, stuA2)
        assertNotEquals(stuA1, stuB)
        assertNotEquals(stuA1, anon)
        assertFalse(stuA1.contains("202400010101"))
        assertFalse(anon.contains("uuid-1"))
    }

    @Test
    fun `decodeRemoteText strips BOM and falls back from invalid UTF8 to GB18030`() {
        val sample = "公告标题\n泥工通知内容测试"
        val utf8Bytes = sample.toByteArray(Charsets.UTF_8)
        val utf8BomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + utf8Bytes
        val gb18030Bytes = sample.toByteArray(Charset.forName("GB18030"))

        assertEquals(sample, RemoteConfig.decodeRemoteText(utf8Bytes))
        assertEquals(sample, RemoteConfig.decodeRemoteText(utf8BomBytes))
        assertEquals(sample, RemoteConfig.decodeRemoteText(gb18030Bytes))
        assertEquals("", RemoteConfig.decodeRemoteText(ByteArray(0)))
    }

    @Test
    fun `checkMilestone triggers strictly once per 100 launches`() {
        assertNull(LaunchSponsorTracker.checkMilestone(0, 0))
        assertNull(LaunchSponsorTracker.checkMilestone(99, 0))
        assertEquals(100, LaunchSponsorTracker.checkMilestone(100, 0))
        assertNull(LaunchSponsorTracker.checkMilestone(100, 100))
        assertNull(LaunchSponsorTracker.checkMilestone(101, 100))
        assertEquals(200, LaunchSponsorTracker.checkMilestone(200, 100))
        assertNull(LaunchSponsorTracker.checkMilestone(200, 200))
    }
}
