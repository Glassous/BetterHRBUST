package com.glassous.betterhrbust.feature.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.unit.ColorProvider
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.FixedPageTopBar
import com.glassous.betterhrbust.core.ui.components.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.betterhrbust.widget.TimetableDayNarrowWidget
import com.glassous.betterhrbust.widget.TimetableDayWideWidget
import com.glassous.betterhrbust.widget.TimetableWeekWidget
import com.glassous.betterhrbust.widget.TimetableWidgetProvider
import com.glassous.betterhrbust.widget.TimetableWidgetUpdater
import com.glassous.betterhrbust.widget.WidgetCoverLoader
import com.glassous.betterhrbust.widget.WidgetPalette
import com.glassous.betterhrbust.widget.WidgetStyleContext
import com.glassous.betterhrbust.widget.WidgetStyleMode
import com.glassous.betterhrbust.widget.WidgetStyleOverride
import com.glassous.betterhrbust.widget.WidgetStyleOverrideStore
import com.glassous.betterhrbust.widget.WidgetStyleRuntime
import com.glassous.betterhrbust.widget.toWidgetStyleContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class WidgetEntry(
    val id: Int,
    val title: String,
    val subtitle: String,
    val supportsCover: Boolean,
    val override: WidgetStyleOverride
)

/**
 * 桌面课表小部件样式设置页：
 * - 全局模式：默认样式 / 仅同步莫奈配色 / 同步封面和配色；
 * - 实时预览宽版与窄版小部件在当前封面 / 配色下的外观；
 * - 为每个已添加的小部件单独覆盖全局样式；
 * - 应用 / 保存与恢复默认。
 */
