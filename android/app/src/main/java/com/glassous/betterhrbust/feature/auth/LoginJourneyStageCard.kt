package com.glassous.betterhrbust.feature.auth

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Compact progress label: the actual form carries its own field labels and errors. */
@Composable
internal fun LoginJourneyStageCard(
    mode: String,
    stage: LoginAccessJourney.Stage,
    fetchingChallenge: Boolean,
) {
    val remote = mode == "atrust"
    val title = when (stage) {
        LoginAccessJourney.Stage.PREPARING -> "正在准备接入方式…"
        LoginAccessJourney.Stage.CUSTOM_ADDRESS -> "先应用教务地址"
        LoginAccessJourney.Stage.GATEWAY -> "1/3  连接校外通道"
        LoginAccessJourney.Stage.ACADEMIC -> if (remote) "2/3  教务登录" else "教务登录"
        LoginAccessJourney.Stage.AUTHENTICATING -> "正在验证教务账号…"
    }
    val message = when (stage) {
        LoginAccessJourney.Stage.GATEWAY -> "连接成功后自动获取教务验证码。"
        LoginAccessJourney.Stage.ACADEMIC -> when {
            fetchingChallenge -> "正在获取教务验证码…"
            remote -> "请使用教务密码，它可能和统一认证密码不同。"
            else -> null
        }
        else -> null
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (message != null) Text(message, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
