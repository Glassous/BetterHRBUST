package com.glassous.betterhrbust.feature.dashboard

import com.glassous.betterhrbust.core.datastore.Landscape
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.ui.components.dockGlass
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.widget.TimetableWidgetUpdater
import com.glassous.glescompose.glass.LiquidGlassActionMenuDefaults
import com.glassous.glescompose.glass.LiquidGlassActionMenuItem
import com.glassous.glescompose.glass.LiquidGlassActionMenuOverlay
import com.glassous.glescompose.glass.LiquidGlassSwitch
import com.glassous.glescompose.glass.rememberLiquidGlassActionMenuState
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.glescompose.sheet.FloatingBottomSheetDefaults
import com.glassous.glescompose.sheet.PeekableFloatingBottomSheet
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class CoverControls {
    var previewMonet by mutableStateOf(false)
    var pending by mutableStateOf<CoverMedia?>(null)
    var draftGeneration = 0L
    var photo by mutableStateOf<CoverMedia?>(null)
    var previewPlayback by mutableStateOf(CoverPlayback.LOOP)
    var frame by mutableStateOf(IntSize.Zero)
    var anchor by mutableStateOf(Offset.Zero)
    var root by mutableStateOf(Offset.Zero)
    var progress by mutableStateOf<State<Float>?>(null)
}

@Composable
internal fun LoadCoverPhoto(prefs: AppPreferences?, store: DashboardCoverStore, controls: CoverControls) {
    val name = prefs?.coverFile
    val kind = CoverKind.parse(prefs?.coverKind)
    val playback = CoverPlayback.parse(prefs?.coverPlayback)
    val cropSpec = CoverCropSpec.parse(prefs?.coverCrop)
    LaunchedEffect(name, kind, playback, cropSpec) {
        if (name == null) {
            controls.photo = null
            return@LaunchedEffect
        }
        controls.photo = try {
            store.readCover(name, kind, playback, cropSpec)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 解码失败或文件损坏：清理坏文件并回退默认风景封面。
            store.remove(name)
            null
        }
    }
}

