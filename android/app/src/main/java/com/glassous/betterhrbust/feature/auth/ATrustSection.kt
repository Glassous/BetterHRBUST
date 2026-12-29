package com.glassous.betterhrbust.feature.auth

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.network.ATrustClient
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.betterhrbust.core.ui.bringIntoViewOnFocus
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.feature.webcontainer.captureATrustCookiesFromWebViewAsync
import com.glassous.betterhrbust.feature.webcontainer.captureATrustCookiesFromWebViewSuspend
import com.glassous.betterhrbust.feature.webcontainer.captureAcademicSessionFromWebViewAsync
import com.glassous.betterhrbust.feature.webcontainer.pushATrustCookiesToWebViewAsync
import com.glassous.glescompose.glass.LiquidGlassSegmentedControl
import com.glassous.glescompose.glass.LocalPageContentBackdrop
import com.glassous.glescompose.glass.rememberSolidColorBackdrop
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.FloatingSheetSectionPosition
import com.glassous.glescompose.sheet.FloatingSheetSubPageHost
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 教务接入方式切换器（校园网直连 / 校外 aTrust / 自定义地址）。
 * 切换后立即更新 [AcademicHttpClient] 根地址并持久化到 DataStore。
 */
private val CLEARTEXT_ALLOWED_HOSTS = setOf(
    "jwzx.hrbust.edu.cn",
    ATrustClient.DEFAULT_WEBPROXY_HOST,
    "localhost",
    "127.0.0.1"
)

private fun isCleartextBlockedCustomUrl(rawUrl: String): Boolean {
    val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
    if (parsed.scheme != "http") return false
    return parsed.host.lowercase() !in CLEARTEXT_ALLOWED_HOSTS
}

