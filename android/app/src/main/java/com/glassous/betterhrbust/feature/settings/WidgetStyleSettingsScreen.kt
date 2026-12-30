package com.glassous.betterhrbust.feature.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.unit.ColorProvider
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.R
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.betterhrbust.core.util.LessonTemporalState
import com.glassous.betterhrbust.core.util.LessonTimelineBuilder
import com.glassous.betterhrbust.core.util.LessonTimelineEntry
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.feature.dashboard.CoverKind
import com.glassous.betterhrbust.feature.timetable.CombineSlots
import com.glassous.betterhrbust.feature.timetable.DayNames
import com.glassous.betterhrbust.feature.timetable.DayShortNames
import com.glassous.betterhrbust.widget.BlockTextLayout
import com.glassous.betterhrbust.widget.TimetableDayNarrowWidget
import com.glassous.betterhrbust.widget.TimetableDayWideWidget
import com.glassous.betterhrbust.widget.TimetableLessonWidget
import com.glassous.betterhrbust.widget.TimetableWeekWidget
import com.glassous.betterhrbust.widget.TimetableWidgetData
import com.glassous.betterhrbust.widget.TimetableWidgetLoader
import com.glassous.betterhrbust.widget.TimetableWidgetModel
import com.glassous.betterhrbust.widget.TimetableWidgetProvider
import com.glassous.betterhrbust.widget.TimetableWidgetUpdater
import com.glassous.betterhrbust.widget.WidgetBlockCorner
import com.glassous.betterhrbust.widget.WidgetCell
import com.glassous.betterhrbust.widget.WidgetCourse
import com.glassous.betterhrbust.widget.WidgetCoverLoader
import com.glassous.betterhrbust.widget.WidgetCoverTransform
import com.glassous.betterhrbust.widget.WidgetCoverTransformStore
import com.glassous.betterhrbust.widget.WidgetDataSource
import com.glassous.betterhrbust.widget.WidgetDaySlot
import com.glassous.betterhrbust.widget.WidgetFooterGap
import com.glassous.betterhrbust.widget.WidgetFooterHeight
import com.glassous.betterhrbust.widget.WidgetHeaderHeight
import com.glassous.betterhrbust.widget.WidgetKind
import com.glassous.betterhrbust.widget.WidgetPalette
import com.glassous.betterhrbust.widget.WidgetPanelCorner
import com.glassous.betterhrbust.widget.WidgetRootCorner
import com.glassous.betterhrbust.widget.WidgetRowLabelMinHeight
import com.glassous.betterhrbust.widget.WidgetSnapshot
import com.glassous.betterhrbust.widget.WidgetStrings
import com.glassous.betterhrbust.widget.WidgetStyleContext
import com.glassous.betterhrbust.widget.WidgetStyleDecision
import com.glassous.betterhrbust.widget.WidgetStyleMode
import com.glassous.betterhrbust.widget.WidgetStyleOverride
import com.glassous.betterhrbust.widget.WidgetStyleOverrideStore
import com.glassous.betterhrbust.widget.WidgetStyleRuntime
import com.glassous.betterhrbust.widget.WidgetTimeColumnWidth
import com.glassous.betterhrbust.widget.WidgetTimeRangeMinRowHeight
import com.glassous.betterhrbust.widget.WidgetWeekdayHeight
import com.glassous.betterhrbust.widget.WidgetWeekRow
import com.glassous.betterhrbust.widget.allocateRowHeights
import com.glassous.betterhrbust.widget.blockTextLayout
import com.glassous.betterhrbust.widget.needsTagLine
import com.glassous.betterhrbust.widget.toWidgetStyleContext
import com.glassous.betterhrbust.widget.widgetRootPadding
import com.glassous.betterhrbust.widget.widgetTagOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private data class WidgetEntry(
    val id: Int,
    val title: String,
    val subtitle: String,
    val kind: WidgetKind,
    val override: WidgetStyleOverride
)

private val PreviewTimeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val PreviewDateFormat = DateTimeFormatter.ofPattern("MM/dd")

