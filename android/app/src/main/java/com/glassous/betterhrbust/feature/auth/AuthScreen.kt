package com.glassous.betterhrbust.feature.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateDpAsState
import com.glassous.betterhrbust.core.ui.components.tabletEntrance
import com.glassous.betterhrbust.core.datastore.Landscape
import com.glassous.betterhrbust.feature.dashboard.LandscapeArt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.saveable.rememberSaveable
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.R
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.i18n.AppLanguagePickerChip
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.LocalResolvedLocale
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.betterhrbust.core.ui.bringIntoViewOnFocus
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.betterhrbust.core.ui.theme.warningBannerColors
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.feature.ai.AiAssistantConfigStore
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first

@Composable
fun AuthScreen(
    onLoginSuccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val authRepo = remember { BetterHrbustApp.instance.authRepository }
    val prefsManager = remember { BetterHrbustApp.instance.preferencesManager }
    val atrustClient = remember { BetterHrbustApp.instance.atrustClient }
    val coroutineScope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val focusManager = LocalFocusManager.current
    val isSessionExpired by authRepo.isSessionExpired.collectAsState()
    val prefs by prefsManager.preferencesFlow.collectAsState(initial = null)
    val atrustStatus by atrustClient.statusFlow.collectAsState()
    val savedConnectionMode = prefs?.connectionMode ?: "direct"
    var accessJourney by remember { mutableStateOf(LoginAccessJourney()) }
    val activeConnectionMode = accessJourney.mode ?: savedConnectionMode
    val routeTicket = accessJourney.ticket(BetterHrbustApp.instance.httpClient.currentBaseUrl(), atrustStatus.connected,
        atrustClient.disconnectEpoch())
    fun currentRouteTicket() = accessJourney.ticket(BetterHrbustApp.instance.httpClient.currentBaseUrl(), atrustClient.statusFlow.value.connected,
        atrustClient.disconnectEpoch())
    // Login is a brand surface, independent of the user's seasonal launcher alias.
    // Always use the project's own official adaptive/default icon; text is the safe
    // fallback if a resource cannot be decoded.
    val appLogoBitmap = remember(context) {
        runCatching {
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
                ?.toBitmap(width = 168, height = 168)?.asImageBitmap()
        }.getOrNull()
    }

    var username by rememberSaveable { mutableStateOf("") }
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
                captchaErrorMessage = null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: com.glassous.betterhrbust.core.network.VpnExpiredException) {
                if (requestGen == captchaGeneration) {
                    captchaErrorMessage = e.message ?: "校外 aTrust 会话已过期，请重新连接 aTrust。"
                }
            } catch (e: Exception) {
                if (requestGen == captchaGeneration) {
                    captchaErrorMessage = "获取验证码失败，请重试或检查连接方式。"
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
                    captchaErrorMessage = e.message ?: "校外 aTrust 会话已过期，请重新连接 aTrust。"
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

    // 回填本地保存的账号与「记住密码」凭证（仅首次生效，不覆盖用户正在输入的内容）
    LaunchedEffect(prefs) {
        val snapshot = prefs ?: return@LaunchedEffect
        if (prefilled) return@LaunchedEffect
        if (snapshot.username.isNotEmpty() && username.isBlank()) {
            username = snapshot.username
        }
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
        val english = com.glassous.betterhrbust.core.i18n.AppLocale.isEnglish(context)
        if (captchaBytes == null) {
            errorMessage = if (english) "Please load the captcha first" else "请先获取验证码"
            return
        }
        if (username.isBlank() || password.isBlank()) {
            errorMessage = if (english) "Enter your student ID and password" else "请输入学号和密码"
            return
        }
        if (!captcha.trim().matches(Regex("[0-9A-Za-z]{4}"))) {
            errorMessage = if (english) "Enter the 4-character captcha" else "请输入 4 位验证码"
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
                        onLoginSuccess()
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val wide = maxWidth >= 900.dp && maxHeight >= 480.dp
            val enlargedHeading = LocalDensity.current.fontScale > 1.3f
            val compactHeading = maxWidth < 350.dp || enlargedHeading
            val artWidth = (maxWidth.coerceAtMost(1080.dp) - 568.dp).coerceIn(332.dp, 512.dp)
            val topSpace by animateDpAsState(
                if (wide) 24.dp else (maxHeight * 0.06f).coerceIn(16.dp, 56.dp),
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(), label = "loginTopSpace"
            )
            AppLanguagePickerChip(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = if (wide) 40.dp else 20.dp)
            )
            Row(
                Modifier.align(Alignment.Center).widthIn(max = 1080.dp).fillMaxSize()
                    .padding(horizontal = if (wide) 40.dp else 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                AnimatedVisibility(
                    visibleState = remember { MutableTransitionState(false) }.apply { targetState = wide },
                    enter = expandHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec(), Alignment.Start) +
                        fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = shrinkHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec(), Alignment.Start) +
                        fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    label = "loginLandscape"
                ) {
                    Surface(
                        modifier = Modifier.width(artWidth + 48.dp).fillMaxHeight()
                            .padding(end = 48.dp, top = 40.dp, bottom = 40.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = Color.White,
                        shape = MaterialTheme.shapes.extraLarge
                    ) {
                        val night = LocalDarkTheme.current
                        LandscapeArt(
                            prefs?.landscape?.takeIf { it.seed != null } ?: Landscape.MOUNTAIN,
                            if (night) 0.9f else 0.12f, Modifier.fillMaxSize(), day = 0.55f
                        )
                        Column(
                            Modifier.fillMaxSize()
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
                                .verticalScroll(rememberScrollState()).padding(36.dp),
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            appLogoBitmap?.let {
                                Image(it, null, Modifier.size(88.dp).clip(MaterialTheme.shapes.large))
                            }
                            Spacer(Modifier.height(24.dp))
                            Text("BetterHRBUST", style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                L("哈尔滨理工大学 · 教务在线", "Harbin University of Science and Technology · Academic Portal"),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().tabletEntrance().imePadding()
                        .verticalScroll(rememberScrollState()).padding(top = topSpace, bottom = 32.dp),
                    horizontalAlignment = Alignment.Start
                ) {
                    AnimatedContent(wide, label = "loginTitle") { showTitle ->
                        if (showTitle) {
                            Text(
                                L("登录教务在线", "Sign in to Academic Portal"),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            // 图标移至名称左边，与名称一同居左显示；移除副标题
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Start
                            ) {
                                appLogoBitmap?.let { bitmap ->
                                    Image(
                                        bitmap = bitmap,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .size(if (compactHeading) 42.dp else 56.dp)
                                            .clip(RoundedCornerShape(if (compactHeading) 12.dp else 16.dp))
                                    )
                                    Spacer(Modifier.width(16.dp))
                                }
                                Text(
                                    text = "BetterHRBUST",
                                    style = when {
                                        enlargedHeading -> MaterialTheme.typography.titleMedium
                                        compactHeading -> MaterialTheme.typography.titleLarge
                                        else -> MaterialTheme.typography.headlineLarge
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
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
                        // 会话失效提示：不满足"一周节流"条件时此处仍会展示（仅登录页告知）
                        if (isSessionExpired) {
                            val warning = warningBannerColors(LocalDarkTheme.current)
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = AppShapes.Card,
                                color = warning.container,
                                border = BorderStroke(1.dp, warning.border)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = L("登录状态已失效", "Session expired"),
                                        color = warning.content,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = L(
                                            "教务会话已过期，本地缓存的课表 / 成绩 / 考试数据仍可离线查看；重新登录后即可手动刷新最新数据。",
                                            "Your Academic Portal session has expired. Cached timetable, grades, and exams remain available offline. Sign in again to refresh."
                                        ),
                                        color = warning.content,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                        }

                        if (errorMessage != null) {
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
                            label = { Text(L("学号", "Student ID")) },
                            placeholder = { Text(L("例如 2401234567", "e.g. 2401234567")) },
                            leadingIcon = {
                                Icon(imageVector = Icons.Default.Person, contentDescription = null)
                            },
                            singleLine = true,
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

                        Spacer(modifier = Modifier.height(14.dp))

                        // Password
                        OutlinedTextField(
                            value = password,
                            enabled = !isLoading,
                            onValueChange = { password = it },
                            label = { Text(L("教务密码", "Password")) },
                            leadingIcon = {
                                Icon(imageVector = Icons.Default.Lock, contentDescription = null)
                            },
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
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Next
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewOnFocus()
                                .registerInputField(),
                            shape = AppTextFieldShape
                        )

                        Spacer(modifier = Modifier.height(14.dp))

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
                                label = { Text(L("验证码", "Captcha")) },
                                placeholder = { Text(L("4位数字", "4 digits")) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done
                                ),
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
                                    CircularWavyProgressIndicator(modifier = Modifier.size(28.dp))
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
                                        Text(L("解析失败", "Failed"), style = MaterialTheme.typography.bodySmall)
                                    }
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(L("点击获取", "Tap to load"), style = MaterialTheme.typography.bodySmall)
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
                                text = L("记住密码", "Remember password"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Submit Button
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
                                Text(L("正在登录...", "Signing in..."))
                            } else {
                                Text(L("登录", "Sign In"), fontWeight = FontWeight.SemiBold)
                            }
                        }

                    }
                }
            }
        }
    }
}