@Composable
fun WidgetStyleSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val app = remember { BetterHrbustApp.instance }
    val prefsManager = remember { app.preferencesManager }
    val prefs by prefsManager.preferencesFlow.collectAsState(initial = prefsManager.latest)
    val scope = rememberCoroutineScope()
    val dark = LocalDarkTheme.current
    val surfaceCardColor = defaultTonalCardColor()

    val styleContext = remember(prefs?.widgetStyleMode, prefs?.coverFile, prefs?.coverSeed, prefs?.monetEnabled) {
        prefs?.toWidgetStyleContext() ?: WidgetStyleContext()
    }
    var selectedMode by remember { mutableStateOf(WidgetStyleMode.parse(prefs?.widgetStyleMode)) }
    LaunchedEffect(prefs?.widgetStyleMode) {
        prefs?.let { selectedMode = WidgetStyleMode.parse(it.widgetStyleMode) }
    }
    var busy by remember { mutableStateOf(false) }
    var coverBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val coverFile = prefs?.coverFile
    val hasCoverFile = remember(coverFile) {
        coverFile?.let { File(context.filesDir, it).isFile } == true
    }
    LaunchedEffect(coverFile) {
        coverBitmap = withContext(Dispatchers.IO) { WidgetCoverLoader.load(context, coverFile) }
    }

    var widgetEntries by remember { mutableStateOf<List<WidgetEntry>>(emptyList()) }
    var reloadToken by remember { mutableIntStateOf(0) }
    LaunchedEffect(reloadToken) {
        widgetEntries = withContext(Dispatchers.IO) { loadWidgetEntries(context) }
    }

    val wideStyle = remember(selectedMode, styleContext, hasCoverFile, coverBitmap) {
        WidgetStyleRuntime.resolvePreview(
            styleContext = styleContext,
            globalMode = selectedMode,
            supportsCover = true,
            coverFilePresent = hasCoverFile,
            coverBitmap = coverBitmap
        )
    }
    val narrowStyle = remember(selectedMode, styleContext, hasCoverFile) {
        WidgetStyleRuntime.resolvePreview(
            styleContext = styleContext,
            globalMode = selectedMode,
            supportsCover = false,
            coverFilePresent = hasCoverFile,
            coverBitmap = null
        )
    }

    val applyMode: () -> Unit = {
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    prefsManager.setWidgetStyleMode(selectedMode.key)
                    TimetableWidgetUpdater.refreshAllWidgets(context)
                    Toast.makeText(context, "已应用小部件样式", Toast.LENGTH_SHORT).show()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    Toast.makeText(context, "应用失败，请重试", Toast.LENGTH_SHORT).show()
                } finally {
                    busy = false
                }
            }
        }
    }
    val restoreDefault: () -> Unit = {
        if (!busy) {
            selectedMode = WidgetStyleMode.DEFAULT
            busy = true
            scope.launch {
                try {
                    prefsManager.setWidgetStyleMode(WidgetStyleMode.DEFAULT.key)
                    WidgetStyleOverrideStore.clearAll(context)
                    reloadToken += 1
                    TimetableWidgetUpdater.refreshAllWidgets(context)
                    Toast.makeText(context, "已恢复默认样式", Toast.LENGTH_SHORT).show()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    Toast.makeText(context, "恢复默认失败，请重试", Toast.LENGTH_SHORT).show()
                } finally {
                    busy = false
                }
            }
        }
    }

    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = "桌面小部件", onBack = onBack) }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(
                top = pageTopBarTopPadding(),
                bottom = LocalBottomContentInset.current + 32.dp
            )
        ) {
            item { WidgetStyleSectionLabel("样式模式") }
            item {
                TonalSurfaceCard(
                    shape = AppShapes.Card,
                    containerColor = surfaceCardColor,
                    contentPadding = PaddingValues(8.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        WidgetStyleMode.entries.forEach { mode ->
                            val selected = selectedMode == mode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(AppShapes.InnerCard)
                                    .clickable(enabled = !busy) { selectedMode = mode }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = selected, onClick = null)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = mode.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { WidgetStyleSectionLabel("效果预览") }
            item {
                TonalSurfaceCard(
                    shape = AppShapes.Card,
                    containerColor = surfaceCardColor,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = buildString {
                                append("宽版：")
                                append(wideStyle.decision.summary())
                                append("  ·  窄版：")
                                append(narrowStyle.decision.summary())
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                WidgetPreviewCard(
                                    palette = wideStyle.palette,
                                    cover = if (wideStyle.decision.showCover) wideStyle.cover else null,
                                    dark = dark,
                                    wide = true,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1.5f)
                                )
                                Text(
                                    text = "宽版周视图 / 日视图",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(modifier = Modifier.width(124.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                WidgetPreviewCard(
                                    palette = narrowStyle.palette,
                                    cover = null,
                                    dark = dark,
                                    wide = false,
                                    modifier = Modifier.fillMaxWidth().height(166.dp)
                                )
                                Text(
                                    text = "窄版日视图（2×3）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = applyMode,
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("应用并保存", fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = restoreDefault,
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("恢复默认", fontSize = 13.sp)
                    }
                }
            }

            item { WidgetStyleSectionLabel("已添加的小部件") }
            item {
                TonalSurfaceCard(
                    shape = AppShapes.Card,
                    containerColor = surfaceCardColor,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    if (widgetEntries.isEmpty()) {
                        Text(
                            text = "桌面还没有课表小部件，添加后可在这里单独设置样式。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    } else {
                        Text(
                            text = "可分别为每个小部件覆盖全局样式（立即生效）。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            items(widgetEntries, key = { it.id }) { entry ->
                WidgetOverrideRow(
                    entry = entry,
                    onSelected = { override ->
                        WidgetStyleOverrideStore.set(context, entry.id, override)
                        widgetEntries = widgetEntries.map {
                            if (it.id == entry.id) it.copy(override = override) else it
                        }
                        scope.launch { TimetableWidgetUpdater.refreshAllWidgets(context) }
                    }
                )
            }
        }
    }
}

@Composable
private fun WidgetStyleSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun WidgetOverrideRow(
    entry: WidgetEntry,
    onSelected: (WidgetStyleOverride) -> Unit
) {
    var expanded by remember(entry.id) { mutableStateOf(false) }
    val cardColor = defaultTonalCardColor()
    TonalSurfaceCard(
        shape = AppShapes.InnerCard,
        containerColor = cardColor,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Box {
                OutlinedButton(
                    onClick = { expanded = true },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = entry.override.label,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    WidgetStyleOverride.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            leadingIcon = {
                                if (option == entry.override) {
                                    Icon(Icons.Default.Check, contentDescription = null)
                                } else {
                                    Spacer(Modifier.size(24.dp))
                                }
                            },
                            onClick = {
                                expanded = false
                                onSelected(option)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetPreviewCard(
    palette: WidgetPalette,
    cover: Bitmap?,
    dark: Boolean,
    wide: Boolean,
    modifier: Modifier = Modifier
) {
    val surface = palette.resolveColor(palette.Surface, dark)
    val panel = palette.resolveColor(palette.Panel, dark)
    val onSurface = palette.resolveColor(palette.OnSurface, dark)
    val onSurfaceVariant = palette.resolveColor(palette.OnSurfaceVariant, dark)
    val primaryContainer = palette.resolveColor(palette.PrimaryContainer, dark)
    val onPrimaryContainer = palette.resolveColor(palette.OnPrimaryContainer, dark)
    val secondaryContainer = palette.resolveColor(palette.SecondaryContainer, dark)
    val onSecondaryContainer = palette.resolveColor(palette.OnSecondaryContainer, dark)
    val scrim = palette.resolveColor(palette.CoverScrim, dark)
    val image = remember(cover) { cover?.asImageBitmap() }

    Box(modifier.clip(RoundedCornerShape(24.dp)).background(surface)) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(Modifier.matchParentSize().background(scrim))
        }
        Column(
            modifier = Modifier.padding(if (wide) 12.dp else 9.dp).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(if (wide) 6.dp else 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(primaryContainer)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (wide) "第 12 周" else "周一",
                        color = onPrimaryContainer,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (wide) "12/15 周一" else "第 12 周",
                    color = onSurfaceVariant,
                    fontSize = 9.sp,
                    maxLines = 1
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(panel)
                    .padding(5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PreviewCourseBlock(
                    title = if (wide) "高等数学" else "大学英语",
                    subtitle = if (wide) "东1-201" else "08:10 · 东2-104",
                    container = primaryContainer,
                    content = onPrimaryContainer,
                    wide = wide,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
                if (wide) {
                    PreviewCourseBlock(
                        title = "数据结构",
                        subtitle = "实验楼305",
                        container = primaryContainer,
                        content = onPrimaryContainer,
                        wide = true,
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (wide) "12:00 更新" else "12:00",
                    color = onSurfaceVariant,
                    fontSize = 8.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(secondaryContainer)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = if (wide) "今天已上 2/6 节" else "2/6",
                        color = onSecondaryContainer,
                        fontSize = 8.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewCourseBlock(
    title: String,
    subtitle: String,
    container: Color,
    content: Color,
    wide: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(container)
            .padding(horizontal = 6.dp, vertical = 3.dp)
    ) {
        Column {
            Text(
                text = title,
                color = content,
                fontSize = if (wide) 10.sp else 8.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (wide) {
                Text(
                    text = subtitle,
                    color = content.copy(alpha = .85f),
                    fontSize = 8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun WidgetPalette.resolveColor(provider: ColorProvider, dark: Boolean): Color =
    if (dark) nightColor(provider) else dayColor(provider)

private fun com.glassous.betterhrbust.widget.WidgetStyleDecision.summary(): String = when {
    showCover && useMonetPalette -> "封面 + 莫奈配色"
    showCover -> "封面 + 默认配色"
    useMonetPalette -> "仅同步莫奈配色"
    else -> "默认样式"
}

private suspend fun loadWidgetEntries(context: Context): List<WidgetEntry> {
    val result = ArrayList<WidgetEntry>()
    val appWidgetManager = AppWidgetManager.getInstance(context)
    val classicIds = appWidgetManager.getAppWidgetIds(
        ComponentName(context, TimetableWidgetProvider::class.java)
    )
    classicIds.forEach { id ->
        result += WidgetEntry(
            id = id,
            title = "双日课表",
            subtitle = "经典桌面小部件 · 同步配色（不支持封面）",
            supportsCover = false,
            override = WidgetStyleOverrideStore.get(context, id) ?: WidgetStyleOverride.FOLLOW_GLOBAL
        )
    }
    val glanceManager = GlanceAppWidgetManager(context)
    suspend fun <T : GlanceAppWidget> addGlance(
        provider: Class<T>,
        title: String,
        supportsCover: Boolean
    ) {
        val ids = runCatching { glanceManager.getGlanceIds(provider) }.getOrDefault(emptyList())
        ids.forEach { glanceId ->
            val id = runCatching { glanceManager.getAppWidgetId(glanceId) }.getOrNull() ?: return@forEach
            result += WidgetEntry(
                id = id,
                title = title,
                subtitle = if (supportsCover) "支持封面与配色同步" else "尺寸较小 · 仅同步配色",
                supportsCover = supportsCover,
                override = WidgetStyleOverrideStore.get(context, id) ?: WidgetStyleOverride.FOLLOW_GLOBAL
            )
        }
    }
    addGlance(TimetableWeekWidget::class.java, "周视图课表", true)
    addGlance(TimetableDayNarrowWidget::class.java, "日视图课表（窄版）", false)
    addGlance(TimetableDayWideWidget::class.java, "日视图课表（宽版）", true)
    return result
}
