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
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.glassous.betterhrbust.core.ui.components.LocalSecondaryPageNavigator
import com.glassous.betterhrbust.core.ui.components.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.feature.campusservices.CAMPUS_WEB_SERVICES
import com.glassous.betterhrbust.navigation.WebContainerRoute
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 内置 Web 容器页面。
 *
 * - 使用 [PageBackdropBox] + [FixedPageTopBar]：顶栏标题固定使用预设页面标题，
 *   并在顶栏右侧提供「用默认浏览器打开」纯图标按钮；
 * - 下层 [WebView] 铺满全屏并穿透至系统状态栏与底部导航栏区域，同时通过 JS 注入
 *   为普通文档流与固定/吸顶顶栏统一添加顶部让位，避免被应用顶栏遮挡；
 * - 页面内跳转或重定向命中其他校内预设站点时，直接硬切栈顶路由；
 * - 加载前按目标站点同步 Cookie（教务源站带入教务会话，网上办事大厅等保留持久化登录态）。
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
    val secondaryNavigator = LocalSecondaryPageNavigator.current
    val latestSecondaryNavigator by rememberUpdatedState(secondaryNavigator)
    val resolvedUrl = remember(url) { normalizeAcademicEntryUrl(ExternalLinks.absoluteUrl(url)) }
    val pageTitle = remember(title) { title.ifBlank { "教务原站" } }
    val currentPresetId = remember(resolvedUrl) { matchPresetWebRoute(resolvedUrl)?.id }
    var currentUrl by remember(resolvedUrl) { mutableStateOf(resolvedUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var routeSwitched by remember(resolvedUrl) { mutableStateOf(false) }

    val webBackground = MaterialTheme.colorScheme.background.toArgb()
    val topInsetDp = pageTopBarTopPadding().value.toInt()
    val bottomInsetDp = (LocalBottomContentInset.current + 16.dp).value.toInt()
    var lastViewWidthDp by remember { mutableStateOf(360f) }
    val latestTopInsetDp by rememberUpdatedState(topInsetDp)
    val latestBottomInsetDp by rememberUpdatedState(bottomInsetDp)
    val latestViewWidthDp by rememberUpdatedState(lastViewWidthDp)

    LaunchedEffect(topInsetDp, bottomInsetDp, lastViewWidthDp) {
        webViewRef?.let { wv ->
            injectPageInsets(wv, topInsetDp, bottomInsetDp, lastViewWidthDp)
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

    fun tryHardSwitchToPreset(targetUrl: String, webView: WebView?): Boolean {
        if (routeSwitched || targetUrl.isBlank()) return false
        val preset = matchPresetWebRoute(targetUrl) ?: return false
        if (preset.id == currentPresetId) return false
        val navigator = latestSecondaryNavigator ?: return false
        routeSwitched = true
        webView?.stopLoading()
        val destinationUrl = if (preset.useDefaultUrl) preset.defaultUrl else targetUrl
        navigator.replaceTop(
            WebContainerRoute(url = destinationUrl, title = preset.title),
            null
        )
        return true
    }

    // 本页局部停用液态玻璃（切为无玻璃不透明材质），避免 WebView 采样开销且不影响其他页面
    CompositionLocalProvider(LocalLiquidGlassEnabled provides false) {
        PageBackdropBox(
            modifier = modifier.fillMaxSize(),
            topBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FixedPageTopBar(
                        title = pageTitle,
                        onBack = onBack,
                        actions = {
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
                                private var lastInjectedProgress = 0
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                    if (newProgress < lastInjectedProgress) {
                                        lastInjectedProgress = 0
                                    }
                                    if (view != null && newProgress >= 30 && newProgress - lastInjectedProgress >= 25) {
                                        lastInjectedProgress = newProgress
                                        injectPageInsets(
                                            view,
                                            latestTopInsetDp,
                                            latestBottomInsetDp,
                                            latestViewWidthDp
                                        )
                                    }
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    if (!url.isNullOrBlank()) {
                                        if (tryHardSwitchToPreset(url, view)) return
                                        currentUrl = url
                                    }
                                    canGoBack = view?.canGoBack() == true
                                }

                                override fun onPageCommitVisible(view: WebView?, url: String?) {
                                    super.onPageCommitVisible(view, url)
                                    if (view != null) {
                                        injectPageInsets(
                                            view,
                                            latestTopInsetDp,
                                            latestBottomInsetDp,
                                            latestViewWidthDp
                                        )
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank()) currentUrl = url
                                    canGoBack = view?.canGoBack() == true
                                    progress = 100
                                    runCatching { CookieManager.getInstance().flush() }
                                    if (view != null) {
                                        injectPageInsets(
                                            view,
                                            latestTopInsetDp,
                                            latestBottomInsetDp,
                                            latestViewWidthDp
                                        )
                                    }
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val target = request?.url?.toString().orEmpty()
                                    if (target.isEmpty()) return false
                                    if (request?.isForMainFrame != false && tryHardSwitchToPreset(target, view)) {
                                        return true
                                    }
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

internal data class PresetWebRoute(
    val id: String,
    val title: String,
    val defaultUrl: String,
    val useDefaultUrl: Boolean = false
)

internal fun matchPresetWebRoute(targetUrl: String): PresetWebRoute? {
    val parsed = targetUrl.toHttpUrlOrNull() ?: return null
    val host = parsed.host.lowercase()
    val path = parsed.encodedPath.lowercase()

    // 统一身份认证属于登录鉴权链路，不视为独立预设站点，留在原容器完成登录后回跳
    if (host == "auth.hrbust.edu.cn") return null

    // 官网顶部的「网上办事大厅」中转页（meta refresh -> ehall.hrbust.edu.cn）
    if (host == "www.hrbust.edu.cn" && path == "/rd/ehall.htm") {
        val ehall = CAMPUS_WEB_SERVICES.firstOrNull { it.id == "ehall" }
        if (ehall != null) {
            return PresetWebRoute(
                id = ehall.id,
                title = ehall.name,
                defaultUrl = ehall.url,
                useDefaultUrl = true
            )
        }
    }

    for (service in CAMPUS_WEB_SERVICES) {
        val serviceHost = service.url.toHttpUrlOrNull()?.host?.lowercase() ?: continue
        if (host == serviceHost) {
            return PresetWebRoute(
                id = service.id,
                title = service.name,
                defaultUrl = service.url
            )
        }
    }

    val academicHost = AcademicHttpClient.BASE_URL.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
    if (host == "jwzx.hrbust.edu.cn" || (academicHost.isNotEmpty() && host == academicHost)) {
        val isAcademicRoot = path == "/" || path == "/academic" || path == "/academic/"
        return PresetWebRoute(
            id = "academic",
            title = "教务源站",
            defaultUrl = AcademicHttpClient.INDEX_URL,
            useDefaultUrl = isAcademicRoot
        )
    }

    return null
}

/** 教务根路径 `/academic/` 会无条件 302 跳转至登录页，统一规范为门户入口 `index_new.jsp`。 */
private fun normalizeAcademicEntryUrl(url: String): String {
    val parsed = url.toHttpUrlOrNull() ?: return url
    val host = parsed.host.lowercase()
    val academicHost = AcademicHttpClient.BASE_URL.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
    val isAcademicHost = host == "jwzx.hrbust.edu.cn" || (academicHost.isNotEmpty() && host == academicHost)
    if (!isAcademicHost) return url
    val path = parsed.encodedPath.lowercase()
    return if (path == "/" || path == "/academic" || path == "/academic/") {
        AcademicHttpClient.INDEX_URL
    } else {
        url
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
    val clearHosts = listOfNotNull(
        AcademicHttpClient.BASE_URL.toHttpUrlOrNull(),
        targetUrl.toHttpUrlOrNull()
    ).distinctBy { it.host }
    // 先清理可能残留的旧路径 JSESSIONID，避免 WebView 携带重复 Cookie 被服务端踢回登录页
    for (u in clearHosts) {
        val origin = "${u.scheme}://${u.host}/"
        cookieManager.setCookie(origin, "JSESSIONID=; Path=/; Max-Age=0")
        cookieManager.setCookie(origin, "JSESSIONID=; Path=/academic; Max-Age=0")
        cookieManager.setCookie(origin, "JSESSIONID=; Path=/academic/; Max-Age=0")
    }
    if (!canReuseSession) {
        // 未登录或会话已过期时不注入应用 Cookie，避免带入失效会话
        cookieManager.flush()
        return
    }

    val urls = listOfNotNull(
        AcademicHttpClient.INDEX_URL.toHttpUrlOrNull(),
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

private fun injectPageInsets(
    webView: WebView,
    topInsetDp: Int,
    bottomInsetDp: Int,
    viewWidthDp: Float
) {
    val safeWidthDp = viewWidthDp.coerceAtLeast(1f)
    webView.evaluateJavascript(
        """
        (function(){
          var vw=${safeWidthDp};
          var w=window.innerWidth||document.documentElement.clientWidth||vw;
          var scale=Math.max(1,w/vw);
          var topPx=Math.round(${topInsetDp}*scale);
          var botPx=Math.round(${bottomInsetDp}*scale);
          var body=document.body;
          var isFrameShell=body&&(body.tagName==='FRAMESET'||getComputedStyle(body).overflow==='hidden');
          var id='__bhrbust_insets';
          var s=document.getElementById(id);
          if(!s){
            s=document.createElement('style');
            s.id=id;
            (document.head||document.documentElement).appendChild(s);
          }
          s.textContent='html{'+(isFrameShell?'height:100% !important;':'')+'box-sizing:border-box !important;padding-top:'+topPx+'px !important;padding-bottom:'+botPx+'px !important;scroll-padding-top:'+topPx+'px !important;}'
            +'.m_header_box,#m_header{top:'+topPx+'px !important;}'
            +'#m_nav{top:'+topPx+'px !important;height:calc(100vh - '+topPx+'px) !important;}'
            +'body#bg[style*="fixed"]{top:'+topPx+'px !important;height:calc(100% - '+topPx+'px) !important;box-sizing:border-box !important;}';

          function setImp(el,prop,val){
            if(el.style.getPropertyValue(prop)!==val||el.style.getPropertyPriority(prop)!=='important'){
              el.style.setProperty(prop,val,'important');
            }
          }

          function shiftFixedTop(){
            var b=document.body;
            if(!b) return;
            var vh=window.innerHeight||document.documentElement.clientHeight||0;
            var bcs=getComputedStyle(b);
            if(bcs.position==='fixed'){
              setImp(b,'top',topPx+'px');
              setImp(b,'height','calc(100% - '+topPx+'px)');
              setImp(b,'box-sizing','border-box');
            }
            var all=b.getElementsByTagName('*');
            for(var i=0;i<all.length;i++){
              var el=all[i];
              if(!el||!el.style) continue;
              var cs=getComputedStyle(el);
              var pos=cs.position;
              if(pos!=='fixed'&&pos!=='sticky') continue;
              if(cs.top==='auto'&&cs.bottom!=='auto') continue;
              var rect=el.getBoundingClientRect();
              var origTop;
              if(el.dataset&&el.dataset.bhrbustOrigTop!==undefined){
                origTop=parseFloat(el.dataset.bhrbustOrigTop);
              }else{
                origTop=(cs.top!=='auto')?parseFloat(cs.top):rect.top;
                if(isNaN(origTop)||origTop<0||origTop>=topPx) continue;
                if(pos==='sticky'&&rect.top>=topPx-1) continue;
                if(el.dataset) el.dataset.bhrbustOrigTop=String(origTop);
              }
              if(isNaN(origTop)||origTop<0||origTop>=topPx) continue;
              var targetTop=Math.round(origTop+topPx);
              setImp(el,'top',targetTop+'px');
              var isFullHeight=(cs.bottom==='0px')||(vh>0&&rect.height>=vh*0.85);
              if(pos==='fixed'&&isFullHeight){
                setImp(el,'height','calc(100vh - '+targetTop+'px)');
              }
            }
          }

          shiftFixedTop();
          window.__bhrbustShiftFixedTop=shiftFixedTop;
          if(!window.__bhrbustInsetHooked){
            window.__bhrbustInsetHooked=true;
            var timer=null;
            var schedule=function(){
              if(timer) return;
              timer=setTimeout(function(){
                timer=null;
                if(window.__bhrbustShiftFixedTop) window.__bhrbustShiftFixedTop();
              },100);
            };
            window.addEventListener('DOMContentLoaded',schedule,{passive:true});
            window.addEventListener('load',schedule,{passive:true});
            window.addEventListener('resize',schedule,{passive:true});
            window.addEventListener('hashchange',schedule,{passive:true});
            window.addEventListener('popstate',schedule,{passive:true});
            var attachObserver=function(){
              if(window.__bhrbustObserverAttached||!window.MutationObserver||!document.body) return;
              window.__bhrbustObserverAttached=true;
              new MutationObserver(schedule).observe(document.body,{childList:true,subtree:true,attributes:true,attributeFilter:['class','style']});
            };
            attachObserver();
            if(!window.__bhrbustObserverAttached){
              window.addEventListener('DOMContentLoaded',attachObserver,{passive:true});
            }
          }
        })();
        """.trimIndent(),
        null
    )
}
