package com.glassous.betterhrbust.feature.dashboard

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.ui.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.components.LiquidGlassSwitch
import com.glassous.betterhrbust.core.ui.components.dockGlass
import com.glassous.betterhrbust.core.ui.theme.AppMotion
import com.glassous.betterhrbust.widget.TimetableWidgetUpdater
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal class CoverControls {
    var previewMonet by mutableStateOf(false)
    var pending by mutableStateOf<CoverMedia?>(null)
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
        if (uri != null) perform {
            if (controls.pending == null) controls.previewMonet = prefs?.monetEnabled == true
            store.discardPending(controls.pending)
            val media = store.open(uri)
            controls.pending = media
            controls.previewPlayback = media.playback
        }
    }
    val frame = controls.frame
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
    var expanded by remember(selected) { mutableStateOf(false) }
    LaunchedEffect(customizing, editor != null) {
        if (customizing || editor != null) expanded = false
    }
    val file = prefs?.coverFile
    val pressedSource = remember { MutableInteractionSource() }
    val pressed by pressedSource.collectIsPressedAsState()
    val motion = remember { Animatable(0f) }
    LaunchedEffect(expanded, pressed) {
        val target = when {
            expanded -> 1f
            pressed -> -.032f
            else -> 0f
        }
        motion.animateTo(target, spring(dampingRatio = .78f, stiffness = if (expanded) 280f else 480f,
            visibilityThreshold = .002f))
    }
    BackHandler(expanded) { expanded = false }
    val p = motion.value
    val density = LocalDensity.current
    val topInset = LocalTopContentInset.current
    val offset = controls.anchor - controls.root
    // Keep all rows mounted while the card shrinks after restoring the default.
    var closingWithCover by remember { mutableStateOf(false) }
    if (expanded) SideEffect { closingWithCover = file != null }
    val showCoverRows = if (expanded) file != null else closingWithCover
    val row = maxOf(52.dp, with(density) { 26.sp.toDp() + 16.dp })
    val labelStyle = MaterialTheme.typography.bodyLarge
    val measurer = rememberTextMeasurer()
    val width = remember(showCoverRows, measurer, labelStyle, frame.width, density) {
        with(density) {
            fun label(text: String) = measurer.measure(text, labelStyle, softWrap = false).size.width.toDp()
            val content = if (showCoverRows) {
                maxOf(label("调整封面"), label("自定义主页"), label("莫奈取色") + SwitchGap + CoverSwitchWidth)
            } else maxOf(label("设置封面"), label("自定义主页"))
            (content + MenuInset * 2 + 1.dp).coerceAtMost((frame.width.toDp() - 48.dp).coerceAtLeast(96.dp))
        }
    }
    val height = if (!showCoverRows) row * 2 + 12.dp else row * 3 + 12.dp
    val shape = RoundedCornerShape((24 + 4 * p).dp)
    val buttonsAlpha = p.fade(0f, .32f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxMenuHeight = (maxHeight - with(density) { offset.y.toDp() } - 12.dp).coerceAtLeast(48.dp)
        val targetHeight = minOf(height, maxMenuHeight)
        if (!customizing && editor == null && (expanded || p > .02f)) {
            Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.pressed && !it.previousPressed }) expanded = false
                        event.changes.forEach { it.consume() }
                    }
                }
            })
        }
        // 正常态右上角胶囊（刷新 + 更多菜单）
        if (!customizing && editor == null && alpha > 0f) {
            Box(Modifier
                .absoluteOffset { IntOffset((offset.x + (96.dp - width).toPx() * p).roundToInt(), offset.y.roundToInt()) }
                .size(96.dp + (width - 96.dp) * p, 48.dp + (targetHeight - 48.dp) * p)
                .graphicsLayer { this.alpha = alpha }
                .dockGlass(backdrop, { shape }).clip(shape),
                contentAlignment = Alignment.TopEnd
            ) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    if (buttonsAlpha > 0f) {
                        Row(Modifier.requiredSize(96.dp, 48.dp).graphicsLayer { this.alpha = buttonsAlpha }) {
                            IconButton(onClick = onSync, enabled = !syncing && !expanded, modifier = Modifier.size(48.dp)) {
                                if (syncing) LoadingIndicator(Modifier.size(22.dp).semantics { contentDescription = "正在同步教务数据" })
                                else Icon(Icons.Default.Refresh, "同步教务数据")
                            }
                            IconButton(onClick = { expanded = true }, interactionSource = pressedSource,
                                modifier = Modifier.size(48.dp)) { Icon(Icons.Default.MoreVert, "更多选项") }
                        }
                    }
                    if (p > .18f) {
                        Column(Modifier.wrapContentSize(Alignment.TopEnd, unbounded = true)
                            .requiredSize(width, targetHeight).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                            CoverRow(if (!showCoverRows) "设置封面" else "调整封面", row, p, .18f, {
                                expanded = false
                                if (busy) return@CoverRow
                                if (!showCoverRows) {
                                    pick()
                                } else {
                                    val existing = controls.photo
                                    if (existing != null) {
                                        controls.previewMonet = prefs?.monetEnabled == true
                                        controls.previewPlayback = existing.playback
                                        controls.pending = existing
                                    } else if (file != null) {
                                        perform {
                                            controls.previewMonet = prefs?.monetEnabled == true
                                            val media = store.readCover(
                                                file,
                                                CoverKind.parse(prefs?.coverKind),
                                                CoverPlayback.parse(prefs?.coverPlayback),
                                                CoverCropSpec.parse(prefs?.coverCrop)
                                            )
                                            controls.previewPlayback = media.playback
                                            controls.pending = media
                                        }
                                    } else {
                                        pick()
                                    }
                                }
                            })
                            if (showCoverRows) {
                                val checked = prefs?.monetEnabled == true
                                val toggle: (Boolean) -> Unit = { enabled ->
                                    perform {
                                        manager.setMonetEnabled(enabled)
                                        TimetableWidgetUpdater.refreshAsync()
                                    }
                                }
                                CoverRow("莫奈取色", row, p, .30f, { toggle(!checked) }) {
                                    Spacer(Modifier.width(SwitchGap))
                                    LiquidGlassSwitch(checked, toggle, Modifier.width(CoverSwitchWidth))
                                }
                            }
                            CoverRow("自定义主页", row, p, if (showCoverRows) .42f else .32f, {
                                expanded = false
                                onEnterCustomize()
                            })
                        }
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
                animationSpec = AppMotion.springSnappy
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
    }
}

private val MenuInset = 22.dp
private val CoverSwitchWidth = 54.dp
private val SwitchGap = 18.dp

@Composable
private fun CoverRow(
    title: String, height: Dp, progress: Float, start: Float,
    action: () -> Unit, trailing: @Composable () -> Unit = {}
) {
    val opacity = 1f - progress.fade(start, start + .5f)
    Row(Modifier.fillMaxWidth().heightIn(min = height)
        .graphicsLayer { alpha = opacity; translationY = -8.dp.toPx() * (1 - opacity) }
        .clickable(enabled = opacity > .6f, onClick = action).padding(horizontal = MenuInset),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge)
        trailing()
    }
}
