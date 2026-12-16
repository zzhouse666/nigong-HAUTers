package com.fengkao.timetable.ui.xuexitong

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebChromeClient
import androidx.compose.material.icons.outlined.Smartphone
import android.widget.Toast
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.fengkao.timetable.data.xuexitong.XuexitongStore
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.TimetableTheme
import com.fengkao.timetable.ui.theme.appBackground

/**
 * 在 App 内打开某一条作业 / 考试的页面。
 *
 * 学习通 App 没有「深链到指定作业」的能力（社区结论：cxstudy:// 的十几种变体都会落到首页），
 * 所以这里用我们自己的 WebView，并把登录时拿到的 Cookie 写进 WebView 的 CookieManager，
 * 这样打开的就是**这份作业 / 这场考试**的详情页，而不是学习通首页。
 */
class ChaoxingTaskActivity : ComponentActivity() {

    private var title by mutableStateOf("学习通")
    private var loading by mutableStateOf(true)
    private var needLogin by mutableStateOf(false)

    /** 自动进入答题页的状态 */
    private var autoEntered = false
    private var enterAttempts = 0

    /** 连自动点都进不去时，说明这题必须回学习通 App 里作答 */
    private var needApp by mutableStateOf(false)
    private var url by mutableStateOf("")
    private lateinit var webView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "学习通" }
        url = intent.getStringExtra(EXTRA_URL).orEmpty()
        if (url.isBlank()) {
            // 没有具体地址就退回学习通 App，别停在一个白页面
            runCatching { startActivity(packageManager.getLaunchIntentForPackage("com.chaoxing.mobile")) }
            finish()
            return
        }

        val store = XuexitongStore(this)
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        injectCookies(cookieManager, store.cookies())

        webView = WebView(this).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                // 「继续答题 / 进入考试」在 H5 里是 window.open 出来的：
                // 不开这个开关，点了完全没反应（页面也不报错），用户只会以为坏了
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = true
                val ua = userAgentString.orEmpty()
                if (ua.isBlank() || ua.contains("; wv")) {
                    userAgentString =
                        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
                            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                }
            }
            cookieManager.setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val target = request?.url?.toString().orEmpty()
                    if (target.startsWith("http")) return false
                    // cxstudy:// 等自定义 scheme：交给系统去唤起学习通，别静默吞掉
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                    return true
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    loading = true
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    loading = false
                    val u = url.orEmpty()
                    // 登录态没带过去时页面会落到 passport / 登录页
                    needLogin = looksLikeLogin(u) && !u.contains("work/") && !u.contains("exam")
                    if (!needLogin && !autoEntered) scheduleEnter()
                }
            }
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: android.os.Message?,
                ): Boolean {
                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                    // 用一个临时 WebView 接住新窗口请求，拿到 URL 后直接在当前页面打开
                    val probe = WebView(this@ChaoxingTaskActivity)
                    probe.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                            req?.url?.toString()?.let { target ->
                                if (target.startsWith("http")) {
                                    webView.loadUrl(target)
                                } else {
                                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                                }
                            }
                            probe.destroy()
                            return true
                        }
                    }
                    transport.webView = probe
                    resultMsg.sendToTarget()
                    return true
                }
            }
            loadUrl(this@ChaoxingTaskActivity.url)
        }

        setContent {
            TimetableTheme {
                BackHandler { if (webView.canGoBack()) webView.goBack() else finish() }
                Column(Modifier.fillMaxSize().background(appBackground()).statusBarsPadding()) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 4.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { if (webView.canGoBack()) webView.goBack() else finish() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回", tint = InkDark, modifier = Modifier.size(24.dp))
                        }
                        Text(
                            title,
                            color = InkDark, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = {
                            // H5 交作业不完整时，最稳的仍是回学习通 App 里操作
                            val launch = packageManager.getLaunchIntentForPackage("com.chaoxing.mobile")
                            if (launch == null) {
                                Toast.makeText(
                                    this@ChaoxingTaskActivity, "没有安装学习通 App", Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                runCatching { startActivity(launch) }
                            }
                        }) {
                            Icon(Icons.Outlined.Smartphone, "用学习通 App 打开", tint = InkDark, modifier = Modifier.size(22.dp))
                        }
                        IconButton(onClick = {
                            runCatching {
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        }) {
                            Icon(Icons.Outlined.OpenInBrowser, "用浏览器打开", tint = InkDark, modifier = Modifier.size(22.dp))
                        }
                    }
                    if (loading) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Text("正在打开…", color = InkGray, fontSize = 12.sp)
                        }
                    }
                    if (needLogin) {
                        Row(
                            Modifier.fillMaxWidth().background(Color(0x14B3261E))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "登录状态没带过来，页面要求重新登录",
                                color = Color(0xFFB3261E), fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "去登录",
                                color = Color(0xFF1560BD), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 8.dp).clickable {
                                    webView.loadUrl(
                                        "https://passport2.chaoxing.com/login?fid=&newversion=true" +
                                            "&refer=" + android.net.Uri.encode(url),
                                    )
                                },
                            )
                            Text(
                                "用 App 打开",
                                color = Color(0xFF1560BD), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 10.dp).clickable {
                                    runCatching {
                                        startActivity(packageManager.getLaunchIntentForPackage("com.chaoxing.mobile"))
                                    }
                                },
                            )
                        }
                    }
                    if (needApp) {
                        Row(
                            Modifier.fillMaxWidth().background(Color(0x14B3261E))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "这道题要在学习通 App 里作答（网页端点了没反应）",
                                color = Color(0xFFB3261E), fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "复制标题",
                                color = Color(0xFF1560BD), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 8.dp).clickable {
                                    val cm = getSystemService(android.content.ClipboardManager::class.java)
                                    cm?.setPrimaryClip(
                                        android.content.ClipData.newPlainText("作业", title),
                                    )
                                    Toast.makeText(this@ChaoxingTaskActivity, "已复制：$title", Toast.LENGTH_SHORT).show()
                                },
                            )
                            Text(
                                "打开学习通",
                                color = Color(0xFF1560BD), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 10.dp).clickable {
                                    packageManager.getLaunchIntentForPackage("com.chaoxing.mobile")?.let {
                                        runCatching { startActivity(it) }
                                    }
                                },
                            )
                        }
                    }
                    Spacer(Modifier.size(2.dp))
                    AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }

    /**
     * 作业说明页上的「继续答题」是 JS 绑定的，不是普通链接；
     * 直接拼 doHomeWorkNew 也会被弹回说明页（缺 enc）。
     *
     * 这里在页面里找按钮并模拟点击，最多试 5 次（Vue 渲染有延迟）；
     * 仍然进不去就说明这题必须用学习通 App 的桥接，给出明确出口。
     */
    private fun scheduleEnter() {
        if (autoEntered) return
        if (enterAttempts >= 5) {
            needApp = true
            return
        }
        enterAttempts++
        webView.postDelayed({
            if (autoEntered || needLogin) return@postDelayed
            enterAnswerPage { advanced ->
                if (advanced) autoEntered = true else scheduleEnter()
            }
        }, 1500)
    }

    private fun enterAnswerPage(onResult: (Boolean) -> Unit) {
        val js = """
            (function(){
              var keys=['继续答题','开始答题','进入作业','去做作业','查看作业','重新答题'];
              var els=document.querySelectorAll('a,button,div,span');
              for (var i=0;i<els.length;i++){
                var t=(els[i].innerText||'').trim();
                if (!t) continue;
                var hit=false;
                for (var k=0;k<keys.length;k++){ if (t.indexOf(keys[k])>=0){ hit=true; break; } }
                if (!hit) continue;
                var a=els[i];
                while (a && a.tagName!=='A') a=a.parentElement;
                if (a && a.href && a.href.indexOf('javascript')!==0 && a.href.indexOf('/work/')>=0) return a.href;
                try { els[i].click(); } catch(e) {}
                return 'clicked';
              }
              return '';
            })();
        """.trimIndent()
        webView.evaluateJavascript(js) { raw ->
            val value = raw?.trim('"')?.replace("\\/", "/").orEmpty()
            if (value.startsWith("http")) {
                webView.loadUrl(value)
                onResult(true)
            } else {
                onResult(false)
            }
        }
    }

    /**
     * 把登录得到的 Cookie 逐个写进 WebView。
     *
     * 关键点：`.chaoxing.com` 这类域 Cookie 必须把 `Domain=` 一起写回去。
     * 只 setCookie("https://chaoxing.com/", "k=v") 会变成「仅 chaoxing.com」，
     * mooc1 / mooc1-api 这些子域收不到，页面就会跳登录。
     */
    private fun injectCookies(cm: CookieManager, cookiesJson: String) {
        runCatching {
            val arr = org.json.JSONArray(cookiesJson)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name")
                val value = o.optString("value")
                val rawDomain = o.optString("domain").trim()
                val path = o.optString("path").ifBlank { "/" }
                if (name.isBlank() || rawDomain.isBlank()) continue
                val bare = rawDomain.trimStart('.')
                val sb = StringBuilder("$name=$value; path=$path")
                if (rawDomain.startsWith(".")) sb.append("; domain=$rawDomain")
                // secure 的 Cookie 只在 https 下发送；这里统一按 https 写入
                cm.setCookie("https://$bare$path", sb.toString())
            }
            cm.flush()
        }
    }

    /** 页面被重定向到登录页时，给用户一个明确的出口，而不是停在登录表单上不知道怎么回去 */
    private fun looksLikeLogin(url: String): Boolean =
        url.contains("passport") || url.contains("/login") || url.contains("fanyalogin")

    override fun onDestroy() {
        if (::webView.isInitialized) {
            runCatching {
                webView.stopLoading()
                (webView.parent as? android.view.ViewGroup)?.removeView(webView)
                webView.destroy()
            }
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "task_url"
        const val EXTRA_TITLE = "task_title"

        fun intent(context: android.content.Context, url: String, title: String): Intent =
            Intent(context, ChaoxingTaskActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_TITLE, title)
    }
}
