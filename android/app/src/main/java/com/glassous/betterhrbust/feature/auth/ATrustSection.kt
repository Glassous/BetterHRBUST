package com.glassous.betterhrbust.feature.auth

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.net.Uri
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.network.ATrustClient
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.feature.webcontainer.captureATrustCookiesFromWebViewAsync
import com.glassous.betterhrbust.feature.webcontainer.captureATrustCookiesFromWebViewSuspend
import com.glassous.betterhrbust.feature.webcontainer.pushATrustCookiesToWebViewAsync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    onModeChanged: (String) -> Unit = {}
) {
    val app = remember { BetterHrbustApp.instance }
    val prefs by app.preferencesManager.preferencesFlow.collectAsState(initial = null)
    val coroutineScope = rememberCoroutineScope()

    val savedMode = prefs?.connectionMode ?: "direct"
    var showCustomInput by remember(savedMode) { mutableStateOf(savedMode == "custom") }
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
            FilterChip(
                selected = savedMode == "direct" && !showCustomInput,
                onClick = {
                    showCustomInput = false
                    customError = null
                    app.httpClient.setBaseUrl("")
                    app.portalRepository.clearCache()
                    coroutineScope.launch {
                        app.preferencesManager.setAcademicBaseUrl("")
                        onModeChanged("direct")
                    }
                },
                label = { Text("校园网直连") },
                shape = AppShapes.Pill
            )
            FilterChip(
                selected = savedMode == "atrust" && !showCustomInput,
                onClick = {
                    showCustomInput = false
                    customError = null
                    app.httpClient.setBaseUrl(AcademicHttpClient.ATRUST_BASE_URL)
                    app.portalRepository.clearCache()
                    coroutineScope.launch {
                        app.preferencesManager.setAcademicBaseUrl(AcademicHttpClient.ATRUST_BASE_URL)
                        onModeChanged("atrust")
                    }
                },
                label = { Text("校外 aTrust") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.VpnLock,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                shape = AppShapes.Pill
            )
            FilterChip(
                selected = showCustomInput || savedMode == "custom",
                onClick = { showCustomInput = !showCustomInput },
                label = { Text("自定义") },
                shape = AppShapes.Pill
            )
        }

        if (showCustomInput) {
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
                    },
                    label = { Text("自定义教务根地址") },
                    placeholder = { Text("https://example.edu.cn/academic/") },
                    singleLine = true,
                    isError = customError != null,
                    modifier = Modifier
                        .weight(1f)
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
                        app.httpClient.setBaseUrl(normalized)
                        app.portalRepository.clearCache()
                        coroutineScope.launch {
                            app.preferencesManager.setAcademicBaseUrl(normalized)
                            onModeChanged(
                                when {
                                    AcademicHttpClient.isOfficialBase(normalized) -> "direct"
                                    AcademicHttpClient.isATrustBase(normalized) -> "atrust"
                                    else -> "custom"
                                }
                            )
                        }
                    },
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
}

/**
 * 校外 aTrust 零信任网关连接面板：
 * 支持统一身份认证（CAS 密码 + 图形验证码 + 短信二次验证）以及内置 WebView 登录兜底。
 */