@Composable
internal fun DashboardCoverActions(
    controls: CoverControls, backdrop: Backdrop, store: DashboardCoverStore,
    editor: CoverEditor?, prefs: AppPreferences?, manager: UserPreferencesManager, selected: Boolean,
    syncing: Boolean, onSync: () -> Unit,
    customizing: Boolean,
    isTablet: Boolean,
    showThemes: Boolean,
    onShowThemesChange: (Boolean) -> Unit,
    onEnterCustomize: () -> Unit,
    onResetCustomize: () -> Unit,
    onCancelCustomize: () -> Unit,
    onConfirmCustomize: () -> Unit,
    previewExtraHeightDp: Float,
    effectiveExtraHeightDp: Dp,
    minExtraHeightDp: Float,
    maxExtraHeightDp: Float,
    onCoverResizeStart: () -> Unit,
    onCoverResizeDeltaPx: (Float) -> Unit,
    onCoverResizeEnd: () -> Unit,
    onMaxPreviewExtraDpChange: (Float) -> Unit,
    onCoverCancel: () -> Unit,
    onCoverSavedExtraHeight: suspend () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestSelected by rememberUpdatedState(selected)
    var busy by remember { mutableStateOf(false) }
    fun perform(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: CoverImportException) {
                Toast.makeText(context, e.message ?: "封面处理失败，请重试", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(context, "封面处理失败，请重试", Toast.LENGTH_SHORT).show()
            } finally {
                busy = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null && latestSelected) perform {
            val previous = controls.pending
            val generation = controls.draftGeneration
            if (previous == null) controls.previewMonet = prefs?.monetEnabled == true
            replaceCoverDraft(
                previous = previous,
                load = { store.open(uri) },
                discard = store::discardPending,
                canPublish = {
                    latestSelected && controls.draftGeneration == generation && controls.pending === previous
                },
                publish = { media ->
                    controls.pending = media
                    controls.previewPlayback = media.playback
                }
            )
        }
    }
    val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageAndVideo)) }
    val confirmCover: () -> Unit = {
        val currentEditor = editor
        if (currentEditor != null) {
            perform {
                val saved = store.saveMedia(
                    media = currentEditor.media,
                    crop = currentEditor.crop,
                    frame = currentEditor.frame,
                    monet = controls.previewMonet,
                    playback = controls.previewPlayback
                )
                controls.photo = saved
                onCoverSavedExtraHeight()
                controls.pending = null
                TimetableWidgetUpdater.refreshAsync()
            }
        }
    }
    editor?.let {
        BackHandler { if (!busy) confirmCover() }
    }
    val progress = controls.progress
    val alpha = progress?.value?.fade(0f, .20f) ?: 0f
    val file = prefs?.coverFile
    val hasCover = file != null
    // 右上角「刷新 + 更多」呼出菜单由 GlesCompose 提供，展开 / 按压形变与外部点击收起均由库统一管理
    val menuState = rememberLiquidGlassActionMenuState()
    LaunchedEffect(selected, customizing, editor != null) {
        // 切换一级 Tab、进入自定义主页或封面编辑时收起菜单
        menuState.dismiss()
    }
    val density = LocalDensity.current
    val topInset = LocalTopContentInset.current
    val offset = controls.anchor - controls.root

    fun pickOrEditCover() {
        if (busy) return
        if (!hasCover) {
            pick()
            return
        }
        controls.previewMonet = prefs.monetEnabled
        val existing = controls.photo
        if (existing != null) {
            controls.previewPlayback = existing.playback
            controls.pending = existing
        } else {
            perform {
                val media = store.readCover(
                    file,
                    CoverKind.parse(prefs.coverKind),
                    CoverPlayback.parse(prefs.coverPlayback),
                    CoverCropSpec.parse(prefs.coverCrop)
                )
                controls.previewPlayback = media.playback
                controls.pending = media
            }
        }
    }

    val menuItems = buildList {
        add(LiquidGlassActionMenuItem.Action(label = "风景主题", onClick = { onShowThemesChange(true) }))
        add(
            LiquidGlassActionMenuItem.Action(
                label = if (hasCover) "调整封面" else "设置封面",
                onClick = { pickOrEditCover() }
            )
        )
        if (hasCover && prefs.landscape == Landscape.CUSTOM) {
            add(
                LiquidGlassActionMenuItem.Toggle(
                    label = "莫奈取色",
                    checked = prefs.monetEnabled,
                    onCheckedChange = { enabled ->
                        perform {
                            manager.setMonetEnabled(enabled)
                            TimetableWidgetUpdater.refreshAsync()
                        }
                    }
                )
            )
        }
        add(LiquidGlassActionMenuItem.Action(label = "自定义主页", onClick = { onEnterCustomize() }))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // 正常态右上角胶囊（刷新 + 更多菜单）：锚点跟随顶部概览区，随页面滚动一起移动
        if (!customizing && editor == null && alpha > 0f) {
            val anchorYDp = with(density) { offset.y.toDp() }
            val topPadding = anchorYDp.coerceAtLeast(0.dp)
            val translateY = anchorYDp.coerceAtMost(0.dp)
            val endPadding = (
                maxWidth - with(density) { offset.x.toDp() } -
                    LiquidGlassActionMenuDefaults.CapsuleWidth
                ).coerceAtLeast(0.dp)
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        this.alpha = alpha
                        translationY = with(density) { translateY.toPx() }
                    }
            ) {
                LiquidGlassActionMenuOverlay(
                    items = menuItems,
                    backdrop = backdrop,
                    state = menuState,
                    topPadding = topPadding,
                    endPadding = endPadding,
                    modifier = Modifier.fillMaxSize()
                ) { state ->
                    IconButton(
                        onClick = onSync,
                        enabled = !syncing && !state.expanded,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (syncing) {
                            LoadingIndicator(
                                Modifier
                                    .size(22.dp)
                                    .semantics { contentDescription = "正在同步教务数据" }
                            )
                        } else {
                            Icon(Icons.Default.Refresh, "同步教务数据")
                        }
                    }
                    IconButton(
                        onClick = { state.expand() },
                        interactionSource = state.triggerInteractionSource,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.MoreVert, "更多选项")
                    }
                }
            }
        }

        // 自定义态右上角悬浮操作区：一行一个按钮，居右纵向排布（从上到下：对号、重置预设、取消）
        AnimatedVisibility(
            visible = customizing && editor == null,
            enter = fadeIn(tween(220)) + scaleIn(
                initialScale = 0.82f,
                transformOrigin = TransformOrigin(1f, 0f),
                animationSpec = GlesMotion.springSnappy
            ),
            exit = fadeOut(tween(150)) + scaleOut(
                targetScale = 0.85f,
                transformOrigin = TransformOrigin(1f, 0f),
                animationSpec = tween(150)
            ),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = topInset + 16.dp, end = 24.dp)
        ) {
            val colors = MaterialTheme.colorScheme
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.End
            ) {
                // 1. 对号按钮：正圆形，主色半透明液态玻璃折射材质
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .dockGlass(backdrop, { CircleShape }, colors.primary.copy(alpha = 0.58f))
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onConfirmCustomize)
                        .semantics { contentDescription = "保存主页自定义" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "保存",
                        tint = colors.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // 风景主题按钮：与其余自定义按钮一致的液态玻璃胶囊
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .dockGlass(backdrop, { CircleShape })
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = { onShowThemesChange(!showThemes) })
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "风景主题",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                }

                // 2. 重置预设按钮：液态玻璃文字胶囊
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .dockGlass(backdrop, { CircleShape })
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onResetCustomize)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "重置预设",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                }

                // 3. 取消按钮：液态玻璃文字胶囊
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .dockGlass(backdrop, { CircleShape })
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onCancelCustomize)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "取消",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                }
            }
        }

        if (editor != null) {
            CoverEditorOverlay(
                editor = editor,
                backdrop = backdrop,
                busy = busy,
                monet = controls.previewMonet,
                onMonetChange = { controls.previewMonet = it },
                playback = controls.previewPlayback,
                onPlaybackChange = { controls.previewPlayback = it },
                extraHeightDp = previewExtraHeightDp,
                effectiveExtraHeightDp = effectiveExtraHeightDp,
                minExtraHeightDp = minExtraHeightDp,
                maxExtraHeightDp = maxExtraHeightDp,
                onResizeStart = onCoverResizeStart,
                onResizeDeltaPx = onCoverResizeDeltaPx,
                onResizeEnd = onCoverResizeEnd,
                onMaxPreviewExtraDpChange = onMaxPreviewExtraDpChange,
                canRestoreDefault = file != null,
                onRestoreDefault = {
                    if (file != null) {
                        perform {
                            store.discardPending(controls.pending)
                            store.remove(file)
                            controls.photo = null
                            controls.pending = null
                            TimetableWidgetUpdater.refreshAsync()
                        }
                    }
                },
                onCancel = onCoverCancel,
                onReselect = pick,
                onConfirm = confirmCover
            )
        }

        if (prefs != null) {
            LandscapeThemeSheet(
                visible = showThemes && editor == null,
                backdrop = backdrop,
                isTablet = isTablet,
                prefs = prefs,
                coverPhoto = controls.photo,
                busy = busy,
                onSelectStyle = { style ->
                    if (style == Landscape.CUSTOM && !hasCover) {
                        onShowThemesChange(false)
                        pick()
                    } else {
                        perform {
                            manager.setLandscape(style)
                            TimetableWidgetUpdater.refreshAsync()
                        }
                    }
                },
                onEditCustomCover = {
                    onShowThemesChange(false)
                    pickOrEditCover()
                },
                onToggleMonet = { enabled ->
                    perform {
                        if (prefs.landscape == Landscape.CUSTOM) {
                            manager.setMonetEnabled(enabled)
                        } else if (prefs.landscape.seed != null) {
                            manager.setLandscapeMonet(enabled)
                        }
                        TimetableWidgetUpdater.refreshAsync()
                    }
                },
                onClose = { onShowThemesChange(false) }
            )
        }
    }
}

