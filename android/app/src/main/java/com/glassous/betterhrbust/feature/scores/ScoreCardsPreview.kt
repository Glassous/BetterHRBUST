package com.glassous.betterhrbust.feature.scores

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.ui.theme.BetterHRBUSTTheme
import com.glassous.betterhrbust.core.util.GpaCalculator

@Preview(name="成绩卡 · 普通手机", widthDp=360, showBackground=true)
@Preview(name="成绩卡 · 深色大字手机", widthDp=320, fontScale=1.5f,
    uiMode=Configuration.UI_MODE_NIGHT_YES, showBackground=true)
@Composable
private fun ScoreCardsPreview() {
    val rows = listOf(
        sample("DEMO-01", "面向对象程序设计与软件架构实践", "88", true),
        sample("DEMO-02", "数据结构与算法分析", "52", false),
        sample("DEMO-02", "数据结构与算法分析", "55", false,"重修"),
        sample("DEMO-03", "实验课程与工程应用（示例）", "缓考", false, pending=true)
    )
    val deduped = GpaCalculator.dedupeScores(rows)
    val stats = GpaCalculator.buildStats(rows)
    val overview = ScorePresentation.overview(deduped.map { it.item },stats)
    BetterHRBUSTTheme {
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ScoreOverviewCard(overview,stats,false,{})
            deduped.forEach { ScoreCourseCard(it.item,it.recordCount,onClick={}) }
            ScoreStateCard("尚无本机成绩","连接教务后同步成绩",false,"重试同步",{})
        }
    }
}
private fun sample(id:String,name:String,score:String,passed:Boolean,examType:String="正常考试",pending:Boolean=false) =
    ScoreItem("2027","春",id,name,"1","",score,3.0,48,"必修","",examType,
        if(passed) "及格" else "不及格",passed,pending)
