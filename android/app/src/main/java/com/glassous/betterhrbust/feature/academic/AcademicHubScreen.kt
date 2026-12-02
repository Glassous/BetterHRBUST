package com.glassous.betterhrbust.feature.academic

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.betterhrbust.core.ui.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.components.SegmentedControl
import com.glassous.betterhrbust.core.ui.theme.AppMotion
import com.glassous.betterhrbust.feature.exams.ExamsScreen
import com.glassous.betterhrbust.feature.scores.ScoresScreen

/**
 * 「学业」一级 Tab：整合「成绩单」与「考试日程」两个高频学业视图。
 */
@Composable
fun AcademicHubScreen(
    subTab: Int,
    onSubTabChange: (Int) -> Unit,
    onOpenExamHistory: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeTab = subTab.coerceIn(0, 1)

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = LocalTopContentInset.current + 16.dp, start = 16.dp, end = 16.dp, bottom = 8.dp)
        ) {
            Text(
                text = "学业",
                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.6).sp),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(12.dp))
            SegmentedControl(
                options = listOf(0 to "成绩单", 1 to "考试日程"),
                selected = activeTab,
                onSelect = onSubTabChange,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Crossfade(
            targetState = activeTab,
            animationSpec = tween(AppMotion.SmoothMillis),
            label = "academicSubTab",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { tab ->
            when (tab) {
                0 -> ScoresScreen(embedded = true)
                else -> ExamsScreen(embedded = true, onOpenHistory = onOpenExamHistory)
            }
        }
    }
}
