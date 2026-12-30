package com.glassous.betterhrbust.feature.nekohub

import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.feature.onboarding.GuideHint
import com.glassous.betterhrbust.feature.onboarding.GuidePage
import com.glassous.betterhrbust.feature.onboarding.guideHighlight
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.R
import com.glassous.betterhrbust.core.model.AuthState
import com.glassous.betterhrbust.core.oauth.OAuthManager
import com.glassous.betterhrbust.core.oauth.OAuthProtocol
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.betterhrbust.core.util.ExternalLinks
import kotlinx.coroutines.launch

private const val BETTERHRBUST_ANDROID_UA_MARKER = "BetterHRBUST-Android"
private const val ANDROID_LEADING_AVOID_DP = 50

private sealed interface NekoHubOAuthCardState {
    data object Hidden : NekoHubOAuthCardState
    data class Verifying(val request: OAuthProtocol.AuthRequest) : NekoHubOAuthCardState
    data class Unauthenticated(
        val request: OAuthProtocol.AuthRequest,
        val detail: String = ""
    ) : NekoHubOAuthCardState
    data class Consent(
        val request: OAuthProtocol.AuthRequest,
        val identity: OAuthProtocol.StudentIdentity,
        val signError: String = ""
    ) : NekoHubOAuthCardState
    data class Error(val message: String) : NekoHubOAuthCardState
}

private class NekoHubAndroidBridge(
    private val oauthManager: OAuthManager,
    private val studentIdProvider: () -> String,
    private val onShellBackVisibilityChange: (Boolean) -> Unit
) {
    @JavascriptInterface
    fun getPlatform(): String = "android"

    /**
     * 网页回报外壳左上角原生返回按钮是否显示。
     *
     * 注意：JS 桥运行在 WebView 的后台线程，回调方需自行切回主线程。
     */
    @JavascriptInterface
    fun setShellBackVisible(visible: Boolean) {
        onShellBackVisibilityChange(visible)
    }

    @JavascriptInterface
    fun getClientDetectToken(): String {
        val sid = studentIdProvider().trim()
        if (sid.isEmpty()) return ""
        return oauthManager.signClientAssertion(
            studentId = sid,
            purpose = OAuthProtocol.PURPOSE_CLIENT_DETECT
        ).getOrDefault("")
    }

    @JavascriptInterface
    fun getQuickLoginToken(): String {
        val sid = studentIdProvider().trim()
        if (sid.isEmpty()) return ""
        return oauthManager.signClientAssertion(
            studentId = sid,
            purpose = OAuthProtocol.PURPOSE_QUICK_LOGIN
        ).getOrDefault("")
    }
}

