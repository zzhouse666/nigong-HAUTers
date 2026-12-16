package com.fengkao.timetable.data.remote

/**
 * 坚果云 WebDAV（配置源）+ GitHub Releases 多镜像（APK 大文件下载）。
 *
 * 1. 文本配置（update.txt / notice.txt / privacy.txt / disclaimer.txt / term.txt）：
 *    仍保留在坚果云 WebDAV 维护，体积仅几百字节，基本不占流量。
 * 2. 更新 APK 包：上传至 GitHub Releases（如 zzhouse666/nigong-HAUTers），在 update.txt 的 url 填下载直链；
 *    下载时自动对 GitHub 链接展开多条国内加速镜像 + 官方直连容灾切换，彻底摆脱坚果云 3GB/月 下载限制。
 */
object RemoteUrls {
    /**
     * 坚果云目录：dav/泥工（中文已做百分号编码，等价于 https://dav.jianguoyun.com/dav/泥工）
     * 末尾不要斜杠。
     */
    const val WEBDAV_BASE: String = "https://dav.jianguoyun.com/dav/%E6%B3%A5%E5%B7%A5"

    /**
     * 账号与应用密码来自 local.properties（webdav.user / webdav.password），
     * 打包时先在 Gradle 做确定性字节混淆再注入 BuildConfig，APK 字节码中不再残留明文字符串。
     */
    val WEBDAV_USER: String by lazy {
        decodeObf(
            com.fengkao.timetable.BuildConfig.WEBDAV_USER_OBF,
            com.fengkao.timetable.BuildConfig.WEBDAV_MASK,
        )
    }

    /** 坚果云「应用密码」，不是登录密码 */
    val WEBDAV_PASSWORD: String by lazy {
        decodeObf(
            com.fengkao.timetable.BuildConfig.WEBDAV_PASS_OBF,
            com.fengkao.timetable.BuildConfig.WEBDAV_MASK,
        )
    }

    /** 高德 Web JS API Key 与安全密钥（来自 local.properties，未配置时为空串） */
    val AMAP_JS_KEY: String by lazy {
        decodeObf(
            com.fengkao.timetable.BuildConfig.AMAP_JS_KEY_OBF,
            com.fengkao.timetable.BuildConfig.AMAP_MASK,
        )
    }

    val AMAP_JS_SECURITY: String by lazy {
        decodeObf(
            com.fengkao.timetable.BuildConfig.AMAP_JS_SECURITY_OBF,
            com.fengkao.timetable.BuildConfig.AMAP_MASK,
        )
    }

    const val UPDATE_FILE: String = "update.txt"
    const val NOTICE_FILE: String = "notice.txt"
    const val PRIVACY_FILE: String = "privacy.txt"
    const val DISCLAIMER_FILE: String = "disclaimer.txt"
    /** 学期配置：第一周周一、总周数、期末周 */
    const val TERM_FILE: String = "term.txt"
    /** 每日匿名去重活跃计数目录 */
    const val STATS_DIR: String = "stats"

    /** 将 Gradle 编译期 XOR 混淆后的十六进制串在内存按需还原 */
    internal fun decodeObf(hex: String, maskHex: String): String {
        if (hex.isBlank() || maskHex.isBlank()) return ""
        val data = hexToBytes(hex) ?: return ""
        val mask = hexToBytes(maskHex) ?: return ""
        if (mask.isEmpty()) return ""
        val out = ByteArray(data.size)
        for (i in data.indices) {
            val m = mask[i % mask.size].toInt() and 0xFF
            val salt = (i * 31 + 17) and 0xFF
            out[i] = ((data[i].toInt() and 0xFF) xor m xor salt).toByte()
        }
        return String(out, Charsets.UTF_8)
    }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = hex[i * 2].digitToIntOrNull(16) ?: return null
            val lo = hex[i * 2 + 1].digitToIntOrNull(16) ?: return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    /** 坚果云凭据三项都填了才算配置好；空值时不发请求 */
    fun configured(): Boolean =
        WEBDAV_BASE.startsWith("http") &&
            WEBDAV_USER.isNotBlank() && !WEBDAV_USER.contains("your@") &&
            WEBDAV_PASSWORD.isNotBlank() && !WEBDAV_PASSWORD.contains("app-password")

    /** 是否配置了来源（关于页「检查更新」提示用） */
    fun hasAnySource(): Boolean = configured()

    /**
     * 对 GitHub Releases 下载链接自动展开多国内加速代理 + 官方直连容灾列表；
     * 同时兼容「直接写 GitHub 原始地址」和「已带代理前缀（供老版本直连）」两种格式，去重返回；
     * 非 GitHub 链接（如坚果云、对象存储）原样返回单元素列表。
     */
    fun expandDownloadCandidates(url: String): List<String> {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return emptyList()
        val originPrefixes = listOf(
            "https://github.com/",
            "https://raw.githubusercontent.com/",
            "https://objects.githubusercontent.com/",
        )
        val matchedOrigin = originPrefixes
            .mapNotNull { prefix ->
                val idx = trimmed.indexOf(prefix)
                if (idx >= 0) trimmed.substring(idx) else null
            }
            .minByOrNull { trimmed.length - it.length }
            ?: return listOf(trimmed)

        return buildList {
            if (matchedOrigin != trimmed) add(trimmed)
            add("https://cdn.gh-proxy.com/$matchedOrigin")
            add("https://edgeone.gh-proxy.com/$matchedOrigin")
            add("https://gh-proxy.org/$matchedOrigin")
            add("https://ghfast.top/$matchedOrigin")
            add("https://gh-proxy.com/$matchedOrigin")
            add(matchedOrigin)
        }.distinct()
    }
}