private val PresetLandscapes = listOf(
    Landscape.AUTO,
    Landscape.COAST,
    Landscape.MOUNTAIN,
    Landscape.FOREST,
    Landscape.CITY,
    Landscape.STARS,
    Landscape.AURORA,
    Landscape.MEADOW
)

/**
 * 风景主题底部可上拉液态玻璃 BottomSheet（与自定义主页组件库同款 PeekableFloatingBottomSheet）：
 * - 置底停靠，可上拉或点击标题栏展开为悬浮液态玻璃卡片，折叠时可实时预览上方风景效果；
 * - 顶部配备大尺寸莫奈取色开关卡片；
 * - 主题列表中「自定义封面」排在第一位，下方紧接全部预设主题。
 */
@Composable
private fun LandscapeThemeSheet(
    visible: Boolean,
    backdrop: Backdrop,
    isTablet: Boolean,
    prefs: AppPreferences,
    coverPhoto: CoverMedia?,
    busy: Boolean,
    onSelectStyle: (Landscape) -> Unit,
    onEditCustomCover: () -> Unit,
    onToggleMonet: (Boolean) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(enabled = visible) { onClose() }

    val scrollState = rememberScrollState()
    val colors = MaterialTheme.colorScheme
    val selectedStyle = prefs.landscape
    val hasCover = prefs.coverFile != null
    val monetAvailable = (selectedStyle == Landscape.CUSTOM && hasCover) || selectedStyle.seed != null
    val monetChecked = when {
        selectedStyle == Landscape.CUSTOM && hasCover -> prefs.monetEnabled
        selectedStyle.seed != null -> prefs.landscapeMonet
        else -> false
    }

    PeekableFloatingBottomSheet(
        visible = visible,
        peekContentHeight = LibrarySheetPeekContentHeight,
        modifier = Modifier.zIndex(22f),
        backdrop = backdrop,
        expandedHeightFraction = 0.68f,
        sheetMaxWidth = if (isTablet) 760.dp else FloatingBottomSheetDefaults.SheetMaxWidth,
        isContentAtTop = { scrollState.value == 0 },
        header = { isExpanded, toggle ->
            LaunchedEffect(visible) {
                if (visible && !isExpanded) toggle()
            }
            val chevronRotation by animateFloatAsState(
                targetValue = if (isExpanded) 180f else 0f,
                animationSpec = GlesMotion.springSnappy,
                label = "landscapeThemeChevronRot"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = toggle)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "风景主题",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.primaryContainer)
                        .padding(horizontal = 9.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = selectedStyle.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimaryContainer
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (isExpanded) "点击切换" else "上拉或点击展开",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = if (isExpanded) "收起风景主题" else "展开风景主题",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
                Spacer(Modifier.width(10.dp))
                Surface(
                    onClick = onClose,
                    shape = CircleShape,
                    color = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer
                ) {
                    Text(
                        text = "完成",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }
    ) { expandFraction ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState, enabled = expandFraction > 0.2f)
                .padding(horizontal = 18.dp)
                .padding(top = 6.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. 大号莫奈取色开关卡片
            val monetShape = AppShapes.Card
            Surface(
                onClick = { if (monetAvailable && !busy) onToggleMonet(!monetChecked) },
                enabled = monetAvailable && !busy,
                shape = monetShape,
                color = when {
                    !monetAvailable -> colors.surfaceContainerHigh.copy(alpha = 0.56f)
                    monetChecked -> colors.primaryContainer.copy(alpha = 0.76f)
                    else -> colors.surfaceContainerHigh.copy(alpha = 0.88f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 78.dp)
                    .border(
                        width = if (monetChecked && monetAvailable) 1.5.dp else 1.dp,
                        color = if (monetChecked && monetAvailable) {
                            colors.primary.copy(alpha = 0.55f)
                        } else {
                            colors.outlineVariant.copy(alpha = 0.4f)
                        },
                        shape = monetShape
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(
                                if (monetChecked && monetAvailable) colors.primary
                                else colors.surfaceContainerHighest
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Palette,
                            contentDescription = null,
                            tint = if (monetChecked && monetAvailable) colors.onPrimary else colors.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "莫奈取色",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (monetAvailable) colors.onSurface else colors.onSurfaceVariant
                        )
                        Text(
                            text = when {
                                selectedStyle == Landscape.CUSTOM && hasCover -> "取封面主色生成配色"
                                selectedStyle.seed != null -> "取「${selectedStyle.label}」主色生成配色"
                                selectedStyle == Landscape.AUTO -> "选定预设或封面后可用"
                                else -> "设置封面后可用"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(width = 72.dp, height = 44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LiquidGlassSwitch(
                            checked = monetChecked,
                            onCheckedChange = onToggleMonet,
                            enabled = monetAvailable && !busy,
                            modifier = Modifier.graphicsLayer {
                                scaleX = 1.24f
                                scaleY = 1.24f
                            }
                        )
                    }
                }
            }

            // 2. 自定义封面（排在主题列表第一位）
            val customActive = selectedStyle == Landscape.CUSTOM
            val customShape = AppShapes.InnerCard
            Surface(
                onClick = { onSelectStyle(Landscape.CUSTOM) },
                enabled = !busy,
                shape = customShape,
                color = if (customActive) colors.primaryContainer.copy(alpha = 0.72f) else colors.surfaceContainerHigh.copy(alpha = 0.84f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (customActive) 2.dp else 1.dp,
                        color = if (customActive) colors.primary else colors.outlineVariant.copy(alpha = 0.35f),
                        shape = customShape
                    )
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .background(colors.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        val photo = coverPhoto
                        if (hasCover && photo != null) {
                            Image(
                                bitmap = photo.firstFrame.asImageBitmap(),
                                contentDescription = "自定义封面预览",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AddPhotoAlternate,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(30.dp)
                                )
                                Text(
                                    text = "选择图片、动图或视频",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                        if (customActive) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(colors.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "已选中",
                                    tint = colors.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = Landscape.CUSTOM.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (customActive) colors.onPrimaryContainer else colors.onSurface
                            )
                            Text(
                                text = if (hasCover) "图片、动图或视频" else "点击选择图片、动图或视频",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Surface(
                            onClick = onEditCustomCover,
                            enabled = !busy,
                            shape = CircleShape,
                            color = if (customActive) colors.primary else colors.secondaryContainer,
                            contentColor = if (customActive) colors.onPrimary else colors.onSecondaryContainer
                        ) {
                            Text(
                                text = if (hasCover) "调整封面" else "设置封面",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // 3. 预设风景主题网格
            Text(
                text = "预设风景",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
            val columns = if (isTablet) 3 else 2
            PresetLandscapes.chunked(columns).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { style ->
                        val active = style == selectedStyle
                        val itemShape = AppShapes.InnerCard
                        Surface(
                            onClick = { onSelectStyle(style) },
                            enabled = !busy,
                            shape = itemShape,
                            color = if (active) colors.primaryContainer.copy(alpha = 0.72f) else colors.surfaceContainerHigh.copy(alpha = 0.82f),
                            modifier = Modifier
                                .weight(1f)
                                .border(
                                    width = if (active) 2.dp else 1.dp,
                                    color = if (active) colors.primary else colors.outlineVariant.copy(alpha = 0.35f),
                                    shape = itemShape
                                )
                        ) {
                            Column {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(84.dp)
                                ) {
                                    when (style) {
                                        Landscape.AUTO -> AutomaticThumbnail(Modifier.fillMaxSize())
                                        else -> LandscapeArt(style, .12f, Modifier.fillMaxSize())
                                    }
                                    if (active) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(8.dp)
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(colors.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "已选中",
                                                tint = colors.onPrimary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = style.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (active) colors.onPrimaryContainer else colors.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }

            if (selectedStyle.seed != null) {
                Text(
                    text = "节日和寒暑假期间暂时显示专属风景。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}


