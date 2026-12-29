package com.glassous.betterhrbust.feature.courses

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.MainActivity
import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.ui.theme.BetterHRBUSTTheme
import com.glassous.betterhrbust.core.util.MyCourseCatalog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CourseCatalogDetailsTest {
    @Test fun clickingActualCatalogueCardDisplaysEveryOfferingAndPriorAttemptAtLargeText()=runBlocking {
        val inst=InstrumentationRegistry.getInstrumentation()
        val app=inst.targetContext.applicationContext as BetterHrbustApp
        assumeTrue(app.packageName.endsWith(".debug") && app.preferencesManager.preferencesFlow.first().username.isBlank())
        val a=CurrentCourseItem("SYN1","01","数据库系统实验","示例教师甲",3.0,"必修","集中","正常考试","星期二 A301")
        val b=a.copy(courseSeq="02",teacher="示例教师乙",timeAndPlace="星期四 实验楼305")
        val history=ScoreItem("2026","秋","SYN1","数据库系统实验","01","专业课","55",3.0,48,
            "必修","模拟原始记录","正常考试","不及格",false)
        val item=MyCourseCatalog.build(listOf(a,b,b),listOf(history)).single()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    BetterHRBUSTTheme(fontScale=1.5f){
                        var opened by remember{mutableStateOf(false)}
                        if(!opened) Column(Modifier.fillMaxSize().padding(16.dp)){
                            MyCourseCard(item){opened=true}
                        } else CourseDetails(item,Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp))
                    }
                }
            }
            val row=waitFor("数据库系统实验")
            var clickable:AccessibilityNodeInfo?=row
            while(clickable!=null&&!clickable.isClickable)clickable=clickable.parent
            assertTrue("真实课程卡须可点击",clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true)
            waitFor("本学期排课（2）")
            assertNotNull(scrollFor("示例教师甲"))
            assertNotNull(scrollFor("星期二 A301"))
            assertNotNull(scrollFor("示例教师乙"))
            assertNotNull(scrollFor("星期四 实验楼305"))
            assertNotNull(scrollFor("历史成绩（1）"))
            assertNotNull(scrollFor("模拟原始记录"))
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
            SystemClock.sleep(80)
        }
        error("真实课程界面未显示：$text")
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