/**
 * 桌面课表小部件样式设置页：
 * - 按封面类型按需展示样式选项（静态图支持默认 / 莫奈配色 / 封面图多选；动图与视频展示不支持提示，仅保留默认与莫奈配色）；
 * - 1:1 真实课表数据复刻 4 种桌面小部件实时预览（周视图 4×4、日视图 4×4、日视图 2×3、双日课表）；
 * - 支持为 4 种小部件分别手动精调封面缩放与位置（手势拖动缩放 + 滑块 + 重置）；
 * - 为每个已添加的小部件单独覆盖全局样式。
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
    val strings = remember(context) { WidgetStrings(context) }

    val styleContext = remember(
        prefs?.widgetStyleMode,
        prefs?.coverFile,
        prefs?.coverKind,
        prefs?.coverSeed,
        prefs?.monetEnabled
    ) {
        prefs?.toWidgetStyleContext() ?: WidgetStyleContext()
    }
    val coverFile = prefs?.coverFile
    val hasCoverFile = remember(coverFile) {
        coverFile?.let { File(context.filesDir, it).isFile } == true
    }
    val isStaticCover = hasCoverFile && styleContext.coverKind == CoverKind.STATIC
    val isDynamicCover = hasCoverFile && styleContext.coverKind.isDynamic

    var useMonet by remember { mutableStateOf(WidgetStyleMode.parse(prefs?.widgetStyleMode).useMonet) }
    var useCover by remember { mutableStateOf(WidgetStyleMode.parse(prefs?.widgetStyleMode).useCover) }
    LaunchedEffect(prefs?.widgetStyleMode, isStaticCover) {
        val parsed = WidgetStyleMode.parse(prefs?.widgetStyleMode)
        useMonet = parsed.useMonet
        useCover = if (isStaticCover) parsed.useCover else false
    }
    val selectedMode = remember(useMonet, useCover, isStaticCover) {
        WidgetStyleMode.fromFlags(
            useMonet = useMonet,
            useCover = isStaticCover && useCover
        )
    }

    var selectedKind by remember { mutableStateOf(WidgetKind.WEEK) }
    var adjustCoverMode by remember { mutableStateOf(false) }
    val previewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(adjustCoverMode, selectedKind) {
        if (adjustCoverMode) previewRequester.bringIntoView()
    }
    val initialTransforms = remember { WidgetCoverTransformStore.getAll(context) }
    var transforms by remember { mutableStateOf(initialTransforms) }
    var savedTransforms by remember { mutableStateOf(initialTransforms) }
    var savedMode by remember { mutableStateOf(WidgetStyleMode.parse(prefs?.widgetStyleMode)) }
    LaunchedEffect(prefs?.widgetStyleMode) {
        savedMode = WidgetStyleMode.parse(prefs?.widgetStyleMode)
    }
    val changed = hasWidgetStyleChanges(savedMode, selectedMode, savedTransforms, transforms, isStaticCover)
    val currentTransform = transforms[selectedKind] ?: WidgetCoverTransform.Default

    var busy by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    val requestBack: () -> Unit = {
        when (widgetStyleBackAction(busy, adjustCoverMode, changed)) {
            WidgetStyleBackAction.WAIT -> Unit
            WidgetStyleBackAction.FINISH_ADJUSTMENT -> adjustCoverMode = false
            WidgetStyleBackAction.ASK_DISCARD -> confirmDiscard = true
            WidgetStyleBackAction.LEAVE -> onBack()
        }
    }
    BackHandler(enabled = busy || adjustCoverMode || changed, onBack = requestBack)
    var coverBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(coverFile, isStaticCover) {
        coverBitmap = if (isStaticCover) {
            withContext(Dispatchers.IO) { WidgetCoverLoader.load(context, coverFile) }
        } else {
            null
        }
    }

    // 加载真实小部件课表数据（Glance 3 形态 + 双日课表），供 1:1 预览直接填入真实课程
    var glanceData by remember { mutableStateOf<TimetableWidgetData?>(null) }
    var dualDaySnapshot by remember { mutableStateOf<WidgetSnapshot?>(null) }
    LaunchedEffect(Unit) {
        glanceData = withContext(Dispatchers.IO) { runCatching { TimetableWidgetLoader.load() }.getOrNull() }
        dualDaySnapshot = withContext(Dispatchers.IO) { runCatching { WidgetDataSource.load(context) }.getOrNull() }
    }

    var widgetEntries by remember { mutableStateOf<List<WidgetEntry>>(emptyList()) }
    var reloadToken by remember { mutableIntStateOf(0) }
    LaunchedEffect(reloadToken) {
        widgetEntries = withContext(Dispatchers.IO) { loadWidgetEntries(context) }
    }

    val previewStyle = remember(selectedMode, styleContext, hasCoverFile, coverBitmap) {
        WidgetStyleRuntime.resolvePreview(
            styleContext = styleContext,
            globalMode = selectedMode,
            supportsCover = true,
            coverFilePresent = hasCoverFile,
            coverBitmap = coverBitmap
        )
    }
    val canAdjustCover = isStaticCover && previewStyle.decision.showCover && previewStyle.cover != null
    LaunchedEffect(canAdjustCover) {
        if (!canAdjustCover) adjustCoverMode = false
    }

    val applyChanges: () -> Unit = {
        if (!busy && prefs != null) {
            val modeToSave = selectedMode
            val transformsToSave = transforms
            adjustCoverMode = false
            busy = true
            scope.launch {
                var stored = false
                try {
                    prefsManager.setWidgetStyleMode(modeToSave.key)
                    WidgetCoverTransformStore.setAll(context, transformsToSave)
                    savedMode = modeToSave
                    savedTransforms = transformsToSave
                    stored = true
                    TimetableWidgetUpdater.refreshAllWidgets(context)
                    Toast.makeText(context, "已应用小部件样式", Toast.LENGTH_SHORT).show()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    Toast.makeText(
                        context,
                        if (stored) "样式已保存，桌面刷新失败，可再次应用重试" else "保存失败，请重试",
                        Toast.LENGTH_LONG
                    ).show()
                } finally {
                    busy = false
                }
            }
        }
    }
    val restoreDefault: () -> Unit = {
        if (!busy && prefs != null) {
            useMonet = false
            useCover = false
            adjustCoverMode = false
            transforms = WidgetKind.entries.associateWith { WidgetCoverTransform.Default }
            busy = true
            scope.launch {
                var stored = false
                try {
                    prefsManager.setWidgetStyleMode(WidgetStyleMode.DEFAULT.key)
                    WidgetStyleOverrideStore.clearAll(context)
                    WidgetCoverTransformStore.clearAll(context)
                    savedMode = WidgetStyleMode.DEFAULT
                    savedTransforms = WidgetKind.entries.associateWith { WidgetCoverTransform.Default }
                    reloadToken += 1
                    stored = true
                    TimetableWidgetUpdater.refreshAllWidgets(context)
                    Toast.makeText(context, "已恢复默认样式", Toast.LENGTH_SHORT).show()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    Toast.makeText(
                        context,
                        if (stored) "已恢复默认，桌面刷新失败，可再次应用重试" else "恢复默认失败，请重试",
                        Toast.LENGTH_LONG
                    ).show()
                } finally {
                    busy = false
                }
            }
        }
    }

    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = "桌面小部件样式", onBack = requestBack) }
    ) {
        Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val viewportHeight = maxHeight.value
        val topInset = pageTopBarTopPadding()
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            // Only the preview's transform overlay consumes its own drags.
            // Outside it, the list must remain scrollable even on short screens.
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(
                top = topInset,
                bottom = 16.dp
            )
        ) {
            if (isDynamicCover) {
                item {
                    Surface(
                        shape = AppShapes.Card,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "当前封面为${if (styleContext.coverKind == CoverKind.VIDEO) "视频" else "动图"}。受 Android 系统桌面限制，小部件不支持视频与动图背景，仅支持同步莫奈配色。",
                                style = MaterialTheme.typography.bodySmall,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            }

            item { WidgetStyleSectionLabel("样式选择") }
            item {
                TonalSurfaceCard(
                    shape = AppShapes.Card,
                    containerColor = surfaceCardColor,
                    contentPadding = PaddingValues(8.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val isDefaultSelected = selectedMode == WidgetStyleMode.DEFAULT
                        // 1. 默认样式（选中后清除莫奈与封面勾选）
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AppShapes.InnerCard)
                                .clickable(enabled = !busy) {
                                    useMonet = false
                                    useCover = false
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = isDefaultSelected, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "默认样式",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "使用应用默认主题配色，不显示封面背景",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // 2. 莫奈配色（独立可多选）
                        val canEnableMonet = hasCoverFile && styleContext.coverSeed != null
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AppShapes.InnerCard)
                                .clickable(enabled = !busy && canEnableMonet) {
                                    useMonet = !useMonet
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = useMonet && canEnableMonet,
                                onCheckedChange = null,
                                enabled = canEnableMonet
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "莫奈配色",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (canEnableMonet) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Text(
                                    text = when {
                                        !hasCoverFile -> "在概览页设置封面后，可启用莫奈配色；静态图片还可作为小部件背景。"
                                        !canEnableMonet -> "当前封面没有可用的主题色，可在概览页重新设置封面。"
                                        else -> "提取当前封面的莫奈主题色，同步到小部件。"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // 3. 封面图（仅静态图片封面显示，可与莫奈配色多选）
                        if (isStaticCover) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(AppShapes.InnerCard)
                                    .clickable(enabled = !busy) {
                                        useCover = !useCover
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = useCover,
                                    onCheckedChange = null
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "封面图",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "全区域分层透出封面背景，可单独调整每个小部件的缩放与位置",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { WidgetStyleSectionLabel("1:1 实时预览") }
            item {
                TonalSurfaceCard(
                    shape = AppShapes.Card,
                    containerColor = surfaceCardColor,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 切换小部件预览形态
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WidgetKind.entries.forEach { kind ->
                                FilterChip(
                                    selected = selectedKind == kind,
                                    onClick = { selectedKind = kind },
                                    label = { Text(kind.shortLabel, maxLines = 1) }
                                )
                            }
                        }

                        Text(
                            text = "${selectedKind.label} · ${previewStyle.decision.summary()}" +
                                if (adjustCoverMode) " · 拖动或双指缩放封面" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // 1:1 真实数据复刻预览容器；空间紧张时等比缩小，
                        // 保留完整的课表画框，而不是让它进入底部操作区。
                        BoxWithConstraints(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            val safeWidth = widgetStylePreviewWidth(
                                maxWidth.value, viewportHeight, topInset.value,
                                LocalDensity.current.fontScale, selectedKind
                            )
                            val previewModifier = Modifier
                                .width(safeWidth.dp)
                                .aspectRatio(selectedKind.defaultAspectRatio)
                            Box(
                                modifier = previewModifier
                                    .bringIntoViewRequester(previewRequester)
                                    .clip(RoundedCornerShape(WidgetRootCorner))
                                    .then(
                                        if (adjustCoverMode && canAdjustCover) {
                                            Modifier.border(
                                                width = 2.dp,
                                                color = MaterialTheme.colorScheme.primary,
                                                shape = RoundedCornerShape(WidgetRootCorner)
                                            )
                                        } else Modifier
                                    )
                            ) {
                                RealWidgetReplicaPreview(
                                    kind = selectedKind,
                                    palette = previewStyle.palette,
                                    cover = if (previewStyle.decision.showCover) previewStyle.cover else null,
                                    transform = currentTransform,
                                    dark = dark,
                                    glanceData = glanceData,
                                    dualDaySnapshot = dualDaySnapshot,
                                    strings = strings,
                                    adjustingCover = adjustCoverMode && canAdjustCover,
                                    onTransformChange = { next ->
                                        transforms = transforms + (selectedKind to next)
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        // 封面图调整控制区（每个小部件独立，进入调整后直接拖动和双指缩放）
                        if (canAdjustCover) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                FilterChip(
                                    selected = adjustCoverMode,
                                    onClick = { adjustCoverMode = !adjustCoverMode },
                                    enabled = !busy,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.OpenWith,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(if (adjustCoverMode) "完成调整" else "调整当前小部件封面")
                                    }
                                )
                                TextButton(
                                    enabled = !busy && !currentTransform.isDefault,
                                    onClick = {
                                        transforms = transforms + (selectedKind to WidgetCoverTransform.Default)
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.RestartAlt,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("重置位置")
                                }
                            }
                        }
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
                            text = "可分别为每个已添加的小部件覆盖全局样式（立即生效）。",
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
                    allowCoverOptions = isStaticCover,
                    enabled = !busy,
                    onSelected = { override ->
                        if (busy) return@WidgetOverrideRow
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
            WidgetStyleActionBar(
                changed = changed,
                adjusting = adjustCoverMode,
                busy = busy,
                ready = prefs != null,
                onApply = applyChanges,
                onRestore = { confirmRestore = true },
                onFinishAdjustment = { adjustCoverMode = false }
            )
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("尚未应用修改") },
            text = { Text("返回后，未保存的全局样式和封面位置修改将丢失。已单独应用的小部件样式不会撤销。") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onBack() }) { Text("放弃修改") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("继续编辑") }
            }
        )
    }
    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("恢复全部默认样式？") },
            text = { Text("将恢复全局默认样式，清除各小部件的单独样式和封面位置，并放弃尚未应用的修改。不会移除桌面小部件。") },
            confirmButton = {
                TextButton(onClick = { confirmRestore = false; restoreDefault() }) {
                    Text("确认恢复", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun WidgetStyleActionBar(
    changed: Boolean,
    adjusting: Boolean,
    busy: Boolean,
    ready: Boolean,
    onApply: () -> Unit,
    onRestore: () -> Unit,
    onFinishAdjustment: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            BoxWithConstraints(
                Modifier.fillMaxWidth().padding(
                    start = 16.dp, end = 16.dp, top = 8.dp,
                    bottom = LocalBottomContentInset.current + 8.dp
                )
            ) {
                // maxWidth excludes the horizontal padding above.
                val stacked = stackWidgetStyleActions(maxWidth.value + 32f, LocalDensity.current.fontScale)
                val status = when {
                    busy -> "正在应用…"
                    !ready -> "正在读取已保存的样式"
                    adjusting -> if (changed) "封面调整中 · 修改尚未应用" else "封面调整中"
                    changed -> "全局样式有未应用的修改"
                    else -> "全局样式已保存"
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(status, style = MaterialTheme.typography.labelMedium,
                        color = if (changed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    val actionsEnabled = ready && !busy
                    val secondaryAction = if (adjusting) onFinishAdjustment else onRestore
                    val secondaryLabel = if (adjusting) "完成调整" else "恢复默认"
                    if (stacked) {
                        Button(onClick = onApply, enabled = actionsEnabled,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("应用并保存")
                        }
                        TextButton(onClick = secondaryAction, enabled = actionsEnabled,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(secondaryLabel)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onApply, enabled = actionsEnabled,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                Text("应用并保存")
                            }
                            OutlinedButton(onClick = secondaryAction, enabled = actionsEnabled,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                Text(secondaryLabel)
                            }
                        }
                    }
                }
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
    allowCoverOptions: Boolean,
    enabled: Boolean,
    onSelected: (WidgetStyleOverride) -> Unit
) {
    var expanded by remember(entry.id) { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) expanded = false }
    val cardColor = defaultTonalCardColor()
    val availableOverrides = remember(allowCoverOptions) {
        if (allowCoverOptions) {
            WidgetStyleOverride.entries
        } else {
            listOf(
                WidgetStyleOverride.FOLLOW_GLOBAL,
                WidgetStyleOverride.DEFAULT,
                WidgetStyleOverride.MONET
            )
        }
    }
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
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                OutlinedButton(
                    onClick = { expanded = true },
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(entry.override.label, fontSize = 12.sp)
                }
                DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
                    availableOverrides.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            trailingIcon = if (entry.override == option) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            enabled = enabled,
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

/**
 * 1:1 桌面小部件复刻预览容器：
 * - 使用与 `WidgetCoverLoader.renderCropped` 完全一致的 `WidgetCoverTransform.computeDrawRect` 绘制封面；
 * - 按选中的 [WidgetKind] 渲染对应真实小部件布局与真实课表数据；
 * - 精调态下支持直接拖动与双指缩放。
 */
