package com.glassous.betterhrbust.feature.dashboard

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
import com.glassous.betterhrbust.feature.exams.ExamAgendaPolicy
import com.glassous.betterhrbust.feature.exams.ExamTiming
import java.time.LocalDateTime

// Actual dashboard component at the cell widths of its two-column phone grid
// and the single-column large-font layout, populated with synthetic records.
@Preview(name = "概览考试卡 · 双列手机", widthDp = 166, showBackground = true)
@Preview(name = "概览考试卡 · 更窄手机", widthDp = 146, showBackground = true)
@Preview(name = "概览考试卡 · 深色大字", widthDp = 304, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DashboardExamPreview() {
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
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ExamCountdownBentoCard(rows[0], "", false) {}
            ExamCountdownBentoCard(rows[1], "", false) {}
            ExamCountdownBentoCard(rows[0], "", true) {}
            ExamCountdownBentoCard(null, "正在同步", false) {}
            ExamCountdownBentoCard(null, "尚未同步", false) {}
            ExamCountdownBentoCard(null, "暂无待考安排", false) {}
        }
    }
}
