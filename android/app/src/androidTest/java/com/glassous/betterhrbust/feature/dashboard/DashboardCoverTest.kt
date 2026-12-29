package com.glassous.betterhrbust.feature.dashboard

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import com.glassous.glescompose.layout.LocalTopContentInset
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.MainActivity
import com.glassous.betterhrbust.core.datastore.Landscape
import com.glassous.betterhrbust.core.ui.theme.BetterHRBUSTTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DashboardCoverTest {
    @Test fun coverMenuAndPalette(): Unit = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext.applicationContext as BetterHrbustApp
        val manager = app.preferencesManager
        val old = manager.preferencesFlow.first()
        assumeTrue(app.packageName.endsWith(".debug") && old.coverFile == null && old.username.isBlank())
        val store = DashboardCoverStore(app, manager)
        val ui = inst.uiAutomation
        fun find(node: AccessibilityNodeInfo?, title: String): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.text?.toString() == title || node.contentDescription?.toString() == title) return node
            for (i in 0 until node.childCount) find(node.getChild(i), title)?.let { return it }
            return null
        }
        fun currentRoot(): AccessibilityNodeInfo? {
            if (android.os.Build.VERSION.SDK_INT >= 33) ui.clearCache()
            return ui.rootInActiveWindow
        }
        fun awaitItem(title: String): AccessibilityNodeInfo {
            val timeout = SystemClock.uptimeMillis() + 15000
            while (SystemClock.uptimeMillis() < timeout) {
                find(currentRoot(), title)?.let { return it }
                Thread.sleep(200)
            }
            error("Missing menu item: $title")
        }
        fun click(title: String) {
            val timeout = SystemClock.uptimeMillis() + 15000
            while (SystemClock.uptimeMillis() < timeout) {
                var node = find(currentRoot(), title)
                while (node != null && !node.isClickable) node = node.parent
                if (node != null && node.isEnabled && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
                Thread.sleep(200)
            }
            fail("No clickable item: $title")
        }
        fun capture(name: String) {
            Thread.sleep(3000)
            File(app.cacheDir, "$name.png").outputStream().use {
                ui.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        try {
            val size = IntSize(600, 400)
            val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
            for (color in listOf(Color.RED, Color.GREEN, Color.GRAY, Color.WHITE, Color.BLACK, Color.BLUE)) {
                bitmap.eraseColor(color)
                store.save(bitmap, CoverCrop.centered(size, size), size)
                val prefs = manager.preferencesFlow.first()
                val seed = requireNotNull(prefs.coverSeed)
                if (color == Color.RED || color == Color.GREEN || color == Color.BLUE) assertEquals(color, seed)
                assertFalse(prefs.monetEnabled)
                assertEquals(size, store.read(requireNotNull(prefs.coverFile)).dimensions)
            }
            val sample = File(app.cacheDir, "cover-input.png")
            sample.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val pickerOwner = object : ActivityResultRegistryOwner {
                override val activityResultRegistry = object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(
                        requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?
                    ) {
                        dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(Uri.fromFile(sample)))
                    }
                }
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var host: MainActivity
                scenario.onActivity { activity ->
                    host = activity
                    activity.setContent {
                        val prefs by manager.preferencesFlow.collectAsState(initial = null)
                        BetterHRBUSTTheme(coverSeed = prefs?.takeIf { it.monetEnabled && it.landscape == Landscape.CUSTOM }?.coverSeed) {
                            CompositionLocalProvider(LocalTopContentInset provides 32.dp, LocalActivityResultRegistryOwner provides pickerOwner) {
                                DashboardScreen(onNavigate = { _, _ -> })
                            }
                        }
                    }
                }
                try {
                    awaitItem("更多选项")
                    capture("cover-closed")
                    click("更多选项")
                    capture("cover-open")
                    click("莫奈取色")
                    capture("cover-monet")
                    assertTrue(manager.preferencesFlow.first().monetEnabled)
                    val original = manager.preferencesFlow.first()
                    if (find(currentRoot(), "风景主题") == null) click("更多选项")
                    click("风景主题")
                    click("群山")
                    kotlinx.coroutines.withTimeout(10000) {
                        manager.preferencesFlow.first { it.landscape == Landscape.MOUNTAIN }
                    }
                    capture("landscapes")
                    click("自定义封面")
                    val restored = kotlinx.coroutines.withTimeout(10000) {
                        manager.preferencesFlow.first { it.landscape == Landscape.CUSTOM }
                    }
                    assertEquals(original.coverFile, restored.coverFile)
                    assertEquals(original.coverCrop, restored.coverCrop)
                    assertTrue(restored.monetEnabled)
                    click("完成")
                    click("更多选项")
                    click("调整封面")
                    click("移除封面")
                    capture("cover-default")
                    val reset = manager.preferencesFlow.first()
                    assertNull(reset.coverFile)
                    assertNull(reset.coverSeed)
                    assertFalse(reset.monetEnabled)
                    click("更多选项")
                    capture("cover-empty")
                    awaitItem("设置封面")
                    click("设置封面")
                    awaitItem("重选")
                    capture("cover-crop")
                    click("重选")
                    awaitItem("确定")
                    click("确定")
                    kotlinx.coroutines.withTimeout(10000) {
                        manager.preferencesFlow.first { it.coverFile != null }
                    }
                    sample.delete()
                } finally {
                    // Stop the scenic animation before ActivityScenario waits for idle.
                    inst.runOnMainSync { host.setContent {} }
                }
            }
        } finally {
            manager.preferencesFlow.first().coverFile?.let { store.remove(it) }
            manager.setLandscape(old.landscape)
        }
    }
}
