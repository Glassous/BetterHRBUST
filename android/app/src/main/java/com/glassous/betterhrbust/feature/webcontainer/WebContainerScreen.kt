package com.glassous.betterhrbust.feature.webcontainer

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.FixedPageTopBar
import com.glassous.betterhrbust.core.ui.components.GlassTopBarIconButton
import com.glassous.betterhrbust.core.ui.components.LocalLiquidGlassEnabled
import com.glassous.betterhrbust.core.ui.components.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.feature.campusservices.CAMPUS_WEB_SERVICES
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 内置 Web 容器页面。
 *
 * - 使用 [PageBackdropBox] + [FixedPageTopBar]：顶栏拥有半透明渐变羽化与液态玻璃按钮，
 *   并在顶栏右侧提供「用默认浏览器打开」纯图标按钮；
 * - 下层 [WebView] 铺满全屏并穿透至系统状态栏与底部导航栏区域，实现完全沉浸；
 * - 加载前将 [SessionCookieJar] 中的教务会话 Cookie（含 `JSESSIONID`）注入 [CookieManager]。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebContainerScreen(
    url: String,
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resolvedUrl = remember(url) { ExternalLinks.absoluteUrl(url) }
    var currentUrl by remember(resolvedUrl) { mutableStateOf(resolvedUrl) }
    var pageTitle by remember(title) { mutableStateOf(title.ifBlank { "教务原站" }) }
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var switcherExpanded by remember { mutableStateOf(false) }
    var lastLoadedRouteUrl by remember { mutableStateOf(resolvedUrl) }

    fun navigateInPlace(targetUrl: String, targetTitle: String) {
        val normalized = ExternalLinks.absoluteUrl(targetUrl)
        currentUrl = normalized
        pageTitle = targetTitle
        lastLoadedRouteUrl = normalized
        webViewRef?.let { wv ->
            syncCookiesToWebView(wv, normalized)
            wv.loadUrl(normalized)
        }
    }

    LaunchedEffect(resolvedUrl, title) {
        if (resolvedUrl.isNotEmpty() && resolvedUrl != lastLoadedRouteUrl) {
            navigateInPlace(resolvedUrl, title.ifBlank { "教务原站" })
        }
    }

    val webBackground = MaterialTheme.colorScheme.background.toArgb()
    val isDark = LocalDarkTheme.current
    val latestIsDark by rememberUpdatedState(isDark)
    val topInsetDp = pageTopBarTopPadding().value.toInt()
    val bottomInsetDp = (LocalBottomContentInset.current + 16.dp).value.toInt()
    var lastViewWidthDp by remember { mutableStateOf(360f) }

    LaunchedEffect(isDark, topInsetDp, bottomInsetDp) {
        webViewRef?.let { wv ->
            injectPageStyles(wv, isDark, topInsetDp, bottomInsetDp, lastViewWidthDp)
        }
    }

    BackHandler(enabled = canGoBack) {
        webViewRef?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { CookieManager.getInstance().flush() }
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    // 本页局部停用液态玻璃（切为无玻璃不透明材质），避免 WebView 采样开销且不影响其他页面
    CompositionLocalProvider(LocalLiquidGlassEnabled provides false) {
        PageBackdropBox(
            modifier = modifier.fillMaxSize(),
            topBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FixedPageTopBar(
                        title = pageTitle,
                        onBack = {
                            val wv = webViewRef
                            if (wv != null && wv.canGoBack()) {
                                wv.goBack()
                            } else {
                                onBack()
                            }
                        },
                        actions = {
                            androidx.compose.foundation.layout.Box {
                                GlassTopBarIconButton(
                                    onClick = { switcherExpanded = true },
                                    size = 44.dp
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.SwapHoriz,
                                        contentDescription = "切换校内站点",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = switcherExpanded,
                                    onDismissRequest = { switcherExpanded = false }
                                ) {
                                    CAMPUS_WEB_SERVICES.forEach { site ->
                                        DropdownMenuItem(
                                            text = { Text(site.name) },
                                            onClick = {
                                                switcherExpanded = false
                                                navigateInPlace(site.url, site.name)
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("教务源站") },
                                        onClick = {
                                            switcherExpanded = false
                                            navigateInPlace(AcademicHttpClient.BASE_URL, "教务源站")
                                        }
                                    )
                                }
                            }
                            GlassTopBarIconButton(
                                onClick = {
                                    ExternalLinks.open(
                                        context,
                                        currentUrl.ifBlank { resolvedUrl }
                                    )
                                },
                                size = 44.dp
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = "用默认浏览器打开",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    )

                    if (progress in 1..99) {
                        LinearProgressIndicator(
                            progress = { progress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    }
                }
            }
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
            ) {
                val viewWidthDp = maxWidth.value.coerceAtLeast(1f)
                lastViewWidthDp = viewWidthDp
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    update = { it.setBackgroundColor(webBackground) },
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                cacheMode = WebSettings.LOAD_DEFAULT
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                builtInZoomControls = true
                                displayZoomControls = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            }

                            syncCookiesToWebView(this, resolvedUrl)

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }

                                override fun onReceivedTitle(view: WebView?, newTitle: String?) {
                                    val cleaned = newTitle?.trim().orEmpty()
                                    if (cleaned.isNotEmpty() && !cleaned.startsWith("http", ignoreCase = true)) {
                                        pageTitle = cleaned
                                    }
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    if (!url.isNullOrBlank()) currentUrl = url
                                    canGoBack = view?.canGoBack() == true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank()) currentUrl = url
                                    canGoBack = view?.canGoBack() == true
                                    progress = 100
                                    runCatching { CookieManager.getInstance().flush() }
                                    if (view != null) {
                                        injectPageStyles(view, latestIsDark, topInsetDp, bottomInsetDp, viewWidthDp)
                                    }
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val target = request?.url?.toString().orEmpty()
                                    if (target.isEmpty()) return false
                                    val host = runCatching { Uri.parse(target).host.orEmpty() }.getOrDefault("")
                                    if (host == "hrbust.edu.cn" || host.endsWith(".hrbust.edu.cn")) {
                                        return false
                                    }
                                    ExternalLinks.open(context, target)
                                    return true
                                }
                            }

                            webViewRef = this
                            if (resolvedUrl.isNotEmpty()) {
                                loadUrl(resolvedUrl)
                            }
                        }
                    }
                )
            }
        }
    }
}