/**
 * NekoHub 独立普通页面。
 *
 * - 直接承载 `https://hrbustnekohub.vodyanitsa.top`，不使用通用内置浏览器样式；
 * - 顶栏为全透明且内容穿透至系统状态栏，不显示标题与刷新按钮，左上角提供关闭按钮；
 * - 向网页注入仅 BetterHRBUST Android 生效的顶栏适配参数与桥接能力，
 *   让 NekoHub 网页顶栏控件直接落位到应用顶栏内并避让左侧关闭按钮；
 * - 进入页面时展示 M3E 加载动画，首屏就绪后平滑淡出；
 * - 页面内发起 `betterhrbust://...` 学生身份验证时，不跳出外部浏览器，
 *   直接在本页弹出授权卡片；同意后直接在本页 WebView 内完成回调验证。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun NekoHubScreen(
    onBack: () -> Unit,
    onGoLogin: () -> Unit,
    onReLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val english = isEnglish()
    val app = remember { BetterHrbustApp.instance }
    val oauthManager = remember { app.oauthManager }
    val authRepo = remember { app.authRepository }
    val authState by authRepo.authState.collectAsState(initial = AuthState.Unauthenticated)
    val isSessionExpired by authRepo.isSessionExpired.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    val loggedInStudentId = when (val st = authState) {
        is AuthState.Authenticated -> st.username.trim().ifBlank { st.studentId.trim() }
        else -> ""
    }
    val latestStudentId by rememberUpdatedState(loggedInStudentId)

    val statusBarTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().value.toInt()
    val navBarBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().value.toInt()
    val latestTopDp by rememberUpdatedState(statusBarTopDp)
    val latestBottomDp by rememberUpdatedState(navBarBottomDp)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var initialLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    GuideHint(GuidePage.NEKOHUB, if (loadError == null) {
        L("可浏览学习资料，按需在站内登录并验证学生身份。点左上角关闭。", "Browse shared study materials and verify your student identity if needed. Tap close at top left.")
    } else L("社区暂时无法打开，可重试或直接继续导览。", "Unable to open NekoHub right now. Retry or continue the guide."))
    var canGoBack by remember { mutableStateOf(false) }
    // 网页回报的外壳返回按钮可见性；默认显示，旧版网页未回报时保持现状。
    var shellBackVisible by remember { mutableStateOf(true) }

    // 入口 HTML 未设置 Cache-Control，WebView 会按启发式规则缓存上次部署的 index.html，
    // 导致网页更新后内部仍是旧前端；每次进入页面用时间戳破缓存，静态资源仍走正常缓存。
    val entryUrl = remember {
        val base = OAuthManager.NEKOHUB_URL
        val separator = if (base.contains('?')) '&' else '?'
        "$base${separator}_t=${System.currentTimeMillis()}"
    }

    var oauthCardState by remember { mutableStateOf<NekoHubOAuthCardState>(NekoHubOAuthCardState.Hidden) }
    var pendingRequestForReLogin by remember { mutableStateOf<OAuthProtocol.AuthRequest?>(null) }
    var pendingFilePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFilePathCallback
        pendingFilePathCallback = null
        if (callback == null) return@rememberLauncherForActivityResult

        val data = result.data
        val uris: Array<Uri>? = if (result.resultCode == Activity.RESULT_OK && data != null) {
            val clip = data.clipData
            if (clip != null && clip.itemCount > 0) {
                Array(clip.itemCount) { index -> clip.getItemAt(index).uri }
            } else {
                data.data?.let { arrayOf(it) }
                    ?: WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
            }
        } else {
            null
        }
        callback.onReceiveValue(uris?.takeIf { it.isNotEmpty() })
    }

    fun injectAndroidLayoutTailoring(view: WebView?, notifyBridge: Boolean = false) {
        if (view == null) return
        val top = latestTopDp
        val bottom = latestBottomDp
        // 原生返回按钮隐藏时不再需要避让留白，网页顶栏控件回到常规位置。
        val leadingAvoid = if (shellBackVisible) ANDROID_LEADING_AVOID_DP else 0
        val script = buildString {
            append("(function(){try{")
            append("var d=document.documentElement;")
            append("d.classList.add('bth-android');")
            append("d.style.setProperty('--bth-android-top-inset','${top}px');")
            append("d.style.setProperty('--bth-android-leading-avoid','${leadingAvoid}px');")
            append("d.style.setProperty('--bth-android-bottom-inset','${bottom}px');")
            if (notifyBridge) {
                append("window.dispatchEvent(new CustomEvent('betterhrbust:bridge-ready'));")
            }
            append("}catch(_){}})();")
        }
        view.evaluateJavascript(script, null)
    }

    fun startVerification(request: OAuthProtocol.AuthRequest) {
        pendingRequestForReLogin = null
        oauthCardState = NekoHubOAuthCardState.Verifying(request)
        coroutineScope.launch {
            oauthCardState = when (val outcome = oauthManager.verifyRequestLive(request)) {
                is OAuthManager.CheckOutcome.Ready ->
                    NekoHubOAuthCardState.Consent(outcome.request, outcome.identity)
                is OAuthManager.CheckOutcome.Unauthenticated ->
                    NekoHubOAuthCardState.Unauthenticated(outcome.request, outcome.detail)
                is OAuthManager.CheckOutcome.UntrustedOrigin ->
                    NekoHubOAuthCardState.Error(AppLocale.tr(context, "已拦截不受信任的回调来源：${outcome.host}", "Blocked untrusted callback origin: ${outcome.host}"))
            }
        }
    }

    fun handleBetterHrbustUrl(rawUrl: String) {
        val parsed = OAuthProtocol.parseAuthUrl(rawUrl)
        parsed.onSuccess { req ->
            startVerification(req)
        }.onFailure { err ->
            oauthCardState = NekoHubOAuthCardState.Error(
                AppLocale.tr(context, "无法解析身份认证请求：${err.message ?: "参数无效"}", "Failed to parse auth request: ${err.message ?: "Invalid parameters"}")
            )
        }
    }

    LaunchedEffect(statusBarTopDp, navBarBottomDp, loggedInStudentId) {
        injectAndroidLayoutTailoring(webViewRef, notifyBridge = loggedInStudentId.isNotEmpty())
    }

    // 网页回报的可见性变化即时写回页面，让顶栏避让留白随之过渡。
    LaunchedEffect(shellBackVisible) {
        injectAndroidLayoutTailoring(webViewRef)
    }

    // 用户在未登录卡片点击“重新登录”并完成登录后，自动续接身份核验
    var previousExpired by remember { mutableStateOf(isSessionExpired) }
    LaunchedEffect(isSessionExpired, authState) {
        val pending = pendingRequestForReLogin
        if (pending != null && previousExpired && !isSessionExpired && authState is AuthState.Authenticated) {
            startVerification(pending)
        }
        previousExpired = isSessionExpired
    }

    BackHandler(enabled = oauthCardState !is NekoHubOAuthCardState.Hidden || canGoBack) {
        when {
            oauthCardState !is NekoHubOAuthCardState.Hidden -> {
                pendingRequestForReLogin = null
                oauthCardState = NekoHubOAuthCardState.Hidden
            }
            canGoBack -> webViewRef?.goBack()
            else -> onBack()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFilePathCallback?.onReceiveValue(null)
            pendingFilePathCallback = null
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("BetterHRBUSTAndroidBridge")
                destroy()
            }
            webViewRef = null
        }
    }

    CompositionLocalProvider(LocalLiquidGlassEnabled provides false) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .imePadding()
        ) {
            // 底层 WebView：内容全屏穿透至系统状态栏与底部导航栏
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            val baseUa = userAgentString.orEmpty()
                            if (!baseUa.contains(BETTERHRBUST_ANDROID_UA_MARKER)) {
                                userAgentString = "$baseUa $BETTERHRBUST_ANDROID_UA_MARKER".trim()
                            }
                        }

                        addJavascriptInterface(
                            NekoHubAndroidBridge(
                                oauthManager = oauthManager,
                                studentIdProvider = { latestStudentId },
                                onShellBackVisibilityChange = { visible ->
                                    // JS 桥回调位于后台线程，切回主线程再更新 Compose 状态
                                    post { shellBackVisible = visible }
                                }
                            ),
                            "BetterHRBUSTAndroidBridge"
                        )

                        val cookieManager = CookieManager.getInstance()
                        cookieManager.setAcceptCookie(true)
                        cookieManager.setAcceptThirdPartyCookies(this, true)

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                                if (newProgress >= 90 && initialLoading && loadError == null) {
                                    initialLoading = false
                                }
                            }

                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?
                            ): Boolean {
                                pendingFilePathCallback?.onReceiveValue(null)
                                pendingFilePathCallback = filePathCallback

                                val allowMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                                val baseIntent = runCatching { fileChooserParams?.createIntent() }.getOrNull()
                                    ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                        addCategory(Intent.CATEGORY_OPENABLE)
                                        type = "*/*"
                                    }
                                if (baseIntent.type.isNullOrBlank() || !baseIntent.type.orEmpty().contains('/')) {
                                    baseIntent.type = "*/*"
                                }
                                if (allowMultiple) {
                                    baseIntent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                }

                                return runCatching {
                                    val title = fileChooserParams?.title?.takeIf { it.isNotBlank() } ?: AppLocale.tr(context, "选择上传文件", "Choose file to upload")
                                    fileChooserLauncher.launch(Intent.createChooser(baseIntent, title))
                                    true
                                }.getOrElse {
                                    pendingFilePathCallback?.onReceiveValue(null)
                                    pendingFilePathCallback = null
                                    Toast.makeText(context, AppLocale.tr(context, "无法打开文件选择器", "Cannot open file picker"), Toast.LENGTH_SHORT).show()
                                    false
                                }
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                loadError = null
                                canGoBack = view?.canGoBack() == true
                                injectAndroidLayoutTailoring(view)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                canGoBack = view?.canGoBack() == true
                                progress = 100
                                initialLoading = false
                                injectAndroidLayoutTailoring(view, notifyBridge = true)
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    initialLoading = false
                                    loadError = error?.description?.toString()?.takeIf { it.isNotBlank() }
                                        ?: AppLocale.tr(context, "网络连接异常，请稍后重试", "Network error. Please retry.")
                                }
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val target = request?.url?.toString().orEmpty()
                                if (target.isEmpty()) return false
                                // 子框架（如文件预览 iframe）的加载交还 WebView，
                                // 否则内嵌资源会被误判成下载或外部链接。
                                if (request?.isForMainFrame != true) return false

                                if (target.startsWith("${OAuthProtocol.SCHEME}://", ignoreCase = true)) {
                                    handleBetterHrbustUrl(target)
                                    return true
                                }

                                val host = runCatching { Uri.parse(target).host.orEmpty() }.getOrDefault("")
                                if (host == "hrbustnekohub.vodyanitsa.top" ||
                                    host.endsWith(".hrbustnekohub.vodyanitsa.top")
                                ) {
                                    return false
                                }

                                if (isNekoHubDownloadUrl(target)) {
                                    enqueueNekoHubDownload(
                                        context = context,
                                        url = target,
                                        userAgent = view?.settings?.userAgentString
                                    )
                                    return true
                                }

                                ExternalLinks.open(context, target)
                                return true
                            }
                        }

                        setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                            enqueueNekoHubDownload(
                                context = context,
                                url = url,
                                userAgent = userAgent,
                                contentDisposition = contentDisposition,
                                mimeType = mimetype
                            )
                        }

                        webViewRef = this
                        loadUrl(entryUrl)
                    }
                }
            )

            // 进入页面时的加载动画覆盖层
            AnimatedVisibility(
                visible = initialLoading,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(320))
            ) {
                NekoHubLoadingOverlay(progress = progress)
            }

            // 加载失败兜底卡片
            val currentLoadError = loadError
            if (currentLoadError != null && !initialLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ElevatedCard(
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.widthIn(max = 360.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = L("无法打开 NekoHub", "Cannot open NekoHub"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = currentLoadError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = {
                                    loadError = null
                                    initialLoading = true
                                    progress = 0
                                    webViewRef?.loadUrl(entryUrl)
                                }
                            ) {
                                Text(L("重新加载", "Reload"))
                            }
                        }
                    }
                }
            }

            // 全透明特调顶栏：无背景遮罩、无标题、无刷新按钮，
            // 仅在网页自身没有返回控件（首页等）时显示左侧关闭按钮，避免与网页返回箭头重复
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .height(64.dp)
                    .padding(start = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                AnimatedVisibility(
                    visible = shellBackVisible,
                    enter = fadeIn(tween(180)) +
                        scaleIn(initialScale = 0.9f, animationSpec = tween(180)),
                    exit = fadeOut(tween(140)) +
                        scaleOut(targetScale = 0.9f, animationSpec = tween(140))
                ) {
                    Surface(
                        onClick = onBack,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            width = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.size(42.dp).guideHighlight(GuidePage.NEKOHUB, pointer = false)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = L("关闭 NekoHub", "Close NekoHub"),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // 页面内学生身份验证卡片（无需跳转外部浏览器）
            AnimatedVisibility(
                visible = oauthCardState !is NekoHubOAuthCardState.Hidden,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(180))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedVisibility(
                        visible = oauthCardState !is NekoHubOAuthCardState.Hidden,
                        enter = slideInVertically(
                            initialOffsetY = { it / 6 },
                            animationSpec = tween(260, easing = GlesMotion.EmphasizedDecelerate)
                        ) + scaleIn(
                            initialScale = 0.94f,
                            animationSpec = tween(260, easing = GlesMotion.EmphasizedDecelerate)
                        ),
                        exit = slideOutVertically(
                            targetOffsetY = { it / 8 },
                            animationSpec = tween(180)
                        ) + scaleOut(
                            targetScale = 0.95f,
                            animationSpec = tween(180)
                        )
                    ) {
                        NekoHubOAuthCard(
                            state = oauthCardState,
                            onDismiss = {
                                pendingRequestForReLogin = null
                                oauthCardState = NekoHubOAuthCardState.Hidden
                            },
                            onGoLogin = { req ->
                                pendingRequestForReLogin = req
                                oauthCardState = NekoHubOAuthCardState.Hidden
                                if (authState is AuthState.Authenticated) {
                                    onReLogin()
                                } else {
                                    onGoLogin()
                                }
                            },
                            onApprove = { req, identity ->
                                val signResult = oauthManager.signToken(req, identity)
                                signResult.onSuccess { token ->
                                    if (req.redirectUri.isNotEmpty()) {
                                        val callbackUrl = runCatching {
                                            OAuthProtocol.buildCallbackUrl(req.redirectUri, token, req.state)
                                        }.getOrElse { err ->
                                            oauthCardState = NekoHubOAuthCardState.Consent(
                                                request = req,
                                                identity = identity,
                                                signError = err.message ?: AppLocale.tr(context, "构造回调地址失败", "Failed to build callback URL")
                                            )
                                            return@onSuccess
                                        }
                                        oauthCardState = NekoHubOAuthCardState.Hidden
                                        webViewRef?.loadUrl(callbackUrl)
                                        Toast.makeText(context, AppLocale.tr(context, "已完成学生身份验证", "Student identity verified"), Toast.LENGTH_SHORT).show()
                                    } else {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("sso_token", token))
                                        oauthCardState = NekoHubOAuthCardState.Hidden
                                        Toast.makeText(context, AppLocale.tr(context, "已生成授权凭证并复制到剪贴板", "Auth token copied to clipboard"), Toast.LENGTH_SHORT).show()
                                    }
                                }.onFailure { err ->
                                    oauthCardState = NekoHubOAuthCardState.Consent(
                                        request = req,
                                        identity = identity,
                                        signError = err.message ?: AppLocale.tr(context, "签发认证凭证失败", "Failed to sign auth token")
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NekoHubLoadingOverlay(progress: Int) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .widthIn(max = 280.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                CircularWavyProgressIndicator(
                    modifier = Modifier.size(84.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_nekohub),
                            contentDescription = null,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = L("正在进入 NekoHub", "Opening NekoHub"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = L("正在连接哈理工校园社区…", "Connecting to HRBUST campus community…"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (progress > 0) {
                LinearWavyProgressIndicator(
                    progress = { (progress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun NekoHubOAuthCard(
    state: NekoHubOAuthCardState,
    onDismiss: () -> Unit,
    onGoLogin: (OAuthProtocol.AuthRequest) -> Unit,
    onApprove: (OAuthProtocol.AuthRequest, OAuthProtocol.StudentIdentity) -> Unit
) {
    ElevatedCard(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (state) {
                is NekoHubOAuthCardState.Hidden -> Unit

                is NekoHubOAuthCardState.Verifying -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LoadingIndicator(modifier = Modifier.size(28.dp))
                        Text(
                            text = L("正在核验学生身份", "Verifying Student Identity"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = L("正在向教务系统实时校验登录状态与学籍信息，绝不读取本地离线缓存…", "Verifying live session and enrollment with Academic Portal (never uses offline cache)…"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        OutlinedButton(onClick = onDismiss) {
                            Text(L("取消", "Cancel"))
                        }
                    }
                }

                is NekoHubOAuthCardState.Unauthenticated -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Text(
                            text = L("请先登录教务系统", "Sign in Required"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = L("收到学生身份认证请求，但当前未登录教务系统或会话已过期。", "An identity verification was requested, but you are not signed in or your session expired."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = L("安全说明", "Security Note"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = L("为确保学生身份真实性，身份认证仅支持在线实时核验，不读取本地离线缓存。请先完成一次有效登录后再继续授权。", "For authenticity, verification requires a live sign-in and never reads offline cache."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (state.detail.isNotBlank()) {
                        Text(
                            text = L("检测详情：${state.detail}", "Details: ${state.detail}"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                    ) {
                        OutlinedButton(onClick = onDismiss) {
                            Text(L("取消", "Cancel"))
                        }
                        Button(onClick = { onGoLogin(state.request) }) {
                            Text(L("前往登录", "Sign In"))
                        }
                    }
                }

                is NekoHubOAuthCardState.Consent -> {
                    val targetHost = OAuthProtocol.redirectHost(state.request.redirectUri)
                        .ifEmpty { L("当前页面", "Current page") }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Text(
                            text = L("授权提供哈理工学生身份", "Authorize Student Identity"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OAuthMetaRow(L("请求应用", "App"), state.request.clientId)
                            OAuthMetaRow(L("回调来源", "Callback"), targetHost)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = L("将实时提供以下非敏感学籍信息：", "Will share the following non-sensitive info:"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            state.request.scopes.forEach { scope ->
                                val (label, rawVal) = OAuthProtocol.scopePreview(scope, state.identity)
                                OAuthMetaRow(label, rawVal.ifBlank { L("（未获取到）", "(Unavailable)") })
                            }
                        }
                    }

                    Text(
                        text = L("隐私保护：不会提供真实姓名、身份证号、手机号、邮箱、教务密码或会话 Cookie。", "Privacy: never shares your real name, ID number, phone, email, password, or cookies."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (state.signError.isNotBlank()) {
                        Text(
                            text = state.signError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                    ) {
                        OutlinedButton(onClick = onDismiss) {
                            Text(L("拒绝", "Decline"))
                        }
                        Button(onClick = { onApprove(state.request, state.identity) }) {
                            Text(L("同意授权", "Authorize"))
                        }
                    }
                }

                is NekoHubOAuthCardState.Error -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = L("无法完成身份验证", "Verification Failed"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(onClick = onDismiss) {
                            Text(L("关闭", "Close"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OAuthMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
