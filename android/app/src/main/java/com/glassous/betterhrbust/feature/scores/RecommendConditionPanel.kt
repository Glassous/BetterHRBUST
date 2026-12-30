package com.glassous.betterhrbust.feature.scores

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.model.RecommendStats

@Composable
internal fun RecommendConditionPanel(result: RecommendStats) {
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    val tone = when (result.status) { "met" -> colors.primary; "unmet" -> colors.error; else -> colors.onSurfaceVariant }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(L("推免成绩条件自检", "Recommendation Eligibility Check"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(result.statusLabel, style = MaterialTheme.typography.labelMedium, color = tone, fontWeight = FontWeight.SemiBold)
        }
        Text(result.scopeLabel, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        Text(result.retakeText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(if (result.policy == null) L("已记录的必修补考/重修门数", "Recorded required makeup/retake courses") else L("补考/重修课程数（含不合格任选）", "Makeup/retake count (incl. failed electives)"), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Text((if (result.policy == null) L("必修成绩", "Required grades") else L("非任选成绩", "Non-elective grades")) + " · " + result.passText, style = MaterialTheme.typography.bodyMedium, color = if (result.failedCount > 0) colors.error else colors.onSurface)
        if (result.pendingCount > 0) Text(L("待出分 ${result.pendingCount} 门", "${result.pendingCount} pending"), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        if (result.unknownCount > 0) Text(L("课程信息待核对 ${result.unknownCount} 门", "${result.unknownCount} to verify"), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        if (result.policy != null) {
            Text(L("核对第4条两项成绩条件，不含排名及其他资格条件。", "Checks Article 4 grade criteria only; excludes ranking."), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            TextButton(onClick = { uriHandler.openUri(result.policy.reference) }) { Text(L("学院细则 · ${result.policy.date}", "Policy · ${result.policy.date}")) }
        } else Text(L("正式条件请查看所在学院对应年级的细则。", "Refer to your college's official rules for your cohort."), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}
