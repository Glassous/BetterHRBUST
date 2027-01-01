package com.glassous.betterhrbust.feature.auth

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.glescompose.dialog.LiquidGlassDialog
import com.glassous.glescompose.dialog.LiquidGlassDialogAction
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogDismiss
import com.glassous.betterhrbust.core.ui.bringIntoViewOnFocus
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

/**
 * 会话失效或未登录时在当前页面弹出的紧凑登录卡片。
 * 登录成功 → [onSuccess]（页面重新拉取数据）；点「取消」/ 返回键 → [onDismiss]，停留原页面。
 */
@Composable
fun QuickLoginDialog(
    subtitle: String = "登录状态已失效，登录后继续使用当前功能",
    onDismiss: () -> Unit,
    onSuccess: () -> Unit
) {
    val app = remember { BetterHrbustApp.instance }
    val authRepo = remember { app.authRepository }
    val prefsManager = remember { app.preferencesManager }
    val atrustClient = remember { app.atrustClient }
    val prefs by prefsManager.preferencesFlow.collectAsState(initial = null)
    val atrustStatus by atrustClient.statusFlow.collectAsState()
    val savedConnectionMode = prefs?.connectionMode ?: "direct"
    var accessJourney by remember { mutableStateOf(LoginAccessJourney()) }
    val activeConnectionMode = accessJourney.mode ?: savedConnectionMode
    val routeTicket = accessJourney.ticket(app.httpClient.currentBaseUrl(), atrustStatus.connected,
        atrustClient.disconnectEpoch())
    fun currentRouteTicket() = accessJourney.ticket(app.httpClient.currentBaseUrl(), atrustClient.statusFlow.value.connected,
        atrustClient.disconnectEpoch())
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var username by remember { mutableStateOf(prefs?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var captcha by remember { mutableStateOf("") }
    var rememberPassword by remember { mutableStateOf(false) }
    var captchaBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isCaptchaLoading by remember { mutableStateOf(false) }
    var captchaJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var challengeTicket by remember { mutableStateOf<LoginAccessJourney.Ticket?>(null) }
    var captchaGeneration by remember { mutableStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var captchaErrorMessage by remember { mutableStateOf<String?>(null) }

    fun cancelInFlightCaptcha() {
        captchaGeneration += 1
        captchaJob?.cancel()
        captchaJob = null
        isCaptchaLoading = false
    }

    fun invalidateCaptcha() {
        cancelInFlightCaptcha()
        captchaBitmap = null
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
        accessJourney = accessJourney.applied(mode, app.httpClient.currentBaseUrl())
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
                applyOfficialLoginRoute(app, mode)
                commitAccessMode(mode)
            } catch (e: java.io.IOException) {
                accessJourney = accessJourney.applied(before.mode ?: savedConnectionMode, app.httpClient.currentBaseUrl())
                captchaErrorMessage = "连接方式保存失败，请重试。"
            } finally {
                routeSwitching = false
            }
        }
    }

    fun refreshCaptcha(cancelInFlight: Boolean = false) {
        if (isLoading) return
        if (cancelInFlight) {
            cancelInFlightCaptcha()
        } else if (isCaptchaLoading) {
            return
        }
        val expectedTicket = currentRouteTicket() ?: return
        val requestGen = ++captchaGeneration
        isCaptchaLoading = true
        captchaBitmap = null
        challengeTicket = null
        captcha = ""
        captchaJob = coroutineScope.launch {
            try {
                val bytes = authRepo.getCaptcha()
                if (requestGen != captchaGeneration || currentRouteTicket() != expectedTicket) return@launch
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bitmap == null) {
                    captchaErrorMessage = "验证码图片无效，请点击重试"
                } else {
                    captchaBitmap = bitmap
                    challengeTicket = expectedTicket
                    captchaErrorMessage = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: com.glassous.betterhrbust.core.network.VpnExpiredException) {
                if (requestGen == captchaGeneration) {
                    captchaErrorMessage = "aTrust 连接已失效，请重新连接"
                }
            } catch (e: Exception) {
                if (requestGen == captchaGeneration) {
                    captchaErrorMessage = "获取验证码失败，请重试"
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
        if (snapshot.connectionMode == "atrust") withContext(Dispatchers.IO) { app.atrustCookieJar.awaitLoaded() }
        if (accessJourney.mode == null) {
            app.httpClient.setBaseUrl(snapshot.academicBaseUrl)
            commitAccessMode(snapshot.connectionMode)
        }
    }
    LaunchedEffect(routeTicket) {
        invalidateCaptcha()
        errorMessage = null
        captchaErrorMessage = null
        if (routeTicket != null && !isLoading) refreshCaptcha()
    }

    // 回填「记住密码」凭证，仅在学号匹配时使用
    LaunchedEffect(prefs) {
        val snapshot = prefs ?: return@LaunchedEffect
        if (username.isBlank()) username = snapshot.username
        if (password.isBlank()) {
            UserPreferencesManager.resolveSavedPassword(username, snapshot.savedCredential)?.let {
                password = it
                rememberPassword = true
            }
        }
    }

    fun submit() {
        val submissionTicket = currentRouteTicket()
        if (!LoginAccessJourney.canSubmit(submissionTicket, challengeTicket, isLoading, isCaptchaLoading)) return
        if (username.isBlank() || password.isBlank()) {
            errorMessage = "请输入学号和密码"
            return
        }
        if (!captcha.trim().matches(Regex("[0-9A-Za-z]{4}"))) {
            errorMessage = "请输入 4 位验证码"
            return
        }
        if (captchaBitmap == null) {
            errorMessage = "请先获取验证码"
            return
        }
        val submitUsername = username.trim()
        val submitPassword = password
        val submitCaptcha = captcha.trim()
        val submitRemember = rememberPassword
        isLoading = true
        errorMessage = null
        coroutineScope.launch {
            app.syncManager.isSyncing.first { !it }
            if (submissionTicket != currentRouteTicket()) {
                isLoading = false
                errorMessage = "接入通道已改变，请重新获取验证码"
                return@launch
            }
            authRepo.login(submitUsername, submitPassword, submitCaptcha, submitRemember).collect { resource ->
                when (resource) {
                    is Resource.Loading -> isLoading = true
                    is Resource.Success -> {
                        isLoading = false
                        authRepo.markSessionExpired(false)
                        onSuccess()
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
        app, accessJourney, atrustStatus.connected,
        captchaErrorMessage != null, isLoading || isCaptchaLoading || routeSwitching,
        explicitConnection, onVerifiedRoute = { chooseOfficialMode(it, explicit = false) }
    )

    LiquidGlassDialog(
        onDismissRequest = { if (!isLoading && !routeSwitching) onDismiss() },
        shape = AppShapes.Hero,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "登录教务系统",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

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
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("学号") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    singleLine = true,
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .registerInputField(),
                    shape = AppTextFieldShape
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("教务密码") },
                    singleLine = true,
                    enabled = !isLoading,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .registerInputField(),
                    shape = AppTextFieldShape
                )

                Row(
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = captcha,
                        onValueChange = { if (it.length <= 4) captcha = it },
                        label = { Text("验证码") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus(); submit() }),
                        singleLine = true,
                        enabled = !isLoading,
                        modifier = Modifier
                            .weight(1f)
                            .registerInputField(),
                        shape = AppTextFieldShape
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 100.dp, height = 52.dp)
                            .clip(AppShapes.InnerCard)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable(enabled = routeTicket != null && !isLoading && !routeSwitching) { refreshCaptcha() },
                        contentAlignment = Alignment.Center
                    ) {
                        val bitmap = captchaBitmap
                        when {
                            isCaptchaLoading -> CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            bitmap != null -> Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "验证码，点击刷新",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                            else -> Text(
                                text = "点击刷新",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = rememberPassword,
                        onCheckedChange = { rememberPassword = it },
                        enabled = !isLoading
                    )
                    Text(
                        text = "记住密码",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                errorMessage?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }


            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassDialogAction {
                    TextButton(onClick = LocalLiquidGlassDialogDismiss.current, enabled = !isLoading) {
                        Text("取消")
                    }
                }
                if (showAcademic) {
                    LiquidGlassDialogAction {
                        Button(
                            onClick = { focusManager.clearFocus(); submit() },
                            enabled = !checkingAlternative && !routeSwitching && LoginAccessJourney.canSubmit(routeTicket, challengeTicket, isLoading, isCaptchaLoading),
                            shape = AppShapes.Pill
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text("登录")
                        }
                    }
                }
            }
        }
    }
}
