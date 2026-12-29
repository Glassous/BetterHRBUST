package com.glassous.betterhrbust.feature.auth

import android.graphics.BitmapFactory
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.bringIntoViewOnFocus
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.glescompose.glass.LocalRootBackdrop
import com.glassous.glescompose.glass.glassSurface
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.feature.ai.AiAssistantConfigStore
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first

/**
 * 顶部“登录状态已失效”悬浮胶囊横幅：接入项目液态玻璃材质与 Material 3 Expressive 主题色。
 *
 * 调用方以浮层方式摆放（对齐顶部、覆盖在内容之上）：出现 / 收起时不会推移其它区域。
 * 支持「忽略」收起，收起后本轮失效不再打扰（下次手动刷新失败仍会重新提示）。
 */
@Composable
fun SessionExpiredBanner(
    onReLoginClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalDarkTheme.current
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val backdrop = LocalRootBackdrop.current
    val interactionSource = remember { MutableInteractionSource() }

    val glassTint = MaterialTheme.colorScheme.surfaceContainerHigh.copy(
        alpha = if (isDark) 0.58f else 0.72f
    )
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(
        alpha = if (isDark) 0.45f else 0.55f
    )
    val bannerShape = AppShapes.Pill

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .glassSurface(
                    backdrop = backdrop,
                    shape = { bannerShape },
                    tintColor = glassTint,
                    blurRadius = 10.dp,
                    refractionHeight = 12.dp,
                    refractionAmount = 24.dp,
                    liquidGlassEnabled = liquidGlassEnabled,
                    depthEffect = true,
                    chromaticAberration = true
                )
                .border(1.dp, borderColor, bannerShape)
                // 悬浮在内容之上：拦截横幅自身区域的触摸，避免误触到下层页面
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {}
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(AppShapes.CookieBadge)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.LockReset,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = "登录状态已失效",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "离线数据可用，登录后恢复同步",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = onReLoginClick,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp),
                    shape = AppShapes.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = "重新登录",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "忽略",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * 重新登录覆盖层：在不退出应用或丢失当前离线浏览状态的前提下，快速重新登录教务系统。
 *
 * 以覆盖层形式从右侧滑入 / 滑出（与二级页面的滑入方向一致），顶部提供返回键，
 * 内容区可滚动并避让输入法。
 */
