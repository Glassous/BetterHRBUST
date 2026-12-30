package com.glassous.betterhrbust.feature.exams

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.ui.theme.BetterHRBUSTTheme
import java.time.LocalDateTime

/** Real Compose card previews, with deliberately synthetic exam records. */
@Preview(name = "考试卡片 · 普通手机", widthDp = 360, showBackground = true)
@Preview(
    name = "考试卡片 · 窄屏大字号深色",
    widthDp = 320, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true
)
@Composable
private fun ExamAgendaCardPreview() {
    val rows = ExamAgendaPolicy.present(
        listOf(
            ExamItem("EXAMPLE", "软件质量与测试技术（示例）", "2027-01-02 08:10--09:50",
                "示例校区 新教学楼 A301", "正常考试"),
            ExamItem("PENDING", "实验课程考核（示例）", "待定", "", "补考")
        ),
        LocalDateTime.parse("2027-01-01T08:00:00")
    ) { raw ->
        AcademicParsers.parseExamDateTime(raw)?.let { ExamTiming(it.date, it.start, it.end) }
    }
    BetterHRBUSTTheme {
        Column(
            modifier = Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            rows.forEach { ExamAgendaCard(it, showHistoryDetails = false) }
        }
    }
}
