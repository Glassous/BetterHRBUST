package com.glassous.betterhrbust.feature.scores

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.model.RecommendStats

@Composable
internal fun RecommendConditionPanel(result: RecommendStats) {
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    val tone = when (result.status) { "met" -> colors.primary; "unmet" -> colors.error; else -> colors.onSurfaceVariant }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("推免成绩条件自检", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(result.statusLabel, style = MaterialTheme.typography.labelMedium, color = tone, fontWeight = FontWeight.SemiBold)
        }
        Text(result.scopeLabel, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        Text(result.retakeText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(if (result.policy == null) "已记录的必修补考/重修门数" else "补考/重修课程数（含不合格任选）", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Text((if (result.policy == null) "必修成绩" else "非任选成绩") + " · " + result.passText, style = MaterialTheme.typography.bodyMedium, color = if (result.failedCount > 0) colors.error else colors.onSurface)
        if (result.pendingCount > 0) Text("待出分 ${result.pendingCount} 门", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        if (result.unknownCount > 0) Text("课程信息待核对 ${result.unknownCount} 门", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        if (result.policy != null) {
            Text("核对第4条两项成绩条件，不含排名及其他资格条件。", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            TextButton(onClick = { uriHandler.openUri(result.policy.reference) }) { Text("学院细则 · ${result.policy.date}") }
        } else Text("正式条件请查看所在学院对应年级的细则。", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}
