package com.glassous.betterhrbust.feature.oauth

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.oauth.OAuthManager
import com.glassous.betterhrbust.core.oauth.OAuthProtocol
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogDismiss
import com.glassous.betterhrbust.core.util.ExternalLinks

sealed interface ExternalOAuthDialogState {
    data object Hidden : ExternalOAuthDialogState
    data class Verifying(val request: OAuthProtocol.AuthRequest) : ExternalOAuthDialogState
    data class Unauthenticated(
        val request: OAuthProtocol.AuthRequest,
        val detail: String = ""
    ) : ExternalOAuthDialogState
    data class Consent(
        val request: OAuthProtocol.AuthRequest,
        val identity: OAuthProtocol.StudentIdentity,
        val signError: String = ""
    ) : ExternalOAuthDialogState
    data class Error(val message: String) : ExternalOAuthDialogState
}

@Composable
fun ExternalOAuthDialogHost(
    state: ExternalOAuthDialogState,
    oauthManager: OAuthManager,
    onDismiss: () -> Unit,
    onGoLogin: (OAuthProtocol.AuthRequest) -> Unit,
    onUpdateError: (OAuthProtocol.AuthRequest, OAuthProtocol.StudentIdentity, String) -> Unit
) {
    val context = LocalContext.current

    when (state) {
        is ExternalOAuthDialogState.Hidden -> Unit

        is ExternalOAuthDialogState.Verifying -> {
            LiquidGlassAlertDialog(
                onDismissRequest = onDismiss,
                icon = { LoadingIndicator(modifier = Modifier.size(28.dp)) },
                title = { Text("正在核验学生身份") },
                text = {
                    Text(
                        "正在向教务系统实时校验登录状态与学籍信息，绝不读取本地离线缓存…",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    OutlinedButton(onClick = LocalLiquidGlassDialogDismiss.current) { Text("取消") }
                }
            )
        }

        is ExternalOAuthDialogState.Unauthenticated -> {
            LiquidGlassAlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                title = { Text("请先登录教务系统") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "收到外部应用的学生身份认证请求，但当前未登录教务系统或会话已过期。",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "安全说明",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    "为确保学生身份真实性，身份认证仅支持在线实时核验，绝不读取本地离线缓存。请先完成一次有效登录后再继续授权。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (state.detail.isNotBlank()) {
                            Text(
                                "检测详情：${state.detail}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = LocalLiquidGlassDialogDismiss.current) { Text("取消") }
                },
                confirmButton = {
                    Button(onClick = { onGoLogin(state.request) }) { Text("前往登录") }
                }
            )
        }

        is ExternalOAuthDialogState.Consent -> {
            val targetHost = OAuthProtocol.redirectHost(state.request.redirectUri)
                .ifEmpty { "手动复制凭证" }
            LiquidGlassAlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text("授权提供哈理工学生身份") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DialogMetaRow("请求应用", state.request.clientId)
                                DialogMetaRow("回调来源", targetHost)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "将实时提供以下非敏感学籍信息：",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                state.request.scopes.forEach { scope ->
                                    val (label, rawVal) = OAuthProtocol.scopePreview(scope, state.identity)
                                    DialogMetaRow(label, rawVal.ifBlank { "（未获取到）" })
                                }
                            }
                        }
                        Text(
                            "隐私保护：不会提供真实姓名、身份证号、手机号、邮箱、教务密码或会话 Cookie。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (state.signError.isNotBlank()) {
                            Text(
                                state.signError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = onDismiss) { Text("拒绝") }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            oauthManager.signToken(state.request, state.identity)
                                .onSuccess { token ->
                                    if (state.request.redirectUri.isNotEmpty()) {
                                        val callbackUrl = runCatching {
                                            OAuthProtocol.buildCallbackUrl(
                                                state.request.redirectUri,
                                                token,
                                                state.request.state
                                            )
                                        }.getOrElse { err ->
                                            onUpdateError(
                                                state.request,
                                                state.identity,
                                                err.message ?: "构造回调链接失败"
                                            )
                                            return@onSuccess
                                        }
                                        onDismiss()
                                        ExternalLinks.open(context, callbackUrl)
                                        Toast.makeText(context, "已授权并返回浏览器完成认证", Toast.LENGTH_SHORT).show()
                                    } else {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("sso_token", token))
                                        onDismiss()
                                        Toast.makeText(context, "已生成授权凭证并复制到剪贴板", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .onFailure { err ->
                                    onUpdateError(
                                        state.request,
                                        state.identity,
                                        err.message ?: "签发认证凭证失败"
                                    )
                                }
                        }
                    ) {
                        Text(if (state.request.redirectUri.isNotEmpty()) "同意授权并跳转" else "同意并复制")
                    }
                }
            )
        }

        is ExternalOAuthDialogState.Error -> {
            LiquidGlassAlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("无法处理认证请求") },
                text = { Text(state.message, style = MaterialTheme.typography.bodyMedium) },
                confirmButton = {
                    Button(onClick = LocalLiquidGlassDialogDismiss.current) { Text("确定") }
                }
            )
        }
    }
}

@Composable
private fun DialogMetaRow(label: String, value: String) {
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
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