@Composable
private fun RealWidgetReplicaPreview(
    kind: WidgetKind,
    palette: WidgetPalette,
    cover: Bitmap?,
    transform: WidgetCoverTransform,
    dark: Boolean,
    glanceData: TimetableWidgetData?,
    dualDaySnapshot: WidgetSnapshot?,
    strings: WidgetStrings,
    adjustingCover: Boolean,
    onTransformChange: (WidgetCoverTransform) -> Unit,
    modifier: Modifier = Modifier
) {
    val surface = palette.resolveColor(palette.Surface, dark)
    val coverScrim = palette.resolveColor(palette.CoverScrim, dark)

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(WidgetRootCorner))
            .background(surface)
            .clipToBounds()
    ) {
        val dstWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val dstHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val previewSize = DpSize(maxWidth, maxHeight)

        if (cover != null) {
            val imageBitmap = remember(cover) { cover.asImageBitmap() }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val rect = transform.computeDrawRect(
                    srcWidth = imageBitmap.width.toFloat(),
                    srcHeight = imageBitmap.height.toFloat(),
                    dstWidth = size.width,
                    dstHeight = size.height
                )
                drawImage(
                    image = imageBitmap,
                    dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                    dstSize = IntSize(
                        rect.width.roundToInt().coerceAtLeast(1),
                        rect.height.roundToInt().coerceAtLeast(1)
                    )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(coverScrim)
            )
        }

        when (kind) {
            WidgetKind.WEEK -> WeekWidgetReplica(
                data = glanceData,
                size = previewSize,
                palette = palette,
                dark = dark,
                strings = strings
            )
            WidgetKind.DAY_WIDE -> DayWideWidgetReplica(
                data = glanceData,
                size = previewSize,
                palette = palette,
                dark = dark,
                strings = strings
            )
            WidgetKind.DAY_NARROW -> DayNarrowWidgetReplica(
                data = glanceData,
                size = previewSize,
                palette = palette,
                dark = dark,
                strings = strings
            )
            WidgetKind.LESSON -> LessonWidgetReplica(
                data = glanceData,
                palette = palette,
                dark = dark,
                strings = strings
            )
            WidgetKind.DUAL_DAY -> DualDayWidgetReplica(
                snapshot = dualDaySnapshot,
                palette = palette,
                dark = dark
            )
        }

        // 封面精调手势覆盖层：仅开启精调时拦截拖动与双指缩放，不干扰正常页面滚动
        if (adjustingCover && cover != null) {
            var latestTransform by remember { mutableStateOf(transform) }
            latestTransform = transform
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(cover, dstWidthPx, dstHeightPx) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val next = latestTransform.applyGesture(
                                srcWidth = cover.width.toFloat(),
                                srcHeight = cover.height.toFloat(),
                                dstWidth = dstWidthPx,
                                dstHeight = dstHeightPx,
                                panX = pan.x,
                                panY = pan.y,
                                zoom = zoom
                            )
                            latestTransform = next
                            onTransformChange(next)
                        }
                    }
            )
        }
    }
}

