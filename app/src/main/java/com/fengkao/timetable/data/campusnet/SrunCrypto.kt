package com.fengkao.timetable.data.campusnet

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 深澜 srun 4k 认证协议加密实现（对照门户 JS 与 Python 脚本逐字节移植）：
 * - hmacMd5Hex: token 作密钥计算密码摘要
 * - xEncode + b64Srun: 对 info JSON 加密并按深澜自定义字符表编码为 {SRBX1}...
 * - buildChksum: 按固定字段顺序拼串计算 SHA-1 校验
 */
object SrunCrypto {

    private const val SRUN_ALPHA =
        "LVoJPiCN2R8G90yg+hmFHuacZ1OWMnrsSTXkYpUq/3dlbfKwv6xztjI7DeBE45QA"

    fun hmacMd5Hex(key: String, msg: String): String {
        val mac = Mac.getInstance("HmacMD5")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacMD5"))
        return mac.doFinal(msg.toByteArray(Charsets.UTF_8)).toHex()
    }

    fun sha1Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        return digest.toHex()
    }

    /** 将字符串按 4 字节小端打包为无符号 32 位整型列表（对应门户 JS s()） */
    private fun packWords(text: String, appendLength: Boolean): MutableList<Long> {
        val c = text.length
        val v = ArrayList<Long>((c + 3) / 4 + if (appendLength) 1 else 0)
        var i = 0
        while (i < c) {
            var code = 0L
            for (j in 0..3) {
                val ch = if (i + j < c) text[i + j].code.toLong() else 0L
                code = code or ((ch and 0xFFL) shl (8 * j))
            }
            v.add(code and 0xFFFFFFFFL)
            i += 4
        }
        if (appendLength) {
            v.add(c.toLong() and 0xFFFFFFFFL)
        }
        return v
    }

    /** XXTEA 变体加密，直接输出原始字节流供 b64Srun 编码 */
    fun xEncode(text: String, key: String): ByteArray {
        if (text.isEmpty()) return ByteArray(0)
        val v = packWords(text, appendLength = true)
        val k = packWords(key, appendLength = false)
        while (k.size < 4) k.add(0L)

        val n = v.size - 1
        var z = v[n]
        var y: Long
        val delta = (0x86014019L or 0x183639A0L) and 0xFFFFFFFFL
        var q = 6 + 52 / (n + 1)
        var d = 0L

        while (q > 0) {
            q -= 1
            d = (d + delta) and 0xFFFFFFFFL
            val e = ((d ushr 2) and 3L).toInt()
            for (p in 0 until n) {
                y = v[p + 1]
                var m = (z ushr 5) xor ((y shl 2) and 0xFFFFFFFFL)
                m += ((y ushr 3) xor ((z shl 4) and 0xFFFFFFFFL)) xor (d xor y)
                m += k[(p and 3) xor e] xor z
                z = (v[p] + m) and 0xFFFFFFFFL
                v[p] = z
            }
            // 与门户 JS / campus_login.py 一致：for 循环结束后最后一轮使用 p = n
            val p = n
            y = v[0]
            var m = (z ushr 5) xor ((y shl 2) and 0xFFFFFFFFL)
            m += ((y ushr 3) xor ((z shl 4) and 0xFFFFFFFFL)) xor (d xor y)
            m += k[(p and 3) xor e] xor z
            z = (v[n] + m) and 0xFFFFFFFFL
            v[n] = z
        }

        val out = ByteArray(v.size * 4)
        for (idx in v.indices) {
            val x = v[idx]
            val base = idx * 4
            out[base] = (x and 0xFFL).toByte()
            out[base + 1] = ((x ushr 8) and 0xFFL).toByte()
            out[base + 2] = ((x ushr 16) and 0xFFL).toByte()
            out[base + 3] = ((x ushr 24) and 0xFFL).toByte()
        }
        return out
    }

    /** 深澜自定义字符表 Base64 编码 */
    fun b64Srun(data: ByteArray): String {
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        val n = data.size
        while (i < n) {
            val b1 = data[i].toInt() and 0xFF
            val b2 = if (i + 1 < n) data[i + 1].toInt() and 0xFF else 0
            val b3 = if (i + 2 < n) data[i + 2].toInt() and 0xFF else 0
            sb.append(SRUN_ALPHA[b1 ushr 2])
            sb.append(SRUN_ALPHA[((b1 and 3) shl 4) or (b2 ushr 4)])
            sb.append(if (i + 1 < n) SRUN_ALPHA[((b2 and 15) shl 2) or (b3 ushr 6)] else '=')
            sb.append(if (i + 2 < n) SRUN_ALPHA[b3 and 63] else '=')
            i += 3
        }
        return sb.toString()
    }

    /** 生成 srun_portal 请求的 info 字段，严格对齐 Python json.dumps(..., separators=(",", ":")) */
    fun buildInfo(
        account: String,
        password: String,
        clientIp: String,
        acId: String,
        token: String,
    ): String {
        val infoJson = buildString {
            append("{\"username\":")
            appendJsonString(account)
            append(",\"password\":")
            appendJsonString(password)
            append(",\"ip\":")
            appendJsonString(clientIp)
            append(",\"acid\":")
            appendJsonString(acId)
            append(",\"enc_ver\":\"srun_bx1\"}")
        }
        return "{SRBX1}" + b64Srun(xEncode(infoJson, token))
    }

    /** 生成 srun_portal 请求的 chksum 字段 */
    fun buildChksum(
        token: String,
        account: String,
        hmd5: String,
        acId: String,
        clientIp: String,
        info: String,
    ): String {
        val raw = buildString {
            append(token).append(account)
            append(token).append(hmd5)
            append(token).append(acId)
            append(token).append(clientIp)
            append(token).append("200")
            append(token).append("1")
            append(token).append(info)
        }
        return sha1Hex(raw)
    }

    private fun StringBuilder.appendJsonString(value: String) {
        append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> {
                    val code = ch.code
                    if (code < 0x20 || code > 0x7E) {
                        append("\\u")
                        append(code.toString(16).padStart(4, '0'))
                    } else {
                        append(ch)
                    }
                }
            }
        }
        append('"')
    }

    private fun ByteArray.toHex(): String {
        val hex = CharArray(size * 2)
        val digits = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
    }
}
