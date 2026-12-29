package com.glassous.betterhrbust.feature.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.ui.theme.AppShapes

/**
 * A single compact login status. Authentication is its own subpage in the same host;
 * regular users never have to choose whether they are "on campus" or "off campus".
 * Return true when the academic fields should be shown.
 */
@Composable
internal fun LoginConnectionPanel(
    mode: String,
    routeApplied: Boolean,
    gatewayReady: Boolean,
    captchaReady: Boolean,
    captchaLoading: Boolean,
    challengeFailed: Boolean,
    investigating: Boolean,
    loading: Boolean,
    defaultUsername: String,
    onChooseGateway: () -> Unit,
    onModeSelecting: (String) -> Unit,
    onModeApplied: (String) -> Unit,
    onRetry: () -> Unit,
): Boolean {
    var advanced by remember { mutableStateOf(false) }
    var gatewayPage by remember { mutableStateOf(false) }
    var gatewayBusy by remember { mutableStateOf(false) }
    val showGateway = gatewayPage && mode == "atrust" && routeApplied && (!gatewayReady || gatewayBusy)
    LaunchedEffect(gatewayReady, gatewayBusy) {
        if (gatewayReady && !gatewayBusy) gatewayPage = false
    }
    val enabled = !loading && !investigating
    BackHandler(enabled = showGateway || advanced) {
        if (!gatewayBusy) {
            if (showGateway) gatewayPage = false else advanced = false
        }
    }
    if (showGateway) {
        TextButton(onClick = { gatewayPage = false }, enabled = !gatewayBusy) { Text("返回教务登录") }
        ATrustConnectionCard(defaultUsername = defaultUsername, compactLogin = true,
            standaloneLogin = true, onBusyChange = { gatewayBusy = it },
            onConnected = { gatewayPage = false })
        return false
    }

    val presentation = LoginConnectionRecovery.presentation(mode, routeApplied, gatewayReady,
        captchaReady, captchaLoading, challengeFailed, investigating)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Normal state: a status line and a small advanced affordance, no large network card.
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                if (presentation == LoginConnectionRecovery.Presentation.READY) {
                    Text("教务已连接", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                } else if (presentation in setOf(LoginConnectionRecovery.Presentation.CONNECTING, LoginConnectionRecovery.Presentation.PREPARING)) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp)); Text("正在连接教务…", style = MaterialTheme.typography.labelLarge)
                } else Text("暂时无法连接教务", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = { advanced = !advanced }, enabled = enabled) {
                Text(if (advanced) "收起连接方式" else "连接方式")
            }
        }

        if (!advanced && (presentation == LoginConnectionRecovery.Presentation.NEED_GATEWAY ||
            presentation == LoginConnectionRecovery.Presentation.RETRY)) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = AppShapes.InnerCard, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val needsGateway = presentation == LoginConnectionRecovery.Presentation.NEED_GATEWAY || mode == "direct"
                    Text(if (needsGateway) "连接恢复后即可继续教务登录。" else "验证码暂时不可用，请重试。",
                        style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (needsGateway) {
                            FilledTonalButton(onClick = {
                                if (mode != "atrust") onChooseGateway()
                                gatewayPage = !gatewayReady
                                advanced = false
                            }, enabled = enabled) { Text(if (gatewayReady) "使用 aTrust 连接" else "连接学校统一认证") }
                            if (mode == "direct") TextButton(onClick = onRetry, enabled = enabled) { Text("重试") }
                        } else {
                            FilledTonalButton(onClick = onRetry, enabled = enabled) { Text("重试验证码") }
                        }
                    }
                }
            }
        }
        if (advanced || presentation == LoginConnectionRecovery.Presentation.CUSTOM_DRAFT) {
            Text("通常无需修改。仅在连接失败或使用指定地址时选择。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ConnectionModeSelector(
                selectedModeOverride = mode, compactLogin = true, enabled = enabled,
                onModeSelecting = onModeSelecting,
                onModeApplied = { selected ->
                    onModeApplied(selected)
                    advanced = false
                    if (selected == "atrust" && !gatewayReady) gatewayPage = true
                },
            )
        }
    }
    // On failure there is one recovery task instead of a disabled, misleading credential
    // form. The parent owns the form state, so the user's entries are preserved.
    return !advanced && presentation in setOf(
        LoginConnectionRecovery.Presentation.PREPARING,
        LoginConnectionRecovery.Presentation.CONNECTING,
        LoginConnectionRecovery.Presentation.READY
    )
}