@Composable
private fun WeekWidgetReplica(
    data: TimetableWidgetData?,
    size: DpSize,
    palette: WidgetPalette,
    dark: Boolean,
    strings: WidgetStrings
) {
    val padding = widgetRootPadding(size)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
    ) {
        if (data == null || !data.hasSession || !data.hasTimetable) {
            ReplicaEmptyState(strings.noSessionTitle, strings.noSessionHint, palette, dark)
            return
        }
        if (data.isHolidayEgg) {
            ReplicaHolidayEgg(isWinter = data.isWinterHoliday, palette = palette, dark = dark, compact = false)
            return
        }
        if (data.isSemesterFinished) {
            ReplicaEmptyState("假期快乐", "本学期课程已全部结束", palette, dark)
            return
        }
        if (!data.hasWeekCourses) {
            ReplicaEmptyState(strings.weekEmpty, "", palette, dark)
            return
        }

        val contentHeight = (size.height - padding * 2).coerceAtLeast(40.dp)
        val panelHeight = (contentHeight - WidgetHeaderHeight - 4.dp - WidgetFooterHeight - WidgetFooterGap)
            .coerceAtLeast(80.dp)
        val gridHeight = (panelHeight - 10.dp - WidgetWeekdayHeight - 2.dp).coerceAtLeast(20.dp)
        val rows = data.visibleWeekRows
        val days = data.visibleWeekDays
        val rowHeight = (gridHeight / rows.size.coerceAtLeast(1)).coerceAtLeast(WidgetRowLabelMinHeight)

        // 标题行
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(WidgetHeaderHeight),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                val weekChipText = when {
                    data.calendarMessage.isNotEmpty() -> data.calendarMessage
                    data.isWeekShiftedToNext -> strings.weekTitle(data.weekDisplayWeek) + " · 下周"
                    else -> strings.weekTitle(data.weekDisplayWeek)
                }
                ReplicaChip(
                    text = weekChipText,
                    container = palette.resolveColor(palette.PrimaryContainer, dark),
                    content = palette.resolveColor(palette.OnPrimaryContainer, dark),
                    sizeSp = 10
                )
            }
            Text(
                text = data.todayDate.format(PreviewDateFormat) + " " + DayNames[data.todayDay - 1],
                color = palette.resolveColor(palette.OnSurfaceVariant, dark),
                fontSize = 10.sp,
                maxLines = 1,
                textAlign = TextAlign.End
            )
        }

        Spacer(Modifier.height(4.dp))

        // 内容面板
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(panelHeight)
                .clip(RoundedCornerShape(WidgetPanelCorner))
                .background(palette.resolveColor(palette.Panel, dark))
                .padding(5.dp)
        ) {
            // 星期表头
            val anchorMonday = data.weekDisplayAnchorDate.minusDays((data.weekDisplayAnchorDate.dayOfWeek.value - 1).toLong())
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(WidgetWeekdayHeight)
            ) {
                Spacer(Modifier.width(WidgetTimeColumnWidth))
                for (day in days) {
                    val isToday = !data.isWeekShiftedToNext && day == data.todayDay
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(WidgetWeekdayHeight)
                            .padding(horizontal = 1.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(WidgetWeekdayHeight - 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    when {
                                        isToday -> palette.resolveColor(palette.PrimaryContainer, dark)
                                        !palette.isCoverActive -> palette.resolveColor(palette.Panel, dark)
                                        else -> Color.Transparent
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = DayShortNames[day - 1] + "\n" + anchorMonday.plusDays((day - 1).toLong()).format(PreviewDateFormat),
                                color = palette.resolveColor(
                                    if (isToday) palette.OnPrimaryContainer else palette.OnSurfaceVariant,
                                    dark
                                ),
                                fontSize = 9.sp,
                                lineHeight = 10.sp,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 2
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            rows.forEach { row ->
                ReplicaWeekRow(row, strings, rowHeight, days, palette, dark)
            }
        }

        Spacer(Modifier.height(WidgetFooterGap))
        ReplicaFooter(
            updatedAt = data.updatedAt.format(PreviewTimeFormat),
            progress = strings.doneProgress(data.todayDone, data.todayTotal),
            palette = palette,
            dark = dark
        )
    }
}

@Composable
private fun ReplicaWeekRow(
    row: WidgetWeekRow,
    strings: WidgetStrings,
    rowHeight: Dp,
    days: List<Int>,
    palette: WidgetPalette,
    dark: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
    ) {
        Box(
            modifier = Modifier
                .width(WidgetTimeColumnWidth)
                .height(rowHeight),
            contentAlignment = Alignment.Center
        ) {
            if (rowHeight >= WidgetRowLabelMinHeight) {
                Text(
                    text = "${row.section}",
                    color = palette.resolveColor(palette.OnSurfaceVariant, dark),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
        for (day in days) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(rowHeight)
                    .padding(1.dp)
            ) {
                val cells = row.cellsByDay[day].orEmpty().take(2)
                if (cells.isNotEmpty()) {
                    val blockHeight = if (cells.size > 1) ((rowHeight - 2.dp) / 2).coerceAtLeast(8.dp) else rowHeight
                    Column(modifier = Modifier.fillMaxWidth()) {
                        cells.forEachIndexed { idx, cell ->
                            if (idx > 0) Spacer(Modifier.height(2.dp))
                            ReplicaCourseBlock(
                                cell = cell,
                                strings = strings,
                                layout = blockTextLayout(
                                    blockHeight = blockHeight,
                                    detailed = false,
                                    stacked = cells.size > 1,
                                    reserveTagLine = cell.needsTagLine()
                                ),
                                detailed = false,
                                palette = palette,
                                dark = dark,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(blockHeight)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayWideWidgetReplica(
    data: TimetableWidgetData?,
    size: DpSize,
    palette: WidgetPalette,
    dark: Boolean,
    strings: WidgetStrings
) {
    val padding = widgetRootPadding(size)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
    ) {
        if (data == null || !data.hasSession || !data.hasTimetable) {
            ReplicaEmptyState(strings.noSessionTitle, strings.noSessionHint, palette, dark)
            return
        }
        if (data.isHolidayEgg) {
            ReplicaHolidayEgg(isWinter = data.isWinterHoliday, palette = palette, dark = dark, compact = false)
            return
        }
        if (data.isSemesterFinished) {
            ReplicaEmptyState("假期快乐", "本学期课程已全部结束", palette, dark)
            return
        }
        if (!data.hasTodayCourses) {
            ReplicaEmptyState(
                if (data.isDayShiftedToTomorrow) "明日无课" else strings.dayEmpty,
                "",
                palette,
                dark
            )
            return
        }

        val contentHeight = (size.height - padding * 2).coerceAtLeast(40.dp)
        val panelHeight = (contentHeight - WidgetHeaderHeight - 6.dp - WidgetFooterHeight - WidgetFooterGap)
            .coerceAtLeast(60.dp)
        val gridHeight = (panelHeight - 12.dp).coerceAtLeast(20.dp)
        val emptyRowCount = data.todayRows.count { !it.occupied }
        val occupiedRowCount = data.todayRows.size - emptyRowCount
        val (occupiedRowHeight, emptyRowHeight) = allocateRowHeights(gridHeight, occupiedRowCount, emptyRowCount)

        // 标题行
        val dateLabel = data.dayDisplayDate.format(PreviewDateFormat) + " " + DayNames[data.dayDisplayDay - 1]
        val title = if (data.isDayShiftedToTomorrow) "$dateLabel · 明日" else dateLabel
        val week = data.calendarMessage.ifEmpty { strings.weekTitle(data.dayDisplayWeek) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(WidgetHeaderHeight),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                color = palette.resolveColor(palette.OnSurface, dark),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            ReplicaChip(
                text = week,
                container = palette.resolveColor(palette.PrimaryContainer, dark),
                content = palette.resolveColor(palette.OnPrimaryContainer, dark),
                sizeSp = 9
            )
        }

        Spacer(Modifier.height(6.dp))

        // 内容面板
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(panelHeight)
                .clip(RoundedCornerShape(WidgetPanelCorner))
                .background(palette.resolveColor(palette.Panel, dark))
                .padding(6.dp)
        ) {
            data.todayRows.forEach { slot ->
                ReplicaDaySlotRow(
                    slot = slot,
                    strings = strings,
                    rowHeight = if (slot.occupied) occupiedRowHeight else emptyRowHeight,
                    palette = palette,
                    dark = dark
                )
            }
        }

        Spacer(Modifier.height(WidgetFooterGap))
        ReplicaFooter(
            updatedAt = data.updatedAt.format(PreviewTimeFormat),
            progress = strings.doneProgress(data.todayDone, data.todayTotal),
            palette = palette,
            dark = dark
        )
    }
}

@Composable
private fun ReplicaDaySlotRow(
    slot: WidgetDaySlot,
    strings: WidgetStrings,
    rowHeight: Dp,
    palette: WidgetPalette,
    dark: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
    ) {
        Box(
            modifier = Modifier
                .width(32.dp)
                .height(rowHeight),
            contentAlignment = Alignment.Center
        ) {
            if (rowHeight >= WidgetRowLabelMinHeight) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${slot.section}",
                        color = palette.resolveColor(palette.OnSurfaceVariant, dark),
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    if (rowHeight >= WidgetTimeRangeMinRowHeight) {
                        CombineSlots.getOrNull(slot.section - 1)?.let { timeSlot ->
                            Text(
                                text = timeSlot.start,
                                color = palette.resolveColor(palette.OnSurfaceVariant, dark),
                                fontSize = 8.sp,
                                lineHeight = 9.sp,
                                maxLines = 1
                            )
                            Text(
                                text = timeSlot.end,
                                color = palette.resolveColor(palette.OnSurfaceVariant, dark),
                                fontSize = 8.sp,
                                lineHeight = 9.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(rowHeight)
                .padding(1.dp)
        ) {
            val shown = slot.cells.take(2)
            if (shown.isNotEmpty()) {
                val blockHeight = if (shown.size > 1) ((rowHeight - 2.dp) / 2).coerceAtLeast(8.dp) else rowHeight
                Column(modifier = Modifier.fillMaxWidth()) {
                    shown.forEachIndexed { idx, cell ->
                        if (idx > 0) Spacer(Modifier.height(2.dp))
                        ReplicaCourseBlock(
                            cell = cell,
                            strings = strings,
                            layout = blockTextLayout(
                                blockHeight = blockHeight,
                                detailed = true,
                                stacked = shown.size > 1,
                                reserveTagLine = cell.needsTagLine()
                            ),
                            detailed = true,
                            palette = palette,
                            dark = dark,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(blockHeight)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DayNarrowWidgetReplica(
    data: TimetableWidgetData?,
    size: DpSize,
    palette: WidgetPalette,
    dark: Boolean,
    strings: WidgetStrings
) {
    val padding = widgetRootPadding(size)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
    ) {
        if (data == null || !data.hasSession || !data.hasTimetable) {
            ReplicaEmptyState(strings.noSessionTitle, strings.noSessionHint, palette, dark)
            return
        }
        if (data.isHolidayEgg) {
            ReplicaHolidayEgg(isWinter = data.isWinterHoliday, palette = palette, dark = dark, compact = true)
            return
        }
        if (data.isSemesterFinished) {
            ReplicaEmptyState("假期快乐", "本学期课程已全部结束", palette, dark)
            return
        }
        if (!data.hasTodayCourses) {
            ReplicaEmptyState(
                if (data.isDayShiftedToTomorrow) "明日无课" else strings.dayEmpty,
                "",
                palette,
                dark
            )
            return
        }

        val contentHeight = (size.height - padding * 2).coerceAtLeast(40.dp)
        val listHeight = (contentHeight - 16.dp - 14.dp - 12.dp).coerceAtLeast(24.dp)
        val remaining = if (data.isDayShiftedToTomorrow) {
            data.todayRows.filter { slot -> slot.cells.any { it.activeInWeek } }
        } else {
            data.todayRows.filter { slot ->
                slot.cells.any { cell ->
                    cell.activeInWeek &&
                        TimetableOverrides.effectiveTimeRangeOf(cell.course)?.second?.isAfter(data.updatedAt) == true
                }
            }
        }
        val shown = remaining.take(3)
        val rowHeight = if (shown.isEmpty()) 0.dp else (listHeight / shown.size).coerceAtMost(46.dp)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val narrowDate = data.dayDisplayDate.format(PreviewDateFormat) + " " + DayNames[data.dayDisplayDay - 1]
            Text(
                text = if (data.isDayShiftedToTomorrow) "$narrowDate · 明日" else narrowDate,
                modifier = Modifier.weight(1f),
                color = palette.resolveColor(palette.OnSurface, dark),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            ReplicaChip(
                text = data.calendarMessage.ifEmpty { strings.weekTitle(data.dayDisplayWeek) },
                container = palette.resolveColor(palette.PrimaryContainer, dark),
                content = palette.resolveColor(palette.OnPrimaryContainer, dark),
                sizeSp = 8,
                horizontalPadding = 5.dp,
                verticalPadding = 1.dp
            )
        }
        Spacer(Modifier.height(6.dp))

        if (shown.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = strings.dayFinished,
                    color = palette.resolveColor(palette.OnSurfaceVariant, dark),
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                shown.forEach { slot ->
                    val cell = slot.cells.firstOrNull { it.activeInWeek } ?: slot.cells.first()
                    val start = TimetableOverrides.effectiveTimeRangeOf(cell.course)?.first
                        ?.let { "%02d:%02d".format(it.hour, it.minute) }
                        ?: CombineSlots.getOrNull(slot.section - 1)?.start
                    val badge = widgetTagOf(cell, strings)
                    val sub = listOfNotNull(start, cell.course.location.ifBlank { "地点待定" }).joinToString(" · ")
                    val rawContainer = if (dark) cell.colors.containerNight else cell.colors.containerDay
                    val container = if (palette.isCoverActive) rawContainer.copy(alpha = 0.76f) else rawContainer
                    val ink = if (dark) cell.colors.contentNight else cell.colors.contentDay
                    val subInk = if (dark) cell.colors.subContentNight else cell.colors.subContentDay
                    val accent = if (dark) cell.colors.accentNight else cell.colors.accentDay

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight)
                            .clip(RoundedCornerShape(WidgetBlockCorner))
                            .then(
                                if (cell.isOngoing) {
                                    Modifier.border(1.dp, accent, RoundedCornerShape(WidgetBlockCorner))
                                } else Modifier
                            )
                            .background(container)
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.Center) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = cell.course.courseName,
                                    modifier = Modifier.weight(1f),
                                    color = ink,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (badge.isNotEmpty()) {
                                    ReplicaChip(
                                        text = badge,
                                        container = ink.copy(alpha = 0.14f),
                                        content = ink,
                                        sizeSp = 7,
                                        horizontalPadding = 4.dp,
                                        verticalPadding = 1.dp
                                    )
                                }
                            }
                            Text(
                                text = sub,
                                color = subInk,
                                fontSize = 8.sp,
                                lineHeight = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (cell.isOngoing) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(palette.resolveColor(palette.Primary, dark))
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = data.updatedAt.format(PreviewTimeFormat),
                modifier = Modifier.weight(1f),
                color = palette.resolveColor(palette.OnSurfaceVariant, dark),
                fontSize = 8.sp,
                maxLines = 1
            )
            ReplicaChip(
                text = strings.doneProgressShort(data.todayDone, data.todayTotal),
                container = palette.resolveColor(palette.SecondaryContainer, dark),
                content = palette.resolveColor(palette.OnSecondaryContainer, dark),
                sizeSp = 8,
                horizontalPadding = 5.dp,
                verticalPadding = 1.dp
            )
        }
    }
}

@Composable
private fun DualDayWidgetReplica(
    snapshot: WidgetSnapshot?,
    palette: WidgetPalette,
    dark: Boolean
) {
    val panelColor = palette.resolveColor(palette.Panel, dark)
    val onSurface = palette.resolveColor(palette.OnSurface, dark)
    val onSurfaceVariant = palette.resolveColor(palette.OnSurfaceVariant, dark)
    val dividerColor = palette.resolveColor(palette.TimeSurface, dark)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(8.dp)
    ) {
        if (snapshot == null) {
            ReplicaEmptyState("请打开应用登录", "登录后即可同步双日课表", palette, dark)
            return
        }
        val progress = TimetableWidgetModel.progress(snapshot.today, snapshot.time)
        val remaining = progress.remaining
        val completed = progress.completed
        val isHolidayEgg = (snapshot.message.isEmpty() || snapshot.message == "假期快乐") &&
            snapshot.semesterCoursesFinished && !snapshot.hasUpcomingExams
        val shiftToTomorrow = snapshot.message.isEmpty() &&
            !snapshot.semesterCoursesFinished &&
            remaining.isEmpty() && !snapshot.tomorrowUnknown

        if (isHolidayEgg) {
            ReplicaHolidayEgg(isWinter = snapshot.isWinterHoliday, palette = palette, dark = dark, compact = false)
            return
        }

        val leftDate = if (shiftToTomorrow) snapshot.date.plusDays(1) else snapshot.date
        val rightDate = if (shiftToTomorrow) snapshot.date.plusDays(2) else snapshot.date.plusDays(1)
        val leftItems = if (shiftToTomorrow) snapshot.tomorrow else remaining
        val rightItems = if (shiftToTomorrow) snapshot.dayAfterTomorrow else snapshot.tomorrow

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左列（今天 / 明天）
            DualDayColumnReplica(
                label = (if (shiftToTomorrow) "明天 " else "今天 ") + leftDate.format(PreviewDateFormat),
                weekday = DayNames[leftDate.dayOfWeek.value - 1],
                items = leftItems,
                emptyTitle = when {
                    snapshot.message.isNotEmpty() -> snapshot.message
                    snapshot.semesterCoursesFinished -> "假期快乐"
                    !shiftToTomorrow && completed > 0 -> "今天的课已上完"
                    else -> "没有课程"
                },
                labelColor = palette.resolveColor(palette.OnSecondaryContainer, dark),
                panelColor = panelColor,
                onSurface = onSurface,
                onSurfaceVariant = onSurfaceVariant,
                dark = dark,
                shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 6.dp, bottomEnd = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .padding(vertical = 10.dp)
                    .background(dividerColor)
            )
            // 右列（明天 / 后天）
            DualDayColumnReplica(
                label = (if (shiftToTomorrow) "后天 " else "明天 ") + rightDate.format(PreviewDateFormat),
                weekday = DayNames[rightDate.dayOfWeek.value - 1],
                items = rightItems,
                emptyTitle = when {
                    snapshot.message.isNotEmpty() -> snapshot.message
                    snapshot.semesterCoursesFinished -> "假期快乐"
                    snapshot.tomorrowUnknown -> "教学周待同步"
                    else -> "没有课程"
                },
                labelColor = onSurface,
                panelColor = panelColor,
                onSurface = onSurface,
                onSurfaceVariant = onSurfaceVariant,
                dark = dark,
                shape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val weekLabel = snapshot.week?.let { "第${it}周" }.orEmpty()
            val updated = snapshot.time.format(PreviewTimeFormat)
            val footer = listOf(weekLabel, "$updated 更新").filter { it.isNotEmpty() }.joinToString("  ·  ")
            Text(
                text = footer,
                modifier = Modifier.weight(1f),
                color = onSurfaceVariant,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (snapshot.message.isEmpty()) "今天已上 $completed/${progress.total} 节" else "今天已上 —/— 节",
                color = palette.resolveColor(palette.OnSecondaryContainer, dark),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DualDayColumnReplica(
    label: String,
    weekday: String,
    items: List<WidgetCourse>,
    emptyTitle: String,
    labelColor: Color,
    panelColor: Color,
    onSurface: Color,
    onSurfaceVariant: Color,
    dark: Boolean,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(shape)
            .background(panelColor)
            .padding(horizontal = 9.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                color = labelColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = weekday,
                color = onSurfaceVariant,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(5.dp))
        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = emptyTitle,
                    color = onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 2,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items.take(4).forEach { course ->
                    val cardColors = CourseColorPalette.cardColors(course.colorKey, dark)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(30.dp)
                        ) {
                            Text(
                                text = course.time.substringBefore('–'),
                                color = cardColors.content,
                                fontSize = 9.5.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            val end = course.time.substringAfter('–', "")
                            if (end.isNotEmpty()) {
                                Text(
                                    text = end,
                                    color = onSurfaceVariant,
                                    fontSize = 8.5.sp,
                                    lineHeight = 10.sp,
                                    maxLines = 1
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .width(3.dp)
                                .height(24.dp)
                                .clip(CircleShape)
                                .background(cardColors.accent)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = course.name,
                                color = onSurface,
                                fontSize = 11.5.sp,
                                lineHeight = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = course.location,
                                color = onSurfaceVariant,
                                fontSize = 9.5.sp,
                                lineHeight = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplicaCourseBlock(
    cell: WidgetCell,
    strings: WidgetStrings,
    layout: BlockTextLayout,
    detailed: Boolean,
    palette: WidgetPalette,
    dark: Boolean,
    modifier: Modifier = Modifier
) {
    val badge = widgetTagOf(cell, strings)
    val locationText = buildString {
        if (!cell.course.isCancelled && cell.course.customTimeText.isNotEmpty()) {
            append(cell.course.customTimeText.replace(" ", ""))
            append(" · ")
        }
        append(cell.course.location.ifEmpty { "待定" })
    }
    val rawContainer = if (dark) cell.colors.containerNight else cell.colors.containerDay
    val container = if (palette.isCoverActive) rawContainer.copy(alpha = 0.76f) else rawContainer
    val ink = if (dark) cell.colors.contentNight else cell.colors.contentDay
    val subInk = if (dark) cell.colors.subContentNight else cell.colors.subContentDay
    val accent = if (dark) cell.colors.accentNight else cell.colors.accentDay

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(WidgetBlockCorner))
            .then(
                if (cell.isOngoing) Modifier.border(1.dp, accent, RoundedCornerShape(WidgetBlockCorner))
                else Modifier
            )
            .background(container)
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (detailed) 6.dp else 4.dp,
                vertical = if (detailed) 4.dp else 2.dp
            )
        ) {
            if (layout.showBadge && badge.isNotEmpty()) {
                ReplicaChip(
                    text = badge,
                    container = ink.copy(alpha = 0.14f),
                    content = ink,
                    sizeSp = if (detailed) 8 else 7,
                    horizontalPadding = 5.dp,
                    verticalPadding = 1.dp
                )
            }
            Text(
                text = cell.course.courseName,
                color = ink,
                fontSize = if (detailed) 12.sp else 10.sp,
                lineHeight = if (detailed) 14.sp else 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = layout.nameLines,
                overflow = TextOverflow.Ellipsis
            )
            if (layout.locationLines > 0) {
                Text(
                    text = locationText,
                    color = subInk,
                    fontSize = if (detailed) 10.sp else 8.sp,
                    lineHeight = if (detailed) 12.sp else 9.5.sp,
                    maxLines = layout.locationLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (layout.showTeacher) {
                Text(
                    text = cell.course.teacher.ifEmpty { "—" },
                    color = subInk,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (cell.isOngoing) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(palette.resolveColor(palette.Primary, dark))
            )
        }
    }
}

@Composable
private fun ReplicaChip(
    text: String,
    container: Color,
    content: Color,
    sizeSp: Int,
    horizontalPadding: Dp = 6.dp,
    verticalPadding: Dp = 2.dp
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = horizontalPadding, vertical = verticalPadding)
    ) {
        Text(
            text = text,
            color = content,
            fontSize = sizeSp.sp,
            lineHeight = (sizeSp + 2).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ReplicaFooter(
    updatedAt: String,
    progress: String,
    palette: WidgetPalette,
    dark: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(WidgetFooterHeight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = updatedAt,
            modifier = Modifier.weight(1f),
            color = palette.resolveColor(palette.OnSurfaceVariant, dark),
            fontSize = 9.sp,
            maxLines = 1
        )
        ReplicaChip(
            text = progress,
            container = palette.resolveColor(palette.SecondaryContainer, dark),
            content = palette.resolveColor(palette.OnSecondaryContainer, dark),
            sizeSp = 9,
            horizontalPadding = 7.dp,
            verticalPadding = 1.dp
        )
    }
}

@Composable
private fun ReplicaEmptyState(
    title: String,
    hint: String,
    palette: WidgetPalette,
    dark: Boolean
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                color = palette.resolveColor(palette.OnSurface, dark),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                textAlign = TextAlign.Center
            )
            if (hint.isNotEmpty()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = hint,
                    color = palette.resolveColor(palette.OnSurfaceVariant, dark),
                    fontSize = 10.sp,
                    maxLines = 2,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun LessonWidgetReplica(
    data: TimetableWidgetData?,
    palette: WidgetPalette,
    dark: Boolean,
    strings: WidgetStrings
) {
    val panelColor = palette.resolveColor(palette.Panel, dark)
    val onSurface = palette.resolveColor(palette.OnSurface, dark)
    val onSurfaceVariant = palette.resolveColor(palette.OnSurfaceVariant, dark)
    val primaryContainer = palette.resolveColor(palette.PrimaryContainer, dark)
    val onPrimaryContainer = palette.resolveColor(palette.OnPrimaryContainer, dark)
    val secondaryContainer = palette.resolveColor(palette.SecondaryContainer, dark)
    val onSecondaryContainer = palette.resolveColor(palette.OnSecondaryContainer, dark)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        if (data == null || !data.hasSession || !data.hasTimetable) {
            ReplicaEmptyState(strings.noSessionTitle, strings.noSessionHint, palette, dark)
            return
        }
        val timeline = data.lessonTimeline
        if (timeline.isEmpty()) {
            ReplicaEmptyState(strings.dayEmpty, "", palette, dark)
            return
        }
        val idx = data.lessonInitialIndex.coerceIn(0, timeline.lastIndex)
        val entry = timeline[idx]

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                when (entry) {
                    is LessonTimelineEntry.Lesson -> {
                        val cell = entry.cell
                        val colors = data.lessonColors[entry.stableKey]
                        val bg = colors?.let {
                            val base = if (dark) it.containerNight else it.containerDay
                            if (palette.isCoverActive) base.copy(alpha = 0.76f) else base
                        } ?: panelColor
                        val fg = colors?.let { if (dark) it.contentNight else it.contentDay } ?: onSurface
                        val sub = colors?.let { if (dark) it.subContentNight else it.subContentDay } ?: onSurfaceVariant
                        val state = LessonTimelineBuilder.temporalStateOf(
                            entry, data.todayDate, data.updatedAt, data.currentWeek, data.todayDay
                        )
                        val stateLabel = when {
                            state == LessonTemporalState.ONGOING -> if (cell.isExam) "考试中" else "正在上课"
                            state == LessonTemporalState.UPCOMING && entry.date == data.todayDate -> if (cell.isExam) "今日考试" else "即将开始"
                            state == LessonTemporalState.UPCOMING -> if (cell.isExam) "后续考试" else "下节课"
                            else -> if (cell.isExam) "已考完" else "已结束"
                        }
                        val dayStr = DayNames.getOrElse((cell.day - 1).coerceIn(0, DayNames.lastIndex)) { "周一" }
                        val dateStr = entry.date?.format(PreviewDateFormat)
                        val metaDate = listOfNotNull("第${entry.week}周", dayStr, dateStr).joinToString(" · ")
                        val timeStr = "${entry.startTime.format(PreviewTimeFormat)}-${entry.endTime.format(PreviewTimeFormat)}"
                        val locTeacher = listOf(cell.location, cell.teacher).filter { it.isNotBlank() }.joinToString(" · ")

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(WidgetPanelCorner))
                                .background(bg)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (state == LessonTemporalState.ONGOING) primaryContainer else fg.copy(alpha = 0.14f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = stateLabel,
                                        color = if (state == LessonTemporalState.ONGOING) onPrimaryContainer else fg,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = metaDate,
                                    color = sub,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = cell.courseName,
                                color = fg,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = timeStr,
                                    color = fg,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                if (locTeacher.isNotBlank()) {
                                    Text(
                                        text = locTeacher,
                                        color = sub,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    is LessonTimelineEntry.Holiday -> {
                        val mascotRes = if (entry.isWinterHoliday) R.drawable.holiday_winter else R.drawable.holiday_summer
                        val title = if (entry.isWinterHoliday) "寒假快乐" else "暑假快乐"
                        val subtitle = if (entry.isWinterHoliday) "期末快乐课 · 享受寒假" else "期末快乐课 · 享受暑假"
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(WidgetPanelCorner))
                                .background(panelColor)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                painter = painterResource(mascotRes),
                                contentDescription = title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            Column {
                                Text(
                                    text = title,
                                    color = onSurface,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = subtitle,
                                    color = onSurfaceVariant,
                                    fontSize = 11.sp,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .width(34.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (idx > 0) secondaryContainer else panelColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "▲",
                        color = if (idx > 0) onSecondaryContainer else onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (idx < timeline.lastIndex) secondaryContainer else panelColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "▼",
                        color = if (idx < timeline.lastIndex) onSecondaryContainer else onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ReplicaHolidayEgg(
    isWinter: Boolean,
    palette: WidgetPalette,
    dark: Boolean,
    compact: Boolean
) {
    val imgRes = if (isWinter) R.drawable.holiday_winter else R.drawable.holiday_summer
    val tip = if (isWinter) "去享受寒假吧" else "去享受暑假吧"
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(WidgetPanelCorner))
            .background(palette.resolveColor(palette.Panel, dark))
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(imgRes),
                contentDescription = tip,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(if (compact) 72.dp else 108.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "假期快乐",
                color = palette.resolveColor(palette.OnSurface, dark),
                fontSize = if (compact) 14.sp else 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = tip,
                color = palette.resolveColor(palette.OnSurfaceVariant, dark),
                fontSize = if (compact) 11.sp else 12.sp,
                maxLines = 1
            )
        }
    }
}

private fun WidgetPalette.resolveColor(provider: ColorProvider, dark: Boolean): Color =
    if (dark) nightColor(provider) else dayColor(provider)

private fun WidgetStyleDecision.summary(): String = when {
    useMonetPalette && showCover -> "莫奈配色 + 封面图"
    useMonetPalette -> "仅莫奈配色"
    showCover -> "仅封面图"
    else -> "默认样式"
}

private suspend fun loadWidgetEntries(context: Context): List<WidgetEntry> {
    val result = mutableListOf<WidgetEntry>()
    val manager = AppWidgetManager.getInstance(context)
    val glanceManager = GlanceAppWidgetManager(context)

    suspend fun collectGlance(clazz: Class<out GlanceAppWidget>, title: String, kind: WidgetKind) {
        val ids = runCatching { glanceManager.getGlanceIds(clazz) }.getOrDefault(emptyList())
        ids.forEachIndexed { idx, glanceId ->
            val appWidgetId = runCatching { glanceManager.getAppWidgetId(glanceId) }.getOrDefault(-1)
            if (appWidgetId >= 0) {
                val override = WidgetStyleOverrideStore.get(context, appWidgetId)
                    ?: WidgetStyleOverride.FOLLOW_GLOBAL
                result += WidgetEntry(
                    id = appWidgetId,
                    title = if (ids.size > 1) "$title #${idx + 1}" else title,
                    subtitle = "支持莫奈配色与封面图",
                    kind = kind,
                    override = override
                )
            }
        }
    }

    collectGlance(TimetableWeekWidget::class.java, "周视图（4×4）", WidgetKind.WEEK)
    collectGlance(TimetableDayWideWidget::class.java, "日视图（4×4）", WidgetKind.DAY_WIDE)
    collectGlance(TimetableDayNarrowWidget::class.java, "日视图（2×3）", WidgetKind.DAY_NARROW)
    collectGlance(TimetableLessonWidget::class.java, "课视图（2×2 / 4×2）", WidgetKind.LESSON)

    val legacyIds = runCatching {
        manager.getAppWidgetIds(ComponentName(context, TimetableWidgetProvider::class.java))
    }.getOrDefault(IntArray(0))
    legacyIds.forEachIndexed { idx, id ->
        val override = WidgetStyleOverrideStore.get(context, id) ?: WidgetStyleOverride.FOLLOW_GLOBAL
        result += WidgetEntry(
            id = id,
            title = if (legacyIds.size > 1) "双日课表 #${idx + 1}" else "双日课表",
            subtitle = "支持莫奈配色与封面图",
            kind = WidgetKind.DUAL_DAY,
            override = override
        )
    }
    return result
}
