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
import com.glassous.betterhrbust.core.network.ATrustClient
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.GlassTopBarIconButton
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.glescompose.navigation.LocalSecondaryPageNavigator
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.feature.campusservices.CAMPUS_WEB_SERVICES
import com.glassous.betterhrbust.navigation.WebContainerRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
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

    val startDisconnectEpoch = remember {
        runCatching { BetterHrbustApp.instance.atrustClient.disconnectEpoch() }.getOrDefault(0L)
    }

    BackHandler(enabled = canGoBack) {
        webViewRef?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            val app = runCatching { BetterHrbustApp.instance }.getOrNull()
            val shouldCapture = app != null &&
                app.httpClient.isUsingATrust() &&
                app.atrustClient.disconnectEpoch() == startDisconnectEpoch &&
                app.atrustClient.statusFlow.value.connected
            if (shouldCapture) {
                captureATrustCookiesFromWebViewAsync(expectedDisconnectEpoch = startDisconnectEpoch)
            }
            captureAcademicSessionFromWebViewAsync(currentUrl)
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
                                    val app = runCatching { BetterHrbustApp.instance }.getOrNull()
                                    if (app != null &&
                                        app.httpClient.isUsingATrust() &&
                                        app.atrustClient.disconnectEpoch() == startDisconnectEpoch &&
                                        url != null &&
                                        ATrustClient.isATrustBaseUrl(url)
                                    ) {
                                        captureATrustCookiesFromWebViewAsync(expectedDisconnectEpoch = startDisconnectEpoch)
                                    }
                                    if (!url.isNullOrBlank() && !url.contains("login.jsp", ignoreCase = true)) {
                                        captureAcademicSessionFromWebViewAsync(url)
                                    }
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
                                    // 内置浏览器会话过期跳统一身份认证时，避免落到 aTrust 明文 :1080 CAS 地址
                                    val appForAuth = runCatching { BetterHrbustApp.instance }.getOrNull()
                                    val rewrittenAuth = appForAuth?.atrustClient?.rewriteWebViewAuthUrl(target)
                                    if (rewrittenAuth != null && rewrittenAuth != target) {
                                        view?.loadUrl(rewrittenAuth)
                                        return true
                                    }
                                    if (request?.isForMainFrame != false && tryHardSwitchToPreset(target, view)) {
                                        return true
                                    }
                                    val uri = runCatching { Uri.parse(target) }.getOrNull()
                                    val scheme = uri?.scheme?.lowercase().orEmpty()
                                    val host = uri?.host?.lowercase().orEmpty()
                                    if ((scheme == "http" || scheme == "https") &&
                                        (host == "hrbust.edu.cn" || host.endsWith(".hrbust.edu.cn"))
                                    ) {
                                        return false
                                    }
                                    if (scheme == "http" || scheme == "https") {
                                        ExternalLinks.open(context, target)
                                    }
                                    return true
                                }
                            }

                            webViewRef = this
                            if (resolvedUrl.isNotEmpty()) {
                                syncCookiesToWebViewAsync(this, resolvedUrl) {
                                    if (webViewRef === this) {
                                        loadUrl(resolvedUrl)
                                    }
                                }
                            }
                        }
                    }
                )
            }
        }
    }
}

private val webCookieIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private fun activeAcademicBaseUrl(): String =
    runCatching { BetterHrbustApp.instance.httpClient.currentBaseUrl() }
        .getOrDefault(AcademicHttpClient.BASE_URL)

private fun activeAcademicIndexUrl(): String =
    runCatching { BetterHrbustApp.instance.httpClient.currentIndexUrl() }
        .getOrDefault(AcademicHttpClient.INDEX_URL)

private fun activeATrustPortalOrigin(): String =
    runCatching { BetterHrbustApp.instance.atrustClient.portalOrigin() }
        .getOrDefault(ATrustClient.DEFAULT_PORTAL_BASE)

private fun activeATrustPortalHost(): String =
    activeATrustPortalOrigin().toHttpUrlOrNull()?.host?.lowercase()
        ?: ATrustClient.DEFAULT_PORTAL_HOST

