package com.glassous.betterhrbust.feature.dashboard

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.glescompose.glass.LiquidGlassActionMenuDefaults
import com.glassous.glescompose.glass.LiquidGlassActionMenuItem
import com.glassous.glescompose.glass.LiquidGlassActionMenuOverlay
import com.glassous.glescompose.glass.rememberLiquidGlassActionMenuState
import com.glassous.betterhrbust.core.ui.components.dockGlass
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.betterhrbust.widget.TimetableWidgetUpdater
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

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

    val menuItems = buildList {
        add(
            LiquidGlassActionMenuItem.Action(
                label = if (hasCover) "调整封面" else "设置封面",
                onClick = { pickOrEditCover() }
            )
        )
        if (hasCover) {
            add(
                LiquidGlassActionMenuItem.Toggle(
                    label = "莫奈取色",
                    checked = prefs?.monetEnabled == true,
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


