package com.glassous.betterhrbust

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveGuideDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ui = instrumentation.uiAutomation
    private val context = instrumentation.targetContext
    private val output = File(context.getExternalFilesDir(null), "live-guide-checks")
    private val releaseTimetable = CountDownLatch(1)
    private val timetableCalls = AtomicInteger()
    private val examCalls = AtomicInteger()
    private val captchaCalls = AtomicInteger()

    @Test
    fun firstLoginRetryAndWalkRealPages() {
        // Run on a fresh Debug install. All academic requests go to a loopback fixture.
        val app = context.applicationContext as BetterHrbustApp
        assumeTrue("Use a fresh Debug install", BuildConfig.DEBUG && runBlocking {
            app.preferencesManager.preferencesFlow.first().studentId.isBlank()
        })
        val field = app.httpClient.javaClass.getDeclaredField("baseUrl").apply { isAccessible = true }
        val original = field.get(app.httpClient)
        ServerSocket(0, 16, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            field.set(app.httpClient, "http://127.0.0.1:" + server.localPort + "/academic/")
            thread(isDaemon = true) {
                while (!server.isClosed) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) {
                        socket.use {
                            val input = it.getInputStream().bufferedReader()
                            val path = input.readLine()?.split(" ")?.getOrNull(1)?.substringBefore('?')
                                ?: return@use
                            while (!input.readLine().isNullOrEmpty()) Unit
                            val (mime, bytes) = response(path)
                            it.getOutputStream().apply {
                                write("HTTP/1.1 200 OK\r\nContent-Type: $mime\r\nContent-Length: ".toByteArray())
                                write(bytes.size.toString().toByteArray())
                                write("\r\nConnection: close\r\n\r\n".toByteArray())
                                write(bytes)
                                flush()
                            }
                        }
                    }
                }
            }
            try {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    waitFor("暂时无法取得教务验证码")
                    click("重试")
                    enter("学号", "999000001")
                    enter("密码", "fixtureOnly")
                    enter("验证码", "AB12")
                    click("登录", scroll = true)
                    waitFor("正在同步教务数据")
                    assertNull(find("下一步"))
                    screenshot("01-sync-running.png")
                    val checkSyncLifecycle = InstrumentationRegistry.getArguments()
                        .getString("checkSyncLifecycle", "true") == "true"
                    if (checkSyncLifecycle) {
                        scenario.recreate()
                        waitFor("正在同步教务数据")
                        scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                        waitFor("正在同步教务数据")
                    }
                    assertEquals(1, timetableCalls.get())
                    releaseTimetable.countDown()
                    waitFor("考试日程：教务接口拒绝访问")
                    waitFor("/academic/manager/examstu/studentQueryAllExam.do")
                    assertNull(find("下一步"))
                    waitFor("现有教务缓存最近更新于", scroll = true)
                    screenshot("02-sync-partial.png")
                    click("重试考试日程", scroll = true)
                    Thread.sleep(750)
                    if (examCalls.get() == 1) click("重试考试日程", scroll = true)
                    waitFor("查看当前学期")
                    waitFor("日")
                    screenshot("03-real-timetable.png")
                    click("日")
                    click("周")
                    assertEquals(2, examCalls.get())
                    assertEquals(1, timetableCalls.get())
                    click("下一步")
                    waitFor("然后在桌面启动器中确认")
                    waitFor("通过桌面启动器添加课表组件", scroll = true)
                    screenshot("07-widget-highlight.png")
                    click("下一步")
                    waitFor("允许「闹钟和提醒」")
                    waitFor("未添加桌面课表，可跳过")
                    waitFor("尚未允许闹钟和提醒", scroll = true)
                    screenshot("08-exact-alarm-highlight.png")
                    click("课表组件准点更新", scroll = true)
                    waitForPackage("com.android.settings")
                    waitFor("Allow setting alarms and reminders")
                    screenshot("04-system-exact-alarm.png")
                    shell("input keyevent KEYCODE_BACK")
                    waitFor("尚未允许闹钟和提醒")
                    screenshot("05-return-without-permission.png")
                    click("课表组件准点更新", scroll = true)
                    waitForPackage("com.android.settings")
                    click("Allow setting alarms and reminders", scroll = true)
                    shell("input keyevent KEYCODE_BACK")
                    waitFor("已允许闹钟和提醒", scroll = true)
                    waitFor("外观与提醒 → 上课提示")
                    screenshot("06-return-with-permission.png")
                    click("下一步")
                    waitFor("学业概览")
                    waitFor("成绩单")
                    click("下一步")
                    waitFor("教务系统目前未公布您的考试日程")
                    click("下一步")
                    waitFor("点击底栏的「我的」")
                    assertNull(find("刷新列表", exact = true))
                    assertNull(find("下一步", exact = true))
                    tap("我的")
                    waitFor("点击「教学评价助手」")
                    assertNull(find("刷新列表", exact = true))
                    screenshot("09-evaluation-entry.png")
                    scenario.recreate()
                    waitFor("点击「教学评价助手」")
                    click("教学评价助手", scroll = true)
                    waitFor("刷新列表")
                    waitFor("填写和提交都由你决定")
                    shell("input keyevent KEYCODE_BACK")
                    waitFor("以后从「我的 → 教务工具」进入教学评价助手")
                    waitFor("下一步", exact = true)
                    click("下一步")
                    waitFor("点击底栏的「概览」")
                    assertNull(find("关闭 NekoHub", exact = true))
                    tap("概览")
                    waitFor("点击 NekoHub")
                    assertNull(find("关闭 NekoHub", exact = true))
                    screenshot("10-nekohub-entry.png")
                    click("NekoHub", scroll = true)
                    waitFor("关闭 NekoHub", exact = true)
                    tap("关闭 NekoHub")
                    waitForDisappearance("关闭 NekoHub")
                    waitFor("我的 → 教务工具 → 资料查找")
                    waitFor("概览", exact = true)
                    waitFor("下一步", exact = true)
                    click("下一步")
                    waitFor("点击底栏的「我的」")
                    assertNull(find("测试连接", exact = true))
                    tap("我的")
                    waitFor("点击「AI 学业助手」里的「AI 模型设置」")
                    assertNull(find("测试连接", exact = true))
                    screenshot("11-deepseek-entry.png")
                    click("AI 模型设置", scroll = true)
                    waitFor("DeepSeek API Key", exact = true)
                    waitFor("测试连接", scroll = true, exact = true)
                    shell("input keyevent KEYCODE_BACK")
                    waitFor("下一步", exact = true)
                    waitFor("从导航栏的 AI 按钮打开教务助手")
                    click("下一步")
                    val privacyNote = waitFor("本机数据与隐私", exact = true)
                    assertFalse(
                        "Privacy explanation must not be a clickable action",
                        generateSequence(privacyNote) { it.parent }.any { it.isClickable }
                    )
                    // The highlighted explanation is safe to tap on the loopback fixture.
                    tap("本机数据与隐私")
                    waitFor("结束导览", exact = true)
                    SystemClock.sleep(300)
                    assertNull(find("确认清理缓存？", exact = true))
                    click("结束导览")
                    assertEquals(1, timetableCalls.get())
                    runBlocking {
                        withTimeout(8_000) {
                            app.preferencesManager.preferencesFlow.first { it.firstRunGuideStep == -1 }
                        }
                    }
                    waitFor("总 GPA")
                    Thread.sleep(4200)
                    tap("我的")
                    val replayNetworkBaseline = timetableCalls.get()
                    click("功能导览", scroll = true)
                    waitFor("查看当前学期")
                    for (prompt in listOf(
                        "然后在桌面启动器中确认",
                        "已允许「闹钟和提醒」",
                        "可按学期筛选成绩",
                        "目前没有待考安排",
                        "点击底栏的「我的」",
                        "点击底栏的「概览」",
                        "点击底栏的「我的」",
                        "课表、成绩等教务缓存保存在本机"
                    )) {
                        if (find("稍后设置", exact = true) != null) click("稍后设置") else click("下一步")
                        waitFor(prompt)
                    }
                    assertNull(find("刷新列表", exact = true))
                    assertNull(find("关闭 NekoHub", exact = true))
                    assertNull(find("测试连接", exact = true))
                    assertEquals(replayNetworkBaseline, timetableCalls.get())
                    waitFor("本机数据与隐私", exact = true)
                    click("结束导览")
                    waitFor("功能导览", scroll = true)
                    // Normal settings retain the explicit cache-clear action; don't invoke it.
                    val clearCache = waitFor("清理离线缓存", scroll = true, exact = true)
                    assertTrue(generateSequence(clearCache) { it.parent }.any { it.isClickable })
                    assertEquals(replayNetworkBaseline, timetableCalls.get())
                }
            } finally {
                releaseTimetable.countDown()
                field.set(app.httpClient, original)
            }
        }
    }

    private fun response(path: String): Pair<String, ByteArray> {
        val term = """<select name="term"><option value="1" selected>秋</option></select>"""
        val year = """<select name="year"><option value="46" selected>模拟学年</option></select>"""
        val html = when (path.substringAfter("/academic/")) {
            "getCaptcha.do" -> {
                if (captchaCalls.incrementAndGet() == 1) return "text/html" to byteArrayOf()
                val bitmap = Bitmap.createBitmap(100, 40, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bitmap)
                canvas.drawColor(android.graphics.Color.WHITE)
                canvas.drawText("AB12", 12f, 27f, android.graphics.Paint().apply { textSize = 23f })
                val bytes = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)
                bitmap.recycle()
                return "image/png" to bytes.toByteArray()
            }
            "showPersonalInfo.do" -> """<table class="form"><tr><th>用户名</th><td>999000001</td></tr></table>"""
            "student/currcourse/currcourse.jsdo" ->
                """<script>var studentid="101";var year="46";</script>$term<table class="infolist_tab"></table>"""
            "manager/coursearrange/showTimetable.do" -> {
                timetableCalls.incrementAndGet()
                releaseTimetable.await(75, TimeUnit.SECONDS)
                """<table id="timetable"><tr class="infolist_hr_common"><td>&nbsp;</td></tr></table>"""
            }
            "manager/score/studentOwnScore.do" -> "$year$term"
            "manager/examstu/studentQueryAllExam.do" ->
                if (examCalls.incrementAndGet() == 1) "<html><body>您的权限不够，请联系管理员！</body></html>"
                else """<table class="datalist"><tr><th>课程号</th><th>课程名</th><th>考试时间</th><th>考试地点</th></tr></table>"""
            "manager/studyschedule/studentSelfSchedule.jsdo" ->
                """<a href="/academic/manager/studyschedule/scheduleJump.jsp?link=studentScheduleShowByTerm.do&studentId=DEMO">学期</a>"""
            "manager/studyschedule/studentScheduleShowByTerm.do" ->
                """<p>方案总学分：20</p><select id="syt12"><option value="1">基础课程 选课属性：必修 学分要求=20 门数要求=5</option></select>"""
            "listLeft.do", "calendarinfo/viewCalendarInfo.do" -> """<div class="curweek">模拟学期 第 6 周</div>"""
            else -> "<html><body>模拟教务</body></html>"
        }
        return "text/html; charset=utf-8" to html.toByteArray()
    }

    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command)).use { it.readBytes() }
    }

    private fun descendants(node: AccessibilityNodeInfo?): Sequence<AccessibilityNodeInfo> = sequence {
        if (node != null) {
            yield(node)
            repeat(node.childCount) { yieldAll(descendants(node.getChild(it))) }
        }
    }

    private fun find(text: String, exact: Boolean = false): AccessibilityNodeInfo? {
        val visible = descendants(ui.rootInActiveWindow).filter { it.isVisibleToUser }.toList()
        return visible.firstOrNull { it.text?.toString() == text || it.contentDescription?.toString() == text }
            ?: if (exact) null else visible.firstOrNull { it.text?.contains(text) == true || it.contentDescription?.contains(text) == true }
    }

    private fun waitFor(text: String, scroll: Boolean = false, exact: Boolean = false): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 18_000
        while (SystemClock.elapsedRealtime() < deadline) {
            find(text, exact)?.let { return it }
            if (android.os.Build.VERSION.SDK_INT >= 34) ui.clearCache()
            if (scroll) {
                val rect = Rect()
                ui.rootInActiveWindow?.getBoundsInScreen(rect)
                shell("input swipe " + rect.centerX() + " " + rect.bottom * 2 / 3 + " " + rect.centerX() + " " + rect.bottom / 3 + " 240")
            }
            Thread.sleep(160)
        }
        screenshot("failed.png")
        error("Missing UI: $text\n" + descendants(ui.rootInActiveWindow).mapNotNull { it.text }.take(35).joinToString())
    }

    private fun click(label: String, scroll: Boolean = false) {
        val node = waitFor(label, scroll, exact = true)
        val clickable = generateSequence(node) { it.parent }.firstOrNull { it.isClickable }
        if (clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        shell("input tap " + bounds.centerX() + " " + bounds.centerY())
    }

    private fun tap(label: String) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        var previous = Rect()
        var stableSince = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() < deadline) {
            val bounds = Rect()
            // The guide panel can change height while the new hint slides in.
            // Observe fresh screen bounds, not a cached position from the previous step.
            if (android.os.Build.VERSION.SDK_INT >= 34) ui.clearCache()
            val node = find(label, exact = true)
            node?.getBoundsInScreen(bounds)
            if (bounds != previous) {
                previous = bounds
                stableSince = SystemClock.elapsedRealtime()
            } else if (node != null && !bounds.isEmpty &&
                SystemClock.elapsedRealtime() - stableSince >= 500L
            ) {
                shell("input tap " + bounds.centerX() + " " + bounds.centerY())
                return
            }
            Thread.sleep(100)
        }
        error("Control did not settle: $label")
    }

    private fun waitForDisappearance(label: String) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (find(label, exact = true) == null) return
            Thread.sleep(100)
        }
        error("Still visible: $label")
    }

    private fun enter(label: String, value: String) {
        val labelNode = waitFor(label, scroll = true)
        val fields = descendants(ui.rootInActiveWindow).filter { it.isEditable }.toList()
        val index = listOf("学号", "密码", "验证码").indexOf(label)
        val field = generateSequence(labelNode) { it.parent }.firstOrNull { it.isEditable }
            ?: fields.getOrNull(index) ?: error("Missing editable field $label")
        val arguments = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        assertTrue("Could not enter $label", field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments))
    }

    private fun waitForPackage(name: String) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (ui.rootInActiveWindow?.packageName?.toString() == name) return
            Thread.sleep(180)
        }
        screenshot("failed.png")
        error("Did not enter system Settings: " + descendants(ui.rootInActiveWindow).mapNotNull { it.text }.take(35).joinToString())
    }

    private fun screenshot(name: String) {
        output.mkdirs()
        val bitmap = ui.takeScreenshot() ?: return
        File(output, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