private fun activeATrustAcademicBaseUrl(): String =
    runCatching { BetterHrbustApp.instance.atrustClient.academicBaseUrl() }
        .getOrDefault(AcademicHttpClient.ATRUST_BASE_URL)

private fun activeATrustWebProxyHost(): String =
    activeATrustAcademicBaseUrl().toHttpUrlOrNull()?.host?.lowercase()
        ?: ATrustClient.DEFAULT_WEBPROXY_HOST

private fun HttpUrl.originUrl(): String {
    val isDefaultPort = (scheme == "http" && port == 80) || (scheme == "https" && port == 443)
    return if (isDefaultPort) "$scheme://$host/" else "$scheme://$host:$port/"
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
    val portalHost = activeATrustPortalHost()
    val proxyHost = activeATrustWebProxyHost()
    val proxyBase = activeATrustAcademicBaseUrl()

    // 统一身份认证与 aTrust 零信任门户属于登录鉴权链路，不视为独立预设站点，留在原容器完成登录后回跳
    if (host == "auth.hrbust.edu.cn" || host == portalHost) {
        return null
    }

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

    val currentBase = activeAcademicBaseUrl()
    val currentIndex = activeAcademicIndexUrl()
    val academicHost = currentBase.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
    val isAcademicHost = host == "jwzx.hrbust.edu.cn" ||
        host == proxyHost ||
        (academicHost.isNotEmpty() && host == academicHost)
    if (isAcademicHost) {
        val isAcademicRoot = path == "/" || path == "/academic" || path == "/academic/"
        val resolvedDefault = if (host == proxyHost) {
            "${proxyBase.trimEnd('/')}/index_new.jsp"
        } else {
            currentIndex
        }
        return PresetWebRoute(
            id = "academic",
            title = "教务源站",
            defaultUrl = resolvedDefault,
            useDefaultUrl = isAcademicRoot
        )
    }

    return null
}

/** 教务根路径 `/academic/` 会无条件 302 跳转至登录页，统一规范为门户入口 `index_new.jsp`。 */
private fun normalizeAcademicEntryUrl(url: String): String {
    val parsed = url.toHttpUrlOrNull() ?: return url
    val host = parsed.host.lowercase()
    val proxyHost = activeATrustWebProxyHost()
    val proxyBase = activeATrustAcademicBaseUrl()
    val academicHost = activeAcademicBaseUrl().toHttpUrlOrNull()?.host?.lowercase().orEmpty()
    val isAcademicHost = host == "jwzx.hrbust.edu.cn" ||
        host == proxyHost ||
        (academicHost.isNotEmpty() && host == academicHost)
    if (!isAcademicHost) return url
    val path = parsed.encodedPath.lowercase()
    return if (path == "/" || path == "/academic" || path == "/academic/") {
        if (host == proxyHost) {
            "${proxyBase.trimEnd('/')}/index_new.jsp"
        } else {
            activeAcademicIndexUrl()
        }
    } else {
        url
    }
}

private fun readATrustCookieHeadersFromWebView(): List<Pair<HttpUrl, String>> {
    val cookieManager = runCatching { CookieManager.getInstance() }.getOrNull() ?: return emptyList()
    val portalUrl = activeATrustPortalOrigin().toHttpUrlOrNull()
    val proxyUrl = activeATrustAcademicBaseUrl().toHttpUrlOrNull()
    val result = mutableListOf<Pair<HttpUrl, String>>()
    val seenHeaders = mutableSetOf<String>()
    fun addIfPresent(url: HttpUrl, queryUrl: String) {
        val header = cookieManager.getCookie(queryUrl)?.takeIf { it.isNotBlank() } ?: return
        val key = "${url.host.lowercase()}|$header"
        if (seenHeaders.add(key)) {
            result.add(url to header)
        }
    }
    if (portalUrl != null) {
        val origin = portalUrl.toString().trimEnd('/')
        addIfPresent(portalUrl, origin)
        addIfPresent(portalUrl, "$origin/")
        addIfPresent(portalUrl, "$origin/portal/")
        addIfPresent(portalUrl, "$origin/passport/v1/public/authConfig")
        addIfPresent(portalUrl, "$origin/passport/v1/user/onlineInfo")
        addIfPresent(portalUrl, "$origin/controller/v1/public/verify")
    }
    if (proxyUrl != null) {
        addIfPresent(proxyUrl, proxyUrl.originUrl())
        addIfPresent(proxyUrl, proxyUrl.toString())
    }
    return result
}

