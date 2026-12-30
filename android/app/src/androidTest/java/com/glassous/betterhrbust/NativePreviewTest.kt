package com.glassous.betterhrbust

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.core.app.ActivityScenario
import com.glassous.betterhrbust.core.database.AiChatSessionEntity
import com.glassous.betterhrbust.core.database.CurriculumPlanEntity
import com.glassous.betterhrbust.core.database.CurrentCoursesEntity
import com.glassous.betterhrbust.core.database.ExamEntity
import com.glassous.betterhrbust.core.database.NoticeEntity
import com.glassous.betterhrbust.core.database.ProfileEntity
import com.glassous.betterhrbust.core.database.ScoreEntity
import com.glassous.betterhrbust.core.database.TimetableEntity
import com.glassous.betterhrbust.core.model.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assume.assumeTrue
import org.junit.Assert.*
import java.time.LocalDate
import android.view.MotionEvent
import android.os.SystemClock
import android.content.Intent
import java.io.File

@RunWith(AndroidJUnit4::class)
class NativePreviewTest {
    @Test fun captureActualNativeTimetableAndVerifyCourseTapReturnsToItsColor() = runBlocking {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        assumeTrue(context.packageName.endsWith(".widgetpreview"))
        val app=context.applicationContext as BetterHrbustApp
        val old=app.preferencesManager.preferencesFlow.first()
        assumeTrue(old.username.isBlank() && old.studentId.isBlank())
        val number="9901234567";val sid="native-preview-only"
        val directory=File(context.getExternalFilesDir(null),"native-previews").apply { mkdirs() }
        val names=listOf("数据结构","计算机网络","软件工程","示例课程I")
        fun tap(x: Float,y: Float) {
            val now=SystemClock.uptimeMillis()
            for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
                val event=MotionEvent.obtain(now,SystemClock.uptimeMillis(),action,x,y,0)
                instrumentation.uiAutomation.injectInputEvent(event,true);event.recycle()
                Thread.sleep(70)
            }
        }
        fun screenshot(name: String): android.graphics.Bitmap {
            val bitmap=instrumentation.uiAutomation.takeScreenshot() ?: error("无法截取真实界面")
            File(directory,name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
            return bitmap
        }
        fun findText(node: android.view.accessibility.AccessibilityNodeInfo?, query: String): android.view.accessibility.AccessibilityNodeInfo? {
            if(node==null)return null
            if(node.text?.toString()?.contains(query)==true || node.contentDescription?.toString()?.contains(query)==true)return node
            for(index in 0 until node.childCount) {
                val found=findText(node.getChild(index),query)
                if(found!=null)return found
            }
            return null
        }
        fun findWeekChip(node: android.view.accessibility.AccessibilityNodeInfo?, week: Int): android.view.accessibility.AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.isVisibleToUser && node.text?.toString()?.lineSequence()?.firstOrNull() == week.toString()) return node
            for (index in 0 until node.childCount) {
                findWeekChip(node.getChild(index), week)?.let { return it }
            }
            return null
        }
        try {
            val cells=(1..7).flatMap { day->listOf(1,3).mapIndexed { index,section->
                TimetableCell("$day-$section","COURSE$index",day,section,"第${section}大节",names[(day+index)%names.size],"1","示例楼A-110","教师庚","1-18周","")
            } }
            app.database.profileDao().insert(ProfileEntity(number,Json.encodeToString(PersonalInfo(studentNumber=number,realName="林同学"))))
            val semesterId = com.glassous.betterhrbust.core.util.SchoolCalendar
                .semesterOn(LocalDate.now())?.label?.let {
                    com.glassous.betterhrbust.core.util.SchoolCalendar.semesterIdOf(it)
                } ?: "2026-2"
            app.database.timetableDao().insert(TimetableEntity(
                sid, Json.encodeToString(TimetableResult(cells)), semesterId = semesterId
            ))
            app.preferencesManager.saveAuth(number, sid, semesterId.substringBefore("-"), semesterId.substringAfter("-"))
            app.preferencesManager.updateFirstRunGuideStep(sid, 0, -1)
            app.preferencesManager.setCurrentWeek(6,teachingWeeks=20)
            app.preferencesManager.setLastFullSyncDate(LocalDate.now().toString())
            val prefs = app.preferencesManager.preferencesFlow.first()
            val currentWeek = prefs.currentTeachingWeek
            val weekTitle = "第 $currentWeek 周"
            val otherWeek = if (currentWeek == 7) 8 else 7
            for(mode in listOf("light","dark")) {
                app.preferencesManager.setDarkTheme(mode)
                val intent=Intent(context,MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_TAB,MainActivity.TAB_TIMETABLE)
                ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                    instrumentation.waitForIdleSync();Thread.sleep(800)
                    var root=instrumentation.uiAutomation.rootInActiveWindow
                    val deadline=SystemClock.elapsedRealtime()+30000
                    while((root?.packageName?.toString()!=context.packageName || findText(root,weekTitle)==null || names.none { findText(root, it) != null }) && SystemClock.elapsedRealtime()<deadline) {
                        root?.findAccessibilityNodeInfosByText("Wait")?.firstOrNull()?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                        Thread.sleep(400)
                        root=instrumentation.uiAutomation.rootInActiveWindow
                    }
                    assertEquals(context.packageName,root?.packageName?.toString())
                    fun texts(node: android.view.accessibility.AccessibilityNodeInfo?): String {
                        if(node==null)return ""
                        return listOfNotNull(node.text?.toString(),node.contentDescription?.toString()).joinToString(" ")+"\n"+(0 until node.childCount).joinToString("\n"){texts(node.getChild(it))}
                    }
                    File(directory,"native-ui-$mode.txt").writeText(texts(root))
                    screenshot("android-$mode.png").recycle()
                    assertTrue("组件跳转应定位到$weekTitle: ${texts(root)}",findText(root,weekTitle)!=null)
                    Thread.sleep(600)
                    val node=names.asSequence().mapNotNull { findText(root,it) }.firstOrNull() ?: error("课表课程未显示")
                    val bounds=android.graphics.Rect();node.getBoundsInScreen(bounds)
                    val before=screenshot("android-$mode.png")
                    val x=(bounds.right-6).coerceIn(0,before.width-1);val y=bounds.centerY().coerceIn(0,before.height-1)
                    val baseline=before.getPixel(x,y);before.recycle()
                    tap(bounds.exactCenterX(),bounds.exactCenterY());Thread.sleep(350)
                    // 宽屏关闭右侧详情，窄屏点击遮罩。重复打开与关闭，验证按压反馈不会残留。
                    repeat(2) {
                        var screen=android.graphics.Rect();scenario.onActivity { it.window.decorView.getGlobalVisibleRect(screen) }
                        val paneDeadline = SystemClock.elapsedRealtime() + 4000
                        var close = findText(instrumentation.uiAutomation.rootInActiveWindow, "关闭课程详情")
                        if (screen.width() / context.resources.displayMetrics.density >= 1150) {
                            while (close == null && SystemClock.elapsedRealtime() < paneDeadline) {
                                Thread.sleep(100)
                                close = findText(instrumentation.uiAutomation.rootInActiveWindow, "关闭课程详情")
                            }
                            assertNotNull("宽屏应出现课程详情栏", close)
                        }
                        if (close != null) {
                            val closeBounds = android.graphics.Rect()
                            close.getBoundsInScreen(closeBounds)
                            tap(closeBounds.exactCenterX(), closeBounds.exactCenterY())
                        } else {
                            tap(screen.left+12f, screen.exactCenterY())
                        }
                        Thread.sleep(400)
                        val settled=SystemClock.elapsedRealtime()+3000
                        var distance=Int.MAX_VALUE
                        do {
                            val image=screenshot("after-close-$mode.png")
                            val actual=image.getPixel(x,y);image.recycle()
                            distance=listOf(android.graphics.Color.red(actual)-android.graphics.Color.red(baseline),
                                android.graphics.Color.green(actual)-android.graphics.Color.green(baseline),
                                android.graphics.Color.blue(actual)-android.graphics.Color.blue(baseline)).maxOf { kotlin.math.abs(it) }
                            if(distance>2)Thread.sleep(150)
                        } while(distance>2 && SystemClock.elapsedRealtime()<settled)
                        // GPU 混合可有1级色差；持续蓝色反馈会远超此容差。
                        assertTrue("详情关闭后应恢复原课程配色，最大通道差=$distance",distance<=2)
                        if(it==0){tap(bounds.exactCenterX(),bounds.exactCenterY());Thread.sleep(350)}
                    }
                    var live=instrumentation.uiAutomation.rootInActiveWindow
                    val picker = findText(live, weekTitle) ?: error("未显示周次入口")
                    picker.getBoundsInScreen(bounds)
                    tap(bounds.exactCenterX(), bounds.exactCenterY())
                    Thread.sleep(900)
                    val pickerRoot = instrumentation.uiAutomation.rootInActiveWindow
                    val expectedCount = if (prefs.calendarWeekCountKnown) "共" else "暂列"
                    assertNotNull("周次选择应展示学期周数", findText(pickerRoot,
                        "$expectedCount ${prefs.semesterTeachingWeeks} 周"))
                    val next = findWeekChip(pickerRoot, otherWeek)
                        ?: error("未找到周次 $otherWeek，当前界面 ${texts(instrumentation.uiAutomation.rootInActiveWindow)}")
                    next.getBoundsInScreen(bounds)
                    tap(bounds.exactCenterX(), bounds.exactCenterY())
                    Thread.sleep(1200)
                    live=instrumentation.uiAutomation.rootInActiveWindow
                    assertNotNull("应能切换周次",findText(live,"第 $otherWeek 周"))
                    scenario.onActivity { it.startActivity(Intent(it,MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_OPEN_TAB,MainActivity.TAB_TIMETABLE)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)) }
                    val returnDeadline=SystemClock.elapsedRealtime()+4000
                    do {
                        Thread.sleep(150)
                        live=instrumentation.uiAutomation.rootInActiveWindow
                    } while(findText(live,weekTitle)==null && SystemClock.elapsedRealtime()<returnDeadline)
                    assertNotNull("已有实例再次从组件进入也必须恢复到$weekTitle",findText(live,weekTitle))
                }
            }
        } finally {
            app.preferencesManager.saveAuth(old.username,"",old.year,old.term,old.realName)
            app.preferencesManager.clearSession();app.preferencesManager.setDarkTheme(when(old.darkTheme){true->"dark";false->"light";null->"system"})
            app.database.profileDao().clear(number);app.database.timetableDao().clear(sid)
        }
    }

    @Test fun seedLandingLight() = seedLandingData("light")

    @Test fun seedLandingDark() = seedLandingData("dark")

    @Test fun seedCourseDeckLight() = runBlocking {
        seedLandingData("light")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as BetterHrbustApp
        app.preferencesManager.setTimetableViewMode("LESSON")
    }

    private fun seedLandingData(mode: String) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.packageName.endsWith(".widgetpreview"))
        val app = context.applicationContext as BetterHrbustApp
        val number = "2401234567"
        val sid = "native-preview-only"
        val today = LocalDate.now()
        val activeSemester = com.glassous.betterhrbust.core.util.SchoolCalendar.semesterOn(today)
        val activeSemesterId = activeSemester?.let { com.glassous.betterhrbust.core.util.SchoolCalendar.semesterIdOf(it.label) } ?: "2026-2"
        val yearPart = activeSemesterId.substringBefore("-", "2026")
        val termPart = activeSemesterId.substringAfter("-", "2")
        val activeWeek = com.glassous.betterhrbust.core.util.SchoolCalendar.weekOn(today) ?: 10
        val totalWeeks = activeSemester?.weeks ?: 19

        val cells = listOf(
            // 周一
            TimetableCell("1-1", "DEMO01", 1, 1, "第1大节", "高等数学 A", "1", "西区-新D101", "张老师", "1-19周", "讲课学时"),
            TimetableCell("1-2", "DEMO02", 1, 2, "第2大节", "数据结构", "1", "示例楼A-110", "教师庚", "1-19周", "讲课学时"),
            TimetableCell("1-4", "DEMO04", 1, 4, "第4大节", "计算机网络", "1", "示例楼B-203", "陈老师", "1-19周", "讲课学时"),
            // 周二
            TimetableCell("2-1", "DEMO03", 2, 1, "第1大节", "大学英语（三）", "1", "南区-教2-201", "李老师", "1-19周", "讲课学时"),
            TimetableCell("2-3", "DEMO05", 2, 3, "第3大节", "操作系统", "1", "示例楼A-205", "林老师", "1-19周", "讲课学时"),
            TimetableCell("2-5", "DEMO07", 2, 5, "第5大节", "算法设计与分析", "1", "示例楼A-112", "教师庚", "1-19周", "讲课学时"),
            // 周三
            TimetableCell("3-1", "DEMO06", 3, 1, "第1大节", "软件工程", "1", "示例楼C-301", "陈老师", "1-19周", "讲课学时"),
            TimetableCell("3-2", "DEMO02", 3, 2, "第2大节", "数据结构实验", "1", "计算中心B302", "教师庚", "1-19周", "实验学时"),
            TimetableCell("3-4", "DEMO08", 3, 4, "第4大节", "数字逻辑", "1", "示例楼B-305", "郑老师", "1-19周", "讲课学时"),
            // 周四
            TimetableCell("4-1", "DEMO01", 4, 1, "第1大节", "高等数学 A", "1", "西区-新D101", "张老师", "1-19周", "讲课学时"),
            TimetableCell("4-3", "DEMO04", 4, 3, "第3大节", "计算机网络", "1", "示例楼B-203", "陈老师", "1-19周", "讲课学时"),
            TimetableCell("4-5", "DEMO09", 4, 5, "第5大节", "人机交互导论", "1", "南区-教1-105", "周老师", "1-19周", "讲课学时"),
            // 周五
            TimetableCell("5-1", "DEMO10", 5, 1, "第1大节", "离散数学", "1", "西区-新D201", "吴老师", "1-19周", "讲课学时"),
            TimetableCell("5-2", "DEMO05", 5, 2, "第2大节", "操作系统", "1", "示例楼A-205", "林老师", "1-19周", "讲课学时"),
            TimetableCell("5-4", "DEMO06", 5, 4, "第4大节", "软件工程实践", "1", "计算中心A401", "陈老师", "1-19周", "实验学时"),
            // 周六、周日（保证任意当天截屏时，概览“今日待上课程”与全周课表均有丰富课程展示）
            TimetableCell("6-2", "DEMO11", 6, 2, "第2大节", "创新创业实践", "1", "创新中心 204", "周老师", "1-19周", "实践学时"),
            TimetableCell("7-3", "DEMO02", 7, 3, "第3大节", "数据结构专题研讨", "1", "示例楼A-110", "教师庚", "1-19周", "讲课学时"),
            TimetableCell("7-5", "DEMO07", 7, 5, "第5大节", "算法竞赛实训", "1", "计算中心B305", "林老师", "1-19周", "实验学时")
        )
        val scores = listOf(
            ScoreItem("2024", "秋", "DEMO00", "C 语言程序设计", "1", "学科基础课程", "91", 3.5, 56, "必修", "", "正常考试", "60", true),
            ScoreItem("2024", "春", "DEMO10", "线性代数", "1", "学科基础课程", "87", 3.0, 48, "必修", "", "正常考试", "60", true),
            ScoreItem("2025", "秋", "DEMO01", "高等数学", "1", "学科基础课程", "93", 4.0, 64, "必修", "", "正常考试", "60", true),
            ScoreItem("2025", "秋", "DEMO02", "数据结构", "1", "学科基础课程", "95", 4.0, 64, "必修", "", "正常考试", "60", true),
            ScoreItem("2025", "秋", "DEMO03", "离散数学", "1", "学科基础课程", "89", 3.0, 48, "必修", "", "正常考试", "60", true),
            ScoreItem("2025", "春", "DEMO04", "计算机网络", "1", "专业核心课程", "90", 3.0, 48, "必修", "", "正常考试", "60", true),
            ScoreItem("2025", "春", "DEMO05", "操作系统", "1", "专业核心课程", "88", 3.0, 48, "必修", "", "正常考试", "60", true),
            ScoreItem("2025", "春", "DEMO06", "软件工程", "1", "专业核心课程", "92", 3.0, 48, "必修", "", "正常考试", "60", true),
            ScoreItem("2025", "春", "DEMO11", "工程伦理与实践", "1", "专业核心课程", "优秀", 2.0, 32, "必修", "", "正常考试", "及格", true),
            ScoreItem("2026", "秋", "DEMO07", "算法设计与分析", "1", "专业选修课", "96", 2.0, 32, "限选", "", "正常考试", "60", true),
            ScoreItem("2026", "秋", "DEMO08", "人机交互导论", "1", "通识选修E类", "94", 2.0, 32, "任选", "", "正常考试", "60", true)
        )
        val e1Date = today.plusDays(8).toString()
        val e2Date = today.plusDays(12).toString()
        val e3Date = today.plusDays(16).toString()
        val exams = listOf(
            ExamItem("DEMO04", "计算机网络", "$e1Date 09:00-11:00", "示例楼B-203 · 18号", "正常考试", 8, true),
            ExamItem("DEMO05", "操作系统", "$e2Date 14:00-16:00", "示例楼A-205 · 07号", "正常考试", 12, true),
            ExamItem("DEMO06", "软件工程", "$e3Date 09:00-11:00", "示例楼C-301 · 24号", "正常考试", 16, true)
        )
        val plan = CurriculumPlanResult(
            groups = listOf(
                CurriculumGroup("1", "学科基础课程", "必修", 38.0, 10, 28.5, 8),
                CurriculumGroup("2", "专业核心课程", "必修", 32.0, 9, 21.0, 6),
                CurriculumGroup("3", "专业选修课（软件工程）", "限选", 10.0, 4, 6.0, 3),
                CurriculumGroup("4", "通识选修课（A-E类）", "任选", 8.0, 4, 4.0, 2)
            ),
            totalRequiredCredits = 160.0
        )
        val currentCourses = listOf(
            CurrentCourseItem("DEMO01", "1", "高等数学 A", "张老师", 5.0, "必修", "闭卷", "正常考试", "周一/周四 西区-新D101"),
            CurrentCourseItem("DEMO02", "1", "数据结构", "教师庚", 4.0, "必修", "闭卷", "正常考试", "周一/周三 示例楼A-110"),
            CurrentCourseItem("DEMO04", "1", "计算机网络", "陈老师", 3.0, "必修", "闭卷", "正常考试", "周一/周四 示例楼B-203"),
            CurrentCourseItem("DEMO05", "1", "操作系统", "林老师", 3.0, "必修", "闭卷", "正常考试", "周二/周五 示例楼A-205"),
            CurrentCourseItem("DEMO06", "1", "软件工程", "陈老师", 3.0, "必修", "闭卷", "正常考试", "周三/周五 示例楼C-301")
        )
        val aiMessagesJson = """
            [
              {"type":"user","id":"u1","text":"我目前的必修课 GPA 和学位绩点是多少？近期还有哪些考试？","hadImage":false},
              {"type":"assistant","id":"a1","markdown":"根据本地缓存统计（必修课口径）：\n\n- **平均学分绩点 GPA**：4.12（加权平均分 91.20）\n- **学位绩点**：4.16（已达标 ≥ 1.50）\n- **推免资格自检**：必修课全部合格，补考重修 0 / 2 门\n\n近期共有 3 场待考：\n1. **计算机网络**（8 天后 · $e1Date 09:00 · 示例楼B-203 18号）\n2. **操作系统**（12 天后 · $e2Date 14:00 · 示例楼A-205 07号）","toolTraces":[{"id":"t1","toolName":"query_gpa","label":"查询学业成绩与 GPA","summary":"必修 9 门 · GPA 4.12","isError":false},{"id":"t2","toolName":"query_exams","label":"查询近期考试日程","summary":"共 3 场待考","isError":false}],"proposals":[]}
            ]
        """.trimIndent()
        app.database.profileDao().insert(
            ProfileEntity(
                number,
                Json.encodeToString(
                    PersonalInfo(
                        studentNumber = number,
                        realName = "林同学",
                        college = "计算机科学与技术学院",
                        major = "软件工程",
                        grade = "2024级",
                        className = "软件24-1",
                        status = "在籍（注册）",
                        studentType = "普通本科"
                    )
                )
            )
        )
        app.database.timetableDao().insert(TimetableEntity(sid, Json.encodeToString(TimetableResult(cells)), semesterId = activeSemesterId))
        app.database.scoreDao().insert(ScoreEntity(sid, Json.encodeToString(ScoreResult(scores = scores))))
        app.database.examDao().insert(ExamEntity(sid, Json.encodeToString(exams), historyComplete = true))
        app.database.curriculumDao().insert(CurriculumPlanEntity(sid, Json.encodeToString(plan)))
        app.database.currentCoursesDao().insert(CurrentCoursesEntity(sid, Json.encodeToString(currentCourses), semesterId = activeSemesterId))
        app.database.noticeDao().insertAll(
            listOf(
                NoticeEntity("demo-1", "关于本学期期末考试日程与考场查询的通知", "请各位同学提前核对考试时间与座位号。", today.minusDays(3).toString(), false),
                NoticeEntity("demo-2", "关于开放本学期本科教学质量评价的通知", "请在规定窗口期内完成本学期课程教学评价。", today.minusDays(7).toString(), false)
            )
        )
        val sessionDao = app.database.aiChatSessionDao()
        sessionDao.deleteById("demo-ai-session-1", sid)
        sessionDao.insertIfAbsent(AiChatSessionEntity("demo-ai-session-1", sid, "GPA 统计与近期考试查询", aiMessagesJson, "[]", 1))
        app.preferencesManager.saveAuth(number, sid, yearPart, termPart, "林同学")
        app.preferencesManager.updateFirstRunGuideStep(sid, 0, -1)
        app.preferencesManager.setCurrentWeek(activeWeek, teachingWeeks = totalWeeks)
        app.preferencesManager.setLastFullSyncDate(today.toString())
        app.preferencesManager.setDarkTheme(mode)
        app.preferencesManager.setTimetableViewMode("WEEK")
    }

    @Test fun captureLandingFeatureScreenshots() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assumeTrue(context.packageName.endsWith(".widgetpreview"))
        val app = context.applicationContext as BetterHrbustApp
        val old = app.preferencesManager.preferencesFlow.first()
        assumeTrue(old.username.isBlank() || old.username == "2401234567" || old.studentId == "native-preview-only")
        val number = "2401234567"
        val sid = "native-preview-only"
        val directory = File(context.getExternalFilesDir(null), "native-previews").apply { mkdirs() }
        val names = listOf("数据结构", "计算机网络", "软件工程", "高等数学", "操作系统")

        fun tap(x: Float, y: Float) {
            val now = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, x, y, 0)
                instrumentation.uiAutomation.injectInputEvent(event, true)
                event.recycle()
                Thread.sleep(70)
            }
        }
        fun screenshot(name: String) {
            android.util.Log.i("NativePreview", "Taking screenshot $name")
            val outFile = File(directory, name)
            val bitmap = instrumentation.uiAutomation.takeScreenshot()
            if (bitmap != null) {
                outFile.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            } else {
                instrumentation.uiAutomation.executeShellCommand("screencap -p ${outFile.absolutePath}").close()
            }
        }
        fun findNode(node: android.view.accessibility.AccessibilityNodeInfo?, query: String): android.view.accessibility.AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.text?.toString()?.contains(query) == true || node.contentDescription?.toString()?.contains(query) == true) return node
            for (index in 0 until node.childCount) {
                val found = findNode(node.getChild(index), query)
                if (found != null) return found
            }
            return null
        }
        fun clickNode(query: String, waitMs: Long = 1100): Boolean {
            val root = instrumentation.uiAutomation.rootInActiveWindow ?: return false
            val node = findNode(root, query) ?: return false
            var target: android.view.accessibility.AccessibilityNodeInfo? = node
            while (target != null && !target.isClickable) {
                target = target.parent
            }
            val ok = (target ?: node).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            Thread.sleep(waitMs)
            return ok
        }

        try {
            val cells = (1..7).flatMap { day ->
                listOf(1, 3).mapIndexed { index, section ->
                    TimetableCell(
                        "$day-$section",
                        "DEMO${(day + index) % names.size}",
                        day,
                        section,
                        "第${section}大节",
                        names[(day + index) % names.size],
                        "1",
                        if (index == 0) "示例楼A-110" else "示例楼B-203",
                        if (index == 0) "教师庚" else "陈老师",
                        "1-18周",
                        "讲课学时"
                    )
                }
            }
            val scores = listOf(
                ScoreItem("2024", "秋", "DEMO00", "C 语言程序设计", "1", "学科基础课程", "91", 3.5, 56, "必修", "", "正常考试", "60", true),
                ScoreItem("2024", "春", "DEMO10", "线性代数", "1", "学科基础课程", "87", 3.0, 48, "必修", "", "正常考试", "60", true),
                ScoreItem("2025", "秋", "DEMO01", "高等数学", "1", "学科基础课程", "93", 4.0, 64, "必修", "", "正常考试", "60", true),
                ScoreItem("2025", "秋", "DEMO02", "数据结构", "1", "学科基础课程", "95", 4.0, 64, "必修", "", "正常考试", "60", true),
                ScoreItem("2025", "秋", "DEMO03", "离散数学", "1", "学科基础课程", "89", 3.0, 48, "必修", "", "正常考试", "60", true),
                ScoreItem("2025", "春", "DEMO04", "计算机网络", "1", "专业核心课程", "90", 3.0, 48, "必修", "", "正常考试", "60", true),
                ScoreItem("2025", "春", "DEMO05", "操作系统", "1", "专业核心课程", "88", 3.0, 48, "必修", "", "正常考试", "60", true),
                ScoreItem("2025", "春", "DEMO06", "软件工程", "1", "专业核心课程", "92", 3.0, 48, "必修", "", "正常考试", "60", true),
                ScoreItem("2025", "春", "DEMO11", "工程伦理与实践", "1", "专业核心课程", "优秀", 2.0, 32, "必修", "", "正常考试", "及格", true),
                ScoreItem("2026", "秋", "DEMO07", "算法设计与分析", "1", "专业选修课", "96", 2.0, 32, "限选", "", "正常考试", "60", true),
                ScoreItem("2026", "秋", "DEMO08", "人机交互导论", "1", "通识选修E类", "94", 2.0, 32, "任选", "", "正常考试", "60", true)
            )
            val exams = listOf(
                ExamItem("DEMO04", "计算机网络", "2026-12-12 09:00-11:00", "示例楼B-203 · 18号", "正常考试", 10, true),
                ExamItem("DEMO05", "操作系统", "2026-12-18 14:00-16:00", "示例楼A-205 · 07号", "正常考试", 16, true)
            )
            val plan = CurriculumPlanResult(
                groups = listOf(
                    CurriculumGroup("1", "学科基础课程", "必修", 38.0, 10, 24.0, 6),
                    CurriculumGroup("2", "专业核心课程", "必修", 32.0, 9, 18.0, 5),
                    CurriculumGroup("3", "专业选修课", "限选", 10.0, 4, 6.0, 3)
                ),
                totalRequiredCredits = 160.0
            )
            val currentCourses = listOf(
                CurrentCourseItem("DEMO02", "1", "数据结构", "教师庚", 4.0, "必修", "闭卷", "正常考试", "周一 1-2节 示例楼A-110"),
                CurrentCourseItem("DEMO04", "1", "计算机网络", "陈老师", 3.0, "必修", "闭卷", "正常考试", "周一 5-6节 示例楼B-203")
            )

            app.database.profileDao().insert(
                ProfileEntity(
                    number,
                    Json.encodeToString(
                        PersonalInfo(
                            studentNumber = number,
                            realName = "林同学",
                            college = "计算机科学与技术学院",
                            major = "软件工程",
                            grade = "2024级",
                            className = "软件24-1"
                        )
                    )
                )
            )
            app.database.timetableDao().insert(TimetableEntity(sid, Json.encodeToString(TimetableResult(cells))))
            app.database.scoreDao().insert(ScoreEntity(sid, Json.encodeToString(ScoreResult(scores = scores))))
            app.database.examDao().insert(ExamEntity(sid, Json.encodeToString(exams), historyComplete = true))
            app.database.curriculumDao().insert(CurriculumPlanEntity(sid, Json.encodeToString(plan)))
            app.database.currentCoursesDao().insert(CurrentCoursesEntity(sid, Json.encodeToString(currentCourses)))
            app.database.noticeDao().insertAll(
                listOf(
                    NoticeEntity("demo-1", "关于开展本学期期中教学检查的通知", "请各学院按教学进程表做好自查。", "2026-10-08", false)
                )
            )
            val aiMessagesJson = """
                [
                  {"type":"user","id":"u1","text":"我目前的必修课 GPA 和学位绩点是多少？近期还有哪些考试？","hadImage":false},
                  {"type":"assistant","id":"a1","markdown":"根据本地缓存统计（必修课口径）：\n\n- **平均学分绩点 GPA**：4.12（加权平均分 91.20）\n- **学位绩点**：4.16（已达标 ≥ 1.50）\n- **推免资格自检**：必修课全部合格，补考重修 0 / 2 门\n\n近期共有 2 场待考：\n1. **计算机网络**（9 天后 · 10-18 09:00 · 示例楼B-203 18号）\n2. **操作系统**（15 天后 · 10-24 14:00 · 示例楼A-205 07号）","toolTraces":[{"id":"t1","toolName":"query_gpa","label":"查询学业成绩与 GPA","summary":"必修 9 门 · GPA 4.12","isError":false},{"id":"t2","toolName":"query_exams","label":"查询近期考试日程","summary":"共 2 场待考","isError":false}],"proposals":[]}
                ]
            """.trimIndent()
            app.database.aiChatSessionDao().insertIfAbsent(
                AiChatSessionEntity(
                    id = "demo-ai-session-1",
                    studentId = sid,
                    title = "GPA 统计与近期考试查询",
                    messagesJson = aiMessagesJson,
                    wireHistoryJson = "[]",
                    turnCount = 1
                )
            )
            app.preferencesManager.saveAuth(number, sid, "2026", "1", "林同学")
            app.preferencesManager.updateFirstRunGuideStep(sid, 0, -1)
            app.preferencesManager.setCurrentWeek(6, teachingWeeks = 20)
            app.preferencesManager.setLastFullSyncDate(LocalDate.now().toString())

            for (mode in listOf("light", "dark")) {
                android.util.Log.i("NativePreview", "Starting mode=$mode")
                app.preferencesManager.setDarkTheme(mode)
                Thread.sleep(1600)

                clickNode("概览", 1100)
                screenshot("android-dashboard-$mode.png")

                clickNode("课表", 1100)
                screenshot("android-$mode.png")
                screenshot("android-timetable-$mode.png")

                clickNode("学业", 1100)
                screenshot("android-scores-$mode.png")

                clickNode("考试", 1000)
                screenshot("android-exams-$mode.png")

                clickNode("打开 AI 教务助手", 1200)
                if (clickNode("对话历史", 900)) {
                    clickNode("GPA 统计", 1000)
                }
                screenshot("android-ai-$mode.png")
                clickNode("返回", 900)
            }
        } finally {
            app.preferencesManager.saveAuth(old.username, "", old.year, old.term, old.realName)
            app.preferencesManager.clearSession()
            app.preferencesManager.setDarkTheme(when (old.darkTheme) { true -> "dark"; false -> "light"; null -> "system" })
            app.database.profileDao().clear(number)
            app.database.timetableDao().clear(sid)
            app.database.scoreDao().clear(sid)
            app.database.examDao().clear(sid)
            app.database.curriculumDao().clear(sid)
            app.database.currentCoursesDao().clear(sid)
            app.database.noticeDao().clearAll()
            app.database.aiChatSessionDao().clearForStudent(sid)
        }
    }
}
