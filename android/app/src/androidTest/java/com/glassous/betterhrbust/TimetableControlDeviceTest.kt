package com.glassous.betterhrbust

import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.database.ProfileEntity
import com.glassous.betterhrbust.core.database.TimetableEntity
import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableResult
import com.glassous.betterhrbust.core.util.SchoolCalendar
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real offline preview APK only: checks actual semantics/bounds and injects real pointer events.
 * No screenshot assertions or credentials, and no writes to a real student's account.
 */
@RunWith(AndroidJUnit4::class)
class TimetableControlDeviceTest {
    @Test fun fixedReturnAnchorAndSafeWeekendDrop() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assumeTrue(context.packageName.endsWith(".widgetpreview"))
        val app = context.applicationContext as BetterHrbustApp
        val old = app.preferencesManager.preferencesFlow.first()
        assumeTrue(old.username.isBlank() && old.studentId.isBlank())
        val number = "9900000054"
        val sid = "offline-timetable-controls-fixture"
        val label = SchoolCalendar.semesterOn(LocalDate.now())?.label
        val semesterId = label?.let { SchoolCalendar.semesterIdOf(it) } ?: "2026-2"
        val cells = (1..5).map { day ->
            TimetableCell("move-$day", "move-course-$day", day, 1, "第1大节",
                if (day == 1) "拖课来源样例" else "普通课程$day", "1",
                "示例教学楼", "示例教师", "1-20周", "")
        }
        fun root() = instrumentation.uiAutomation.rootInActiveWindow
        fun find(node: AccessibilityNodeInfo?, predicate: (String) -> Boolean): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.isVisibleToUser && (predicate(node.text?.toString().orEmpty()) ||
                        predicate(node.contentDescription?.toString().orEmpty()))) return node
            for (index in 0 until node.childCount) {
                find(node.getChild(index), predicate)?.let { return it }
            }
            return null
        }
        fun waitNode(description: String, predicate: (String) -> Boolean): AccessibilityNodeInfo {
            val deadline = SystemClock.elapsedRealtime() + 15_000
            do {
                val current = root()
                if (current?.packageName?.toString() == context.packageName) {
                    find(current,predicate)?.let { return it }
                } else current?.findAccessibilityNodeInfosByText("Wait")?.firstOrNull()
                    ?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                Thread.sleep(100)
            } while (SystemClock.elapsedRealtime() < deadline)
            error("未找到真实界面：$description")
        }
        fun bounds(node: AccessibilityNodeInfo): Rect = Rect().also { node.getBoundsInScreen(it) }
        fun actionBounds(node: AccessibilityNodeInfo): Rect {
            var current: AccessibilityNodeInfo? = node
            repeat(4) {
                val item = current ?: return bounds(node)
                if (item.isClickable || item.className?.toString() == "android.widget.Button") return bounds(item)
                current = item.parent
            }
            return bounds(node)
        }
        fun send(action: Int, down: Long, x: Float, y: Float) {
            val event = MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            assertTrue("真实触摸注入失败",instrumentation.uiAutomation.injectInputEvent(event,true))
            event.recycle()
        }
        fun tap(node: AccessibilityNodeInfo) {
            val b = actionBounds(node)
            val now = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN,now,b.exactCenterX(),b.exactCenterY())
            Thread.sleep(55)
            send(MotionEvent.ACTION_UP,now,b.exactCenterX(),b.exactCenterY())
            instrumentation.waitForIdleSync()
        }
        fun title(vararg labels: String) = waitNode(labels.joinToString("/")) { it in labels }
        fun noDialog() {
            Thread.sleep(450)
            assertNull("无效拖动不应产生调课确认",find(root()) { it.contains("确认临时调课") })
        }
        try {
            app.database.profileDao().insert(ProfileEntity(number,Json.encodeToString(PersonalInfo(
                studentNumber = number, realName = "离线课表样例"))))
            app.database.timetableDao().insert(TimetableEntity(sid,Json.encodeToString(TimetableResult(cells)),
                semesterId = semesterId))
            app.preferencesManager.saveAuth(number,sid,semesterId.substringBefore("-"),semesterId.substringAfter("-"))
            app.preferencesManager.updateFirstRunGuideStep(sid,0,-1)
            app.preferencesManager.setCurrentWeek(6,teachingWeeks=20)
            app.preferencesManager.setLastFullSyncDate(LocalDate.now().toString())
            app.preferencesManager.setTimetableViewMode("WEEK")
            app.preferencesManager.setTimetableSectionMode("COMBINE")
            app.preferencesManager.setTimetableHideEmptyWeekend(true)
            val intent = Intent(context,MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_TAB,MainActivity.TAB_TIMETABLE)
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                val weekAnchor = actionBounds(title("本周","回到本周"))
                tap(title("日"))
                val dayAnchor = actionBounds(title("今天","回到今天"))
                tap(title("课"))
                val lessonAnchor = actionBounds(title("当前","本节课","下节课","回到当前","回到本节课","回到下节课"))
                val tolerance = (3 * context.resources.displayMetrics.density).toInt().coerceAtLeast(2)
                for (anchor in listOf(dayAnchor,lessonAnchor)) {
                    assertTrue("三视图返回动作的右端必须稳定：$weekAnchor / $anchor",
                        kotlin.math.abs(weekAnchor.right-anchor.right) <= tolerance)
                    assertTrue("三视图返回动作纵向位置必须稳定：$weekAnchor / $anchor",
                        kotlin.math.abs(weekAnchor.centerY()-anchor.centerY()) <= tolerance)
                }
                tap(title("周"))
                find(root()) { it.contains("查看本学期课程表") }?.let { tap(it) }
                fun source() = bounds(waitNode("真实课程卡") { it.contains("拖课来源样例") })
                fun holdSource(): Pair<Long,Rect> {
                    val b=source()
                    val down=SystemClock.uptimeMillis()
                    send(MotionEvent.ACTION_DOWN,down,b.exactCenterX(),b.exactCenterY())
                    Thread.sleep(ViewConfiguration.getLongPressTimeout().toLong()+250)
                    waitNode("切周区域") { it == "悬停切周" }
                    return down to b
                }
                // Long press can reveal previously hidden weekend columns, but a stationary release is not a drop.
                val (stillDown,still)=holdSource()
                waitNode("周六 已在拖动时出现") { it=="周六" || it=="六" }
                send(MotionEvent.ACTION_UP,stillDown,still.exactCenterX(),still.exactCenterY())
                noDialog()
                // Drag onto the newly available Saturday column in the same row, not onto a week switch zone.
                val (down,b)=holdSource()
                val saturday=bounds(waitNode("周六") { it=="周六" || it=="六" })
                for (i in 1..12) {
                    val x=b.exactCenterX()+(saturday.exactCenterX()-b.exactCenterX())*i/12f
                    send(MotionEvent.ACTION_MOVE,down,x,b.exactCenterY()); Thread.sleep(20)
                }
                send(MotionEvent.ACTION_UP,down,saturday.exactCenterX(),b.exactCenterY())
                waitNode("真实调课确认") { it.contains("确认临时调课") }
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                Thread.sleep(500)
                source()
                // Outside the course grid: no dialog and no change to the original course.
                val screen=Rect()
                scenario.onActivity { it.window.decorView.getGlobalVisibleRect(screen) }
                val (outsideDown,outside)=holdSource()
                for (i in 1..12) {
                    val x=outside.exactCenterX()+(screen.right-1-outside.exactCenterX())*i/12f
                    send(MotionEvent.ACTION_MOVE,outsideDown,x,outside.exactCenterY()); Thread.sleep(20)
                }
                send(MotionEvent.ACTION_UP,outsideDown,screen.right-1f,outside.exactCenterY())
                noDialog()
                source()
            }
        } finally {
            app.preferencesManager.saveAuth(old.username,"",old.year,old.term,old.realName)
            app.preferencesManager.clearSession()
            app.database.profileDao().clearAll()
            app.database.timetableDao().clear(sid)
        }
    }
}
