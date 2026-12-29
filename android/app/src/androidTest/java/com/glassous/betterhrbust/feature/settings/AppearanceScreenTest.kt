package com.glassous.betterhrbust.feature.settings

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.MainActivity
import com.glassous.betterhrbust.core.ui.theme.BetterHRBUSTTheme
import com.glassous.glescompose.layout.LocalTopContentInset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AppearanceScreenTest {
    @Test fun scaleAndRestore() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext.applicationContext as BetterHrbustApp
        val manager = app.preferencesManager
        val old = manager.preferencesFlow.first()
        assumeTrue(app.packageName.endsWith(".debug") && old.username.isBlank())
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        val prefs by manager.preferencesFlow.collectAsState(initial = old)
                        BetterHRBUSTTheme(fontScale = prefs.fontScale, radiusScale = prefs.radiusScale) {
                            CompositionLocalProvider(LocalTopContentInset provides 32.dp) {
                                AppearanceScreen(onBack = {})
                            }
                        }
                    }
                }
                for ((font, radius) in listOf(1f to 1f, 1.5f to 2f, .837f to 0f)) {
                    manager.setAppearanceScale(true, font)
                    manager.setAppearanceScale(false, radius)
                    assertEquals(font, manager.preferencesFlow.first().fontScale)
                    assertEquals(radius, manager.preferencesFlow.first().radiusScale)
                    val automation = inst.uiAutomation
                    val end = SystemClock.uptimeMillis() + 20000
                    val labels = mutableListOf<String>()
                    fun collect(node: AccessibilityNodeInfo?) {
                        node ?: return
                        node.text?.let { labels.add(it.toString()) }
                        for (child in 0 until node.childCount) collect(node.getChild(child))
                    }
                    val expected = "%.1f%%".format(font * 100)
                    while (SystemClock.uptimeMillis() < end) {
                        Thread.sleep(300)
                        if (android.os.Build.VERSION.SDK_INT >= 33) automation.clearCache()
                        labels.clear()
                        collect(automation.rootInActiveWindow)
                        if (expected in labels && "计算机组成原理" in labels) break
                    }
                    if (InstrumentationRegistry.getArguments().getString("capture") == "true") {
                        Thread.sleep(500)
                        File(app.cacheDir, "appearance-$font.png").outputStream().use {
                            automation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                    }
                    assertTrue("Missing preview or $expected in $labels", expected in labels && "计算机组成原理" in labels)
                }
            }
        } finally {
            manager.setAppearanceScale(true, old.fontScale)
            manager.setAppearanceScale(false, old.radiusScale)
        }
    }
}