@Composable
fun ATrustConnectionCard(
    defaultUsername: String = "",
    modifier: Modifier = Modifier,
    onConnected: () -> Unit = {}
) {
    val app = remember { BetterHrbustApp.instance }
    val atrustClient = remember { app.atrustClient }
    val status by atrustClient.statusFlow.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    var casUsername by remember(defaultUsername) {
        mutableStateOf(
            status.username.ifBlank { defaultUsername }
        )
    }
    LaunchedEffect(status.username) {
        if (casUsername.isBlank() && status.username.isNotBlank()) {
            casUsername = status.username
        }
    }
    var casPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    var pendingChallenge by remember { mutableStateOf<ATrustClient.LoginChallenge?>(null) }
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

    LaunchedEffect(smsCooldown) {
        if (smsCooldown > 0) {
            delay(1000L)
            smsCooldown -= 1
        }
    }

    fun resetInteractiveFlow() {
        pendingChallenge = null
        casCaptchaBytes = null
        casCaptchaInput = ""
        mfaChallenge = null
        smsCode = ""
        errorTip = null
    }

    fun handleOutcome(outcome: ATrustClient.LoginOutcome) {
        when (outcome) {
            is ATrustClient.LoginOutcome.Done -> {
                casPassword = ""
                resetInteractiveFlow()
                statusTip = outcome.message
                onConnected()
            }
            is ATrustClient.LoginOutcome.NeedCaptcha -> {
                pendingChallenge = outcome.challenge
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
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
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
                        text = if (status.connected) "校外 aTrust 已连接" else "校外 aTrust 未连接",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (status.connected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }

                if (status.connected) {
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

            if (status.connected) {
                val summary = buildString {
                    if (status.username.isNotBlank()) append("账号 ${status.username} · ")
                    append(if (status.hasWebProxyToken) "WebProxy 通票就绪" else "门户会话在线")
                }
                Text(
                    text = statusTip ?: summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "使用学校统一身份认证（CAS）建立校外 WebProxy 通道，认证密码仅单次提交不保存。",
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
                } else if (status.detail.isNotBlank()) {
                    Text(
                        text = status.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                val currentMfa = mfaChallenge
                if (currentMfa != null) {
                    // 第二步：短信二次认证（reAuthType=3）
                    val phoneLabel = currentMfa.maskedPhone.ifBlank { "已绑定手机号" }
                    Text(
                        text = "短信二次认证（$phoneLabel）",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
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
                            modifier = Modifier
                                .weight(1f)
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
                            Text(if (smsCooldown > 0) "${smsCooldown}s" else "发送短信")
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            modifier = Modifier.weight(1f),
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
                    // 第一步：统一身份认证账号密码登录
                    OutlinedTextField(
                        value = casUsername,
                        onValueChange = { casUsername = it },
                        label = { Text("统一身份认证学工号") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        singleLine = true,
                        enabled = !isBusy,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .registerInputField(),
                        shape = AppTextFieldShape
                    )
                    OutlinedTextField(
                        value = casPassword,
                        onValueChange = { casPassword = it },
                        label = { Text("统一身份认证密码") },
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
                            .registerInputField(),
                        shape = AppTextFieldShape
                    )

                    if (pendingChallenge != null && casCaptchaBytes != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = casCaptchaInput,
                                onValueChange = { casCaptchaInput = it },
                                label = { Text("认证验证码") },
                                singleLine = true,
                                enabled = !isBusy,
                                modifier = Modifier
                                    .weight(1f)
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                    } catch (e: Exception) {
                                        errorTip = e.message ?: "连接 aTrust 失败，请稍后重试或改用浏览器登录"
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            },
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f),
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
                            Text("连接 aTrust")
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
                            Text("浏览器登录")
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
    val portalOrigin = remember { app.atrustClient.portalOrigin().trimEnd('/') }
    val proxyHost = remember {
        app.atrustClient.academicBaseUrl().toHttpUrlOrNull()?.host?.lowercase()
            ?: ATrustClient.DEFAULT_WEBPROXY_HOST
    }
    var progress by remember { mutableIntStateOf(0) }
    var syncing by remember { mutableStateOf(false) }
    var syncHint by remember { mutableStateOf<String?>(null) }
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
                val checked = app.atrustClient.checkOnline()
                if (checked.connected) {
                    onConnected()
                } else if (!auto) {
                    syncHint = "尚未检测到有效 aTrust 会话，请先在页面中完成登录"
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
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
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
                    .padding(padding)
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

                            override fun onPageFinished(view: WebView?, url: String?) {
                                progress = 100
                                if (!app.httpClient.isUsingATrust() ||
                                    app.atrustClient.disconnectEpoch() != startDisconnectEpoch
                                ) {
                                    return
                                }
                                if (url != null && ATrustClient.isATrustBaseUrl(url)) {
                                    val isPortalDone = url.contains("/portal/", ignoreCase = true) &&
                                        !url.contains("login", ignoreCase = true)
                                    val isProxy = url.toHttpUrlOrNull()?.host?.equals(proxyHost, ignoreCase = true) == true
                                    captureATrustCookiesFromWebViewAsync(
                                        expectedDisconnectEpoch = startDisconnectEpoch
                                    ) { captured ->
                                        if (captured && (isPortalDone || isProxy)) {
                                            trySyncAndVerify(auto = true)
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
                                loadUrl("$portalOrigin/")
                            }
                        }
                    }
                }
            )
        }
    }
}

/**
 * 「我的」页面中弹出的网络接入与校外 aTrust 管理底部面板。
 */
@Composable
fun ATrustSettingsBottomSheet(
    defaultUsername: String = "",
    onDismiss: () -> Unit,
    onConnectedOrChanged: () -> Unit = {}
) {
    val app = remember { BetterHrbustApp.instance }
    val prefs by app.preferencesManager.preferencesFlow.collectAsState(initial = null)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "校外访问（aTrust）与教务地址",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "在校外无法直连校园网时，可切换到「校外 aTrust」并登录统一身份认证，无需安装深信服客户端即可同步课表、成绩与门户公告。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            ConnectionModeSelector(
                onModeChanged = { onConnectedOrChanged() }
            )

            if (prefs?.connectionMode == "atrust") {
                ATrustConnectionCard(
                    defaultUsername = defaultUsername,
                    onConnected = onConnectedOrChanged
                )
            }
        }
    }
}