@Composable
fun ReLoginOverlay(
    onDismiss: () -> Unit,
    onLoginSuccess: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val authRepo = remember { BetterHrbustApp.instance.authRepository }
    val prefsManager = remember { BetterHrbustApp.instance.preferencesManager }
    val atrustClient = remember { BetterHrbustApp.instance.atrustClient }
    val prefs by prefsManager.preferencesFlow.collectAsState(initial = null)
    val atrustStatus by atrustClient.statusFlow.collectAsState()
    val savedConnectionMode = prefs?.connectionMode ?: "direct"
    var accessJourney by remember { mutableStateOf(LoginAccessJourney()) }
    val activeConnectionMode = accessJourney.mode ?: savedConnectionMode
    val routeTicket = accessJourney.ticket(BetterHrbustApp.instance.httpClient.currentBaseUrl(), atrustStatus.connected,
        atrustClient.disconnectEpoch())
    fun currentRouteTicket() = accessJourney.ticket(BetterHrbustApp.instance.httpClient.currentBaseUrl(), atrustClient.statusFlow.value.connected,
        atrustClient.disconnectEpoch())
    val coroutineScope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val focusManager = LocalFocusManager.current

    val initialUsername = prefs?.username ?: ""
    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    var captcha by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var rememberPassword by remember { mutableStateOf(false) }
    var prefilled by remember { mutableStateOf(false) }

    var captchaBytes by remember { mutableStateOf<ByteArray?>(null) }
    var isCaptchaLoading by remember { mutableStateOf(false) }
    var captchaJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var challengeTicket by remember { mutableStateOf<LoginAccessJourney.Ticket?>(null) }
    var captchaGeneration by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var captchaErrorMessage by remember { mutableStateOf<String?>(null) }
    var autoFillHint by remember { mutableStateOf<String?>(null) }
    var userInteracted by remember { mutableStateOf(false) }

    fun cancelInFlightCaptcha() {
        captchaGeneration += 1
        captchaJob?.cancel()
        captchaJob = null
        isCaptchaLoading = false
        autoFillHint = null
    }

    fun invalidateCaptcha() {
        cancelInFlightCaptcha()
        captchaBytes = null
        challengeTicket = null
        captcha = ""
    }

    fun selectAccessMode(mode: String) {
        accessJourney = accessJourney.selecting(mode)
        invalidateCaptcha()
        errorMessage = null
        captchaErrorMessage = null
    }

    fun commitAccessMode(mode: String) {
        accessJourney = accessJourney.applied(mode, BetterHrbustApp.instance.httpClient.currentBaseUrl())
    }

    var explicitConnection by remember { mutableStateOf(false) }
    var routeSwitching by remember { mutableStateOf(false) }
    fun selectManualAccessMode(mode: String) {
        explicitConnection = true
        selectAccessMode(mode)
    }
    fun chooseOfficialMode(mode: String, explicit: Boolean) {
        if (isLoading || routeSwitching) return
        if (explicit) explicitConnection = true
        val before = accessJourney
        routeSwitching = true
        selectAccessMode(mode)
        coroutineScope.launch {
            try {
                applyOfficialLoginRoute(BetterHrbustApp.instance, mode)
                commitAccessMode(mode)
            } catch (e: java.io.IOException) {
                accessJourney = accessJourney.applied(before.mode ?: savedConnectionMode, BetterHrbustApp.instance.httpClient.currentBaseUrl())
                captchaErrorMessage = "连接方式保存失败，请重试。"
            } finally {
                routeSwitching = false
            }
        }
    }

    fun refreshCaptcha(fromUser: Boolean = true, cancelInFlight: Boolean = false) {
        if (fromUser) {
            userInteracted = true
            autoFillHint = null
        }
        if (isLoading) return
        if (cancelInFlight) {
            cancelInFlightCaptcha()
        } else if (isCaptchaLoading) {
            return
        }
        val expectedTicket = currentRouteTicket() ?: return
        val requestGen = ++captchaGeneration
        isCaptchaLoading = true
        captchaBytes = null
        challengeTicket = null
        captcha = ""
        captchaJob = coroutineScope.launch {
            try {
                val bytes = authRepo.getCaptcha()
                if (requestGen != captchaGeneration || currentRouteTicket() != expectedTicket) return@launch
                if (BitmapFactory.decodeByteArray(bytes, 0, bytes.size) == null) {
                    throw java.io.IOException("验证码图片无效，请重新获取")
                }
                captchaBytes = bytes
                challengeTicket = expectedTicket
                captcha = ""
                if (errorMessage == captchaErrorMessage) errorMessage = null
                captchaErrorMessage = null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: com.glassous.betterhrbust.core.network.VpnExpiredException) {
                if (requestGen == captchaGeneration) {
                    captchaErrorMessage = e.message ?: "校外 aTrust 会话已过期，请重新连接 aTrust"
                    errorMessage = captchaErrorMessage
                }
            } catch (e: Exception) {
                if (requestGen == captchaGeneration) {
                    captchaErrorMessage = e.message ?: "获取验证码失败，请切换网络后重试"
                    errorMessage = captchaErrorMessage
                }
            } finally {
                if (requestGen == captchaGeneration) {
                    isCaptchaLoading = false
                    captchaJob = null
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        val snapshot = prefsManager.preferencesFlow.first()
        if (snapshot.connectionMode == "atrust") withContext(Dispatchers.IO) { BetterHrbustApp.instance.atrustCookieJar.awaitLoaded() }
        if (accessJourney.mode == null) {
            BetterHrbustApp.instance.httpClient.setBaseUrl(snapshot.academicBaseUrl)
            commitAccessMode(snapshot.connectionMode)
        }
    }
    var firstChallengePending by remember { mutableStateOf(true) }
    LaunchedEffect(routeTicket) {
        invalidateCaptcha()
        errorMessage = null
        captchaErrorMessage = null
        val expectedTicket = routeTicket ?: return@LaunchedEffect
        if (isLoading) return@LaunchedEffect
        val firstChallenge = firstChallengePending
        firstChallengePending = false
        val aiSettings = runCatching { AiAssistantConfigStore(context).loadSettings() }.getOrNull()
        val canAutoFill = aiSettings != null &&
            aiSettings.autoFillCaptcha &&
            aiSettings.apiKeyConfigured &&
            aiSettings.supportsVision
        if (!firstChallenge || !canAutoFill || userInteracted) {
            refreshCaptcha(fromUser = false)
        } else {
            val aiGen = ++captchaGeneration
            isCaptchaLoading = true
            autoFillHint = "正在调用 AI 自动识别验证码…"
            try {
                // The first real image is also the reachability check; an unreachable route
                // must not cause five AI retry requests before showing connection recovery.
                var firstBytes: ByteArray? = authRepo.getCaptcha().also { bytes ->
                    if (BitmapFactory.decodeByteArray(bytes, 0, bytes.size) == null) {
                        throw java.io.IOException("验证码图片无效")
                    }
                }
                if (aiGen != captchaGeneration || currentRouteTicket() != expectedTicket) return@LaunchedEffect
                val outcome = CaptchaAiSolver.solveWithRetry(
                    context = context,
                    fetchCaptcha = { firstBytes?.also { firstBytes = null } ?: authRepo.getCaptcha() },
                    verifyCaptcha = { authRepo.checkCaptcha(it) },
                    shouldStop = { aiGen != captchaGeneration || currentRouteTicket() != expectedTicket || captcha.isNotEmpty() || userInteracted },
                    onImageReady = { bytes ->
                        if (aiGen == captchaGeneration && currentRouteTicket() == expectedTicket && !userInteracted) {
                            captchaBytes = bytes
                            challengeTicket = expectedTicket
                            captchaErrorMessage = null
                            isCaptchaLoading = false
                        }
                    }
                )
                if (aiGen != captchaGeneration || currentRouteTicket() != expectedTicket) return@LaunchedEffect
                isCaptchaLoading = false
                if (outcome.code != null && captcha.isEmpty() && !userInteracted) {
                    captcha = outcome.code
                    autoFillHint = "已通过 AI 自动填充验证码"
                } else if (outcome.code == null && captcha.isEmpty() && !userInteracted) {
                    autoFillHint = "AI 自动识别失败（已尝试 5 次），请手动输入"
                    if (outcome.lastBytes == null) refreshCaptcha(fromUser = false)
                } else {
                    autoFillHint = null
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: com.glassous.betterhrbust.core.network.VpnExpiredException) {
                if (aiGen == captchaGeneration) {
                    isCaptchaLoading = false
                    autoFillHint = null
                    captchaErrorMessage = e.message ?: "校外 aTrust 会话已过期，请重新连接 aTrust"
                    errorMessage = captchaErrorMessage
                }
            } catch (e: java.io.IOException) {
                if (aiGen == captchaGeneration) {
                    isCaptchaLoading = false
                    autoFillHint = null
                    captchaErrorMessage = "暂时无法获取教务验证码，请检查连接。"
                    firstChallengePending = true
                }
            }
        }
    }

    // 回填「记住密码」凭证（仅首次生效，不覆盖用户正在输入的内容）
    LaunchedEffect(prefs) {
        val snapshot = prefs ?: return@LaunchedEffect
        if (prefilled) return@LaunchedEffect
        if (password.isBlank()) {
            val saved = UserPreferencesManager.resolveSavedPassword(username, snapshot.savedCredential)
            if (saved != null) {
                password = saved
                rememberPassword = true
            }
        }
        prefilled = true
    }

    fun submitLogin() {
        userInteracted = true
        val submissionTicket = currentRouteTicket()
        if (!LoginAccessJourney.canSubmit(submissionTicket, challengeTicket, isLoading, isCaptchaLoading)) return
        if (captchaBytes == null) {
            errorMessage = "请先获取验证码"
            return
        }
        if (username.isBlank() || password.isBlank()) {
            errorMessage = "请输入学号和密码"
            return
        }
        if (!captcha.trim().matches(Regex("[0-9A-Za-z]{4}"))) {
            errorMessage = "请输入 4 位验证码"
            return
        }

        val submitUsername = username.trim()
        val submitPassword = password
        val submitCaptcha = captcha.trim()
        val submitRemember = rememberPassword
        isLoading = true
        coroutineScope.launch {
            BetterHrbustApp.instance.syncManager.isSyncing.first { !it }
            if (submissionTicket != currentRouteTicket()) {
                isLoading = false
                errorMessage = "接入通道已改变，请重新获取验证码"
                return@launch
            }
            authRepo.login(submitUsername, submitPassword, submitCaptcha, submitRemember).collect { resource ->
                when (resource) {
                    is Resource.Loading -> {
                        isLoading = true
                        errorMessage = null
                    }
                    is Resource.Success -> {
                        isLoading = false
                        authRepo.markSessionExpired(false)
                        onLoginSuccess()
                        onDismiss()
                    }
                    is Resource.Error -> {
                        isLoading = false
                        errorMessage = resource.message
                        refreshCaptcha()
                    }
                }
            }
        }
    }

    val checkingAlternative = rememberAutomaticConnectionRecovery(
        BetterHrbustApp.instance, accessJourney, atrustStatus.connected,
        captchaErrorMessage != null, isLoading || isCaptchaLoading || routeSwitching,
        explicitConnection, onVerifiedRoute = { chooseOfficialMode(it, explicit = false) }
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(
                    top = LocalTopContentInset.current + 16.dp,
                    bottom = LocalBottomContentInset.current + 32.dp
                ),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = "重新登录",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "教务会话已超时，重新登录后将恢复在线同步",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            val showAcademic = LoginConnectionPanel(
                mode = activeConnectionMode,
                routeApplied = accessJourney.route != null,
                gatewayReady = atrustStatus.connected,
                captchaReady = routeTicket != null && routeTicket == challengeTicket,
                captchaLoading = isCaptchaLoading,
                challengeFailed = captchaErrorMessage != null,
                investigating = checkingAlternative || routeSwitching,
                loading = isLoading,
                defaultUsername = username,
                onChooseGateway = { chooseOfficialMode("atrust", explicit = true) },
                onModeSelecting = ::selectManualAccessMode,
                onModeApplied = ::commitAccessMode,
                onRetry = { refreshCaptcha() },
            )
            if (showAcademic) {
                if (errorMessage != null && errorMessage != captchaErrorMessage) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppShapes.Card,
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = errorMessage!!,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                // Username
                OutlinedTextField(
                    value = username,
                    enabled = !isLoading,
                    onValueChange = { username = it },
                    label = { Text("学号") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .registerInputField(),
                    shape = AppTextFieldShape
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Password
                OutlinedTextField(
                    value = password,
                    enabled = !isLoading,
                    onValueChange = { password = it },
                    label = { Text("教务密码") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                            Icon(
                                imageVector = if (isPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = null
                            )
                        }
                    },
                    visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .registerInputField(),
                    shape = AppTextFieldShape
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Captcha Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = captcha,
                        enabled = !isLoading,
                        onValueChange = { if (it.length <= 4) captcha = it },
                        label = { Text("验证码") },
                        placeholder = { Text("4位数字") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            focusManager.clearFocus()
                            submitLogin()
                        }),
                        modifier = Modifier
                            .weight(1f)
                            .registerInputField(),
                        shape = AppTextFieldShape
                    )

                    Box(
                        modifier = Modifier
                            .width(112.dp)
                            .height(56.dp)
                            .clip(AppShapes.InnerCard)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(enabled = routeTicket != null && !isLoading && !routeSwitching) { refreshCaptcha() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCaptchaLoading) {
                            CircularWavyProgressIndicator(modifier = Modifier.size(24.dp))
                        } else if (captchaBytes != null) {
                            val bitmap = remember(captchaBytes) {
                                BitmapFactory.decodeByteArray(captchaBytes, 0, captchaBytes!!.size)
                            }
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = "验证码",
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text("解析失败", style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("点击获取", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (autoFillHint != null) {
                    Text(
                        text = autoFillHint!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                // 记住密码：勾选后账号密码保存在本机，下次打开自动填入；取消勾选立即清除
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = rememberPassword,
                        onCheckedChange = { checked ->
                            rememberPassword = checked
                            if (!checked) coroutineScope.launch { prefsManager.clearSavedCredential() }
                        }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "记住密码",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = {
                        focusManager.clearFocus()
                        submitLogin()
                    },
                    enabled = !checkingAlternative && !routeSwitching && LoginAccessJourney.canSubmit(routeTicket, challengeTicket, isLoading, isCaptchaLoading),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = AppShapes.Pill
                ) {
                    if (isLoading) {
                        CircularWavyProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("正在重新连接...")
                    } else {
                        Text("恢复在线登录", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            TextButton(onClick = onDismiss, enabled = !isLoading && !routeSwitching,
                modifier = Modifier.fillMaxWidth()) { Text("暂时继续离线浏览") }
        }
    }
}