private fun importATrustCookieHeaders(
    headers: List<Pair<HttpUrl, String>>,
    expectedDisconnectEpoch: Long?
): Boolean {
    if (headers.isEmpty()) return false
    val app = runCatching { BetterHrbustApp.instance }.getOrNull() ?: return false
    if (expectedDisconnectEpoch != null && app.atrustClient.disconnectEpoch() != expectedDisconnectEpoch) {
        return false
    }
    val portalHost = activeATrustPortalHost()
    val jar = app.atrustCookieJar
    var imported = 0
    for ((url, header) in headers) {
        imported += jar.importFromCookieHeader(url, header, parentDomain = portalHost)
    }
    if (imported > 0) {
        if (expectedDisconnectEpoch != null && app.atrustClient.disconnectEpoch() != expectedDisconnectEpoch) {
            return false
        }
        app.atrustClient.refreshLocalStatus("已从内置浏览器同步 aTrust 会话")
    }
    return imported > 0
}

/**
 * 当用户在内置 WebView（如「教务源站」或 aTrust 浏览器）中登录教务在线时，
 * 回流有效 `JSESSIONID` 到原生 [SessionCookieJar]，以便退出浏览器后直接同步数据。
 */
internal fun captureAcademicSessionFromWebViewAsync(pageUrl: String? = null) {
    val cookieManager = runCatching { CookieManager.getInstance() }.getOrNull() ?: return
    val currentBase = activeAcademicBaseUrl()
    val candidates = listOfNotNull(
        pageUrl?.takeIf { it.isNotBlank() }?.toHttpUrlOrNull(),
        currentBase.toHttpUrlOrNull(),
        activeATrustAcademicBaseUrl().toHttpUrlOrNull(),
        AcademicHttpClient.OFFICIAL_BASE_URL.toHttpUrlOrNull()
    ).distinctBy { it.host.lowercase() }

    val extracted = mutableListOf<Pair<String, String>>()
    for (u in candidates) {
        val host = u.host.lowercase()
        val isAcademicHost = host == "jwzx.hrbust.edu.cn" ||
            host == activeATrustWebProxyHost() ||
            host == currentBase.toHttpUrlOrNull()?.host?.lowercase()
        if (!isAcademicHost) continue
        val header = cookieManager.getCookie("${u.originUrl()}academic/")
            ?: cookieManager.getCookie(u.toString())
            ?: cookieManager.getCookie(u.originUrl())
            ?: continue
        val jsid = header.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("JSESSIONID=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.trim()
            .orEmpty()
        if (jsid.isNotBlank()) {
            extracted.add(u.host to jsid)
        }
    }
    if (extracted.isEmpty()) return

    webCookieIoScope.launch {
        val app = runCatching { BetterHrbustApp.instance }.getOrNull() ?: return@launch
        val jar = app.httpClient.cookieJar
        for ((host, jsid) in extracted) {
            val existing = jar.getJSessionId(host)
            if (existing.isNullOrBlank() || (app.authRepository.isSessionExpired.value && existing != jsid)) {
                jar.setJSessionId(host, jsid)
            }
        }
    }
}

/**
 * 在主线程读取 WebView `CookieManager` Cookie，在后台 IO 线程持久化到 [ATrustCookieJar]。
 */
internal fun captureATrustCookiesFromWebViewAsync(
    expectedDisconnectEpoch: Long? = null,
    onDone: ((Boolean) -> Unit)? = null
) {
    val headers = runCatching { readATrustCookieHeadersFromWebView() }.getOrDefault(emptyList())
    webCookieIoScope.launch {
        runCatching { CookieManager.getInstance().flush() }
        val imported = importATrustCookieHeaders(headers, expectedDisconnectEpoch)
        if (onDone != null) {
            withContext(Dispatchers.Main) { onDone(imported) }
        }
    }
}

/** 在 IO 线程执行挂起式 WebView aTrust Cookie 回流，避免阻塞主线程。 */
internal suspend fun captureATrustCookiesFromWebViewSuspend(
    expectedDisconnectEpoch: Long? = null
): Boolean {
    val headers = withContext(Dispatchers.Main) {
        runCatching { readATrustCookieHeadersFromWebView() }.getOrDefault(emptyList())
    }
    return withContext(Dispatchers.IO) {
        runCatching { CookieManager.getInstance().flush() }
        importATrustCookieHeaders(headers, expectedDisconnectEpoch)
    }
}

/** 在 IO 线程读取原生 [ATrustCookieJar] Cookie 并切回主线程写入 WebView CookieManager。 */
internal fun pushATrustCookiesToWebViewAsync(
    webView: WebView,
    onDone: (() -> Unit)? = null
) {
    val app = runCatching { BetterHrbustApp.instance }.getOrNull() ?: run {
        onDone?.invoke()
        return
    }
    webCookieIoScope.launch {
        val cookies = app.atrustCookieJar.exportCookies()
        withContext(Dispatchers.Main) {
            runCatching {
                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(webView, true)
                for (cookie in cookies) {
                    val scheme = if (cookie.secure) "https" else "http"
                    val originUrl = "$scheme://${cookie.domain}/"
                    val setCookieHeader = buildString {
                        append("${cookie.name}=${cookie.value}; Path=${cookie.path}")
                        if (!cookie.hostOnly) append("; Domain=${cookie.domain}")
                        if (cookie.secure) append("; Secure")
                        if (cookie.httpOnly) append("; HttpOnly")
                    }
                    cookieManager.setCookie(originUrl, setCookieHeader)
                }
            }
            onDone?.invoke()
        }
    }
}

private fun applyCookiesSequentially(
    cookieManager: CookieManager,
    items: List<Pair<String, String>>,
    onComplete: () -> Unit
) {
    if (items.isEmpty()) {
        onComplete()
        return
    }
    var remaining = items.size
    val done = java.util.concurrent.atomic.AtomicBoolean(false)
    val callback = android.webkit.ValueCallback<Boolean> {
        remaining -= 1
        if (remaining <= 0 && done.compareAndSet(false, true)) {
            onComplete()
        }
    }
    for ((url, header) in items) {
        cookieManager.setCookie(url, header, callback)
    }
}

private fun syncCookiesToWebViewAsync(
    webView: WebView,
    targetUrl: String,
    onDone: () -> Unit
) {
    val currentBase = activeAcademicBaseUrl()
    val currentIndex = activeAcademicIndexUrl()
    val proxyHost = activeATrustWebProxyHost()
    val academicHost = currentBase.toHttpUrlOrNull()?.host.orEmpty()
    val targetHost = targetUrl.toHttpUrlOrNull()?.host.orEmpty()
    val isATrustTarget = targetHost.isNotEmpty() && ATrustClient.isATrustHost(targetHost)
    val isAcademicTarget = targetHost.isNotEmpty() && (
        targetHost.equals(academicHost, ignoreCase = true) ||
            targetHost.equals("jwzx.hrbust.edu.cn", ignoreCase = true) ||
            targetHost.equals(proxyHost, ignoreCase = true)
        )
    val app = BetterHrbustApp.instance

    webCookieIoScope.launch {
        val atrustCookies = if (isATrustTarget && app.httpClient.isUsingATrust()) {
            app.atrustCookieJar.exportCookies()
        } else {
            emptyList()
        }
        val canReuseSession = isAcademicTarget &&
            !app.authRepository.isSessionExpired.value &&
            app.httpClient.hasActiveSession(targetHost)
        val academicCookies = if (canReuseSession) {
            val directUrls = listOfNotNull(
                currentIndex.toHttpUrlOrNull(),
                currentBase.toHttpUrlOrNull(),
                targetUrl.toHttpUrlOrNull()
            ).filter { it.host.equals(targetHost, ignoreCase = true) }.distinct()
            val direct = directUrls.flatMap { app.httpClient.cookieJar.loadForRequest(it) }
                .distinctBy { Triple(it.name, it.domain, it.path) }
            // 与 AcademicHttpClient.loadAcademicCookiesWithOfficialPair 一致：
            // 当前主机已有 JSESSIONID 时绝不用配对主机（如旧 aTrust 代理会话）覆盖，仅在缺失时回退。
            if (direct.any { it.name.equals("JSESSIONID", ignoreCase = true) }) {
                direct
            } else {
                val pairedUrl = AcademicHttpClient.pairedOfficialAcademicHost(targetHost)?.let { paired ->
                    targetUrl.toHttpUrlOrNull()?.newBuilder()?.host(paired)?.build()
                }
                val paired = pairedUrl?.let { app.httpClient.cookieJar.loadForRequest(it) }.orEmpty()
                (paired + direct).distinctBy { Triple(it.name, it.domain, it.path) }
            }
        } else {
            emptyList()
        }

        val deletions = mutableListOf<Pair<String, String>>()
        if (isAcademicTarget) {
            val clearHosts = listOfNotNull(
                currentBase.toHttpUrlOrNull(),
                targetUrl.toHttpUrlOrNull()
            ).distinctBy { it.host }
            // 先清理可能残留的旧路径 JSESSIONID，避免 WebView 携带重复 Cookie 被服务端踢回登录页
            for (u in clearHosts) {
                val origin = u.originUrl()
                deletions.add(origin to "JSESSIONID=; Path=/; Max-Age=0")
                deletions.add(origin to "JSESSIONID=; Path=/academic; Max-Age=0")
                deletions.add(origin to "JSESSIONID=; Path=/academic/; Max-Age=0")
            }
        }

        val insertions = mutableListOf<Pair<String, String>>()
        for (cookie in atrustCookies) {
            val scheme = if (cookie.secure) "https" else "http"
            val originUrl = "$scheme://${cookie.domain}/"
            val setCookieHeader = buildString {
                append("${cookie.name}=${cookie.value}; Path=${cookie.path}")
                if (!cookie.hostOnly) append("; Domain=${cookie.domain}")
                if (cookie.secure) append("; Secure")
                if (cookie.httpOnly) append("; HttpOnly")
            }
            insertions.add(originUrl to setCookieHeader)
        }
        if (isAcademicTarget && canReuseSession) {
            val targetParsed = targetUrl.toHttpUrlOrNull()
            for (cookie in academicCookies) {
                val isPairedCookie = targetParsed != null &&
                    !targetParsed.host.equals(cookie.domain, ignoreCase = true) &&
                    AcademicHttpClient.pairedOfficialAcademicHost(targetParsed.host)
                        ?.equals(cookie.domain, ignoreCase = true) == true
                val originUrl = if (isPairedCookie && targetParsed != null) {
                    targetParsed.originUrl()
                } else {
                    val nonDefaultPort = targetParsed?.takeIf {
                        it.host.equals(cookie.domain, ignoreCase = true) &&
                            !((it.scheme == "http" && it.port == 80) || (it.scheme == "https" && it.port == 443))
                    }?.port
                    if (nonDefaultPort != null) {
                        "${if (cookie.secure) "https" else "http"}://${cookie.domain}:$nonDefaultPort/"
                    } else {
                        "${if (cookie.secure) "https" else "http"}://${cookie.domain}/"
                    }
                }
                val setCookieHeader = buildString {
                    append("${cookie.name}=${cookie.value}; Path=${cookie.path}")
                    if (!cookie.hostOnly && !isPairedCookie) append("; Domain=${cookie.domain}")
                    if (cookie.secure && !isPairedCookie) append("; Secure")
                    if (cookie.httpOnly) append("; HttpOnly")
                }
                insertions.add(originUrl to setCookieHeader)
            }
        }

        withContext(Dispatchers.Main) {
            val finish = {
                runCatching { CookieManager.getInstance().flush() }
                onDone()
            }
            val cm = runCatching { CookieManager.getInstance() }.getOrNull()
            if (cm == null) {
                finish()
                return@withContext
            }
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(webView, true)
            // 严格串行：等待所有旧 JSESSIONID 删除完成后再写入新 Cookie 并 flush，避免异步竞态导致未带入登录态
            applyCookiesSequentially(cm, deletions) {
                applyCookiesSequentially(cm, insertions) {
                    finish()
                }
            }
        }
    }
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
