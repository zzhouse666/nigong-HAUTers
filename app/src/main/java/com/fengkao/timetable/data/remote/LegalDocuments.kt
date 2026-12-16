package com.fengkao.timetable.data.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/**
 * 同意书文档组合（隐私说明 + 免责与使用说明）。
 * [versionHash] 对归一化文本求 SHA-256，任意一份文案改字即会触发重新同意。
 */
data class LegalBundle(
    val privacy: RemoteNotice,
    val disclaimer: RemoteNotice,
    val privacyFromRemote: Boolean = false,
    val disclaimerFromRemote: Boolean = false,
) {
    val versionHash: String by lazy {
        computeVersionHash(privacy, disclaimer)
    }

    companion object {
        internal fun normalizeLineEndings(s: String): String =
            s.replace("\r\n", "\n").replace('\r', '\n').trim()

        /** 计算双文档内容的归一化 SHA-256（兼容 CRLF 与 LF，避免平台换行差异误触发） */
        fun computeVersionHash(privacy: RemoteNotice, disclaimer: RemoteNotice): String {
            val canonical = buildString {
                append(normalizeLineEndings(privacy.title))
                append('\n')
                append(normalizeLineEndings(privacy.text))
                append("\n---\n")
                append(normalizeLineEndings(disclaimer.title))
                append('\n')
                append(normalizeLineEndings(disclaimer.text))
            }
            val bytes = MessageDigest.getInstance("SHA-256")
                .digest(canonical.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}

/**
 * 法律与说明文档仓库：
 * 启动时先快速加载「本地缓存（曾从坚果云拉取）> 内置 assets 副本」，保证离线秒开；
 * 联网后再静默拉取坚果云 privacy.txt / disclaimer.txt 并写回缓存。
 */
object LegalDocumentRepository {
    private const val PREFS_NAME = "legal_docs_cache"
    private const val KEY_PRIVACY_TITLE = "privacy_title"
    private const val KEY_PRIVACY_TEXT = "privacy_text"
    private const val KEY_DISCLAIMER_TITLE = "disclaimer_title"
    private const val KEY_DISCLAIMER_TEXT = "disclaimer_text"

    private const val ASSET_PRIVACY = "privacy.txt"
    private const val ASSET_DISCLAIMER = "disclaimer.txt"

    private val FALLBACK_PRIVACY = RemoteNotice(
        title = "隐私说明",
        text = "泥工不设自建后台服务器，账号凭据加密保存在手机本地，课表与查询直连学校或对应官方接口。如有疑问请联系：zzhouse666@gmail.com",
    )
    private val FALLBACK_DISCLAIMER = RemoteNotice(
        title = "免责与使用说明",
        text = "本应用为个人独立开发的开源学习交流工具，免费无广告，仅限个人学习研究与日常自用，风险自担。如有疑问请联系：zzhouse666@gmail.com",
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun readAsset(context: Context, assetName: String, fallback: RemoteNotice): RemoteNotice {
        val raw = runCatching {
            context.assets.open(assetName).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull().orEmpty()
        return RemoteConfig.parseTextDocument(raw, fallback.title) ?: fallback
    }

    private fun readCached(
        context: Context,
        titleKey: String,
        textKey: String,
    ): RemoteNotice? {
        val p = prefs(context)
        val title = p.getString(titleKey, null).orEmpty().trim()
        val text = p.getString(textKey, null).orEmpty().trim()
        if (title.isBlank() || text.isBlank()) return null
        return RemoteNotice(title = title, text = text)
    }

    private fun writeCached(
        context: Context,
        titleKey: String,
        textKey: String,
        doc: RemoteNotice,
    ) {
        prefs(context).edit()
            .putString(titleKey, LegalBundle.normalizeLineEndings(doc.title))
            .putString(textKey, LegalBundle.normalizeLineEndings(doc.text))
            .apply()
    }

    /** 读取本地已有版本（优先远端缓存，其次内置 assets），确保离线可立即展示 */
    fun loadCachedOrBundled(context: Context): LegalBundle {
        val cachedPrivacy = readCached(context, KEY_PRIVACY_TITLE, KEY_PRIVACY_TEXT)
        val cachedDisclaimer = readCached(context, KEY_DISCLAIMER_TITLE, KEY_DISCLAIMER_TEXT)
        val privacy = cachedPrivacy ?: readAsset(context, ASSET_PRIVACY, FALLBACK_PRIVACY)
        val disclaimer = cachedDisclaimer ?: readAsset(context, ASSET_DISCLAIMER, FALLBACK_DISCLAIMER)
        return LegalBundle(
            privacy = privacy,
            disclaimer = disclaimer,
            privacyFromRemote = cachedPrivacy != null,
            disclaimerFromRemote = cachedDisclaimer != null,
        )
    }

    /** 联网并发刷新坚果云 privacy.txt 与 disclaimer.txt；某份未拉到时保留缓存或内置副本 */
    suspend fun refresh(context: Context): LegalBundle = coroutineScope {
        val remotePrivacyJob = async { RemoteConfig.privacy() }
        val remoteDisclaimerJob = async { RemoteConfig.disclaimer() }
        val remotePrivacy = remotePrivacyJob.await()
        val remoteDisclaimer = remoteDisclaimerJob.await()

        withContext(Dispatchers.IO) {
            if (remotePrivacy != null) {
                writeCached(context, KEY_PRIVACY_TITLE, KEY_PRIVACY_TEXT, remotePrivacy)
            }
            if (remoteDisclaimer != null) {
                writeCached(context, KEY_DISCLAIMER_TITLE, KEY_DISCLAIMER_TEXT, remoteDisclaimer)
            }
            val base = loadCachedOrBundled(context)
            LegalBundle(
                privacy = remotePrivacy ?: base.privacy,
                disclaimer = remoteDisclaimer ?: base.disclaimer,
                privacyFromRemote = remotePrivacy != null || base.privacyFromRemote,
                disclaimerFromRemote = remoteDisclaimer != null || base.disclaimerFromRemote,
            )
        }
    }

    /** 单独读取最新「隐私说明」（优先远端，离线读缓存或内置副本） */
    suspend fun loadPrivacy(context: Context): Pair<RemoteNotice, Boolean> = withContext(Dispatchers.IO) {
        val remote = RemoteConfig.privacy()
        if (remote != null) {
            writeCached(context, KEY_PRIVACY_TITLE, KEY_PRIVACY_TEXT, remote)
            return@withContext remote to true
        }
        val cached = readCached(context, KEY_PRIVACY_TITLE, KEY_PRIVACY_TEXT)
        if (cached != null) return@withContext cached to true
        readAsset(context, ASSET_PRIVACY, FALLBACK_PRIVACY) to false
    }

    /** 单独读取最新「免责与使用说明」（优先远端，离线读缓存或内置副本） */
    suspend fun loadDisclaimer(context: Context): Pair<RemoteNotice, Boolean> = withContext(Dispatchers.IO) {
        val remote = RemoteConfig.disclaimer()
        if (remote != null) {
            writeCached(context, KEY_DISCLAIMER_TITLE, KEY_DISCLAIMER_TEXT, remote)
            return@withContext remote to true
        }
        val cached = readCached(context, KEY_DISCLAIMER_TITLE, KEY_DISCLAIMER_TEXT)
        if (cached != null) return@withContext cached to true
        readAsset(context, ASSET_DISCLAIMER, FALLBACK_DISCLAIMER) to false
    }
}
