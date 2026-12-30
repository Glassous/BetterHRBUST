package com.glassous.betterhrbust.feature.program

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.MainActivity
import com.glassous.betterhrbust.core.util.programPresentation
import com.glassous.betterhrbust.core.model.CurriculumGroup
import com.glassous.betterhrbust.core.model.CurriculumPlanResult
import com.glassous.betterhrbust.core.model.PlanCourseDetail
import com.glassous.betterhrbust.core.ui.theme.BetterHRBUSTTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProgramPresentationDeviceTest {
    @Test fun planWithoutGradesShowsRequirementsAndExpandedCourseStatusInsteadOfZeroPercent() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as BetterHrbustApp
        assumeTrue(app.packageName.endsWith(".debug") && app.preferencesManager.preferencesFlow.first().username.isBlank())
        val group = CurriculumGroup("synthetic","专业基础课程与实验实践课程","必修",8.0,3,
            courses=listOf(PlanCourseDetail("P00","数据库系统原理与工程实践专题实验",4.0,64,"必修")),
            requirementsKnown=true)
        val page = programPresentation(CurriculumPlanResult(listOf(group),160.0),null)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    BetterHRBUSTTheme(fontScale=1.5f) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            ProgramSummary(page,null)
                            CurriculumGroupCard(page.groups.single())
                        }
                    }
                }
            }
            assertNotNull(scrollFor("已获学分"))
            assertNotNull(scrollFor("160"))
            assertNull(findText("学分比例 0%"))
            val row = scrollFor("专业基础课程与实验实践课程")
            var clickable = row
            while (clickable != null && !clickable.isClickable) clickable=clickable.parent
            assertTrue("课组应可直接展开",clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true)
            waitFor("数据库系统原理与工程实践专题实验")
            assertNotNull(scrollFor("成绩待同步"))
            assertNull(findText("未通过"))
        }
    }

    private fun findText(part:String):AccessibilityNodeInfo? {
        val root=InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow ?: return null
        fun walk(node:AccessibilityNodeInfo):AccessibilityNodeInfo? {
            if(node.text?.toString()?.contains(part)==true || node.contentDescription?.toString()?.contains(part)==true)return node
            for(i in 0 until node.childCount)node.getChild(i)?.let{walk(it)?.let{return it}}
            return null
        }
        return walk(root)
    }
    private fun waitFor(text:String):AccessibilityNodeInfo {
        val deadline=SystemClock.uptimeMillis()+5000
        while(SystemClock.uptimeMillis()<deadline){
            findText(text)?.let{return it}
            scrollFor(text)?.let{return it}
            SystemClock.sleep(80)
        }
        error("培养方案界面未显示：$text")
    }
    private fun scrollFor(text:String):AccessibilityNodeInfo? {
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        repeat(12) {
            findText(text)?.let{return it}
            fun scroll(node:AccessibilityNodeInfo):Boolean {
                if(node.isScrollable&&node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))return true
                for(i in 0 until node.childCount)if(node.getChild(i)?.let(::scroll)==true)return true
                return false
            }
            if(automation.rootInActiveWindow?.let(::scroll)!=true)return null
            SystemClock.sleep(150)
        }
        return findText(text)
    }
}
