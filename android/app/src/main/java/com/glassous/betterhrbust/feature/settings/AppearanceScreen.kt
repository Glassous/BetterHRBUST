package com.glassous.betterhrbust.feature.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.datastore.InterfacePalette
import com.glassous.betterhrbust.core.datastore.Landscape
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.LocalRadiusScale
import com.glassous.betterhrbust.feature.dashboard.LandscapeArt
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.glass.LiquidGlassSlider
import com.glassous.glescompose.glass.LiquidGlassSwitch
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun AppearanceScreen(onBack: () -> Unit) {
    val app = BetterHrbustApp.instance
    val manager = app.preferencesManager
    val saved by manager.preferencesFlow.collectAsState(initial = manager.latest)
    val prefs = saved ?: return
    val scope = rememberCoroutineScope()
    var font by remember(prefs.fontScale) { mutableFloatStateOf(prefs.fontScale) }
    var radius by remember(prefs.radiusScale) { mutableFloatStateOf(prefs.radiusScale) }
    var confirm by remember { mutableStateOf(false) }
    val device = LocalDensity.current
    val systemScale = device.fontScale / prefs.fontScale

    PageBackdropBox(Modifier.fillMaxSize(), topBar = { FixedPageTopBar(title = "界面设置", onBack = onBack) }) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = pageTopBarTopPadding(), bottom = LocalBottomContentInset.current + 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            InterfacePaletteCard(prefs.interfacePalette) { palette ->
                scope.launch {
                    try { manager.setInterfacePalette(palette) }
                    catch (_: java.io.IOException) { Toast.makeText(app, "配色未保存，请重试", Toast.LENGTH_SHORT).show() }
                }
            }
            CompositionLocalProvider(
                LocalRadiusScale provides radius,
                LocalDensity provides Density(device.density, systemScale * font)
            ) {
                Box(Modifier.fillMaxWidth().clip(AppShapes.Card)) {
                    LandscapeArt(prefs.landscape.takeIf { it.seed != null } ?: Landscape.MOUNTAIN, .08f,
                        Modifier.matchParentSize(), .46f)
                    // Reserve room for the largest preview so dragging does not move the sliders.
                    Column(Modifier.fillMaxWidth().heightIn(min = 306.dp * systemScale.coerceAtLeast(1f)).padding(20.dp),
                        verticalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("早上好", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                            Text("第 8 周　星期三", style = MaterialTheme.typography.bodySmall, color = Color.White)
                        }
                        Surface(shape = AppShapes.InnerCard, color = MaterialTheme.colorScheme.surface.copy(
                            alpha = if (prefs.powerSavingMode) 1f else .88f
                        )) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("下一节课", Modifier.background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                        .padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Spacer(Modifier.width(10.dp))
                                    Text("08:00 – 09:40", style = MaterialTheme.typography.labelMedium)
                                }
                                Text("计算机组成原理", style = MaterialTheme.typography.titleMedium)
                                Text("西区 · 1 号教学楼 A302", Modifier.fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, AppShapes.BentoTag)
                                    .padding(8.dp), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp * radius), color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.padding(horizontal = 22.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ScaleControl("字号", font, .75f..1.5f, { font = it }) {
                        val value = font
                        scope.launch { manager.setAppearanceScale(true, value) }
                    }
                    ScaleControl("圆角", radius, 0f..2f, { radius = it }) {
                        val value = radius
                        scope.launch { manager.setAppearanceScale(false, value) }
                    }
                }
            }
            Surface(shape = AppShapes.Card, color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(22.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("节能模式", style = MaterialTheme.typography.titleMedium)
                            Text("关闭高级材质", style = MaterialTheme.typography.bodySmall)
                        }
                        LiquidGlassSwitch(checked = prefs.powerSavingMode,
                            onCheckedChange = { scope.launch { manager.setPowerSavingMode(it) } })
                    }
                }
            }
            OutlinedButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) { Text("恢复默认外观") }
        }
    }
    if (confirm) LiquidGlassAlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("恢复默认外观？") },
        text = { Text("恢复默认界面配色、自动风景、默认字号、圆角、助手头像与名称，关闭节能模式。自定义封面及裁切位置会保留。") },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } },
        confirmButton = { TextButton(onClick = {
            scope.launch {
                runCatching { saveAssistantImage(null, resetAll = true) }
                    .onFailure { Toast.makeText(app, "恢复失败，请重试", Toast.LENGTH_SHORT).show() }
                confirm = false
            }
        }) { Text("恢复默认") } }
    )
}

@Composable
private fun InterfacePaletteCard(selected: InterfacePalette, onSelect: (InterfacePalette) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = AppShapes.Card, color = colors.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("界面配色", style = MaterialTheme.typography.titleMedium)
            Text("改变课表、学业、我的等页面，浅色和深色都生效。概览封面和桌面小组件的设置不变。",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                InterfacePalette.entries.forEach { item ->
                    val active = selected == item
                    Row(Modifier.fillMaxWidth().clip(AppShapes.InnerCard)
                        .background(if (active) colors.secondaryContainer else Color.Transparent)
                        .selectable(selected = active, role = Role.RadioButton, onClick = { if (!active) onSelect(item) })
                        .heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(16.dp).background(Color(item.sample), CircleShape))
                        Column(Modifier.weight(1f)) {
                            Text(item.label, color = if (active) colors.onSecondaryContainer else colors.onSurface)
                            if (item == InterfacePalette.DEFAULT) Text("默认；开启概览取色时随封面",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant)
                        }
                        RadioButton(selected = active, onClick = null)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScaleControl(label: String, value: Float, range: ClosedFloatingPointRange<Float>,
                         change: (Float) -> Unit, commit: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("%.1f%%".format(value * 100), color = MaterialTheme.colorScheme.primary)
        }
        AppearanceSlider(label, value, range, commit, change)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${(range.start * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
            TextButton(onClick = { change(1f); commit() }) { Text("默认 100%", style = MaterialTheme.typography.labelMedium) }
            Text("${(range.endInclusive * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun AppearanceSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    commit: (() -> Unit)? = null,
    change: (Float) -> Unit
) {
    LiquidGlassSlider(
        value = value,
        onValueChange = change,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = label },
        valueRange = range,
        onValueChangeFinished = commit,
    )
}