private fun syncCookiesToWebView(webView: WebView, targetUrl: String) {
    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    cookieManager.setAcceptThirdPartyCookies(webView, true)

    val academicHost = AcademicHttpClient.BASE_URL.toHttpUrlOrNull()?.host.orEmpty()
    val targetHost = targetUrl.toHttpUrlOrNull()?.host.orEmpty()
    val isAcademicTarget = targetHost.isNotEmpty() &&
        (targetHost.equals(academicHost, ignoreCase = true) || targetHost.equals("jwzx.hrbust.edu.cn", ignoreCase = true))
    if (!isAcademicTarget) {
        // 非教务源站（如网上办事大厅 ehall 等）保留 WebView 自身持久化登录态，不做覆盖或清理
        cookieManager.flush()
        return
    }

    val app = BetterHrbustApp.instance
    val cookieJar = app.httpClient.cookieJar
    val canReuseSession = !app.authRepository.isSessionExpired.value && cookieJar.hasSession()
    if (!canReuseSession) {
        // 未登录或会话已过期时不注入应用 Cookie，避免带入失效会话
        val clearHosts = listOfNotNull(
            AcademicHttpClient.BASE_URL.toHttpUrlOrNull(),
            targetUrl.toHttpUrlOrNull()
        ).distinctBy { it.host }
        for (u in clearHosts) {
            val origin = "${u.scheme}://${u.host}/"
            cookieManager.setCookie(origin, "JSESSIONID=; Path=/; Max-Age=0")
            cookieManager.setCookie(origin, "JSESSIONID=; Path=/academic; Max-Age=0")
        }
        cookieManager.flush()
        return
    }

    val urls = listOfNotNull(
        AcademicHttpClient.BASE_URL.toHttpUrlOrNull(),
        targetUrl.toHttpUrlOrNull()
    ).distinct()

    val cookies = urls.flatMap { cookieJar.loadForRequest(it) }
        .distinctBy { Triple(it.name, it.domain, it.path) }

    for (cookie in cookies) {
        val originUrl = "${if (cookie.secure) "https" else "http"}://${cookie.domain}/"
        val setCookieHeader = buildString {
            append("${cookie.name}=${cookie.value}; Path=${cookie.path}")
            if (!cookie.hostOnly) append("; Domain=${cookie.domain}")
            if (cookie.secure) append("; Secure")
            if (cookie.httpOnly) append("; HttpOnly")
        }
        cookieManager.setCookie(originUrl, setCookieHeader)
    }
    cookieManager.flush()
}

private fun injectPageStyles(
    webView: WebView,
    isDark: Boolean,
    topInsetDp: Int,
    bottomInsetDp: Int,
    viewWidthDp: Float
) {
    val darkFlag = if (isDark) "true" else "false"
    webView.evaluateJavascript(
        """
        (function(){
          var w=window.innerWidth||document.documentElement.clientWidth||${viewWidthDp};
          var scale=w/${viewWidthDp};
          var topPx=Math.round(${topInsetDp}*scale);
          var botPx=Math.round(${bottomInsetDp}*scale);
          var isFrameShell=document.body&&getComputedStyle(document.body).overflow==='hidden';
          var id='__bhrbust_insets';
          var s=document.getElementById(id);
          if(!s){
            s=document.createElement('style');
            s.id=id;
            (document.head||document.documentElement).appendChild(s);
          }
          s.textContent='html{'+(isFrameShell?'height:100% !important;':'')+'box-sizing:border-box !important;padding-top:'+topPx+'px !important;padding-bottom:'+botPx+'px !important;scroll-padding-top:'+topPx+'px !important;}';

          var dark=${darkFlag};
          function applyTheme(doc, isRoot){
            if(!doc) return;
            var tid='__bhrbust_theme';
            var ts=doc.getElementById(tid);
            if(!ts){
              ts=doc.createElement('style');
              ts.id=tid;
              (doc.head||doc.documentElement).appendChild(ts);
            }
            if(dark){
              ts.textContent=(isRoot
                ? 'html{color-scheme:dark !important;filter:invert(0.92) hue-rotate(180deg) !important;background-color:#f1eee8 !important;}'
                : 'html{color-scheme:dark !important;}')
                + 'img,video,picture,canvas,svg{filter:invert(1) hue-rotate(180deg) !important;}';
            }else{
              ts.textContent='html{color-scheme:light !important;filter:none !important;}img,video,picture,canvas,svg{filter:none !important;}';
            }
            var frames=doc.querySelectorAll('iframe,frame');
            for(var i=0;i<frames.length;i++){
              try{
                var f=frames[i];
                if(f.contentDocument) applyTheme(f.contentDocument, false);
                if(!f.__bhrbustThemeHooked){
                  f.__bhrbustThemeHooked=true;
                  f.addEventListener('load',function(){
                    try{ if(this.contentDocument) applyTheme(this.contentDocument, false); }catch(_){}
                  });
                }
              }catch(_){}
            }
          }
          applyTheme(document, true);
        })();
        """.trimIndent(),
        null
    )
}