@Composable
fun ConnectionModeSelector(
    modifier: Modifier = Modifier,
    backdropColor: Color = MaterialTheme.colorScheme.background,
    selectedModeOverride: String? = null,
    showCustomInputInline: Boolean = true,
    compactLogin: Boolean = false,
    enabled: Boolean = true,
    onModeSelecting: (String) -> Unit = {},
    onModeApplied: (String) -> Unit = {},
    onModeChanged: (String) -> Unit = {}
) {
    val app = remember { BetterHrbustApp.instance }
    val prefs by app.preferencesManager.preferencesFlow.collectAsState(initial = null)
    val coroutineScope = rememberCoroutineScope()

    val savedMode = prefs?.connectionMode ?: "direct"
    var showCustomInput by remember(savedMode, selectedModeOverride) { mutableStateOf((selectedModeOverride ?: savedMode) == "custom") }
    var applying by remember { mutableStateOf(false) }
    var applyingError by remember { mutableStateOf<String?>(null) }

    val selectedTab = selectedModeOverride ?: when {
        showCustomInput -> "custom"
        savedMode == "atrust" -> "atrust"
        else -> "direct"
    }
    val segmentBackdrop = rememberSolidColorBackdrop(backdropColor)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val modeOptions = listOf(
            "direct" to (if (compactLogin) "直接连接" else "校园网直连"),
            "atrust" to "aTrust 通道",
            "custom" to "自定义地址"
        )
        val selectMode: (String) -> Unit = select@{ tab ->
            if (!enabled || applying) return@select
            applyingError = null
            onModeSelecting(tab)
            if (tab == "custom") {
                showCustomInput = true
                onModeChanged("custom")
            } else {
                showCustomInput = false
                applying = true
                val route = if (tab == "atrust") AcademicHttpClient.ATRUST_BASE_URL else ""
                coroutineScope.launch {
                    try {
                        app.preferencesManager.setAcademicBaseUrl(route)
                        app.httpClient.setBaseUrl(route)
                        app.portalRepository.clearCache()
                        onModeApplied(tab)
                        onModeChanged(tab)
                    } catch (e: java.io.IOException) {
                        applyingError = "接入方式未保存，请重新选择。"
                    } finally {
                        applying = false
                    }
                }
            }
        }
        if (compactLogin) {
            // Advanced choices are full-label, accessible rows at any font scale.
            modeOptions.forEach { (mode, label) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(selected = mode == selectedTab, enabled = enabled && !applying, role = Role.RadioButton,
                            onClick = { if (mode != selectedTab) selectMode(mode) }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = mode == selectedTab, onClick = null, enabled = enabled && !applying,
                        modifier = Modifier.padding(horizontal = 12.dp))
                    Text(label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        } else {
            CompositionLocalProvider(LocalPageContentBackdrop provides segmentBackdrop) {
                LiquidGlassSegmentedControl(
                    options = modeOptions,
                    selected = selectedTab,
                    onSelect = selectMode,
                    modifier = Modifier.fillMaxWidth().then(
                        if (!enabled || applying) Modifier.alpha(.6f).semantics { disabled() } else Modifier
                    ),
                    liquidGlass = true
                )
            }
        }
        applyingError?.let { Text(it, color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall) }
        if (showCustomInputInline && selectedTab == "custom") {
            CustomAcademicUrlInput(
                enabled = enabled && !applying,
                onEditing = { onModeSelecting("custom") },
                onApplying = { onModeSelecting("custom"); applying = true },
                onFinishedApplying = { applying = false },
                onApplied = { mode -> onModeApplied(mode); onModeChanged(mode) }
            )
        }
    }
}

@Composable
private fun CustomAcademicUrlInput(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onEditing: () -> Unit = {},
    onApplying: () -> Unit = {},
    onFinishedApplying: () -> Unit = {},
    onApplied: (String) -> Unit = {}
) {
    val app = remember { BetterHrbustApp.instance }
    val prefs by app.preferencesManager.preferencesFlow.collectAsState(initial = null)
    val coroutineScope = rememberCoroutineScope()
    val savedMode = prefs?.connectionMode ?: "direct"

    var customInput by remember(prefs?.academicBaseUrl) {
        mutableStateOf(
            if (savedMode == "custom") prefs?.academicBaseUrl.orEmpty() else ""
        )
    }
    var customError by remember { mutableStateOf<String?>(null) }

    val customNormalizedPreview = remember(customInput) {
        AcademicHttpClient.normalizeBaseUrlOrNull(customInput)
    }
    val cleartextWarning = remember(customNormalizedPreview) {
        customNormalizedPreview != null && isCleartextBlockedCustomUrl(customNormalizedPreview)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = customInput,
                onValueChange = {
                    customInput = it
                    customError = null
                    onEditing()
                },
                enabled = enabled,
                label = { Text("自定义教务根地址") },
                placeholder = { Text("https://example.edu.cn/academic/") },
                singleLine = true,
                isError = customError != null,
                modifier = Modifier
                    .weight(1f)
                    .bringIntoViewOnFocus()
                    .registerInputField(),
                shape = AppTextFieldShape
            )
            Button(
                onClick = {
                    val trimmed = customInput.trim()
                    if (trimmed.isEmpty()) {
                        customError = "请输入有效的教务根地址"
                        return@Button
                    }
                    val normalized = AcademicHttpClient.normalizeBaseUrlOrNull(trimmed)
                    if (normalized == null) {
                        customError = "地址格式无效（仅支持不含账号密码的 http/https 地址）"
                        return@Button
                    }
                    onApplying()
                    coroutineScope.launch {
                        try {
                            app.preferencesManager.setAcademicBaseUrl(normalized)
                            app.httpClient.setBaseUrl(normalized)
                            app.portalRepository.clearCache()
                            onApplied(
                                when {
                                    AcademicHttpClient.isOfficialBase(normalized) -> "direct"
                                    AcademicHttpClient.isATrustBase(normalized) -> "atrust"
                                    else -> "custom"
                                }
                            )
                        } catch (e: java.io.IOException) {
                            customError = "地址未保存，请重新应用。"
                        } finally {
                            onFinishedApplying()
                        }
                    }
                },
                enabled = enabled,
                shape = AppShapes.Pill
            ) {
                Text("应用")
            }
        }
        if (customError != null) {
            Text(
                text = customError!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        } else if (cleartextWarning) {
            Text(
                text = "提示：Android 默认禁止非学校域名的明文 HTTP 连接，自定义域名请使用 https://。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
    }
}

/**
 * 校外 aTrust 零信任网关连接面板：
 * 支持原生统一身份认证（CAS 账号密码 + 图形验证码 + 短信二次验证），同时保留内置浏览器兜底。
 */
@Composable
fun ATrustConnectionCard(
    defaultUsername: String = "",
    modifier: Modifier = Modifier,
    compactLogin: Boolean = false,
    standaloneLogin: Boolean = false,
    onBusyChange: (Boolean) -> Unit = {},
    onConnected: () -> Unit = {}
) {
    val app = remember { BetterHrbustApp.instance }
    val atrustClient = remember { app.atrustClient }
    val status by atrustClient.statusFlow.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    var casUsername by remember(defaultUsername) {
        mutableStateOf(status.username.ifBlank { defaultUsername })
    }
    LaunchedEffect(status.username) {
        if (casUsername.isBlank() && status.username.isNotBlank()) {
            casUsername = status.username
        }
    }
    var casPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    var pendingChallenge by remember { mutableStateOf<ATrustClient.LoginChallenge?>(null) }
    var needCasCaptcha by remember { mutableStateOf(false) }
    var casCaptchaBytes by remember { mutableStateOf<ByteArray?>(null) }
    var casCaptchaInput by remember { mutableStateOf("") }

    var mfaChallenge by remember { mutableStateOf<ATrustClient.MfaChallenge?>(null) }
    var smsCode by remember { mutableStateOf("") }
    var skipTmpReAuth by remember { mutableStateOf(true) }
    var smsCooldown by remember { mutableIntStateOf(0) }

    var isBusy by remember { mutableStateOf(false) }
    var statusTip by remember { mutableStateOf<String?>(null) }
    var errorTip by remember { mutableStateOf<String?>(null) }
    var showWebLogin by remember { mutableStateOf(false) }
    var expandConnectionDetails by remember { mutableStateOf(false) }
    LaunchedEffect(isBusy) { onBusyChange(isBusy) }
    DisposableEffect(Unit) { onDispose { onBusyChange(false) } }

    LaunchedEffect(smsCooldown) {
        if (smsCooldown > 0) {
            delay(1000L)
            smsCooldown -= 1
        }
    }

    fun resetInteractiveFlow() {
        pendingChallenge = null
        needCasCaptcha = false
        casCaptchaBytes = null
        casCaptchaInput = ""
        mfaChallenge = null
        smsCode = ""
        smsCooldown = 0
        errorTip = null
    }

    fun handleOutcome(outcome: ATrustClient.LoginOutcome) {
        when (outcome) {
            is ATrustClient.LoginOutcome.Done -> {
                casPassword = ""
                resetInteractiveFlow()
                app.httpClient.setBaseUrl(AcademicHttpClient.ATRUST_BASE_URL)
                statusTip = outcome.message
                onConnected()
            }
            is ATrustClient.LoginOutcome.NeedCaptcha -> {
                pendingChallenge = outcome.challenge
                needCasCaptcha = true
                casCaptchaBytes = outcome.captchaBytes.takeIf { it.isNotEmpty() }
                casCaptchaInput = ""
                errorTip = outcome.message
            }
            is ATrustClient.LoginOutcome.NeedMfa -> {
                mfaChallenge = outcome.challenge
                smsCode = ""
                errorTip = null
                statusTip = outcome.message
            }
            is ATrustClient.LoginOutcome.FallbackBrowser -> {
                errorTip = outcome.reason
                showWebLogin = true
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = if (standaloneLogin) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (standaloneLogin) null else BorderStroke(
            width = 1.dp,
            color = if (status.connected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (standaloneLogin) 0.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (standaloneLogin) 14.dp else 10.dp)
        ) {
            if (standaloneLogin && !status.connected) {
                Text(if (mfaChallenge != null) "验证绑定的手机" else "学校统一认证",
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(if (mfaChallenge != null) "验证后返回教务登录。"
                    else "认证后返回教务登录。认证密码不保存。",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = if (status.connected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (status.connected) "aTrust 已连接" else "aTrust 未连接",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (status.connected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }

                if (status.connected && compactLogin && !expandConnectionDetails) {
                    TextButton(onClick = { expandConnectionDetails = true }, enabled = !isBusy) { Text("管理连接") }
                } else if (status.connected) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                if (isBusy) return@TextButton
                                isBusy = true
                                errorTip = null
                                coroutineScope.launch {
                                    try {
                                        val checked = atrustClient.checkOnline()
                                        if (checked.connected) {
                                            statusTip = "aTrust 会话在线，可正常访问校内教务"
                                            onConnected()
                                        } else {
                                            errorTip = checked.detail.ifBlank { "aTrust 会话已过期，请重新连接" }
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        errorTip = e.message ?: "检查 aTrust 状态失败"
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            },
                            enabled = !isBusy,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("检测")
                        }
                        TextButton(
                            onClick = {
                                if (isBusy) return@TextButton
                                isBusy = true
                                errorTip = null
                                coroutineScope.launch {
                                    try {
                                        atrustClient.logout()
                                        resetInteractiveFlow()
                                        statusTip = "已断开校外 aTrust"
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            },
                            enabled = !isBusy,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("断开", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            }
            if (status.connected) {
                val summary = buildString {
                    if (status.username.isNotBlank()) append("账号 ${status.username} · ")
                    append(if (status.hasWebProxyToken) "WebProxy 通票就绪" else "门户会话在线")
                }
                if (!compactLogin || expandConnectionDetails) {
                    Text(
                        text = statusTip ?: summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                if (!standaloneLogin) Text(
                    text = if (compactLogin) "统一认证密码仅用于本次连接，不保存。"
                        else "使用学校统一身份认证（CAS）建立教务访问通道，认证密码仅单次提交不保存。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!errorTip.isNullOrBlank()) {
                    Text(
                        text = errorTip!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (!statusTip.isNullOrBlank()) {
                    Text(
                        text = statusTip!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (!standaloneLogin && status.detail.isNotBlank()) {
                    Text(
                        text = status.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                val currentMfa = mfaChallenge
                if (currentMfa != null) {
                    val phoneLabel = currentMfa.maskedPhone.ifBlank { "已绑定手机号" }
                    Text(
                        text = if (standaloneLogin) "接收号码：$phoneLabel" else "短信二次认证（$phoneLabel）",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val stackChallenge = compactLogin && (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = smsCode,
                                onValueChange = { if (it.length <= 8) smsCode = it },
                                label = { Text("短信验证码") },
                                singleLine = true,
                                enabled = !isBusy,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = (if (stackChallenge) Modifier.fillMaxWidth() else Modifier.weight(1f))
                                    .bringIntoViewOnFocus()
                                    .registerInputField(),
                                shape = AppTextFieldShape
                            )
                            OutlinedButton(
                                onClick = {
                                    if (isBusy || smsCooldown > 0) return@OutlinedButton
                                    isBusy = true
                                    errorTip = null
                                    coroutineScope.launch {
                                        try {
                                            val res = atrustClient.sendSmsCode(currentMfa)
                                            if (res.mobile.isNotBlank()) {
                                                mfaChallenge = currentMfa.copy(maskedPhone = res.mobile)
                                            }
                                            smsCooldown = res.cooldownSeconds.coerceIn(30, 180)
                                            statusTip = res.message
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            errorTip = e.message ?: "发送短信验证码失败"
                                        } finally {
                                            isBusy = false
                                        }
                                    }
                                },
                                enabled = !isBusy && smsCooldown == 0,
                                shape = AppShapes.Pill
                            ) {
                                Text(if (smsCooldown > 0) "${smsCooldown} 秒后重发" else "发送短信")
                            }
                        }

                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = skipTmpReAuth,
                            onCheckedChange = { skipTmpReAuth = it },
                            enabled = !isBusy
                        )
                        Text(
                            text = "短期内免重复短信验证",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Button(
                            onClick = {
                                if (isBusy) return@Button
                                if (smsCode.isBlank()) {
                                    errorTip = "请输入短信验证码"
                                    return@Button
                                }
                                isBusy = true
                                errorTip = null
                                coroutineScope.launch {
                                    try {
                                        val outcome = atrustClient.submitSmsCode(
                                            challenge = currentMfa,
                                            code = smsCode.trim(),
                                            skipTmpReAuth = skipTmpReAuth
                                        )
                                        handleOutcome(outcome)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        errorTip = e.message ?: "短信验证失败"
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            },
                            enabled = !isBusy && smsCode.isNotBlank(),
                            modifier = if (compactLogin) Modifier.fillMaxWidth() else Modifier.weight(1f),
                            shape = AppShapes.Pill
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("完成验证")
                        }
                        TextButton(
                            onClick = { resetInteractiveFlow() },
                            enabled = !isBusy
                        ) {
                            Text("返回")
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = casUsername,
                        onValueChange = { casUsername = it },
                        label = { Text(if (compactLogin) "统一认证账号" else "统一身份认证学工号") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        singleLine = true,
                        enabled = !isBusy,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewOnFocus()
                            .registerInputField(),
                        shape = AppTextFieldShape
                    )
                    OutlinedTextField(
                        value = casPassword,
                        onValueChange = { casPassword = it },
                        label = { Text(if (compactLogin) "统一认证密码" else "统一身份认证密码") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = null
                                )
                            }
                        },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        enabled = !isBusy,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewOnFocus()
                            .registerInputField(),
                        shape = AppTextFieldShape
                    )

                    if (pendingChallenge != null && (needCasCaptcha || casCaptchaBytes != null)) {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val stackChallenge = compactLogin && (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f)
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedTextField(
                                    value = casCaptchaInput,
                                    onValueChange = { casCaptchaInput = it },
                                    label = { Text("认证验证码") },
                                    singleLine = true,
                                    enabled = !isBusy,
                                    modifier = (if (stackChallenge) Modifier.fillMaxWidth() else Modifier.weight(1f))
                                        .bringIntoViewOnFocus()
                                        .registerInputField(),
                                    shape = AppTextFieldShape
                                )
                                Box(
                                    modifier = Modifier
                                        .width(104.dp)
                                        .height(52.dp)
                                        .clip(AppShapes.InnerCard)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable {
                                            if (isBusy) return@clickable
                                            coroutineScope.launch {
                                                runCatching { atrustClient.fetchCaptcha() }
                                                    .onSuccess { casCaptchaBytes = it }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val bmp = remember(casCaptchaBytes) {
                                        casCaptchaBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                                    }
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "统一身份认证验证码",
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(Icons.Default.Refresh, contentDescription = "刷新验证码")
                                    }
                                }
                            }
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Button(
                            onClick = {
                                if (isBusy) return@Button
                                if (casUsername.isBlank() || casPassword.isEmpty()) {
                                    errorTip = "请输入统一身份认证学工号和密码"
                                    return@Button
                                }
                                isBusy = true
                                errorTip = null
                                statusTip = null
                                coroutineScope.launch {
                                    try {
                                        val outcome = atrustClient.submitPassword(
                                            username = casUsername.trim(),
                                            password = casPassword,
                                            captcha = casCaptchaInput.trim(),
                                            challenge = pendingChallenge
                                        )
                                        handleOutcome(outcome)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: ATrustClient.LoginFailedException) {
                                        if (e.challenge != null) {
                                            pendingChallenge = e.challenge
                                        }
                                        errorTip = e.message ?: "统一身份认证登录失败"
                                    } catch (e: Exception) {
                                        errorTip = e.message ?: "连接 aTrust 失败"
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            },
                            enabled = !isBusy,
                            modifier = if (compactLogin) Modifier.fillMaxWidth() else Modifier.weight(1f),
                            shape = AppShapes.Pill
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(if (standaloneLogin) "连接并继续" else "连接 aTrust")
                        }
                        OutlinedButton(
                            onClick = { showWebLogin = true },
                            enabled = !isBusy,
                            shape = AppShapes.Pill
                        ) {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (standaloneLogin) "改用浏览器认证" else "浏览器")
                        }
                    }
                }
            }
        }
    }

    if (showWebLogin) {
        ATrustWebLoginDialog(
            onDismiss = { showWebLogin = false },
            onConnected = {
                showWebLogin = false
                casPassword = ""
                resetInteractiveFlow()
                statusTip = "已通过内置浏览器连接 aTrust"
                onConnected()
            }
        )
    }
}

/**
 * 内置 WebView 兜底登录弹窗：遇到非短信多因子（微信/企业微信/OTP 等）时，
 * 直接在应用内完成 aTrust 门户认证并自动同步 Cookie 到原生 [ATrustCookieJar]。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ATrustWebLoginDialog(
    onDismiss: () -> Unit,
    onConnected: () -> Unit
) {
    val app = remember { BetterHrbustApp.instance }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val startDisconnectEpoch = remember { app.atrustClient.disconnectEpoch() }
    val proxyHost = remember {
        app.atrustClient.academicBaseUrl().toHttpUrlOrNull()?.host?.lowercase()
            ?: ATrustClient.DEFAULT_WEBPROXY_HOST
    }
    var progress by remember { mutableIntStateOf(0) }
    var syncing by remember { mutableStateOf(false) }
    var syncHint by remember { mutableStateOf<String?>(null) }
    var autoOpenedProxy by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun trySyncAndVerify(auto: Boolean) {
        if (syncing) return
        if (!app.httpClient.isUsingATrust() || app.atrustClient.disconnectEpoch() != startDisconnectEpoch) {
            if (!auto) syncHint = "当前已退出校外 aTrust 模式或已断开连接"
            return
        }
        syncing = true
        if (!auto) syncHint = "正在校验 aTrust 会话…"
        coroutineScope.launch {
            try {
                captureATrustCookiesFromWebViewSuspend(expectedDisconnectEpoch = startDisconnectEpoch)
                captureAcademicSessionFromWebViewAsync()
                val checked = app.atrustClient.checkOnline()
                if (checked.connected) {
                    app.httpClient.setBaseUrl(AcademicHttpClient.ATRUST_BASE_URL)
                    onConnected()
                } else {
                    val currentUrl = webViewRef?.url.orEmpty()
                    val onPortalWorkbench = currentUrl.contains("/portal/", ignoreCase = true) &&
                        !currentUrl.contains("login", ignoreCase = true) &&
                        !currentUrl.contains("shortcut.html", ignoreCase = true)
                    if (!auto && onPortalWorkbench && !autoOpenedProxy) {
                        autoOpenedProxy = true
                        syncHint = "正在自动进入教务在线获取访问通票…"
                        webViewRef?.loadUrl(app.atrustClient.academicBaseUrl())
                    } else if (!auto) {
                        syncHint = checked.detail.takeIf { it.isNotBlank() }
                            ?.let { "未检测到有效 aTrust 会话（$it），请确认已在页面中完成登录" }
                            ?: "尚未检测到有效 aTrust 会话，请先在页面中完成登录"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!auto) syncHint = e.message ?: "同步会话失败，请重试"
            } finally {
                syncing = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val shouldCapture = app.httpClient.isUsingATrust() &&
                app.atrustClient.disconnectEpoch() == startDisconnectEpoch
            if (shouldCapture) {
                captureATrustCookiesFromWebViewAsync(expectedDisconnectEpoch = startDisconnectEpoch)
            }
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.let { window ->
                WindowCompat.setDecorFitsSystemWindows(window, false)
                @Suppress("DEPRECATION")
                window.navigationBarColor = Color.Transparent.toArgb()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
            }
        }

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Column {
                    TopAppBar(
                        title = { Text("浏览器登录 aTrust") },
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Default.Close, contentDescription = "关闭")
                            }
                        },
                        actions = {
                            TextButton(
                                onClick = { trySyncAndVerify(auto = false) },
                                enabled = !syncing
                            ) {
                                Text(if (syncing) "校验中…" else "完成同步")
                            }
                        }
                    )
                    if (progress in 1..99) {
                        LinearProgressIndicator(
                            progress = { progress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                        )
                    }
                    if (!syncHint.isNullOrBlank()) {
                        Text(
                            text = syncHint!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        ) { padding ->
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = padding.calculateTopPadding())
                    .imePadding(),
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
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val target = request?.url?.toString().orEmpty()
                                if (target.isEmpty()) return false
                                // 门户 casLogin / aTrust WebProxy 明文 :1080 CAS 地址统一改写为直连 HTTPS 统一身份认证
                                val rewrittenAuth = app.atrustClient.rewriteWebViewAuthUrl(target)
                                if (rewrittenAuth != null && rewrittenAuth != target) {
                                    view?.loadUrl(rewrittenAuth)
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

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: android.webkit.WebResourceError?
                            ) {
                                if (request?.isForMainFrame != true) return
                                // 兜底：若服务端 302 直接落到明文 WebProxy CAS 地址且未经过 shouldOverrideUrlLoading，
                                // 在明文拦截/加载失败时改载直连 HTTPS CAS 页面。
                                val failedUrl = request.url?.toString().orEmpty()
                                val rewrittenAuth = app.atrustClient.rewriteWebViewAuthUrl(failedUrl)
                                if (rewrittenAuth != null && rewrittenAuth != failedUrl) {
                                    view?.loadUrl(rewrittenAuth)
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                progress = 100
                                if (!url.isNullOrEmpty() &&
                                    url.contains("auth.hrbust.edu.cn/authserver/login", ignoreCase = true) &&
                                    !url.contains("/reAuthCheck/", ignoreCase = true) &&
                                    !url.contains("/dynamicCode/", ignoreCase = true)
                                ) {
                                    view?.evaluateJavascript(CAS_AUTOFILL_JS, null)
                                }
                                if (!app.httpClient.isUsingATrust() ||
                                    app.atrustClient.disconnectEpoch() != startDisconnectEpoch
                                ) {
                                    return
                                }
                                if (url != null && ATrustClient.isATrustBaseUrl(url)) {
                                    // shortcut.html 是 aTrust 执行 reportEnv / authCheck 握手的过渡页，绝不能提前打断跳转
                                    val isPortalDone = url.contains("/portal/", ignoreCase = true) &&
                                        !url.contains("login", ignoreCase = true) &&
                                        !url.contains("shortcut.html", ignoreCase = true)
                                    val isProxy = url.toHttpUrlOrNull()?.host?.equals(proxyHost, ignoreCase = true) == true
                                    if (isProxy && !url.contains("login.jsp", ignoreCase = true)) {
                                        captureAcademicSessionFromWebViewAsync(url)
                                    }
                                    captureATrustCookiesFromWebViewAsync(
                                        expectedDisconnectEpoch = startDisconnectEpoch
                                    ) { captured ->
                                        if (!captured) return@captureATrustCookiesFromWebViewAsync
                                        if (isProxy && app.atrustCookieJar.hasWebProxyToken(proxyHost)) {
                                            trySyncAndVerify(auto = true)
                                        } else if (isPortalDone && !autoOpenedProxy) {
                                            val portalHost = app.atrustClient.portalOrigin().toHttpUrlOrNull()?.host
                                            val hasOnlineCookie = app.atrustCookieJar.cookieValue("online", portalHost) != null
                                            if (hasOnlineCookie || app.atrustCookieJar.hasPortalSession()) {
                                                autoOpenedProxy = true
                                                syncHint = "正在自动进入教务在线获取访问通票…"
                                                view?.loadUrl(app.atrustClient.academicBaseUrl())
                                            }
                                        }
                                    }
                                } else {
                                    coroutineScope.launch(Dispatchers.IO) {
                                        runCatching { CookieManager.getInstance().flush() }
                                    }
                                }
                            }
                        }
                        webViewRef = this
                        pushATrustCookiesToWebViewAsync(this) {
                            if (webViewRef === this) {
                                loadUrl(app.atrustClient.directCasLoginUrl())
                            }
                        }
                    }
                }
            )
        }
    }
}

private const val CAS_AUTOFILL_JS = """(function(){
  if (window.__bh_autofill_installed) return;
  window.__bh_autofill_installed = true;
  var KEY = 'bh_cas_saved_v1';
  function load(){
    try { return JSON.parse(localStorage.getItem(KEY) || '{}') || {}; } catch(e){ return {}; }
  }
  function save(patch){
    try {
      var cur = load();
      for (var k in patch) { if (patch[k]) cur[k] = patch[k]; }
      localStorage.setItem(KEY, JSON.stringify(cur));
    } catch(e){}
  }
  function setVal(el, v){
    if (!el || !v || el.value) return;
    var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
    if (setter && setter.set) setter.set.call(el, v); else el.value = v;
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  }
  var root = document.querySelector('#pwdFromId, #casLoginForm');
  if (!root) return;
  var userSel = '#username, input[name="username"], input[name="userName"]';
  var passSel = '#password, input[type="password"]';
  function fill(){
    var d = load();
    setVal(root.querySelector(userSel), d.u);
    setVal(root.querySelector(passSel), d.p);
  }
  function capture(){
    var u = root.querySelector(userSel);
    var p = root.querySelector(passSel);
    save({ u: u && u.value ? u.value.trim() : '', p: p && p.value ? p.value : '' });
  }
  fill();
  setTimeout(fill, 400);
  setTimeout(fill, 1200);
  document.addEventListener('change', capture, true);
  document.addEventListener('submit', capture, true);
  document.addEventListener('click', function(ev){
    var t = ev.target;
    if (t && (t.type === 'submit' || t.tagName === 'BUTTON' || t.tagName === 'A')) capture();
  }, true);
})();"""

/**
 * 「我的」页面中弹出的网络接入与校外 aTrust 管理底部面板（接入 GlesCompose FloatingBottomSheet）。
 */
@Composable
fun ATrustSettingsBottomSheet(
    defaultUsername: String = "",
    onDismiss: () -> Unit,
    onConnectedOrChanged: () -> Unit = {}
) {
    val app = remember { BetterHrbustApp.instance }
    val prefs by app.preferencesManager.preferencesFlow.collectAsState(initial = null)
    val savedMode = prefs?.connectionMode ?: "direct"
    var activeMode by remember(savedMode) { mutableStateOf(savedMode) }

    // 面板打开时若本地显示已连接，主动向网关核验一次，清除历史未完成连接残留的假在线状态
    LaunchedEffect(Unit) {
        if (app.atrustClient.statusFlow.value.connected) {
            runCatching { app.atrustClient.checkOnline() }
        }
    }

    FloatingBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true)
    ) {
        val topShape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Top)

        val modeOrder = remember { listOf("direct", "atrust", "custom") }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(top = handleTopInset + 4.dp, bottom = 12.dp)
        ) {
            Surface(
                shape = topShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.VpnLock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "校外访问（aTrust）与教务地址",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "在校外无法直连校园网时，可切换到「校外 aTrust」并登录统一身份认证，无需安装深信服客户端即可同步数据。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            ConnectionModeSelector(
                backdropColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                selectedModeOverride = activeMode,
                showCustomInputInline = false,
                onModeChanged = { mode ->
                    activeMode = mode
                    if (mode != "custom") {
                        onConnectedOrChanged()
                    }
                }
            )

            // 接入 GlesCompose 内置的 FloatingSheetSubPageHost，使用其 SizeTransform 实现不同模式间的平滑高度与位移过渡
            FloatingSheetSubPageHost(
                page = activeMode,
                rootPage = activeMode,
                onBack = {},
                isForward = { initial, target ->
                    modeOrder.indexOf(target) > modeOrder.indexOf(initial)
                }
            ) { mode ->
                when (mode) {
                    "atrust" -> {
                        ATrustConnectionCard(
                            defaultUsername = defaultUsername,
                            modifier = Modifier.padding(top = 12.dp),
                            onConnected = onConnectedOrChanged
                        )
                    }
                    "custom" -> {
                        CustomAcademicUrlInput(
                            modifier = Modifier.padding(top = 12.dp),
                            onApplied = { appliedMode ->
                                activeMode = appliedMode
                                onConnectedOrChanged()
                            }
                        )
                    }
                    else -> {
                        Spacer(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}
